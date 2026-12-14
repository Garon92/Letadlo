package app.letadlo.gl

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import app.letadlo.game.Agent
import app.letadlo.game.AirTraffic
import app.letadlo.game.AircraftMeshes
import app.letadlo.game.Cloud
import app.letadlo.game.Popup
import app.letadlo.game.Turbine
import app.letadlo.game.Weapon
import app.letadlo.game.AircraftType
import app.letadlo.game.ChunkMesher
import app.letadlo.game.Combat
import app.letadlo.game.Fire
import app.letadlo.game.Goal
import app.letadlo.game.GoalKind
import app.letadlo.game.Missions
import app.letadlo.game.TargetStyle
import app.letadlo.game.Controls
import app.letadlo.game.CrashReason
import app.letadlo.game.DynamicBatch
import app.letadlo.game.FlightModel
import app.letadlo.game.FlightPhase
import app.letadlo.game.Life
import app.letadlo.game.LifeMeshes
import app.letadlo.game.MapType
import app.letadlo.game.MeshBuilder
import app.letadlo.game.ObstacleKind
import app.letadlo.game.ParkedAircraft
import app.letadlo.game.RotorSpec
import app.letadlo.game.Rot
import app.letadlo.game.World
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class HudState(
    val speedKmh: Int,
    val altitude: Int,
    val agl: Int,
    val phase: FlightPhase,
    val airTime: Float,
    val hasTakenOff: Boolean,
    val readyForTakeoff: Boolean,
    val calibrating: Boolean,
    val bankDeg: Float,
    val pitchDeg: Float,
    val x: Float,
    val z: Float,
    val headingDeg: Float,
    val score: Int,
    val multiplier: Int,
    val comboFraction: Float,
    val objective: String,
    val lowFlying: Boolean,
    val popups: List<Popup>,
    val markers: FloatArray,
    /** Pára vzducholodi 0..1, jinak -1. */
    val steam: Float,
    val boosting: Boolean,
    /** Za chvíli narazí do terénu – „vytáhni!". */
    val pullUp: Boolean,
)

class FlightResult(
    val map: MapType,
    val aircraft: AircraftType,
    val reason: CrashReason,
    val airTime: Float,
    val distance: Float,
    val maxAgl: Float,
    val tookOff: Boolean,
    val victims: Int,
    val score: Int,
    val summary: String,
    /** Nejvyšší rychlost (m/s) a nejvyšší kombo letu. */
    val maxSpeed: Float = 0f,
    val bestCombo: Int = 1,
    /** Souhrn pro statistiky a úspěchy. */
    val stats: app.letadlo.game.FlightStats? = null,
    /** Nejrychlejší úsek dronu v tomto letu (s, 0 = žádný). */
    val bestLap: Float = 0f,
)

class GameRenderer(
    map: MapType,
    val aircraft: AircraftType,
    private val controls: Controls,
    private val listener: Listener,
) : GLSurfaceView.Renderer {

    interface Listener {
        fun onHud(state: HudState)
        fun onCrash(result: FlightResult)
        fun onImpact()
        fun onWeapons(launches: Int, booms: Int)
        fun onMinimap(pixels: IntArray, size: Int, centerX: Float, centerZ: Float, metersPerPixel: Float)
        /** Stíhačka prorazila zvukovou bariéru. */
        fun onSonicBoom()
        /** Změnila se kvalita obrazu (2 plná, 1 snížená, 0 nízká – i menší rozlišení). */
        fun onQuality(level: Int)
        /** Hra stojí, ale ještě se načítá okolí – je potřeba překreslit další snímek. */
        fun onRequestRedraw()
        /** První snímek je na obrazovce (odpočet může začít, svět je vidět). */
        fun onFirstFrame()
    }

    val world = World(map).apply {
        // dotazy misí a střel nesmí na GL vlákně generovat chybějící chunky (zasekávalo by to obraz)
        generateForQueries = false
    }
    val flight = FlightModel(world, aircraft)
    private val life = Life(world)
    private val batch = DynamicBatch()

    /** Cizí letadla na obloze (rodí se až za mlhou). */
    val traffic = AirTraffic(world)

    /** Denní doba: 0 den, 1 západ slunce, 2 noc (měsíc, hvězdy, rozsvícená okna). */
    @Volatile var timeOfDay = 0

    /** 0 = zvenku, 1 = z kabiny, 2 = pohled dolů (bombardér). */
    @Volatile var viewMode = 0

    /** Hra stojí (pauza, odpočet) – svět se nehýbe, jen se překreslí. */
    @Volatile var paused = true

    /** Akrobatický kouř sportovního letadla. */
    @Volatile var smokeOn = false

    // hodnoty platné pro celý snímek (UI vlákno je může změnit kdykoli)
    private var vm = 0
    private var tod = 0
    private val cockpit: Boolean get() = vm == 1

    /** Cíle, body a kombo. */
    val missions = Missions(world, aircraft)

    private val radius = if (map == MapType.MOUNTAINS || aircraft == AircraftType.FIGHTER || aircraft == AircraftType.AIRLINER) 7 else 6
    /** Dohled se při pomalém vykreslování zkracuje (adaptivní kvalita), mlha se mu plynule přizpůsobí. */
    private var fogEnd = (radius - 0.8f) * World.CHUNK
    private var fogStart = fogEnd * 0.28f
    private var fogEndTarget = fogEnd
    private val chunks = ChunkManager(world, radius)

    init {
        traffic.setViewDistance(fogEnd)
    }

    // adaptivní kvalita: 2 plná, 1 kratší dohled, 0 ještě kratší a menší rozlišení
    private var quality = 2
    private var qualityTimer = 0f
    private var qualityChanges = 0
    private var frameSum = 0f
    private var frameCount = 0
    /** Násobek dosahu, do kterého se kreslí auta, lidé, ptáci a stromy. */
    private var rangeK = 1f
    /** Osvětlení jedné denní doby. */
    private class SkyLight(
        val fog: FloatArray, val dir: FloatArray, val light: FloatArray, val ambSky: FloatArray,
        val ambGround: FloatArray, val skyColor: FloatArray, val zenith: FloatArray,
        val sunColor: FloatArray, val halo: Float,
        /** Jak moc svítí okna, lampy a světla dráhy (0 den … 1 noc). */
        val nightK: Float,
    )

    private val skies = arrayOf(
        SkyLight(
            fog = if (map == MapType.MOUNTAINS) floatArrayOf(0.74f, 0.87f, 0.96f) else floatArrayOf(0.82f, 0.90f, 0.96f),
            dir = norm(-0.75f, 0.60f, 0.32f), light = floatArrayOf(0.98f, 0.86f, 0.68f),
            ambSky = floatArrayOf(0.42f, 0.55f, 0.72f), ambGround = floatArrayOf(0.30f, 0.31f, 0.35f),
            skyColor = floatArrayOf(0.36f, 0.72f, 0.95f), zenith = floatArrayOf(0.05f, 0.31f, 0.73f),
            sunColor = floatArrayOf(1f, 0.92f, 0.75f), halo = 1f, nightK = 0f,
        ),
        // západ slunce: nízké oranžové slunce, růžový opar, okna se začínají rozsvěcet
        SkyLight(
            fog = floatArrayOf(0.99f, 0.62f, 0.40f),
            dir = norm(-0.26f, 0.20f, -0.95f), light = floatArrayOf(1.0f, 0.49f, 0.20f),
            ambSky = floatArrayOf(0.42f, 0.34f, 0.54f), ambGround = floatArrayOf(0.24f, 0.20f, 0.27f),
            skyColor = floatArrayOf(0.72f, 0.49f, 0.60f), zenith = floatArrayOf(0.12f, 0.16f, 0.46f),
            sunColor = floatArrayOf(1f, 0.65f, 0.24f), halo = 3.5f, nightK = 0.6f,
        ),
        // noc: o kus světlejší měsíční světlo a obzor, ať je terén vidět a dá se v ní létat
        SkyLight(
            fog = floatArrayOf(0.13f, 0.23f, 0.42f),
            dir = norm(0.32f, 0.25f, -0.91f), light = floatArrayOf(0.28f, 0.38f, 0.64f),
            ambSky = floatArrayOf(0.14f, 0.18f, 0.31f), ambGround = floatArrayOf(0.07f, 0.085f, 0.15f),
            skyColor = floatArrayOf(0.06f, 0.13f, 0.29f), zenith = floatArrayOf(0.01f, 0.02f, 0.09f),
            sunColor = floatArrayOf(0.92f, 0.94f, 1f), halo = 1f, nightK = 1f,
        ),
        // déšť (v horách sníh): zataženo, šedý opar, kratší dohled, okna trochu svítí
        if (map == MapType.MOUNTAINS) SkyLight(
            fog = floatArrayOf(0.80f, 0.82f, 0.86f),
            dir = norm(-0.3f, 0.85f, 0.4f), light = floatArrayOf(0.42f, 0.43f, 0.46f),
            ambSky = floatArrayOf(0.55f, 0.58f, 0.63f), ambGround = floatArrayOf(0.34f, 0.34f, 0.36f),
            skyColor = floatArrayOf(0.72f, 0.75f, 0.80f), zenith = floatArrayOf(0.55f, 0.58f, 0.64f),
            sunColor = floatArrayOf(0.25f, 0.25f, 0.26f), halo = 1f, nightK = 0.25f,
        ) else SkyLight(
            fog = floatArrayOf(0.53f, 0.57f, 0.62f),
            dir = norm(-0.3f, 0.85f, 0.4f), light = floatArrayOf(0.40f, 0.41f, 0.44f),
            ambSky = floatArrayOf(0.42f, 0.46f, 0.52f), ambGround = floatArrayOf(0.25f, 0.25f, 0.26f),
            skyColor = floatArrayOf(0.48f, 0.52f, 0.57f), zenith = floatArrayOf(0.34f, 0.38f, 0.44f),
            sunColor = floatArrayOf(0.2f, 0.2f, 0.21f), halo = 1f, nightK = 0.3f,
        ),
    )
    private val sky: SkyLight get() = skies[tod]

    // déšť / sníh kolem kamery
    private val precipN = 450
    private val precip = FloatArray(precipN * 3)
    private var precipInit = false
    private val precipBatch = DynamicBatch(2048)
    private val precipMesh = DynamicMesh()
    private val precipRnd = java.util.Random(31L)
    private var prevCamX = 0f
    private var prevCamY = 0f
    private var prevCamZ = 0f
    private val snowing = map == MapType.MOUNTAINS

    // kondenzační čáry ve velké výšce (proudová letadla a bombardér)
    private val contrailSrc: Array<FloatArray>? = when (aircraft) {
        AircraftType.AIRLINER -> arrayOf(floatArrayOf(-7f, -2.4f, 2.6f), floatArrayOf(7f, -2.4f, 2.6f))
        AircraftType.FIGHTER -> arrayOf(floatArrayOf(0f, 0f, 7.9f))
        AircraftType.BOMBER -> arrayOf(floatArrayOf(-8f, -0.4f, 1f), floatArrayOf(8f, -0.4f, 1f))
        else -> null
    }
    private val contrailAlt = if (map == MapType.MOUNTAINS) 2900f else 1600f
    private val contrailN = 120
    private val contrail = Array(2) { FloatArray(contrailN * 5).also { a -> for (i in 0 until contrailN) a[i * 5 + 3] = 99f } }
    private var contrailHead = 0
    private var contrailTimer = 0f
    private var contrailOn = false

    // přídavné spalování stíhačky
    private lateinit var flameMesh: GpuMesh

    /** Mlha uvnitř mraku (0 venku … 1 hluboko v mraku). */
    private var cloudK = 0f
    private val curFog = FloatArray(3)
    private var curFogStart = 0f
    private var curFogEnd = 0f
    private val eye = AircraftMeshes.eye(aircraft)
    private val camScale = when (aircraft) {
        AircraftType.SPORT -> 1f
        AircraftType.FIGHTER -> 1.35f
        AircraftType.AIRLINER -> 2.7f
        AircraftType.HELICOPTER -> 1.3f
        AircraftType.BOMBER -> 2.3f
        AircraftType.AIRSHIP -> 3.4f
        AircraftType.DRONE -> 0.25f
    }

    // šablony pohyblivých věcí (CPU)
    private val carT = Array(Life.CAR_VARIANTS) { LifeMeshes.car(it) }
    private val personT = Array(Life.PERSON_VARIANTS) { LifeMeshes.person(it) }
    private val boatT = arrayOf(LifeMeshes.boat(false), LifeMeshes.boat(true))
    private val bladesT = LifeMeshes.turbineBlades(34f)
    private val rocketT = LifeMeshes.rocket()
    private val puffLightT = LifeMeshes.puff(false)
    private val puffDarkT = LifeMeshes.puff(true)
    private val flameT = LifeMeshes.flame()
    private val noRotation = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

    /** Rakety, výbuchy, zničení. */
    val combat = Combat(world, life)
    private val weapon = Combat.weaponFor(aircraft)
    private val bombT = LifeMeshes.bomb()
    private val impact = FloatArray(3)
    private val targetT = HashMap<Int, app.letadlo.game.MeshData>().apply {
        for (st in intArrayOf(TargetStyle.RADAR, TargetStyle.FUEL, TargetStyle.TANK, TargetStyle.FACTORY, TargetStyle.BALLOON)) {
            put(st, LifeMeshes.target(st))
        }
    }
    private val rescueeT = LifeMeshes.person(1)
    private val gearT = LifeMeshes.gear()
    private val shellT = LifeMeshes.shell()
    private val pirateT = AircraftMeshes.pirateAirship()
    private var steamTimer = 0f
    private val helipadT = LifeMeshes.helipad()
    private lateinit var ringMesh: GpuMesh
    private lateinit var gateMesh: GpuMesh
    private lateinit var diamondMesh: GpuMesh
    private var aspect = 1.8f
    private var fov = 52f
    private val decalBatch = DynamicBatch(1024)
    private val decals = DynamicMesh()
    private lateinit var reticle: GpuMesh
    private val bladeYaw = atan2(World.TURBINE_DIR_X, World.TURBINE_DIR_Z)
    private var scorchCount = -1
    private var scorchLast: app.letadlo.game.MeshData? = null

    // seznamy z načtených chunků – obnoví se jen při změně, ne každý snímek
    private val turbines = ArrayList<Turbine>()
    private val clouds = ArrayList<Cloud>()
    private var cacheVersion = -1

    /** Kam teď dopadne bomba (počítá se jednou za snímek). */
    private val bombImpact = FloatArray(3)
    private var bombImpactValid = false

    // akrobatický kouř: tři stopy (levé křídlo červená, ocas bílá, pravé křídlo modrá)
    private val smokeT = arrayOf(smokePuff(0.93f, 0.22f, 0.2f), smokePuff(0.97f, 0.97f, 0.97f), smokePuff(0.22f, 0.45f, 0.95f))
    private val smokeSrc = arrayOf(floatArrayOf(-5.1f, 0.35f, -0.2f), floatArrayOf(0f, 0.6f, 3.9f), floatArrayOf(5.1f, 0.35f, -0.2f))
    private val smokeN = 70
    private val smoke = Array(3) { FloatArray(smokeN * 4).also { a -> for (i in 0 until smokeN) a[i * 4 + 3] = 99f } }
    private var smokeHead = 0
    private var smokeDist = 0f

    private fun smokePuff(r: Float, g: Float, b: Float) = MeshBuilder(32).apply { blob(0f, 0f, 0f, 1f, 1f, 5, r, g, b) }.build()

    /** Úhel pohledu prudce dolů/nahoru (jen informativně; ořez řeší roviny zorného pole). */
    private var steep = false
    /** Čtyři boční roviny zorného pole (a, b, c, d; normalizované) pro ořez chunků a objektů. */
    private val frustum = FloatArray(16)
    private val cullVP = FloatArray(16)
    private var fwdY = 0f
    private var pullUp = false
    private var pullUpHold = 0f

    // letecký provoz
    private lateinit var trafficMeshes: Map<AircraftType, Pair<GpuMesh, List<Pair<RotorSpec, GpuMesh>>>>

    // zvuková bariéra: kužel páry kolem stíhačky
    private lateinit var coneMesh: GpuMesh
    private var seenMach = 0
    private var sonicTime = 99f

    // kondenzace z konců křídel při ostrém manévru
    private val vaporTip: FloatArray? = when (aircraft) {
        AircraftType.SPORT -> floatArrayOf(5.15f, 0.05f, -0.3f)
        AircraftType.FIGHTER -> floatArrayOf(4.95f, -0.15f, 3.85f)
        AircraftType.AIRLINER -> floatArrayOf(16.9f, 0.4f, 5.5f)
        AircraftType.BOMBER -> floatArrayOf(15.9f, 0.4f, -0.6f)
        else -> null
    }
    /** Od jakého „přetížení" (rychlost × úhlová rychlost dráhy, m/s²) se tvoří pára: 60 % ostré zatáčky. */
    private val vaporAccel = 0.6f * FlightModel.rad(aircraft.maxTurnDeg) * aircraft.cruise
    private val vaporN = 90
    private val vapor = Array(2) { FloatArray(vaporN * 5).also { a -> for (i in 0 until vaporN) a[i * 5 + 3] = 99f } }
    private var vaporHead = 0
    private var vaporOn = false
    private var vaporTimer = 0f
    private var turnAccel = 0f
    private var prevHeading = 0f
    private var prevPitch = 0f
    private var prevValid = false
    private val trailBatch = DynamicBatch(1024)
    private val trails = DynamicMesh()

    // filmový průlet: kamera čeká před letadlem a nechá ho proletět kolem
    private val flyCam = FloatArray(3)
    private var flyTimer = 0f
    private var flyInit = false
    private var flySide = 1f
    private var lastVm = -1
    private var snapFov = true
    private var firstFrameReported = false

    // šipka k cíli kolem středu obrazovky
    private lateinit var arrowMesh: GpuMesh
    private val ortho = FloatArray(16)
    private lateinit var dotMesh: GpuMesh
    /** Strana šipky pro cíl za zády (−1 vlevo, 1 vpravo). */
    private var arrowSide = 0f

    private lateinit var worldProg: GlProgram
    private lateinit var skyProg: GlProgram
    private lateinit var body: GpuMesh
    private lateinit var rotors: List<Pair<RotorSpec, GpuMesh>>
    private lateinit var cockpitMesh: GpuMesh
    private lateinit var shadow: GpuMesh
    private lateinit var ball: GpuMesh
    private lateinit var airport: GpuMesh
    private lateinit var water: GpuMesh
    private lateinit var parked: List<Triple<ParkedAircraft, GpuMesh, List<Pair<RotorSpec, GpuMesh>>>>
    private val dynamic = DynamicMesh()
    private var skyVao = 0

    private val proj = FloatArray(16)
    private val projNear = FloatArray(16)
    private val view = FloatArray(16)
    private val viewProj = FloatArray(16)
    private val viewRot = FloatArray(16)
    private val skyVP = FloatArray(16)
    private val invSky = FloatArray(16)
    private val model = FloatArray(16)
    private val model2 = FloatArray(16)
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val v4 = FloatArray(4)
    private val v4b = FloatArray(4)
    private val pose = FloatArray(5)

    private var camX = 0f
    private var camY = 0f
    private var camZ = 0f
    private var camInit = false
    // kamera zvenku se vyhlazuje relativně k letadlu, takže nezaostává ani ve 2000 km/h
    private var offX = 0f
    private var offY = 0f
    private var offZ = 0f
    private val rot = FloatArray(16)
    private val rotT = FloatArray(16)
    private val localView = FloatArray(16)
    private var aeroCam = 0f
    private val bodyUp = floatArrayOf(0f, 1f, 0f)
    private var fwdX = 0f
    private var fwdZ = -1f

    private var lastNanos = 0L
    private var time = 0f
    private var hudTimer = 0f
    private var crashTime = 0f
    private var crashReported = false
    private var impactReported = false
    private var victims = 0

    companion object {
        private const val SMOKE_LIFE = 5f
        private const val VAPOR_LIFE = 1.4f
        private const val SONIC_LIFE = 0.9f
        private const val CONTRAIL_LIFE = 12f
    }

    private fun norm(x: Float, y: Float, z: Float): FloatArray {
        val l = sqrt(x * x + y * y + z * z)
        return floatArrayOf(x / l, y / l, z / l)
    }

    /** Volat na GL vlákně (přes queueEvent). */
    fun restart() {
        flight.reset()
        life.reset()
        combat.reset()
        missions.reset()
        chunks.loadNow(flight.x, flight.z, 1)
        crashTime = 0f
        crashReported = false
        impactReported = false
        victims = 0
        camInit = false
        for (a in smoke) for (i in 0 until smokeN) a[i * 4 + 3] = 99f
        smokeDist = 0f
        pullUp = false
        traffic.reset()
        seenMach = 0
        sonicTime = 99f
        for (a in vapor) for (i in 0 until vaporN) a[i * 5 + 3] = 99f
        vaporOn = false
        prevValid = false
        turnAccel = 0f
        for (a in contrail) for (i in 0 until contrailN) a[i * 5 + 3] = 99f
        contrailOn = false
        precipInit = false
        flyInit = false
        bombLookInit = false
        aeroCam = 0f
        cloudK = 0f
        pullUpHold = 0f
        // zorné pole se nastaví hned po prvním umístění kamery (během odpočtu se nehýbe)
        snapFov = true
        missions.refreshObjective(flight)
    }

    /** Výsledek právě probíhajícího letu (při odchodu do menu z pauzy). */
    fun currentResult(): FlightResult = FlightResult(
        world.map, aircraft, flight.crashReason ?: CrashReason.TERRAIN,
        flight.airTime, flight.distance, flight.maxAltitudeAgl, flight.hasTakenOff, victims,
        missions.score, summary(), flight.maxSpeed, missions.bestMultiplier,
        app.letadlo.game.FlightStats(
            aircraft, flight.hasTakenOff, flight.airTime, flight.distance, missions.score, flight.maxSpeed,
            missions.bestMultiplier, missions.rings, missions.targets, missions.rescued, missions.landingsScored,
            missions.bestLandingStars, missions.gates, missions.laps, missions.aerobatics, missions.nearMisses,
            missions.trafficPasses, missions.airlinerFlights,
        ),
        missions.bestLap,
    )

    fun release() {
        chunks.shutdown()
    }

    private fun rotorMeshes(type: AircraftType) = AircraftMeshes.rotors(type).map { Pair(it, GpuMesh(it.mesh)) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glFrontFace(GLES30.GL_CCW)
        GLES30.glCullFace(GLES30.GL_BACK)

        worldProg = GlProgram(Shaders.WORLD_VS, Shaders.WORLD_FS)
        skyProg = GlProgram(Shaders.SKY_VS, Shaders.SKY_FS)
        body = GpuMesh(AircraftMeshes.body(aircraft))
        rotors = rotorMeshes(aircraft)
        cockpitMesh = GpuMesh(AircraftMeshes.cockpit(aircraft))
        shadow = GpuMesh(AircraftMeshes.shadow(aircraft))
        ball = GpuMesh(AircraftMeshes.ball())
        airport = GpuMesh(ChunkMesher.buildings(world.airportBoxes))
        // voda vždy na plný dohled (kvalita se může zase zvýšit)
        water = GpuMesh(waterQuad((radius - 0.8f) * World.CHUNK + 1500f))
        parked = world.parkedAircraft.map { Triple(it, GpuMesh(AircraftMeshes.body(it.type)), rotorMeshes(it.type)) }
        dynamic.init()
        decals.init()
        trails.init()
        precipMesh.init()
        scorchCount = -1
        flameMesh = GpuMesh(MeshBuilder(48).apply {
            // kužel plamene: kruh v trysce (z = 0), špička vzadu (z = 1)
            val seg = 10
            for (k in 0 until seg) {
                val a0 = (2.0 * PI * k / seg).toFloat()
                val a1 = (2.0 * PI * (k + 1) / seg).toFloat()
                triangle(cos(a0), sin(a0), 0f, cos(a1), sin(a1), 0f, 0f, 0f, 1f, 1f, 1f, 1f)
            }
        }.build())
        trafficMeshes = AirTraffic.TYPES.distinct().associateWith { Pair(GpuMesh(AircraftMeshes.body(it)), rotorMeshes(it)) }
        coneMesh = GpuMesh(vaporCone())
        dotMesh = GpuMesh(MeshBuilder(32).apply {
            for (k in 0 until 8) {
                val a0 = (PI * k / 4).toFloat()
                val a1 = (PI * (k + 1) / 4).toFloat()
                triangle(0f, 0f, 0f, cos(a0), sin(a0), 0f, cos(a1), sin(a1), 0f, 1f, 1f, 1f)
            }
        }.build())
        arrowMesh = GpuMesh(MeshBuilder(8).apply {
            triangle(1f, 0f, 0f, -0.6f, 0.75f, 0f, -0.15f, 0f, 0f, 1f, 1f, 1f)
            triangle(1f, 0f, 0f, -0.15f, 0f, 0f, -0.6f, -0.75f, 0f, 1f, 1f, 1f)
        }.build())
        reticle = GpuMesh(LifeMeshes.reticle())
        ringMesh = GpuMesh(LifeMeshes.ring())
        gateMesh = GpuMesh(LifeMeshes.gate())
        diamondMesh = GpuMesh(LifeMeshes.diamond())
        val ids = IntArray(1)
        GLES30.glGenVertexArrays(1, ids, 0)
        skyVao = ids[0]

        chunks.onContextCreated()
        chunks.loadNow(flight.x, flight.z, 1)
        lastNanos = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
        aspect = width.toFloat() / max(1, height)
        Matrix.perspectiveM(proj, 0, fov, aspect, nearPlane, fogEnd + 800f)
        Matrix.perspectiveM(projNear, 0, 62f, aspect, 0.05f, 120f)
        Matrix.orthoM(ortho, 0, -aspect, aspect, -1f, 1f, -1f, 1f)
    }

    /** Širší zorné pole s rychlostí – pocit rychlosti; při průletu kamera „zoomuje" na letadlo. */
    private fun targetFov(): Float {
        val speedK = ((flight.speed - 60f) / 450f).coerceIn(0f, 1f)
        return when {
            vm == 3 && flight.phase != FlightPhase.CRASHED -> {
                val dx = flight.x - camX
                val dy = flight.y - camY
                val dz = flight.z - camZ
                val d = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1f)
                deg(2f * atan2(11f * camScale, d)).coerceIn(12f, 62f)
            }
            vm == 2 -> 64f
            aircraft.drone && cockpit -> 78f + 10f * (flight.speed / FlightModel.DRONE_DIVE)
            aircraft.drone -> 58f + 8f * (flight.speed / FlightModel.DRONE_DIVE)
            else -> 52f + 14f * speedK
        }
    }

    /** Kužel kondenzované páry, který se objeví při průrazu zvukové bariéry. */
    private fun vaporCone() = MeshBuilder(64).apply {
        val seg = 18
        for (k in 0 until seg) {
            val a0 = (2.0 * PI * k / seg).toFloat()
            val a1 = (2.0 * PI * (k + 1) / seg).toFloat()
            quad(
                cos(a0) * 1.2f, sin(a0) * 1.2f, -2.5f, cos(a1) * 1.2f, sin(a1) * 1.2f, -2.5f,
                cos(a1) * 6f, sin(a1) * 6f, 5f, cos(a0) * 6f, sin(a0) * 6f, 5f,
                0.96f, 0.97f, 1f,
            )
        }
    }.build()

    /** Dron létá centimetry od zdí a stromů – potřebuje bližší ořezovou rovinu. */
    private val nearPlane = if (aircraft.drone) 0.3f else 1.5f

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        var dt = (now - lastNanos) / 1_000_000_000f
        lastNanos = now
        if (dt > 0.05f) dt = 0.05f
        if (dt < 0f) dt = 0f
        val frameDt = dt
        vm = viewMode
        tod = timeOfDay.coerceIn(0, 3)
        val running = !paused
        if (!running) dt = 0f
        time += dt

        if (running) {
            val roll = controls.roll
            val pitch = if (controls.calibrating) 0f else controls.pitch
            val sub = 3
            for (i in 0 until sub) flight.update(dt / sub, roll, pitch)
        }

        if (running && flight.phase == FlightPhase.CRASHED) {
            if (!impactReported) {
                impactReported = true
                victims = combat.explosion(flight.x, flight.y, flight.z, aircraft.blastRadius)
                combat.booms = 0 // zvuk havárie obstará onImpact
                // trosky hoří na zemi – ne pod srážkou vysoko ve vzduchu
                val gy = world.surfaceHeight(flight.x, flight.z)
                if (flight.crashReason != CrashReason.MIDAIR) combat.fires.add(Fire(flight.x, gy, flight.z, 3f * camScale))
                listener.onImpact()
            }
            crashTime += dt
            if (!crashReported && crashTime > 1.4f) {
                crashReported = true
                listener.onCrash(currentResult())
            }
        }

        bombImpactValid = weapon == Weapon.BOMBS && flight.phase != FlightPhase.CRASHED &&
            combat.predictBombImpact(flight, bombImpact)
        updateCamera(dt)
        if (running) {
            life.update(dt, camX, camZ)
            combat.update(dt, flight, weapon)
            traffic.update(dt, flight)
            missions.update(dt, flight, combat, traffic)
            if (aircraft.airship && flight.phase != FlightPhase.CRASHED && flight.rotorSpin > 0.3f) puffSteam(dt)
            updateSmoke(dt)
            updateVapor(dt)
            updateContrails(dt)
            if (flight.machCrossings < seenMach) seenMach = flight.machCrossings
            if (flight.machCrossings > seenMach) {
                seenMach = flight.machCrossings
                sonicTime = 0f
                listener.onSonicBoom()
            }
            sonicTime += dt
        }
        updateCloudFog(frameDt)
        updatePrecip(dt)
        updateQuality(frameDt, running)
        val flyBy = vm == 3 && flight.phase != FlightPhase.CRASHED
        val wantFov = targetFov()
        // dohled se mění plynule (adaptivní kvalita) – s ním i daleká ořezová rovina
        var projDirty = false
        if (abs(fogEnd - fogEndTarget) > 1f) {
            fogEnd += (fogEndTarget - fogEnd) * min(1f, frameDt * 1.5f)
            fogStart = fogEnd * 0.28f
            projDirty = true
        }
        if (snapFov) {
            // po přepnutí pohledu nebo restartu rovnou správné zorné pole (i v pauze)
            snapFov = false
            fov = wantFov
            projDirty = true
        } else if (abs(wantFov - fov) > 0.05f) {
            fov += (wantFov - fov) * min(1f, frameDt * if (flyBy) 6f else 2f) * if (running || flyBy) 1f else 0f
            projDirty = true
        }
        if (projDirty) Matrix.perspectiveM(proj, 0, fov, aspect, nearPlane, fogEnd + 800f)
        if (combat.dirtyChunks.isNotEmpty()) {
            for (k in combat.dirtyChunks) chunks.rebuild((k shr 32).toInt(), k.toInt())
            combat.dirtyChunks.clear()
        }
        if (combat.launches > 0 || combat.booms > 0) {
            listener.onWeapons(combat.launches, combat.booms)
            combat.launches = 0
            combat.booms = 0
        }
        chunks.update(camX, camZ)
        refreshCaches()
        Matrix.multiplyMM(cullVP, 0, proj, 0, view, 0)
        extractFrustum(cullVP)
        buildBatch()
        buildTrails()
        render()
        if (!firstFrameReported) {
            firstFrameReported = true
            listener.onFirstFrame()
        }
        // stojící hra se kreslí jen na požádání – dokud se dočítá okolí, požádat o další snímek
        if (!running && chunks.busy) listener.onRequestRedraw()

        hudTimer += frameDt
        if (hudTimer > 0.1f) {
            hudTimer = 0f
            // varování drží aspoň 0,6 s, ať na hraně neproblikává
            if (running && pullUpWarning()) pullUpHold = 0.6f else pullUpHold -= 0.1f
            pullUp = running && pullUpHold > 0f
            listener.onHud(
                HudState(
                    speedKmh = (flight.speed * 3.6f).toInt(),
                    altitude = flight.y.toInt(),
                    agl = max(0f, flight.altitudeAgl).toInt(),
                    phase = flight.phase,
                    airTime = flight.airTime,
                    hasTakenOff = flight.hasTakenOff,
                    readyForTakeoff = flight.readyForTakeoff,
                    calibrating = controls.calibrating,
                    bankDeg = deg(displayBank()),
                    pitchDeg = deg(displayPitch()),
                    x = flight.x,
                    z = flight.z,
                    headingDeg = deg(flight.heading),
                    score = missions.score,
                    multiplier = missions.multiplier,
                    comboFraction = (missions.comboLeft / Missions.COMBO_TIME).coerceIn(0f, 1f),
                    objective = missions.objective,
                    lowFlying = missions.lowFlying,
                    popups = ArrayList(missions.popups).also { missions.popups.clear() },
                    markers = mapMarkers(),
                    steam = if (aircraft.airship) flight.steam else -1f,
                    boosting = flight.boosting,
                    pullUp = pullUp,
                )
            )
        }
        mapTimer += frameDt
        if (mapDirty) {
            mapDirty = false
            mapTimer = 1f
            if (!running) listener.onRequestRedraw()
        }
        if (mapTimer > 0.4f) {
            mapTimer = 0f
            buildMinimap()
        }
    }

    // ------------------------------------------------------------------ mapa

    private var mapTimer = 1f
    private val mapN = 72
    /**
     * Poloměr minimapy (m) – ťuknutím se přepíná 3 ↔ 1,5 km. Dál by byla většina mapy
     * prázdná (terén je spočítaný jen asi 4 km kolem letadla); vzdálené cíle ukazují
     * tečky na okraji mapy.
     */
    @Volatile private var mapRange = 3000f
    @Volatile private var mapDirty = false

    /** Přiblíží nebo oddálí minimapu (volá UI vlákno). */
    fun zoomMap() {
        mapRange = if (mapRange > 2000f) 1500f else 3000f
        mapDirty = true
    }
    // dva buffery na střídačku: jeden si právě kopíruje UI vlákno, do druhého se kreslí
    private val mapBuf = arrayOf(IntArray(mapN * mapN), IntArray(mapN * mapN))
    private var mapBufIdx = 0

    /** Obraz okolí z už spočítaných chunků (barvy terénu, voda, vesnice, stín svahů). */
    private fun buildMinimap() {
        val px = mapBuf[mapBufIdx]
        mapBufIdx = 1 - mapBufIdx
        val step = mapRange * 2f / mapN
        val cx = flight.x
        val cz = flight.z
        for (j in 0 until mapN) for (i in 0 until mapN) {
            val wx = cx + (i + 0.5f - mapN / 2f) * step
            val wz = cz + (j + 0.5f - mapN / 2f) * step
            val c = world.cachedContent(World.chunkOf(wx), World.chunkOf(wz))
            if (c == null) {
                px[j * mapN + i] = 0
                continue
            }
            val li = ((wx - c.cx * World.CHUNK) / World.CELL + 0.5f).toInt().coerceIn(0, World.CELLS)
            val lj = ((wz - c.cz * World.CHUNK) / World.CELL + 0.5f).toInt().coerceIn(0, World.CELLS)
            val idx = lj * World.VERTS + li
            val h = c.heights[idx]
            var r: Float
            var g: Float
            var b: Float
            if (h < World.SEA_LEVEL) {
                r = 0.18f; g = 0.42f; b = 0.68f
            } else {
                r = c.colors[idx * 4]; g = c.colors[idx * 4 + 1]; b = c.colors[idx * 4 + 2]
                if (c.colors[idx * 4 + 3] < 0.5f) { r = r * 0.6f + 0.3f; g = g * 0.6f + 0.25f; b = b * 0.6f + 0.08f }
                if (world.inVillage(wx, wz, 0f)) { r = 0.78f; g = 0.42f; b = 0.32f }
                // stínování svahů (světlo od severozápadu)
                val nx = c.normals[idx * 3]
                val ny = c.normals[idx * 3 + 1]
                val nz = c.normals[idx * 3 + 2]
                val shade = (0.55f + 0.6f * (-0.55f * nx + 0.7f * ny - 0.45f * nz)).coerceIn(0.45f, 1.25f)
                r *= shade; g *= shade; b *= shade
            }
            px[j * mapN + i] = (0xFF shl 24) or
                ((r * 255f).toInt().coerceIn(0, 255) shl 16) or
                ((g * 255f).toInt().coerceIn(0, 255) shl 8) or
                (b * 255f).toInt().coerceIn(0, 255)
        }
        listener.onMinimap(px, mapN, cx, cz, step)
    }

    /** Pára z mosazných komínků – při zrychlení hustší. */
    private fun puffSteam(dt: Float) {
        steamTimer += dt
        val interval = if (flight.boosting) 0.04f else 0.13f
        if (steamTimer < interval) return
        steamTimer = 0f
        planeModel(model2)
        for (side in -1..1 step 2) {
            v4b[0] = side * 5.4f; v4b[1] = -6.1f; v4b[2] = 3.9f; v4b[3] = 1f
            Matrix.multiplyMV(v4, 0, model2, 0, v4b, 0)
            combat.puffs.add(app.letadlo.game.Puff(v4[0], v4[1], v4[2], if (flight.boosting) 2.4f else 1.6f, false, 2.2f, 2.5f))
        }
    }

    private fun summary(): String {
        val m = missions
        val parts = ArrayList<String>()
        if (m.rings > 0) parts += "kruhy ${m.rings}"
        if (m.targets > 0) parts += "cíle ${m.targets}"
        if (m.rescued > 0) parts += "zachráněno ${m.rescued}"
        if (m.landingsScored > 0) parts += "přistání ${m.landingsScored}"
        if (m.nearMisses > 0) parts += "těsně ${m.nearMisses}×"
        if (m.gates > 0) parts += "brány ${m.gates}"
        if (m.flipsScored > 0) parts += "salta ${m.flipsScored}"
        if (m.aerobatics > 0) parts += "akrobacie ${m.aerobatics}×"
        if (m.trafficPasses > 0) parts += "kolem letadel ${m.trafficPasses}×"
        return parts.joinToString("  ·  ")
    }

    private fun deg(r: Float): Float = (r * 180.0 / PI).toFloat()

    /** Pro umělý horizont: poloha zapsaná s nosem nad/pod obzorem (i během loopingu). */
    private fun displayPitch(): Float {
        val p = flight.pitch
        val half = (PI / 2).toFloat()
        return if (abs(p) <= half) p else if (p > 0f) PI.toFloat() - p else -PI.toFloat() - p
    }

    private fun displayBank(): Float =
        if (abs(flight.pitch) <= (PI / 2).toFloat()) flight.bank else FlightModel.wrapPi(flight.bank + PI.toFloat())

    private fun planeModel(out: FloatArray) = bodyModel(out, droneLean(), 0f, 0f, 0f)

    /** Dron se při rychlém letu předkloní (kamera má náklon nahoru, takže obraz zůstane rovně). */
    private fun droneLean(): Float =
        if (aircraft.drone && flight.phase == FlightPhase.AIRBORNE) 0.42f * (flight.speed / FlightModel.DRONE_DIVE) else 0f

    /** Matice letadla; [ox],[oy],[oz] = počátek souřadnic (kamera pro přesné vykreslení zblízka). */
    private fun bodyModel(out: FloatArray, lean: Float, ox: Float = 0f, oy: Float = 0f, oz: Float = 0f) {
        val f = flight
        Matrix.setIdentityM(out, 0)
        Matrix.translateM(out, 0, f.x - ox, f.y - oy, f.z - oz)
        Matrix.rotateM(out, 0, -deg(f.heading), 0f, 1f, 0f)
        Matrix.rotateM(out, 0, deg(f.pitch - lean), 1f, 0f, 0f)
        Matrix.rotateM(out, 0, -deg(f.bank + f.flipRoll), 0f, 0f, 1f)
    }

    // ------------------------------------------------------------------ kamera

    private fun updateCamera(dt: Float) {
        val f = flight
        val crashed = f.phase == FlightPhase.CRASHED
        if (vm != lastVm) {
            // po přepnutí pohledu kamera skočí rovnou na místo (nepřelétá přes půl mapy)
            lastVm = vm
            camInit = false
            flyInit = false
            bombLookInit = false
            snapFov = true
        }
        if (vm == 3 && !crashed) {
            flyByView(dt)
            return
        }
        if (vm == 2 && !crashed) {
            bombView(dt)
            return
        }
        bombLookInit = false
        if (cockpit && !crashed) {
            // FPV kamera dronu je skloněná nahoru přesně o předklon → míří ve směru letu
            bodyModel(model, 0f)
            v4b[0] = eye[0]; v4b[1] = eye[1]; v4b[2] = eye[2]; v4b[3] = 1f
            Matrix.multiplyMV(v4, 0, model, 0, v4b, 0)
            camX = v4[0]; camY = v4[1]; camZ = v4[2]
            val sh = shake()
            v4b[0] = sin(time * 37f) * sh; v4b[1] = sin(time * 29f + 1f) * sh; v4b[2] = -1f; v4b[3] = 0f
            Matrix.multiplyMV(v4, 0, model, 0, v4b, 0)
            val lx = camX + v4[0]
            val ly = camY + v4[1]
            val lz = camZ + v4[2]
            val hl = sqrt(v4[0] * v4[0] + v4[2] * v4[2])
            if (hl > 0.05f) {
                fwdX = v4[0] / hl
                fwdZ = v4[2] / hl
            }
            setSteep(v4[1], hl)
            v4b[0] = 0f; v4b[1] = 1f; v4b[2] = 0f; v4b[3] = 0f
            Matrix.multiplyMV(v4, 0, model, 0, v4b, 0)
            Matrix.setLookAtM(view, 0, camX, camY, camZ, lx, ly, lz, v4[0], v4[1], v4[2])
            offX = camX - f.x; offY = camY - f.y; offZ = camZ - f.z
            camInit = true
            return
        }

        val hx = sin(f.heading)
        val hz = -cos(f.heading)
        val s = camScale
        val tx: Float
        val ty: Float
        val tz: Float
        val lx: Float
        val ly: Float
        val lz: Float
        if (crashed) {
            val ang = f.heading + PI.toFloat() + crashTime * 0.22f
            val dist = (42f + min(crashTime, 4f) * 7f) * (0.6f + 0.4f * s)
            tx = f.x + sin(ang) * dist
            tz = f.z - cos(ang) * dist
            ty = f.y + 14f + min(crashTime, 4f) * 5f
            lx = f.x; ly = f.y + 4f; lz = f.z
        } else {
            // při loopingu a výkrutu kamera plynule přejde do soustavy letadla
            val aero = max(
                World.smoothstep(1.0f, 1.45f, abs(f.pitch)),
                World.smoothstep(1.4f, 2.2f, abs(f.bank)),
            )
            aeroCam += (aero - aeroCam) * (1f - exp(-dt * 3f))
            bodyModel(model2, 0f)
            v4b[0] = 0f; v4b[1] = 1f; v4b[2] = 0f; v4b[3] = 0f
            Matrix.multiplyMV(v4, 0, model2, 0, v4b, 0)
            bodyUp[0] = v4[0]; bodyUp[1] = v4[1]; bodyUp[2] = v4[2]
            val cpf = cos(f.pitch)
            val fx = hx * cpf
            val fy = sin(f.pitch)
            val fz = hz * cpf
            // běžně jen zmírněný sklon (kamera nezajíždí pod letadlo), v akrobacii plný směr nosu
            var cfx = hx * cos(f.pitch * 0.6f) + (fx - hx * cos(f.pitch * 0.6f)) * aeroCam
            var cfy = sin(f.pitch * 0.6f) + (fy - sin(f.pitch * 0.6f)) * aeroCam
            var cfz = hz * cos(f.pitch * 0.6f) + (fz - hz * cos(f.pitch * 0.6f)) * aeroCam
            val cl = sqrt(cfx * cfx + cfy * cfy + cfz * cfz).coerceAtLeast(1e-3f)
            cfx /= cl; cfy /= cl; cfz /= cl
            var ux = bodyUp[0] * aeroCam
            var uy = 1f + (bodyUp[1] - 1f) * aeroCam
            var uz = bodyUp[2] * aeroCam
            val ul = sqrt(ux * ux + uy * uy + uz * uz).coerceAtLeast(1e-3f)
            ux /= ul; uy /= ul; uz /= ul
            val back = 19f * s
            tx = f.x - cfx * back + ux * 5.5f * s
            ty = f.y - cfy * back + uy * 5.5f * s
            tz = f.z - cfz * back + uz * 5.5f * s
            val ahead = 30f * s
            lx = f.x + fx * ahead + ux * 2f * s
            ly = f.y + fy * ahead + uy * 2f * s
            lz = f.z + fz * ahead + uz * 2f * s
        }
        if (!camInit) {
            offX = tx - f.x; offY = ty - f.y; offZ = tz - f.z
            camInit = true
        }
        val k = 1f - exp(-dt * if (crashed) 1.5f else 5.5f)
        offX += (tx - f.x - offX) * k
        offY += (ty - f.y - offY) * k
        offZ += (tz - f.z - offZ) * k
        camX = f.x + offX
        camY = f.y + offY
        camZ = f.z + offZ
        val minY = world.surfaceHeight(camX, camZ) + 2.5f
        if (camY < minY) camY = minY

        val dx = lx - camX
        val dz = lz - camZ
        val dl = sqrt(dx * dx + dz * dz)
        if (dl > 0.01f) {
            fwdX = dx / dl
            fwdZ = dz / dl
        }
        setSteep(ly - camY, dl)
        // kamera se naklání s letadlem (běžně ze 40 %, v akrobacii úplně) – plynule i vzhůru nohama
        var upX = 0f
        var upY = 1f
        var upZ = 0f
        if (!crashed) {
            val k2 = 0.4f + 0.6f * aeroCam
            upX = bodyUp[0] * k2
            upY = 1f + (bodyUp[1] - 1f) * k2
            upZ = bodyUp[2] * k2
            val l2 = sqrt(upX * upX + upY * upY + upZ * upZ)
            if (l2 < 0.05f) { upX = 0f; upY = 1f; upZ = 0f } else { upX /= l2; upY /= l2; upZ /= l2 }
        }
        val sh = if (crashed) 0f else shake() * 30f * s
        Matrix.setLookAtM(
            view, 0, camX, camY, camZ, lx + sin(time * 37f) * sh, ly + sin(time * 29f + 1f) * sh, lz,
            upX, upY, upZ,
        )
    }

    /**
     * Filmový průlet: kamera stojí kus před letadlem a stranou, nechá ho proletět
     * kolem (zorné pole ho drží stejně velké) a pak se přesune zase před něj.
     */
    private fun flyByView(dt: Float) {
        val f = flight
        val s = camScale
        val cp = cos(f.pitch)
        val vx = sin(f.heading) * cp
        val vy = sin(f.pitch)
        val vz = -cos(f.heading) * cp
        flyTimer -= dt
        val dx = flyCam[0] - f.x
        val dy = flyCam[1] - f.y
        val dz = flyCam[2] - f.z
        val d = sqrt(dx * dx + dy * dy + dz * dz)
        val passed = dx * vx + dy * vy + dz * vz < 0f
        if (!flyInit || flyTimer <= 0f || (passed && d > 70f * s) || d > 1600f) {
            flyInit = true
            flySide = -flySide
            val spd = max(f.speed, 8f)
            val t = (60f * s / spd).coerceIn(1.2f, 4f)
            // doprava od směru letu (vodorovně)
            val rx = cos(f.heading)
            val rz = sin(f.heading)
            val off = (16f + 8f * s)
            val ax = f.x + vx * spd * t
            val ay = f.y + vy * spd * t
            val az = f.z + vz * spd * t
            // místo stranou (střídavě vlevo a vpravo), jinak z druhé strany, jinak kousek nad dráhou letu
            var placed = false
            for (k in 0 until 3) {
                val side = when (k) {
                    0 -> flySide
                    1 -> -flySide
                    else -> 0f
                }
                val cx = ax + rx * off * side
                val cz = az + rz * off * side
                val cy = max(ay + (if (k == 2) 8f else 3f) * s, world.surfaceHeight(cx, cz) + 3f)
                if (k < 2 && world.hitObstacleCached(cx, cy, cz, 3f, ObstacleKind.BUILDING) != null) continue
                flyCam[0] = cx; flyCam[1] = cy; flyCam[2] = cz
                placed = true
                break
            }
            if (!placed) {
                flyCam[0] = ax; flyCam[1] = ay + 8f * s; flyCam[2] = az
            }
            flyTimer = t * 2.2f + 1.5f
        }
        camX = flyCam[0]; camY = flyCam[1]; camZ = flyCam[2]
        val minY = world.surfaceHeight(camX, camZ) + 2.5f
        if (camY < minY) { camY = minY; flyCam[1] = minY }
        val lx = f.x - camX
        val lz = f.z - camZ
        val hl = sqrt(lx * lx + lz * lz)
        if (hl > 0.01f) {
            fwdX = lx / hl
            fwdZ = lz / hl
        }
        setSteep(f.y - camY, hl)
        // letadlo přímo nad/pod kamerou – jiný vektor „nahoru", ať se pohled nezvrhne
        if (hl > 1f) {
            Matrix.setLookAtM(view, 0, camX, camY, camZ, f.x, f.y, f.z, 0f, 1f, 0f)
        } else {
            Matrix.setLookAtM(view, 0, camX, camY, camZ, f.x, f.y, f.z, fwdX, 0f, fwdZ)
        }
        offX = camX - f.x; offY = camY - f.y; offZ = camZ - f.z
        camInit = true
    }

    /** Pohled víc než ~35° dolů či nahoru: ořez chunků „za zády" by dělal díry v terénu. */
    private fun setSteep(dy: Float, horizontal: Float) {
        val l = sqrt(dy * dy + horizontal * horizontal)
        fwdY = if (l > 1e-4f) dy / l else 0f
        steep = abs(fwdY) > 0.55f
    }

    /** Lehké chvění obrazu při rychlém letu nízko nad zemí. */
    private fun shake(): Float {
        val f = flight
        if (f.phase != FlightPhase.AIRBORNE) return 0f
        val fast = if (aircraft.drone) f.speed / FlightModel.DRONE_DIVE * 0.6f else ((f.speed - 70f) / 450f).coerceIn(0f, 1f)
        val low = (1f - f.altitudeAgl / 80f).coerceIn(0f, 1f)
        return 0.0035f * fast * (0.3f + 0.7f * low)
    }

    private val bombLook = FloatArray(3)
    private var bombLookInit = false

    /**
     * Bombardér – pohled na bomby: stabilní kamera za letadlem a nad ním (bez náklonu)
     * míří mezi letadlo a místo dopadu, takže je vidět letadlo, celý oblouk
     * padajících bomb i kruh, kam dopadnou.
     */
    private fun bombView(dt: Float) {
        val f = flight
        val s = camScale
        val hx = sin(f.heading)
        val hz = -cos(f.heading)
        val ix: Float
        val iy: Float
        val iz: Float
        if (bombImpactValid) {
            ix = bombImpact[0]; iy = bombImpact[1]; iz = bombImpact[2]
        } else {
            ix = f.x + hx * 600f; iz = f.z + hz * 600f; iy = world.surfaceHeight(ix, iz)
        }
        val tlx = f.x + (ix - f.x) * 0.55f
        val tly = f.y + (iy - f.y) * 0.55f
        val tlz = f.z + (iz - f.z) * 0.55f
        val k = 1f - exp(-dt * 3f)
        if (!bombLookInit) {
            bombLook[0] = tlx; bombLook[1] = tly; bombLook[2] = tlz
            bombLookInit = true
        } else {
            // cíl pohledu se vyhlazuje relativně k letadlu (jinak by při rychlosti zaostával)
            bombLook[0] += (tlx - bombLook[0]) * k
            bombLook[1] += (tly - bombLook[1]) * k
            bombLook[2] += (tlz - bombLook[2]) * k
        }
        val tx = f.x - hx * 45f * s
        val ty = f.y + 40f * s
        val tz = f.z - hz * 45f * s
        if (!camInit) {
            // po přepnutí pohledu (i v pauze, kdy dt = 0) rovnou na místo
            offX = tx - f.x; offY = ty - f.y; offZ = tz - f.z
        } else {
            offX += (tx - f.x - offX) * k
            offY += (ty - f.y - offY) * k
            offZ += (tz - f.z - offZ) * k
        }
        camX = f.x + offX
        camY = f.y + offY
        camZ = f.z + offZ
        val minY = world.surfaceHeight(camX, camZ) + 5f
        if (camY < minY) camY = minY
        val dx = bombLook[0] - camX
        val dz = bombLook[2] - camZ
        val dl = sqrt(dx * dx + dz * dz)
        if (dl > 0.01f) {
            fwdX = dx / dl
            fwdZ = dz / dl
        }
        setSteep(bombLook[1] - camY, dl)
        Matrix.setLookAtM(view, 0, camX, camY, camZ, bombLook[0], bombLook[1], bombLook[2], 0f, 1f, 0f)
        camInit = true
    }

    // ------------------------------------------------------------------ pohyblivé věci

    /** Objekt v dosahu a v zorném poli (koule o poloměru [r] kolem bodu). */
    private fun near(x: Float, y: Float, z: Float, range: Float, r: Float = 25f): Boolean {
        val dx = x - camX
        val dz = z - camZ
        val d2 = dx * dx + dz * dz
        if (d2 > range * range) return false
        if (d2 < 900f) return true
        for (i in 0 until 4) {
            if (frustum[i * 4] * x + frustum[i * 4 + 1] * y + frustum[i * 4 + 2] * z + frustum[i * 4 + 3] < -r) return false
        }
        return true
    }

    /** Boční roviny zorného pole z matice projekce × pohledu (řádky matice: r3 ± r0, r3 ± r1). */
    private fun extractFrustum(m: FloatArray) {
        for (i in 0 until 4) {
            val row = i / 2
            val sign = if (i % 2 == 0) 1f else -1f
            val a = m[3] + sign * m[row]
            val b = m[7] + sign * m[4 + row]
            val c = m[11] + sign * m[8 + row]
            val d = m[15] + sign * m[12 + row]
            val l = sqrt(a * a + b * b + c * c).coerceAtLeast(1e-6f)
            frustum[i * 4] = a / l
            frustum[i * 4 + 1] = b / l
            frustum[i * 4 + 2] = c / l
            frustum[i * 4 + 3] = d / l
        }
    }

    /** Elektrárny a mraky z načtených chunků – jen když se načtené chunky změní. */
    private fun refreshCaches() {
        if (chunks.version == cacheVersion) return
        cacheVersion = chunks.version
        turbines.clear()
        clouds.clear()
        chunks.forEachLoaded { cx, cz ->
            val c = world.cachedContent(cx, cz)
            if (c != null) {
                turbines.addAll(c.turbines)
                clouds.addAll(c.clouds)
            }
        }
    }

    /** Uvnitř mraku vše zbělá (v noci ztmavne) a mlha se přiblíží. */
    private fun updateCloudFog(dt: Float) {
        var inside = 0f
        for (c in clouds) {
            // chuchvalec má rovný spodek ve 37 % poloměru pod středem
            if (camY < c.y - 0.37f * c.ry) continue
            val ex = (camX - c.x) / c.rx
            if (ex > 1f || ex < -1f) continue
            val ez = (camZ - c.z) / c.rx
            if (ez > 1f || ez < -1f) continue
            val ey = (camY - c.y) / c.ry
            val d = ex * ex + ey * ey + ez * ez
            if (d < 1f) inside = max(inside, 1f - d)
        }
        val want = World.smoothstep(0f, 0.3f, inside)
        cloudK += (want - cloudK) * (1f - exp(-dt * 5f))
        if (want == 0f && cloudK < 0.01f) cloudK = 0f
        val sk = sky
        val cr = if (tod == 2) 0.13f else if (tod == 1) 0.86f else 0.93f
        val cg = if (tod == 2) 0.14f else if (tod == 1) 0.76f else 0.94f
        val cb = if (tod == 2) 0.17f else if (tod == 1) 0.74f else 0.96f
        curFog[0] = sk.fog[0] + (cr - sk.fog[0]) * cloudK
        curFog[1] = sk.fog[1] + (cg - sk.fog[1]) * cloudK
        curFog[2] = sk.fog[2] + (cb - sk.fog[2]) * cloudK
        val cloudFar = 80f + 45f * camScale
        // v dešti / sněžení je vidět jen na kratší vzdálenost
        val wk = if (tod == 3) 0.6f else 1f
        curFogEnd = fogEnd * wk + (cloudFar - fogEnd * wk) * cloudK
        curFogStart = fogStart * wk * (1f - cloudK)
    }

    /** Akrobatická stopa kouře – kousek za každých pár metrů letu. */
    private fun updateSmoke(dt: Float) {
        for (a in smoke) for (i in 0 until smokeN) a[i * 4 + 3] += dt
        val f = flight
        if (!smokeOn || aircraft != AircraftType.SPORT || f.phase != FlightPhase.AIRBORNE) return
        smokeDist += f.speed * dt
        if (smokeDist < max(4f, f.speed * 0.07f)) return
        smokeDist = 0f
        planeModel(model2)
        for (k in 0 until 3) {
            val src = smokeSrc[k]
            v4b[0] = src[0]; v4b[1] = src[1]; v4b[2] = src[2]; v4b[3] = 1f
            Matrix.multiplyMV(v4, 0, model2, 0, v4b, 0)
            val a = smoke[k]
            val o = smokeHead * 4
            a[o] = v4[0]; a[o + 1] = v4[1]; a[o + 2] = v4[2]; a[o + 3] = 0f
        }
        smokeHead = (smokeHead + 1) % smokeN
    }

    /**
     * Kondenzace z konců křídel: když se dráha letu prudce stáčí (ostrá zatáčka,
     * looping), táhnou se za křídly bílé pruhy, které se rozplývají.
     */
    private fun updateVapor(dt: Float) {
        for (a in vapor) for (i in 0 until vaporN) a[i * 5 + 3] += dt
        val tip = vaporTip ?: return
        val f = flight
        if (f.phase != FlightPhase.AIRBORNE || dt <= 0f) {
            prevValid = false
            vaporOn = false
            turnAccel = 0f
            return
        }
        if (prevValid) {
            val dh = FlightModel.wrapPi(f.heading - prevHeading)
            val dp = FlightModel.wrapPi(f.pitch - prevPitch)
            // přepis polohy po loopingu (kurz +180°) není skutečný pohyb – ten snímek se vynechá
            if (abs(dh) < 1f && abs(dp) < 1f) {
                val cp = cos(f.pitch)
                val w = sqrt(dh * dh * cp * cp + dp * dp) / dt
                turnAccel += (f.speed * w - turnAccel) * (1f - exp(-dt * 6f))
            }
        }
        prevHeading = f.heading
        prevPitch = f.pitch
        prevValid = true
        if (turnAccel < vaporAccel) {
            vaporOn = false
            return
        }
        // vzorek nejvýš 60× za sekundu, ať je pruh stejně dlouhý i na displeji 120 Hz
        vaporTimer += dt
        if (vaporOn && vaporTimer < 1f / 60f) return
        vaporTimer = 0f
        planeModel(model2)
        for (side in 0..1) {
            v4b[0] = if (side == 0) -tip[0] else tip[0]; v4b[1] = tip[1]; v4b[2] = tip[2]; v4b[3] = 1f
            Matrix.multiplyMV(v4, 0, model2, 0, v4b, 0)
            val a = vapor[side]
            val o = vaporHead * 5
            a[o] = v4[0]; a[o + 1] = v4[1]; a[o + 2] = v4[2]; a[o + 3] = 0f
            a[o + 4] = if (vaporOn) 0f else 1f // začátek nového pruhu
        }
        vaporHead = (vaporHead + 1) % vaporN
        vaporOn = true
    }

    /** Pruhy páry jako průhledné pásky natočené ke kameře, rozšiřují se a mizí. */
    private fun buildTrails() {
        trailBatch.clear()
        if (vaporTip != null) {
            for (side in 0..1) {
                val a = vapor[side]
                var ok = false
                var px = 0f
                var py = 0f
                var pz = 0f
                var pAge = 0f
                for (k in 0 until vaporN) {
                    val o = ((vaporHead + k) % vaporN) * 5
                    val age = a[o + 3]
                    if (age > VAPOR_LIFE) {
                        ok = false
                        continue
                    }
                    val x = a[o]
                    val y = a[o + 1]
                    val z = a[o + 2]
                    if (ok && a[o + 4] < 0.5f) {
                        val sx = x - px
                        val sy = y - py
                        val sz = z - pz
                        val tx = camX - x
                        val ty = camY - y
                        val tz = camZ - z
                        var nx = sy * tz - sz * ty
                        var ny = sz * tx - sx * tz
                        var nz = sx * ty - sy * tx
                        val nl = sqrt(nx * nx + ny * ny + nz * nz)
                        if (nl > 1e-4f) {
                            nx /= nl; ny /= nl; nz /= nl
                            val k0 = pAge / VAPOR_LIFE
                            val k1 = age / VAPOR_LIFE
                            val w0 = (0.2f + 1.1f * k0) * camScale
                            val w1 = (0.2f + 1.1f * k1) * camScale
                            trailBatch.addQuad(
                                px - nx * w0, py - ny * w0, pz - nz * w0, px + nx * w0, py + ny * w0, pz + nz * w0,
                                x + nx * w1, y + ny * w1, z + nz * w1, x - nx * w1, y - ny * w1, z - nz * w1,
                                0.97f, 0.98f, 1f, 0.45f * (1f - k0), 0.45f * (1f - k1),
                            )
                        }
                    }
                    px = x; py = y; pz = z; pAge = age
                    ok = true
                }
            }
        }
        // kondenzační čáry: dlouhé, rozšiřují se a pomalu mizí
        val src = contrailSrc
        if (src != null) {
            for (side in src.indices) {
                val a = contrail[side]
                var ok = false
                var px = 0f
                var py = 0f
                var pz = 0f
                var pAge = 0f
                for (k in 0 until contrailN) {
                    val o = ((contrailHead + k) % contrailN) * 5
                    val age = a[o + 3]
                    if (age > CONTRAIL_LIFE) {
                        ok = false
                        continue
                    }
                    val x = a[o]
                    val y = a[o + 1]
                    val z = a[o + 2]
                    if (ok && a[o + 4] < 0.5f) ribbon(px, py, pz, pAge, x, y, z, age, CONTRAIL_LIFE, 0.5f, 4f, 0.5f)
                    px = x; py = y; pz = z; pAge = age
                    ok = true
                }
            }
        }
        // naviják: lano od vrtulníku ke zraněnému
        val wg = missions.winchGoal
        if (wg != null && missions.winch > 0f && flight.phase == FlightPhase.AIRBORNE) {
            val top = flight.y - aircraft.gearHeight + 0.6f
            val bx = if (wg.kind == GoalKind.PICKUP) wg.x else flight.x
            val bz = if (wg.kind == GoalKind.PICKUP) wg.z else flight.z
            val by = winchPersonY(wg) + 1.7f
            if (top > by) line(trailBatch, flight.x, top, flight.z, bx, by, bz, 0.07f, 0.12f, 0.1f, 0.09f, 0.95f)
        }
        trails.upload(trailBatch)
    }

    /** Výška zraněného na laně navijáku (nahoru při vyzvednutí, dolů u nemocnice). */
    private fun winchPersonY(g: Goal): Float {
        val heliBottom = flight.y - aircraft.gearHeight - 1.8f
        val w = missions.winch.coerceIn(0f, 1f)
        return if (g.kind == GoalKind.PICKUP) g.y + (heliBottom - g.y).coerceAtLeast(0f) * w
        else heliBottom - (heliBottom - g.y - 0.2f).coerceAtLeast(0f) * w
    }

    /** Průhledný pruh mezi dvěma body natočený ke kameře, šířka a průhlednost podle stáří. */
    private fun ribbon(
        px: Float, py: Float, pz: Float, pAge: Float, x: Float, y: Float, z: Float, age: Float,
        life: Float, w0: Float, w1: Float, alpha: Float,
    ) {
        val sx = x - px
        val sy = y - py
        val sz = z - pz
        val tx = camX - x
        val ty = camY - y
        val tz = camZ - z
        var nx = sy * tz - sz * ty
        var ny = sz * tx - sx * tz
        var nz = sx * ty - sy * tx
        val nl = sqrt(nx * nx + ny * ny + nz * nz)
        if (nl < 1e-4f) return
        nx /= nl; ny /= nl; nz /= nl
        val k0 = pAge / life
        val k1 = age / life
        val a0 = w0 + (w1 - w0) * kotlin.math.sqrt(k0)
        val a1 = w0 + (w1 - w0) * kotlin.math.sqrt(k1)
        val f0 = (1f - k0) * (1f - k0)
        val f1 = (1f - k1) * (1f - k1)
        trailBatch.addQuad(
            px - nx * a0, py - ny * a0, pz - nz * a0, px + nx * a0, py + ny * a0, pz + nz * a0,
            x + nx * a1, y + ny * a1, z + nz * a1, x - nx * a1, y - ny * a1, z - nz * a1,
            0.96f, 0.97f, 1f, alpha * f0, alpha * f1,
        )
    }

    /** Tenká čára (lano, kapka deště) natočená ke kameře, do dávky [into]. */
    private fun line(
        into: DynamicBatch, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float,
        w: Float, r: Float, g: Float, b: Float, a: Float,
    ) {
        val sx = x1 - x0
        val sy = y1 - y0
        val sz = z1 - z0
        val tx = camX - x0
        val ty = camY - y0
        val tz = camZ - z0
        var nx = sy * tz - sz * ty
        var ny = sz * tx - sx * tz
        var nz = sx * ty - sy * tx
        val nl = sqrt(nx * nx + ny * ny + nz * nz)
        if (nl < 1e-4f) return
        nx = nx / nl * w; ny = ny / nl * w; nz = nz / nl * w
        into.addQuad(
            x0 - nx, y0 - ny, z0 - nz, x0 + nx, y0 + ny, z0 + nz,
            x1 + nx, y1 + ny, z1 + nz, x1 - nx, y1 - ny, z1 - nz,
            r, g, b, a, a,
        )
    }

    /** Kondenzační čáry: nad určitou výškou zůstává za motory dlouhá bílá stopa. */
    private fun updateContrails(dt: Float) {
        for (a in contrail) for (i in 0 until contrailN) a[i * 5 + 3] += dt
        val src = contrailSrc ?: return
        val f = flight
        if (f.phase != FlightPhase.AIRBORNE || f.y < contrailAlt || f.speed < 60f) {
            contrailOn = false
            return
        }
        contrailTimer += dt
        if (contrailOn && contrailTimer < 0.12f) return
        contrailTimer = 0f
        planeModel(model2)
        for (side in src.indices) {
            val c = src[side]
            v4b[0] = c[0]; v4b[1] = c[1]; v4b[2] = c[2]; v4b[3] = 1f
            Matrix.multiplyMV(v4, 0, model2, 0, v4b, 0)
            val a = contrail[side]
            val o = contrailHead * 5
            a[o] = v4[0]; a[o + 1] = v4[1]; a[o + 2] = v4[2]; a[o + 3] = 0f
            a[o + 4] = if (contrailOn) 0f else 1f
        }
        contrailHead = (contrailHead + 1) % contrailN
        contrailOn = true
    }

    /** Déšť (v horách sníh): kapky v krabici kolem kamery, které ji obtékají. */
    private fun updatePrecip(dt: Float) {
        val box = 32f
        val boxY = 22f
        if (tod != 3) {
            precipInit = false
            precipBatch.clear()
            precipMesh.upload(precipBatch)
            return
        }
        if (!precipInit) {
            precipInit = true
            for (i in 0 until precipN) {
                precip[i * 3] = camX + (precipRnd.nextFloat() * 2f - 1f) * box
                precip[i * 3 + 1] = camY + (precipRnd.nextFloat() * 2f - 1f) * boxY
                precip[i * 3 + 2] = camZ + (precipRnd.nextFloat() * 2f - 1f) * box
            }
            prevCamX = camX; prevCamY = camY; prevCamZ = camZ
        }
        val fall = if (snowing) 2.2f else 13f
        // pohyb kamery – kapky se pak natáhnou do čar (v rychlosti působí jako proužky)
        val cvx = if (dt > 0f) (camX - prevCamX) / dt else 0f
        val cvy = if (dt > 0f) (camY - prevCamY) / dt else 0f
        val cvz = if (dt > 0f) (camZ - prevCamZ) / dt else 0f
        prevCamX = camX; prevCamY = camY; prevCamZ = camZ
        precipBatch.clear()
        val rx = view[0]
        val ry = view[4]
        val rz = view[8]
        val ux = view[1]
        val uy = view[5]
        val uz = view[9]
        for (i in 0 until precipN) {
            val o = i * 3
            var x = precip[o]
            var y = precip[o + 1] - fall * dt
            var z = precip[o + 2]
            if (snowing) {
                x += sin(time * 1.3f + i) * 0.7f * dt
                z += cos(time * 1.1f + i * 0.7f) * 0.7f * dt
            }
            if (x - camX > box) x -= 2f * box else if (x - camX < -box) x += 2f * box
            if (z - camZ > box) z -= 2f * box else if (z - camZ < -box) z += 2f * box
            if (y - camY < -boxY) y += 2f * boxY else if (y - camY > boxY) y -= 2f * boxY
            precip[o] = x; precip[o + 1] = y; precip[o + 2] = z
            if (snowing) {
                val sz2 = 0.07f
                precipBatch.addQuad(
                    x - rx * sz2 - ux * sz2, y - ry * sz2 - uy * sz2, z - rz * sz2 - uz * sz2,
                    x + rx * sz2 - ux * sz2, y + ry * sz2 - uy * sz2, z + rz * sz2 - uz * sz2,
                    x + rx * sz2 + ux * sz2, y + ry * sz2 + uy * sz2, z + rz * sz2 + uz * sz2,
                    x - rx * sz2 + ux * sz2, y - ry * sz2 + uy * sz2, z - rz * sz2 + uz * sz2,
                    1f, 1f, 1f, 0.85f, 0.85f,
                )
            } else {
                // kapka natažená podle pohybu vůči kameře (~1/50 s)
                val ex = -cvx * 0.02f
                val ey = (-fall - cvy) * 0.02f
                val ez = -cvz * 0.02f
                val el = sqrt(ex * ex + ey * ey + ez * ez).coerceAtLeast(0.25f)
                val dx = if (el > 0.25f) ex else 0f
                val dy = if (el > 0.25f) ey else -0.25f
                val dz = if (el > 0.25f) ez else 0f
                line(precipBatch, x, y, z, x + dx, y + dy, z + dz, 0.012f, 0.75f, 0.8f, 0.88f, 0.42f)
            }
        }
        precipMesh.upload(precipBatch)
    }

    /**
     * Záblesková světla na koncích křídel (vlastní letadlo i cizí provoz) – v noci, při
     * západu slunce a v dešti. Dvojí záblesk každých 1,3 s, z dálky stejně velký.
     */
    private var strobeStarted = false

    private fun strobeOn(phase: Float): Boolean {
        val t = ((time + phase) % 1.3f + 1.3f) % 1.3f
        return t < 0.05f || (t > 0.16f && t < 0.21f)
    }

    private fun strobeFlash(p: GlProgram, x: Float, y: Float, z: Float) {
            if (!strobeStarted) {
                strobeStarted = true
                p.set("uMode", Shaders.MODE_GLOW)
                p.set("uTint", 1f, 1f, 1f, 1f)
                GLES30.glEnable(GLES30.GL_BLEND)
                GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            }
            val dx = x - camX
            val dy = y - camY
            val dz = z - camZ
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            val far = fogEnd * 0.9f
            val k = if (d > far) far / d else 1f
            val sc = (d * 0.0035f).coerceAtLeast(0.3f) * k
            Matrix.setIdentityM(model, 0)
            model[0] = view[0] * sc; model[1] = view[4] * sc; model[2] = view[8] * sc
            model[4] = view[1] * sc; model[5] = view[5] * sc; model[6] = view[9] * sc
            model[8] = view[2] * sc; model[9] = view[6] * sc; model[10] = view[10] * sc
            model[12] = camX + dx * k; model[13] = camY + dy * k; model[14] = camZ + dz * k
            p.setMatrix("uModel", model)
            dotMesh.draw()
    }

    private fun drawStrobes(p: GlProgram) {
        if (tod == 0) return
        strobeStarted = false
        val f = flight
        val tip = vaporTip
        if (tip != null && f.phase != FlightPhase.CRASHED && !cockpit && strobeOn(0f)) {
            planeModel(model2)
            for (side in 0..1) {
                v4b[0] = if (side == 0) -tip[0] else tip[0]; v4b[1] = tip[1]; v4b[2] = tip[2]; v4b[3] = 1f
                Matrix.multiplyMV(v4, 0, model2, 0, v4b, 0)
                strobeFlash(p, v4[0], v4[1], v4[2])
            }
        }
        for ((i, ap) in traffic.planes.withIndex()) {
            if (!ap.active || ap.type == AircraftType.HELICOPTER || !strobeOn(i * 0.37f)) continue
            val span = when (ap.type) {
                AircraftType.AIRLINER -> 17f
                AircraftType.FIGHTER -> 5f
                else -> 5.2f
            }
            val rxw = cos(ap.heading) * span
            val rzw = sin(ap.heading) * span
            strobeFlash(p, ap.x - rxw, ap.y, ap.z - rzw)
            strobeFlash(p, ap.x + rxw, ap.y, ap.z + rzw)
        }
        if (strobeStarted) {
            GLES30.glDisable(GLES30.GL_BLEND)
            p.setMatrix("uModel", identity)
        }
    }

    /**
     * Adaptivní kvalita: když obraz dlouhodobě nestíhá (pod ~38 snímků/s), zkrátí se
     * dohled a ubude detailů; když je zas rezerva, vrátí se to zpět.
     */
    private fun updateQuality(frameDt: Float, running: Boolean) {
        qualityTimer += frameDt
        if (!running) {
            frameSum = 0f
            frameCount = 0
            return
        }
        frameSum += frameDt
        frameCount++
        if (frameSum < 2.5f) return
        val avg = frameSum / frameCount
        frameSum = 0f
        frameCount = 0
        if (avg > 0.026f && quality > 0 && qualityTimer > 4f) {
            setQuality(quality - 1)
        } else if (avg < 0.0175f && quality < 2 && qualityTimer > 15f && qualityChanges < 4) {
            setQuality(quality + 1)
        }
    }

    private fun setQuality(q: Int) {
        quality = q
        qualityTimer = 0f
        qualityChanges++
        val r = (radius - (2 - q)).coerceAtLeast(4)
        chunks.radius = r
        fogEndTarget = (r - 0.8f) * World.CHUNK
        traffic.setViewDistance(fogEndTarget)
        rangeK = when (q) {
            2 -> 1f
            1 -> 0.8f
            else -> 0.6f
        }
        listener.onQuality(q)
    }

    /** Pro minimapu: cíle misí a k nim cizí letadla (druh 8). */
    private fun mapMarkers(): FloatArray {
        val goals = missions.markers()
        val n = traffic.activeCount()
        if (n == 0) return goals
        val out = goals.copyOf(goals.size + n * 3)
        var o = goals.size
        for (p in traffic.planes) {
            if (!p.active) continue
            if (o + 2 >= out.size) break
            out[o] = p.x; out[o + 1] = p.z; out[o + 2] = 8f
            o += 3
        }
        return out
    }

    /**
     * Varování před nárazem: dráha letu na příští 1,4–2,6 s (i se zatáčkou)
     * vede pod terén a ne jako mírné klesání na přistání.
     */
    private fun pullUpWarning(): Boolean {
        val f = flight
        if (aircraft.vertical || f.phase != FlightPhase.AIRBORNE || f.airTime < 2f) return false
        val horizon = when (aircraft) {
            AircraftType.FIGHTER -> 1.4f
            AircraftType.SPORT -> 2f
            else -> 2.6f
        }
        val cp = cos(f.pitch)
        val hs = f.speed * cp
        val turn = if (abs(f.bank) < 1.6f) {
            FlightModel.rad(aircraft.maxTurnDeg) * sin(f.bank) /
                sin(FlightModel.rad(aircraft.maxBankDeg)).coerceAtLeast(0.2f) * if (cp >= 0f) 1f else -1f
        } else 0f
        val agl = f.altitudeAgl
        var px = f.x
        var pz = f.z
        var h = f.heading
        val steps = 6
        val st = horizon / steps
        for (k in 1..steps) {
            h += turn * st
            px += sin(h) * hs * st
            pz -= cos(h) * hs * st
            val t = st * k
            val clearance = f.y + f.verticalSpeed * t - aircraft.gearHeight - world.surfaceHeight(px, pz)
            if (clearance < 2f) {
                // mírný sestup na dráhu je přistání, ne nebezpečí
                if (world.onRunway(px, pz) && f.verticalSpeed > -6f) return false
                return (agl - clearance) / t > 5f
            }
        }
        return false
    }

    private fun buildBatch() {
        batch.clear()
        for (a in life.cars) {
            if (a.active && near(a.x, a.y, a.z, 750f * rangeK)) batch.add(carT[a.variant], a.x, a.y, a.z, a.yaw, a.pitch, a.roll)
        }
        for (a in life.people) {
            if (!a.active || !near(a.x, a.y, a.z, 450f * rangeK)) continue
            val bob = if (a.state == Agent.NORMAL) abs(sin(a.walk)) * 0.06f else 0f
            batch.add(personT[a.variant], a.x, a.y + bob, a.z, a.yaw, a.pitch, a.roll, 1.1f)
        }
        for (f in life.flocks) {
            for (i in 0 until f.count) {
                life.birdPose(f, i, pose)
                if (!near(pose[0], pose[1], pose[2], 1200f * rangeK)) continue
                if (f.gull) batch.addBird(pose[0], pose[1], pose[2], pose[3], pose[4], f.span, 0.93f, 0.93f, 0.9f)
                else batch.addBird(pose[0], pose[1], pose[2], pose[3], pose[4], f.span, 0.2f, 0.17f, 0.15f)
            }
        }
        for (b in life.boats) {
            if (near(b.x, World.SEA_LEVEL, b.z, 1500f * rangeK)) {
                batch.add(boatT[if (b.sail) 1 else 0], b.x, World.SEA_LEVEL + sin(b.bob * 1.3f) * 0.08f, b.z,
                    -b.heading, 0f, sin(b.bob) * 0.05f)
            }
        }
        for (t in turbines) {
            if (!near(t.x, t.y + t.hubHeight, t.z, 3500f, 45f)) continue
            batch.add(
                bladesT, t.x + World.TURBINE_DIR_X * 4.5f, t.y + t.hubHeight, t.z + World.TURBINE_DIR_Z * 4.5f,
                bladeYaw, 0f, time * 1.3f + t.phase,
            )
        }
        // akrobatický kouř: roste, stoupá a na konci se rozplyne
        for (k in 0 until 3) {
            val a = smoke[k]
            for (i in 0 until smokeN) {
                val age = a[i * 4 + 3]
                if (age > SMOKE_LIFE) continue
                val u = age / SMOKE_LIFE
                val size = (0.8f + 1.9f * sqrt(u)) * (1f - World.smoothstep(0.75f, 1f, u))
                if (size < 0.05f || !near(a[i * 4], a[i * 4 + 1], a[i * 4 + 2], 2500f, 10f)) continue
                batch.add(smokeT[k], a[i * 4], a[i * 4 + 1] + age * 0.35f, a[i * 4 + 2], age * 0.7f + i, 0f, 0f, size)
            }
        }
        // cíle misí
        for (g in missions.goals) {
            if (g.dead || !near(g.x, g.y, g.z, 6000f, 60f)) continue
            when (g.kind) {
                GoalKind.GROUND_TARGET -> {
                    val yaw = if (g.vx != 0f || g.vz != 0f) Rot.yawFor(g.vx, g.vz) else g.x * 0.01f
                    batch.add(targetT.getValue(g.style), g.x, g.y, g.z, yaw)
                }
                GoalKind.AIR_TARGET -> if (g.style == TargetStyle.PIRATE) {
                    batch.add(pirateT, g.x, g.y, g.z, Rot.yawFor(g.vx, g.vz), 0f, sin(g.age * 0.6f) * 0.03f, 0.45f)
                } else {
                    batch.add(targetT.getValue(TargetStyle.BALLOON), g.x, g.y - 2f, g.z, g.age * 0.2f)
                }
                GoalKind.GEAR -> batch.add(gearT, g.x, g.y, g.z, time * 1.6f + g.order * 0.5f)
                GoalKind.PICKUP -> {
                    // naviják: zraněný stoupá po laně k vrtulníku
                    val wy = if (missions.winchGoal === g) winchPersonY(g) else g.y
                    batch.add(rescueeT, g.x, wy, g.z, time * 0.8f)
                }
                GoalKind.DROPOFF -> {
                    batch.add(helipadT, g.x, g.y + 0.15f, g.z, 0f)
                    // spouštění zraněného u nemocnice
                    if (missions.winchGoal === g && missions.winch > 0f) {
                        batch.add(rescueeT, flight.x, winchPersonY(g), flight.z, time * 0.8f)
                    }
                }
                else -> Unit
            }
        }

        // rakety, kouř a plameny
        for (r in combat.rockets) {
            val v = sqrt(r.vx * r.vx + r.vy * r.vy + r.vz * r.vz).coerceAtLeast(1f)
            batch.add(rocketT, r.x, r.y, r.z, Rot.yawFor(r.vx, r.vz), kotlin.math.asin((r.vy / v).coerceIn(-1f, 1f)))
        }
        for (sh in combat.shells) batch.add(shellT, sh.x, sh.y, sh.z, 0f, 0f, 0f, 1.6f)
        for (bm in combat.bombs) {
            val v = sqrt(bm.vx * bm.vx + bm.vy * bm.vy + bm.vz * bm.vz).coerceAtLeast(1f)
            batch.add(bombT, bm.x, bm.y, bm.z, Rot.yawFor(bm.vx, bm.vz), kotlin.math.asin((bm.vy / v).coerceIn(-1f, 1f)), 0f, 2.2f)
        }
        for (pf in combat.puffs) {
            if (!near(pf.x, pf.y, pf.z, 2500f * rangeK)) continue
            val k = pf.age / pf.life
            val sc = if (pf.dark) pf.size * (0.5f + pf.age * 0.9f) * (1f - 0.3f * k) else pf.size * (0.6f + pf.age * 1.8f) * (1f - k)
            batch.add(if (pf.dark) puffDarkT else puffLightT, pf.x, pf.y, pf.z, pf.age, 0f, 0f, sc)
        }
        for (fire in combat.fires) {
            if (!near(fire.x, fire.y, fire.z, 3000f)) continue
            val fade = 1f - fire.age / Combat.FIRE_LIFE
            val sc = fire.size * 0.55f * fade * (1f + 0.22f * sin(time * 13f + fire.x))
            batch.add(flameT, fire.x, fire.y, fire.z, time * 0.7f, 0f, 0f, sc)
        }
        dynamic.upload(batch)

        // spálená zem se mění jen po výbuchu – nahrává se jen tehdy
        val sc = combat.scorches
        val last = sc.lastOrNull()
        if (sc.size != scorchCount || last !== scorchLast) {
            scorchCount = sc.size
            scorchLast = last
            decalBatch.clear()
            for (m in sc) decalBatch.addMatrix(m, noRotation, 0f, 0f, 0f)
            decals.upload(decalBatch)
        }
    }

    // ------------------------------------------------------------------ vykreslení

    private val spot = FloatArray(7)

    private fun setLighting(p: GlProgram) {
        val sk = sky
        val l = sk.dir
        p.set("uSunDir", l[0], l[1], l[2])
        p.set("uFogColor", curFog[0], curFog[1], curFog[2])
        p.set("uFog", curFogStart, curFogEnd)
        p.set("uNight", sk.nightK)
        p.set("uLightColor", sk.light[0], sk.light[1], sk.light[2])
        p.set("uAmbSky", sk.ambSky[0], sk.ambSky[1], sk.ambSky[2])
        p.set("uAmbGround", sk.ambGround[0], sk.ambGround[1], sk.ambGround[2])
        setSkyColor(p, "uSkyColor", sk.skyColor)
        val f = flight
        if (tod > 0 && f.phase != FlightPhase.CRASHED) {
            // přistávací světlo míří kousek pod osu letadla
            planeModel(model2)
            v4b[0] = 0f; v4b[1] = -0.5f; v4b[2] = -3f * camScale; v4b[3] = 1f
            Matrix.multiplyMV(v4, 0, model2, 0, v4b, 0)
            spot[0] = v4[0]; spot[1] = v4[1]; spot[2] = v4[2]; spot[3] = if (tod == 2) 1.8f else 0.9f
            v4b[0] = 0f; v4b[1] = -0.22f; v4b[2] = -1f; v4b[3] = 0f
            Matrix.multiplyMV(v4, 0, model2, 0, v4b, 0)
            val l2 = sqrt(v4[0] * v4[0] + v4[1] * v4[1] + v4[2] * v4[2])
            spot[4] = v4[0] / l2; spot[5] = v4[1] / l2; spot[6] = v4[2] / l2
        } else {
            spot[0] = 0f; spot[1] = 0f; spot[2] = 0f; spot[3] = 0f
            spot[4] = 0f; spot[5] = -1f; spot[6] = 0f
        }
        applySpot(p)
    }

    private fun applySpot(p: GlProgram) {
        p.set("uSpot", spot[0], spot[1], spot[2], spot[3])
        p.set("uSpotDir", spot[4], spot[5], spot[6])
    }

    /** Uvnitř mraku zaniká barevný rozdíl mezi mlhou, oblohou a odlesky. */
    private fun setSkyColor(p: GlProgram, uniform: String, rgb: FloatArray) {
        p.set(uniform, World.lerp(rgb[0], curFog[0], cloudK), World.lerp(rgb[1], curFog[1], cloudK),
            World.lerp(rgb[2], curFog[2], cloudK))
    }

    private fun render() {
        val sk = sky
        val fog = curFog
        GLES30.glClearColor(fog[0], fog[1], fog[2], 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        Matrix.multiplyMM(viewProj, 0, proj, 0, view, 0)

        // obloha
        System.arraycopy(view, 0, viewRot, 0, 16)
        viewRot[12] = 0f; viewRot[13] = 0f; viewRot[14] = 0f
        Matrix.multiplyMM(skyVP, 0, proj, 0, viewRot, 0)
        Matrix.invertM(invSky, 0, skyVP, 0)

        // svět
        val p = worldProg
        p.use()
        p.setMatrix("uViewProj", viewProj)
        p.setMatrix("uModel", identity)
        p.set("uCamPos", camX, camY, camZ)
        setLighting(p)
        p.set(
            "uRunway",
            -World.RUNWAY_HALF_WIDTH, -World.RUNWAY_HALF_LENGTH,
            World.RUNWAY_HALF_WIDTH, World.RUNWAY_HALF_LENGTH,
        )
        p.set("uRunwayY", world.airportHeight)
        p.set("uCity", World.CITY_X, World.CITY_Z, if (world.hasCity) World.CITY_ROAD_RADIUS else 0f, World.CITY_HEIGHT)
        p.set("uCityGrid", World.BLOCK, World.ROAD, World.CITY_RADIUS - 100f, 0f)
        p.set("uTint", 1f, 1f, 1f, 1f)
        p.set("uTime", time)

        val maxDist = curFogEnd + World.CHUNK
        // přiblížený filmový záběr ukazuje dálku zblízka – detail i stromy dál
        val zoomK = (52f / fov).coerceIn(1f, 4f)
        p.set("uMode", Shaders.MODE_TERRAIN)
        chunks.drawTerrain(camX, camZ, frustum, 1700f * rangeK * zoomK, maxDist)

        p.set("uMode", Shaders.MODE_OBJECTS)
        chunks.drawObjects(camX, camZ, frustum, 2300f * rangeK * zoomK, maxDist)
        airport.draw()
        p.set("uMode", Shaders.MODE_CLOUD)
        chunks.drawClouds(camX, camZ, frustum, maxDist)

        p.set("uMode", Shaders.MODE_WATER)
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, camX, World.SEA_LEVEL, camZ)
        p.setMatrix("uModel", model)
        water.draw()

        // odstavená letadla, auta, lidé, ptáci, lodě
        p.set("uMode", Shaders.MODE_PLANE)
        for ((i, entry) in parked.withIndex()) {
            if (world.parkedDestroyed[i]) continue
            val (pa, mesh, rot) = entry
            val gy = world.airportHeight + pa.type.gearHeight
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, pa.x, gy, pa.z)
            Matrix.rotateM(model, 0, deg(pa.yaw), 0f, 1f, 0f)
            p.setMatrix("uModel", model)
            mesh.draw()
            drawRotors(p, rot, 0f)
        }
        // cizí letadla na obloze
        for (ap in traffic.planes) {
            if (!ap.active || !near(ap.x, ap.y, ap.z, fogEnd + 400f, 40f)) continue
            val (mesh, rot) = trafficMeshes[ap.type] ?: continue
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, ap.x, ap.y, ap.z)
            Matrix.rotateM(model, 0, -deg(ap.heading), 0f, 1f, 0f)
            Matrix.rotateM(model, 0, deg(ap.pitch), 1f, 0f, 0f)
            Matrix.rotateM(model, 0, -deg(ap.bank), 0f, 0f, 1f)
            p.setMatrix("uModel", model)
            mesh.draw()
            drawRotors(p, rot, ap.propeller)
        }
        p.setMatrix("uModel", identity)
        dynamic.draw()

        val f = flight
        val crashed = f.phase == FlightPhase.CRASHED
        val inCockpit = cockpit && !crashed
        if (!inCockpit && (!crashed || crashTime < 0.12f)) {
            // vlastní letadlo v souřadnicích kolem kamery (malá čísla) – daleko od letiště
            // by se jinak kvůli přesnosti čísel třáslo
            bodyModel(model, droneLean(), camX, camY, camZ)
            p.setMatrix("uViewProj", skyVP)
            p.set("uCamPos", 0f, 0f, 0f)
            p.set("uSpot", 0f, 0f, 0f, 0f)
            p.setMatrix("uModel", model)
            body.draw()
            drawRotors(p, rotors, f.propeller)
            p.setMatrix("uViewProj", viewProj)
            p.set("uCamPos", camX, camY, camZ)
            applySpot(p)
        }

        // Až po neprůhledné geometrii: vrcholy oblohy leží v hloubce 1, takže
        // GL_LEQUAL vynechá výpočet mraků tam, kde už je terén nebo letadlo.
        GLES30.glDepthMask(false)
        skyProg.use()
        skyProg.setMatrix("uInvViewProj", invSky)
        val l = sk.dir
        skyProg.set("uSunDir", l[0], l[1], l[2])
        skyProg.set("uFogColor", fog[0], fog[1], fog[2])
        setSkyColor(skyProg, "uZenith", sk.zenith)
        // V mraku nebo při srážkách mizí měsíc, slunce i vysoká oblačnost.
        skyProg.set("uNight", sk.nightK)
        skyProg.set("uClarity", if (tod == 3) 0f else 1f - cloudK)
        skyProg.set("uSunColor", sk.sunColor[0], sk.sunColor[1], sk.sunColor[2])
        skyProg.set("uHalo", sk.halo)
        GLES30.glBindVertexArray(skyVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        p.use()
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        // ohořelá zem po výbuších
        p.set("uMode", Shaders.MODE_DECAL)
        p.setMatrix("uModel", identity)
        GLES30.glEnable(GLES30.GL_POLYGON_OFFSET_FILL)
        GLES30.glPolygonOffset(-2f, -4f)
        decals.draw()
        GLES30.glDisable(GLES30.GL_POLYGON_OFFSET_FILL)

        // kondenzace z konců křídel a ve výšce (stejný průhledný režim jako spálená zem), déšť / sníh
        trails.draw()
        precipMesh.draw()

        // přídavné spalování stíhačky: plamen z trysky, delší s rychlostí
        if (aircraft == AircraftType.FIGHTER && !crashed && !inCockpit) {
            val len = 1.6f + 4.5f * (f.speed / aircraft.maxSpeed) * (0.85f + 0.15f * sin(time * 40f))
            bodyModel(model, 0f, camX, camY, camZ)
            Matrix.translateM(model, 0, 0f, -0.05f, 7.6f)
            p.setMatrix("uViewProj", skyVP)
            p.set("uCamPos", 0f, 0f, 0f)
            p.set("uMode", Shaders.MODE_EFFECT)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
            System.arraycopy(model, 0, model2, 0, 16)
            Matrix.scaleM(model2, 0, 0.55f, 0.55f, len)
            p.setMatrix("uModel", model2)
            p.set("uTint", 1f, 0.5f, 0.18f, 0.55f)
            flameMesh.draw()
            System.arraycopy(model, 0, model2, 0, 16)
            Matrix.scaleM(model2, 0, 0.3f, 0.3f, len * 0.55f)
            p.setMatrix("uModel", model2)
            p.set("uTint", 1f, 0.92f, 0.65f, 0.8f)
            flameMesh.draw()
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            p.setMatrix("uViewProj", viewProj)
            p.set("uCamPos", camX, camY, camZ)
            p.setMatrix("uModel", identity)
        }

        // zvuková bariéra: kužel páry kolem stíhačky, rychle zmizí
        if (sonicTime < SONIC_LIFE && !crashed && !inCockpit) {
            val k = sonicTime / SONIC_LIFE
            bodyModel(model, 0f, camX, camY, camZ)
            val sc = 0.9f + 0.35f * k
            Matrix.scaleM(model, 0, sc, sc, 1f + 0.6f * k)
            p.setMatrix("uViewProj", skyVP)
            p.set("uCamPos", 0f, 0f, 0f)
            p.setMatrix("uModel", model)
            p.set("uMode", Shaders.MODE_EFFECT)
            p.set("uTint", 1f, 1f, 1f, 0.5f * (1f - k) * (1f - k))
            coneMesh.draw()
            p.setMatrix("uViewProj", viewProj)
            p.set("uCamPos", camX, camY, camZ)
            p.setMatrix("uModel", identity)
        }

        // stín pod letadlem
        val agl = f.altitudeAgl
        if (!crashed && agl < 220f) {
            shadowModel(f.x, f.z, f.heading)
            p.setMatrix("uModel", model)
            p.set("uMode", Shaders.MODE_SHADOW)
            p.set("uTint", 0f, 0f, 0f, 0.38f * (1f - agl / 220f) * when (tod) { 2 -> 0.35f; 1 -> 0.7f; 3 -> 0.45f; else -> 1f })
            GLES30.glEnable(GLES30.GL_POLYGON_OFFSET_FILL)
            GLES30.glPolygonOffset(-2f, -4f)
            shadow.draw()
            GLES30.glDisable(GLES30.GL_POLYGON_OFFSET_FILL)
        }

        drawGoals(p)
        for (b in combat.blasts) drawBlast(p, b.x, b.y, b.z, b.age, b.size)

        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)

        drawPapi(p)
        drawStrobes(p)
        if (inCockpit) drawCockpit(p)
        if (weapon != Weapon.NONE && !crashed) drawReticle(p)
        if (!crashed) {
            drawMarkers(p)
            drawGoalArrow(p)
        }
        GLES30.glBindVertexArray(0)
    }

    /**
     * Světla PAPI vedle dráhy (u obou konců): čtyři světla ukazují sestupovou
     * dráhu – 2 bílá a 2 červená = správně, víc červených = moc nízko.
     */
    private fun drawPapi(p: GlProgram) {
        val f = flight
        if (aircraft.vertical || f.phase != FlightPhase.AIRBORNE) return
        var any = false
        for (end in 0..1) {
            // konec 0: přílet od +Z (let směrem -Z), světla vlevo od dráhy 300 m za prahem
            val dir = if (end == 0) 1f else -1f
            val lz = dir * (World.RUNWAY_HALF_LENGTH - 300f)
            val before = (f.z - lz) * dir
            // až za nejvzdálenější bránu koridoru (7 km od prahu = 7,3 km od světel)
            if (before < 150f || before > 7600f) continue
            // jen v přibližovacím kuželu (±15° od osy) a s nosem k dráze
            if (abs(f.x) > before * 0.27f + 250f || -cos(f.heading) * dir > -0.5f) continue
            val side = -dir
            val cdx = side * (World.RUNWAY_HALF_WIDTH + 35f) - camX
            val cdz = lz - camZ
            // rozestupy rostou se vzdáleností, ať se světla z dálky nesloučí
            val spacing = max(14f, sqrt(cdx * cdx + cdz * cdz) * 0.008f)
            for (i in 0 until 4) {
                val lx = side * (World.RUNWAY_HALF_WIDTH + 14f + i * spacing)
                val ly = world.airportHeight + 1.2f
                val hx = f.x - lx
                val hz = f.z - lz
                val angle = atan2(f.y - aircraft.gearHeight - ly, sqrt(hx * hx + hz * hz))
                // světlo u dráhy svítí bíle až od 3,5°, nejvzdálenější už od 2,5°
                val white = angle > FlightModel.rad(3.5f - i * 0.333f)
                if (!any) {
                    any = true
                    p.set("uMode", Shaders.MODE_GLOW)
                    GLES30.glEnable(GLES30.GL_BLEND)
                    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                }
                val d0x = lx - camX
                val d0z = lz - camZ
                val d0 = sqrt(d0x * d0x + (ly - camY) * (ly - camY) + d0z * d0z)
                val s = (d0 * 0.003f).coerceAtLeast(0.45f)
                // tečka stojí nad zemí (jinak by ji půl schoval terén)
                val dx = d0x
                val dy = ly + s * 0.9f - camY
                val dz = d0z
                val d = sqrt(dx * dx + dy * dy + dz * dz)
                val far = fogEnd * 0.9f
                val k = if (d > far) far / d else 1f
                Matrix.setIdentityM(model, 0)
                val sk = s * k
                model[0] = view[0] * sk; model[1] = view[4] * sk; model[2] = view[8] * sk
                model[4] = view[1] * sk; model[5] = view[5] * sk; model[6] = view[9] * sk
                model[8] = view[2] * sk; model[9] = view[6] * sk; model[10] = view[10] * sk
                model[12] = camX + dx * k; model[13] = camY + dy * k; model[14] = camZ + dz * k
                p.setMatrix("uModel", model)
                if (white) p.set("uTint", 1f, 1f, 0.92f, 1f) else p.set("uTint", 1f, 0.12f, 0.08f, 1f)
                dotMesh.draw()
            }
        }
        if (any) {
            GLES30.glDisable(GLES30.GL_BLEND)
            p.setMatrix("uModel", identity)
        }
    }

    /** Šipka kolem středu obrazovky ukazuje k hlavnímu cíli, když není vidět. */
    private fun drawGoalArrow(p: GlProgram) {
        if (vm == 3) return
        val g = missions.primaryGoal(flight) ?: return
        if (g.dead) return
        v4b[0] = g.x; v4b[1] = markerY(g); v4b[2] = g.z; v4b[3] = 1f
        Matrix.multiplyMV(v4, 0, viewProj, 0, v4b, 0)
        val cx = v4[0]
        val cy = v4[1]
        val w = v4[3]
        if (w > 1e-3f) {
            val nx = cx / w
            val ny = cy / w
            // cíl je vidět – jen ne pod minimapou, levým sloupcem nebo tlačítky v rozích
            val underHud = (nx > 0.5f && ny > 0.15f) || (nx < -0.5f && ny > 0.3f) ||
                (nx < -0.55f && ny < -0.25f) || (nx > 0.55f && ny < -0.55f)
            if (abs(nx) < 0.92f && abs(ny) < 0.88f && !underHud) return
        }
        var sx: Float
        var sy: Float
        if (w <= 1e-3f) {
            // za zády: jen „zatoč doleva / doprava" (souřadnice před dělením w míří správně);
            // skoro přesně za zády se strana nepřepíná při každém zakývání křídly
            if (abs(cx) > 0.1f * abs(w) || arrowSide == 0f) arrowSide = if (cx >= 0f) 1f else -1f
            sx = arrowSide
            sy = 0f
        } else {
            arrowSide = if (cx >= 0f) 1f else -1f
            sx = cx * aspect
            sy = cy
            val l = sqrt(sx * sx + sy * sy)
            if (l < 1e-4f) {
                sx = 0f
                sy = -1f
            } else {
                sx /= l
                sy /= l
            }
        }
        val r = 0.52f
        val sc = 0.06f
        Matrix.setIdentityM(model, 0)
        model[0] = sx * sc; model[1] = sy * sc
        model[4] = -sy * sc; model[5] = sx * sc
        model[12] = sx * r; model[13] = sy * r
        p.setMatrix("uViewProj", ortho)
        p.setMatrix("uModel", model)
        p.set("uMode", Shaders.MODE_GLOW)
        goalTint(p, g.kind, 0.7f + 0.25f * sin(time * 6f))
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        arrowMesh.draw()
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        p.setMatrix("uViewProj", viewProj)
        p.setMatrix("uModel", identity)
    }

    /** Výška značky nad cílem (stejně pro značku i šipku). */
    private fun markerY(g: Goal): Float = when (g.kind) {
        GoalKind.GEAR -> g.y + 12f
        GoalKind.GATE -> g.y + g.radius * 2.2f
        GoalKind.RING -> g.y + g.radius * 1.6f
        GoalKind.GROUND_TARGET -> g.y + g.radius * 2f + 14f
        GoalKind.AIR_TARGET -> g.y + 22f
        GoalKind.PICKUP, GoalKind.DROPOFF -> g.y + 22f
        GoalKind.RUNWAY -> g.y + 40f
    }

    private fun goalTint(p: GlProgram, kind: GoalKind, alpha: Float) {
        when (kind) {
            GoalKind.RING -> p.set("uTint", 1f, 0.82f, 0.2f, alpha)
            GoalKind.GROUND_TARGET -> p.set("uTint", 1f, 0.22f, 0.18f, alpha)
            GoalKind.AIR_TARGET -> p.set("uTint", 1f, 0.55f, 0.1f, alpha)
            GoalKind.PICKUP -> p.set("uTint", 0.3f, 1f, 0.4f, alpha)
            GoalKind.DROPOFF -> p.set("uTint", 0.35f, 0.65f, 1f, alpha)
            GoalKind.RUNWAY -> p.set("uTint", 1f, 1f, 1f, alpha)
            GoalKind.GEAR -> p.set("uTint", 1f, 0.8f, 0.25f, alpha)
            GoalKind.GATE -> p.set("uTint", 1f, 0.3f, 0.85f, alpha)
        }
    }

    /** Stín leží na svahu: osa Y podle normály terénu, příď ve směru letu. */
    private fun shadowModel(x: Float, z: Float, heading: Float) {
        val gy = world.surfaceHeight(x, z)
        var nx = 0f
        var ny = 1f
        var nz = 0f
        if (world.groundHeight(x, z) > World.SEA_LEVEL) {
            val e = 3f
            val hx = world.groundHeight(x + e, z) - world.groundHeight(x - e, z)
            val hz = world.groundHeight(x, z + e) - world.groundHeight(x, z - e)
            nx = -hx / (2f * e); nz = -hz / (2f * e)
            val l = sqrt(nx * nx + 1f + nz * nz)
            nx /= l; ny = 1f / l; nz /= l
        }
        // dozadu (+Z modelu) = proti směru letu, promítnuté do roviny svahu
        var bx = -sin(heading)
        var by = 0f
        var bz = cos(heading)
        val d = bx * nx + bz * nz
        bx -= nx * d; by -= ny * d; bz -= nz * d
        val bl = sqrt(bx * bx + by * by + bz * bz).coerceAtLeast(1e-4f)
        bx /= bl; by /= bl; bz /= bl
        // doprava = Y × Z
        val rx = ny * bz - nz * by
        val ry = nz * bx - nx * bz
        val rz = nx * by - ny * bx
        model[0] = rx; model[1] = ry; model[2] = rz; model[3] = 0f
        model[4] = nx; model[5] = ny; model[6] = nz; model[7] = 0f
        model[8] = bx; model[9] = by; model[10] = bz; model[11] = 0f
        model[12] = x + nx * 0.25f; model[13] = gy + ny * 0.25f; model[14] = z + nz * 0.25f; model[15] = 1f
    }

    private fun drawRotors(p: GlProgram, list: List<Pair<RotorSpec, GpuMesh>>, turns: Float) {
        for ((spec, mesh) in list) {
            System.arraycopy(model, 0, model2, 0, 16)
            Matrix.translateM(model2, 0, spec.x, spec.y, spec.z)
            when (spec.axis) {
                'y' -> Matrix.rotateM(model2, 0, -90f, 1f, 0f, 0f)
                'x' -> Matrix.rotateM(model2, 0, 90f, 0f, 1f, 0f)
                else -> Unit
            }
            Matrix.rotateM(model2, 0, (turns * 360f * spec.speed) % 360f, 0f, 0f, 1f)
            p.setMatrix("uModel", model2)
            mesh.draw()
        }
    }

    /** Pohled z kabiny: vlastní letadlo a palubní deska ve zvláštním průchodu s blízkou ořezovou rovinou. */
    private fun drawCockpit(p: GlProgram) {
        if (aircraft.drone) return
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        // Vše v souřadnicích letadla: daleko od počátku světa by velká čísla
        // způsobila chvění a problikávání budíků.
        Matrix.setLookAtM(localView, 0, eye[0], eye[1], eye[2], eye[0], eye[1], eye[2] - 1f, 0f, 1f, 0f)
        Matrix.multiplyMM(viewProj, 0, projNear, 0, localView, 0)
        p.setMatrix("uViewProj", viewProj)
        p.set("uCamPos", eye[0], eye[1], eye[2])
        // světlo převedené do souřadnic letadla
        val f = flight
        Matrix.setIdentityM(rot, 0)
        Matrix.rotateM(rot, 0, -deg(f.heading), 0f, 1f, 0f)
        Matrix.rotateM(rot, 0, deg(f.pitch), 1f, 0f, 0f)
        Matrix.rotateM(rot, 0, -deg(f.bank), 0f, 0f, 1f)
        Matrix.transposeM(rotT, 0, rot, 0)
        val l = sky.dir
        v4b[0] = l[0]; v4b[1] = l[1]; v4b[2] = l[2]; v4b[3] = 0f
        Matrix.multiplyMV(v4, 0, rotT, 0, v4b, 0)
        p.set("uSunDir", v4[0], v4[1], v4[2])
        p.set("uSpot", 0f, 0f, 0f, 0f)
        p.set("uMode", Shaders.MODE_PLANE)
        Matrix.setIdentityM(model, 0)
        p.setMatrix("uModel", model)
        // zevnitř trupu nejsou vidět jeho vnitřní stěny, jen křídla a příď zvenku
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        body.draw()
        drawRotors(p, rotors, f.propeller)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        p.setMatrix("uModel", identity)
        cockpitMesh.draw()
    }

    /** Zářící kruhy k průletu a kruhy na místech přistání. */
    private fun drawGoals(p: GlProgram) {
        p.set("uMode", Shaders.MODE_GLOW)
        val pulse = 1f + 0.04f * sin(time * 5f)
        for (g in missions.goals) {
            if (g.dead) continue
            when (g.kind) {
                GoalKind.RING -> {
                    ringModel(g, if (g.preview) 1f else pulse)
                    if (g.preview) p.set("uTint", 0.4f, 0.9f, 1f, 0.4f) else p.set("uTint", 1f, 0.8f, 0.15f, 0.9f)
                }
                GoalKind.PICKUP, GoalKind.DROPOFF -> {
                    flatRingModel(g.x, g.y + 0.6f, g.z, g.radius * pulse)
                    if (g.kind == GoalKind.PICKUP) p.set("uTint", 0.3f, 1f, 0.4f, 0.85f) else p.set("uTint", 0.35f, 0.65f, 1f, 0.85f)
                }
                GoalKind.GATE -> {
                    ringModel(g, 1f)
                    if (g.preview) p.set("uTint", 0.3f, 0.9f, 1f, 0.5f) else p.set("uTint", 1f, 0.25f, 0.85f, 0.75f + 0.2f * sin(time * 8f))
                    p.setMatrix("uModel", model)
                    gateMesh.draw()
                    continue
                }
                else -> continue
            }
            p.setMatrix("uModel", model)
            ringMesh.draw()
        }
    }

    private fun ringModel(g: Goal, scale: Float) {
        val r = g.radius * scale
        Matrix.setIdentityM(model, 0)
        model[0] = -g.nz * r; model[1] = 0f; model[2] = g.nx * r
        model[4] = 0f; model[5] = r; model[6] = 0f
        model[8] = g.nx * r; model[9] = 0f; model[10] = g.nz * r
        model[12] = g.x; model[13] = g.y; model[14] = g.z
    }

    private fun flatRingModel(x: Float, y: Float, z: Float, r: Float) {
        Matrix.setIdentityM(model, 0)
        model[0] = r
        model[5] = 0f; model[6] = -r
        model[9] = r; model[10] = 0f
        model[12] = x; model[13] = y; model[14] = z
    }

    /** Značky cílů – vždy viditelné, stejně velké na obrazovce, barva podle druhu. */
    private fun drawMarkers(p: GlProgram) {
        Matrix.multiplyMM(viewProj, 0, proj, 0, view, 0)
        p.setMatrix("uViewProj", viewProj)
        p.set("uCamPos", camX, camY, camZ)
        p.set("uMode", Shaders.MODE_GLOW)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        var nextGear = Int.MAX_VALUE
        for (g in missions.goals) if (g.kind == GoalKind.GEAR && g.order < nextGear) nextGear = g.order
        // značky za dalekou ořezovou rovinou se přisunou ke kameře (na obrazovce vypadají stejně)
        val far = fogEnd * 0.9f
        for (g in missions.goals) {
            if (g.dead || g.preview) continue
            if (g.kind == GoalKind.GEAR && g.order != nextGear) continue
            val my = markerY(g)
            val dx = g.x - camX
            val dy = my - camY
            val dz = g.z - camZ
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d < 40f) continue
            val k = if (d > far) far / d else 1f
            val s = d * k * 0.017f
            Matrix.setIdentityM(model, 0)
            model[0] = view[0] * s; model[1] = view[4] * s; model[2] = view[8] * s
            model[4] = view[1] * s; model[5] = view[5] * s; model[6] = view[9] * s
            model[8] = view[2] * s; model[9] = view[6] * s; model[10] = view[10] * s
            model[12] = camX + dx * k; model[13] = camY + dy * k; model[14] = camZ + dz * k
            p.setMatrix("uModel", model)
            goalTint(p, g.kind, 0.88f)
            diamondMesh.draw()
        }
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    /** Průhledný zelený zaměřovač v místě, kam míří nos (a kam poletí rakety). */
    private fun drawReticle(p: GlProgram) {
        val f = flight
        Matrix.multiplyMM(viewProj, 0, proj, 0, view, 0)
        p.setMatrix("uViewProj", viewProj)
        p.set("uCamPos", camX, camY, camZ)
        Matrix.setIdentityM(model, 0)
        if (weapon == Weapon.CANNON) {
            // dělo: kde bude koule za 2,4 s (oblouk dolů)
            combat.predictCannon(f, 2.4f, impact)
            val dx = impact[0] - camX
            val dy = impact[1] - camY
            val dz = impact[2] - camZ
            val s = sqrt(dx * dx + dy * dy + dz * dz) * 0.03f
            model[0] = view[0] * s; model[1] = view[4] * s; model[2] = view[8] * s
            model[4] = view[1] * s; model[5] = view[5] * s; model[6] = view[9] * s
            model[8] = view[2] * s; model[9] = view[6] * s; model[10] = view[10] * s
            model[12] = impact[0]; model[13] = impact[1]; model[14] = impact[2]
        } else if (weapon == Weapon.BOMBS) {
            // bombardér: kruh na zemi tam, kam by teď bomba dopadla (velikost = dosah ničení);
            // daleko za ořezovou rovinou se přisune ke kameře, na obrazovce vypadá stejně
            if (!bombImpactValid) return
            val dx = bombImpact[0] - camX
            val dy = bombImpact[1] + 1f - camY
            val dz = bombImpact[2] - camZ
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            val k = if (d > fogEnd * 0.9f) fogEnd * 0.9f / d else 1f
            val s = Combat.BOMB_BLAST * 0.42f * k
            model[0] = s
            model[5] = 0f
            model[6] = -s
            model[9] = s
            model[10] = 0f
            model[12] = camX + dx * k; model[13] = camY + dy * k; model[14] = camZ + dz * k
        } else {
            val d = 900f
            val cp = cos(f.pitch)
            val ax = f.x + sin(f.heading) * cp * d
            val ay = f.y + sin(f.pitch) * d
            val az = f.z - cos(f.heading) * cp * d
            val dx = ax - camX
            val dy = ay - camY
            val dz = az - camZ
            val s = sqrt(dx * dx + dy * dy + dz * dz) * 0.028f
            // billboard natočený ke kameře (pravá a horní osa z pohledové matice)
            model[0] = view[0] * s; model[1] = view[4] * s; model[2] = view[8] * s
            model[4] = view[1] * s; model[5] = view[5] * s; model[6] = view[9] * s
            model[8] = view[2] * s; model[9] = view[6] * s; model[10] = view[10] * s
            model[12] = ax; model[13] = ay; model[14] = az
        }
        p.setMatrix("uModel", model)
        // bez mlhy – zaměřovač musí být vidět i na dálku a v oparu
        p.set("uMode", Shaders.MODE_GLOW)
        if (weapon == Weapon.CANNON) p.set("uTint", 1f, 0.62f, 0.22f, 0.8f) else p.set("uTint", 0.35f, 1f, 0.45f, 0.72f)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        reticle.draw()
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun drawBlast(p: GlProgram, bx: Float, by: Float, bz: Float, t: Float, s: Float) {
        p.set("uMode", Shaders.MODE_EFFECT)
        val grow = World.smoothstep(0f, 0.6f, t)
        val fireAlpha = 1f - World.smoothstep(0.4f, 1.8f, t)
        if (fireAlpha > 0.01f) {
            ballAt(p, bx, by + 2f + t * 3f, bz, (4f + 20f * grow) * s)
            p.set("uTint", 1f, 0.5f, 0.12f, fireAlpha * 0.85f)
            ball.draw()
            ballAt(p, bx, by + 2f + t * 3f, bz, (2f + 11f * grow) * s)
            p.set("uTint", 1f, 0.9f, 0.45f, fireAlpha)
            ball.draw()
        }
        for (i in 0 until 6) {
            val st = t - i * 0.3f
            if (st <= 0f) continue
            val a = 0.5f * (1f - World.smoothstep(2.5f, 8f, st))
            if (a <= 0.01f) continue
            val drift = i * 2.3f
            ballAt(p, bx + sin(i * 2.1f) * drift * s, by + 4f + st * 7f + i * 2f, bz + cos(i * 1.7f) * drift * s, (6f + st * 4.5f) * s)
            if (tod == 2) p.set("uTint", 0.12f, 0.1f, 0.09f, a) else p.set("uTint", 0.22f, 0.21f, 0.2f, a)
            ball.draw()
        }
    }

    private fun ballAt(p: GlProgram, x: Float, y: Float, z: Float, s: Float) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        Matrix.scaleM(model, 0, s, s, s)
        p.setMatrix("uModel", model)
    }

    private fun waterQuad(half: Float) = MeshBuilder(4).apply {
        quad(-half, 0f, half, half, 0f, half, half, 0f, -half, -half, 0f, -half, 0.1f, 0.3f, 0.4f)
    }.build()
}
