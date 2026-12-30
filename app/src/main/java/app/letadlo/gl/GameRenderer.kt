package app.letadlo.gl

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import app.letadlo.game.Agent
import app.letadlo.game.ThermalBirds
import app.letadlo.game.Touchdown
import app.letadlo.game.ApproachCue
import app.letadlo.game.Avenues
import app.letadlo.game.AirTraffic
import app.letadlo.game.AiPlane
import app.letadlo.game.TrafficPass
import app.letadlo.game.AircraftMeshes
import app.letadlo.game.ChaseCamera
import app.letadlo.game.CockpitMeshes
import app.letadlo.game.Cloud
import app.letadlo.game.Popup
import app.letadlo.game.PrecipitationClip
import app.letadlo.game.Turbine
import app.letadlo.game.TurbineRotor
import app.letadlo.game.Weapon
import app.letadlo.game.FloatSpray
import app.letadlo.game.WakeTrail
import app.letadlo.game.BalloonFestival
import app.letadlo.game.RampVehicles
import app.letadlo.game.WaterSlalom
import app.letadlo.game.TrafficDetail
import app.letadlo.game.SlalomMesh
import app.letadlo.game.Dolphins
import app.letadlo.game.Islands
import app.letadlo.game.AircraftType
import app.letadlo.game.AirlinerPose
import app.letadlo.game.Canyon
import app.letadlo.game.ChunkMesher
import app.letadlo.game.CannonSight
import app.letadlo.game.Combat
import app.letadlo.game.Goal
import app.letadlo.game.GoalKind
import app.letadlo.game.Missions
import app.letadlo.game.Noise
import app.letadlo.game.TargetStyle
import app.letadlo.game.CourseLine
import app.letadlo.game.CourseMeshes
import app.letadlo.game.Controls
import app.letadlo.game.CrashReason
import app.letadlo.game.DynamicBatch
import app.letadlo.game.FlightModel
import app.letadlo.game.FlightRetry
import app.letadlo.game.FlightPhase
import app.letadlo.game.FramePacing
import app.letadlo.game.Horizon
import app.letadlo.game.Life
import app.letadlo.game.LifeMeshes
import app.letadlo.game.MapUpdates
import app.letadlo.game.Buoy
import app.letadlo.game.MapType
import app.letadlo.game.Carrier
import app.letadlo.game.CarrierMesh
import app.letadlo.game.CarrierRig
import app.letadlo.game.DeckCue
import app.letadlo.game.ScoopCue
import app.letadlo.game.WaterScoop
import app.letadlo.game.MeshBuilder
import app.letadlo.game.Orbit
import app.letadlo.game.ObstacleKind
import app.letadlo.game.Rot
import app.letadlo.game.RescueCamera
import app.letadlo.game.RescueRaft
import app.letadlo.game.AlpineRail
import app.letadlo.game.Cableway
import app.letadlo.game.CableMesh
import app.letadlo.game.AlpineTrain
import app.letadlo.game.RiverBridge
import app.letadlo.game.RiverCue
import app.letadlo.game.RiverGlide
import app.letadlo.game.RiverResponse
import app.letadlo.game.SoftBatch
import app.letadlo.game.SoftEffects
import app.letadlo.game.WinchPose
import app.letadlo.game.HeliCabin
import app.letadlo.game.World
import app.letadlo.game.WindSock
import app.letadlo.game.startFreeFlight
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
import kotlin.math.tan

class HudState(
    val speedKmh: Int,
    val altitude: Int,
    val agl: Int,
    val spray: Float,
    val vario: Float,
    val airBrake: Float,
    val tow: Float,
    val floatsOverWater: Boolean,
    val overDeck: Boolean,
    val overWater: Boolean,
    val waterDistance: Float,
    val trainDistance: Float,
    val burnerVolume: Float,
    val winch: Float,
    val rain: Boolean,
    val rainOnGlass: Boolean,
    val seaHint: String?,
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
    val partnerHeight: Int?,
    val readyToDrop: Boolean,
    val cannonReady: Boolean,
    val roofHint: String?,
    val roofClearance: Int,
    val approachCue: ApproachCue?,
    val deckCue: DeckCue?,
    val scoopCue: ScoopCue?,
    val slalomHint: String?,
    val riverCue: RiverCue?,
    val riverTime: Float,
    val waterLoad: Int,
    val brake: Boolean,
    val landings: Int,
    val touchdownVs: Float,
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
    val retrySeconds: Int = 0,
)

class GameRenderer(
    map: MapType,
    val aircraft: AircraftType,
    private val controls: Controls,
    private val listener: Listener,
    private val freeFlight: Boolean,
    private val alternate: Boolean,
) : GLSurfaceView.Renderer {

    interface Listener {
        fun onHud(state: HudState)
        fun onCrash(result: FlightResult)
        fun onImpact()
        fun onWeapons(launches: Int, booms: Int)
        fun onWaterDrop(extinguished: Boolean)
        fun onTrafficPass(pass: TrafficPass)
        fun onMinimap(pixels: IntArray, size: Int, centerX: Float, centerZ: Float, metersPerPixel: Float)
        /** Stíhačka prorazila zvukovou bariéru. */
        fun onSonicBoom()
        /** Změnila se kvalita obrazu (2 plná, 1 snížená, 0 nízká – i menší rozlišení). */
        /** Hra stojí, ale ještě se načítá okolí – je potřeba překreslit další snímek. */
        fun onRequestRedraw()
        /** První snímek je na obrazovce (odpočet může začít, svět je vidět). */
        fun onFirstFrame()
    }

    val world = World(map).apply {
        // dotazy misí a střel nesmí na GL vlákně generovat chybějící chunky (zasekávalo by to obraz)
        generateForQueries = false
    }
    val flight = FlightModel(world, aircraft).apply { if (freeFlight) startFreeFlight(alternate) }
    private val scoop = if (flight.floats && alternate) WaterScoop(flight) else null
    val firefighting get() = scoop != null
    fun dropWater() {
        if (!paused) scoop?.release()
    }
    private val retry = if (freeFlight) FlightRetry() else null
    private val life = Life(world)
    private val batch = DynamicBatch()
    private val windSock = WindSock()
    private val nightRescue = freeFlight && alternate && aircraft.helicopter && map == MapType.ISLANDS
    private val festival = if (map == MapType.COUNTRYSIDE) FestivalView() else null
    private val balloonFlight = freeFlight && alternate && festival != null && BalloonFestival.featured(aircraft)
    private var festivalSight = false

    /** Cizí letadla na obloze (rodí se až za mlhou). */
    private val pairFlight = freeFlight && alternate && map == MapType.CANYONS && aircraft == AircraftType.SPORT
    private val fighter = aircraft == AircraftType.FIGHTER
    private val teamFlight = freeFlight && alternate && map == MapType.CANYONS && fighter
    val traffic = AirTraffic(world).apply {
        if (pairFlight) startPair(flight)
        if (teamFlight) startTeam(flight)
    }
    private val trafficDetail = Array(traffic.planes.size) { TrafficDetail(traffic.planes[it].type) }
    private val parkedDetail = Array(world.parkedAircraft.size) { TrafficDetail(world.parkedAircraft[it].type) }
    private val deckDetail = Array(2) { TrafficDetail(AircraftType.FIGHTER) }
    private val teamSmoke = traffic.team?.let {
        arrayOf(
            PartnerSmoke(it.left, floatArrayOf(1f, .055f, .08f)),
            PartnerSmoke(it.lead, WHITE),
            PartnerSmoke(it.right, floatArrayOf(.035f, .38f, 1f)),
        )
    }
    private val partnerSmoke = traffic.partner?.let { PartnerSmoke(it) }

    /** Denní doba: 0 den, 1 západ slunce, 2 noc (měsíc, hvězdy, rozsvícená okna). */
    @Volatile var timeOfDay = when {
        freeFlight && !alternate && map == MapType.MOUNTAINS && aircraft == AircraftType.SPORT -> 1
        !alternate || firefighting -> 0
        balloonFlight -> 1
        map == MapType.MOUNTAINS || nightRescue -> 2
        map == MapType.CANYONS || map == MapType.CITY || map == MapType.ISLANDS -> 1
        else -> 0
    }

    /** 0 = zvenku, 1 = z kabiny, 2 = pohled dolů (bombardér). */
    @Volatile var viewMode = 0

    /** Hra stojí (pauza, odpočet) – svět se nehýbe, jen se překreslí. */
    @Volatile var paused = true
    @Volatile var hideHud = false
    @Volatile var freeView: Orbit? = null
    private var orbit: Orbit? = null

    /** Akrobatický kouř sportovního letadla. */
    @Volatile var smokeOn = false

    // hodnoty platné pro celý snímek (UI vlákno je může změnit kdykoli)
    private var vm = 0
    private var tod = 0
    private val cockpit: Boolean get() = vm == 1

    /** Cíle, body a kombo. */
    // Úvodní brána zůstane nad dráhou. I po novém spuštění hry dál čeká jiná trať.
    val missions = if (aircraft.drone && !freeFlight) Missions(world, aircraft, seed = System.nanoTime())
        else Missions(world, aircraft, freeFlight = freeFlight, alternate = alternate)
    private val pylons = missions.slalom?.let { arrayOf(SlalomMesh.gate(1), SlalomMesh.gate(-1)) }

    private val radius = if (map == MapType.MOUNTAINS || aircraft == AircraftType.FIGHTER || aircraft == AircraftType.AIRLINER) 7 else 6
    /** Dohled se při pomalém vykreslování zkracuje (adaptivní kvalita), mlha se mu plynule přizpůsobí. */
    private var fogEnd = (radius - 0.8f) * World.CHUNK
    private var fogStart = fogEnd * 0.28f
    private var fogEndTarget = fogEnd
    private val chunks = ChunkManager(world, radius).apply { prepareStart(flight.x, flight.z) }

    private val terrainHorizon = Horizon(fighter)
    private val far = FarTerrain(world).apply { range = terrainHorizon.range }

    init {
        traffic.setViewDistance(if (fighter) FAR_TRAFFIC else fogEnd)
    }

    // adaptivní kvalita: 2 plná, 1 kratší dohled, 0 ještě kratší a menší rozlišení
    private val pacing = FramePacing()
    private var quality = pacing.quality
    /** Násobek dosahu, do kterého se kreslí auta, lidé, ptáci a stromy. */
    private var rangeK = 1f

    private val skies = skyPresets(map)
    private val sky: SkyLight get() = skies[tod]

    // déšť / sníh kolem kamery
    private val precipN = 450
    private val precip = FloatArray(precipN * 3)
    private var precipInit = false
    private val precipBatch = DynamicBatch(2048)
    private val precipMesh = DynamicMesh()
    private val precipClip = PrecipitationClip()
    private val precipRnd = java.util.Random(31L)
    private var prevCamX = 0f
    private var prevCamY = 0f
    private var prevCamZ = 0f
    private val snowing = map == MapType.MOUNTAINS
    private val rain get() = tod == 3 && !snowing
    private val rainOnGlass get() = rain && cockpit && !aircraft.drone && flight.phase != FlightPhase.CRASHED
    private var glass: GlassPass? = null

    /** Dokud je terén blíž, kreslí se podrobně. Srázy kaňonů by se při zjednodušení viditelně pohnuly. */
    private val fineTerrain = if (map == MapType.CANYONS) 2500f else 1700f
    /** Výška krajiny, za kterou začíná obzor. Z letiště v kaňonu je obzor až nad jeho stěnami. */
    private val horizon = if (map == MapType.CANYONS) Canyon.PLATEAU - 120f else world.airportHeight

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

    /** Mlha uvnitř mraku (0 venku … 1 hluboko v mraku). */
    private var cloudK = 0f
    private val curFog = FloatArray(3)
    private var curFogStart = 0f
    private var curFogEnd = 0f
    val chase = ChaseCamera(aircraft)
    private val rescueCam = if (aircraft.helicopter && (!freeFlight || world.hasCity || nightRescue)) RescueCamera() else null
    private val eye = AircraftMeshes.eye(aircraft)
    private val camScale = when (aircraft) {
        AircraftType.GLIDER -> 1.16f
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
    private val tugShadow = RampVehicles.contactShadow(.94f, 1.8f)
    private val cartShadow = RampVehicles.contactShadow(.9f, 1.5f)
    private val busShadow = RampVehicles.contactShadow(1.25f, 5.5f)
    private val baggageT by lazy(LazyThreadSafetyMode.NONE) {
        arrayOf(RampVehicles.tug(), RampVehicles.cart(0), RampVehicles.cart(1))
    }
    private val personT = Array(Life.PERSON_VARIANTS) { LifeMeshes.person(it) }
    private val boatT = arrayOf(LifeMeshes.boat(false), LifeMeshes.boat(true))
    private val bladesT = LifeMeshes.turbineBlades(34f)
    private val rocketT = LifeMeshes.rocket()
    private val noRotation = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

    /** Rakety, výbuchy, zničení. */
    val combat = Combat(world, life)
    private val weapon = Combat.weaponFor(aircraft)
    private val bombT = LifeMeshes.bomb()
    private val cannonSight = if (aircraft.airship) CannonSight() else null
    private var cannonReady = false
    private val targetT = HashMap<Int, app.letadlo.game.MeshData>().apply {
        if (freeFlight || weapon == Weapon.NONE) return@apply
        if (map == MapType.ISLANDS) put(TargetStyle.BUOY, Buoy.mesh())
        for (st in intArrayOf(TargetStyle.RADAR, TargetStyle.FUEL, TargetStyle.TANK, TargetStyle.FACTORY, TargetStyle.BALLOON)) {
            put(st, LifeMeshes.target(st))
        }
    }
    private val rescueeT = personT[1]
    private val gearT by lazy(LazyThreadSafetyMode.NONE) { LifeMeshes.gear() }
    private val shellT = LifeMeshes.shell()
    private val pirateT by lazy(LazyThreadSafetyMode.NONE) { AircraftMeshes.pirateAirship() }
    private val pennants = if (aircraft.airship) app.letadlo.game.AirshipPennants() else null
    private var steamTimer = 0f
    private val helipadT by lazy(LazyThreadSafetyMode.NONE) { LifeMeshes.helipad() }
    private lateinit var ringMesh: GpuMesh
    private lateinit var gateMesh: GpuMesh
    private lateinit var diamondMesh: GpuMesh
    private lateinit var brackets: GpuMesh
    private var aspect = 1.8f
    private var fov = 52f
    private val decalBatch = DynamicBatch(1024)
    private val decals = DynamicMesh()
    private lateinit var reticle: GpuMesh
    private lateinit var reticleEdge: GpuMesh
    private var scorchCount = -1
    private var scorchLast: app.letadlo.game.MeshData? = null

    // seznamy z načtených chunků – obnoví se jen při změně, ne každý snímek
    private val turbines = ArrayList<Turbine>()
    private val clouds = ArrayList<Cloud>()
    private var cacheVersion = -1

    /** Kam teď dopadne bomba (počítá se jednou za snímek). */
    private val bombImpact = FloatArray(3)
    private var bombImpactValid = false
    private var readyToDrop = false

    // akrobatický kouř: tři stopy (levé křídlo červená, ocas bílá, pravé křídlo modrá)
    private val smokeColor = arrayOf(floatArrayOf(0.95f, 0.16f, 0.14f), floatArrayOf(0.98f, 0.98f, 0.98f), floatArrayOf(0.16f, 0.38f, 0.96f))
    private val smokeSrc = arrayOf(floatArrayOf(-5.1f, 0.35f, -0.2f), floatArrayOf(0f, 0.6f, 3.9f), floatArrayOf(5.1f, 0.35f, -0.2f))
    private val smokeN = 160
    private val smoke = Array(3) { FloatArray(smokeN * 4).also { a -> for (i in 0 until smokeN) a[i * 4 + 3] = 99f } }
    private var smokeHead = 0
    private var smokeDist = 0f

    // kouř, oheň, stopy a výbuchy jako měkké částice
    private val soft = SoftBatch()
    private val softMesh = DynamicMesh()
    private val effects = SoftEffects(soft)
    private val wake = WakeTrail()
    private val dolphins = if (map == MapType.ISLANDS) Dolphins() else null
    private val floatSpray = if (flight.floats || flight.ditching) FloatSpray(flight.ditching) else null
    private val response = if (flight.ditching) RiverResponse() else null
    private val carrierRig = if (fighter && map == MapType.ISLANDS) CarrierRig() else null
    private val touchdown = if (aircraft == AircraftType.AIRLINER || fighter) Touchdown(flight) else null
    private lateinit var softProg: GlProgram

    /** Úhel pohledu prudce dolů/nahoru (jen informativně; ořez řeší roviny zorného pole). */
    private var steep = false
    /** Čtyři boční roviny zorného pole (a, b, c, d; normalizované) pro ořez chunků a objektů. */
    private val frustum = FloatArray(16)
    private val cullVP = FloatArray(16)
    private var fwdY = 0f
    private var pullUp = false
    private var pullUpHold = 0f

    private val fleet = java.util.EnumMap<AircraftType, FlightMeshes>(AircraftType::class.java)
    private lateinit var player: FlightMeshes
    private val wingPose = if (aircraft == AircraftType.AIRLINER) AirlinerPose().also { it.reset(flight) } else null
    private var gearExtension = if (freeFlight && !flight.landingFlaps && !flight.deckRun) 0f else 1f
    private lateinit var shadows: SunShadows
    private val lightFrustum = FloatArray(16)
    private var screenWidth = 1
    private var screenHeight = 1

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
    private var firstFrameDrawn = false
    private var firstFrameReported = false

    // šipka k cíli kolem středu obrazovky
    private lateinit var arrowMesh: GpuMesh
    private val ortho = FloatArray(16)
    private lateinit var dotMesh: GpuMesh
    /** Strana šipky pro cíl za zády (−1 vlevo, 1 vpravo). */
    private var arrowSide = 0f

    private lateinit var worldProg: GlProgram
    private lateinit var skyProg: GlProgram
    private lateinit var backdrop: Backdrop
    private val cabin = CockpitMeshes(aircraft)
    private val instruments = DynamicMesh()
    private lateinit var cockpitMesh: GpuMesh
    private lateinit var shadow: GpuMesh
    private lateinit var airport: GpuMesh
    private var viaduct: GpuMesh? = null
    private var cableway: GpuMesh? = null
    private var lighthouse: GpuMesh? = null
    private var carrier: GpuMesh? = null
    private var bridges: Array<GpuMesh> = emptyArray()
    private var water: GpuMesh? = null
    private val dynamic = DynamicMesh()
    private var skyVao = 0
    private lateinit var target: RenderTarget
    private var coast: CoastReflection? = null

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
    private val cabinVP = FloatArray(16)
    private var aeroCam = 0f
    private var deckView = if (flight.deckRun) 1f else 0f
    private val bodyUp = floatArrayOf(0f, 1f, 0f)
    private var fwdX = 0f
    private var fwdZ = -1f

    private var lastNanos = 0L
    private var time = 0f
    private var hudTimer = 1f
    private var crashTime = 0f
    private var crashReported = false
    private var impactReported = false
    private var victims = 0

    companion object {
        /** Dohled stíhačky podle kvality obrazu (nízká, snížená, plná) a odkud přilétají cizí letadla (m). */
        private const val FAR_TRAFFIC = 5600f
        private const val SMOKE_LIFE = 9f
        private const val VAPOR_LIFE = 1.4f
        /** Poloměr mapy stínu vlastního letadla vůči vzdálenosti kamery. */
        private const val CRAFT_SHADOW = 0.62f
        private const val SONIC_LIFE = 0.9f
        private const val CONTRAIL_LIFE = 12f
        private val WHITE = floatArrayOf(0.97f, 0.98f, 1f)
        /** Posun kresby kouře na jeden díl stopy (celá smyčka je násobek opakování textury). */
        private const val STREAK_STEP = 25f / 3f
        /** Svislé zorné pole, ve kterém se kreslí kabina (°), a tangens jeho poloviny. */
        private const val CABIN_FOV = 62f
        private const val TAN_CABIN = 0.6009f
    }

    /** Volat na GL vlákně (přes queueEvent). */
    fun restart(resumeSection: Boolean = false) {
        val restored = resumeSection && retry?.restore(flight) == true
        if (!restored) {
            retry?.reset()
            if (freeFlight) flight.startFreeFlight(alternate) else flight.reset()
        }
        chase.reset()
        rescueCam?.reset()
        gearExtension = if (freeFlight && !flight.landingFlaps && !flight.deckRun) 0f else 1f
        wingPose?.reset(flight)
        mapTimer = 1f
        hudTimer = 1f
        life.reset()
        dolphins?.reset(flight.totalTime)
        wake.reset()
        floatSpray?.reset()
        response?.reset()
        scoop?.reset(restored)
        touchdown?.reset()
        combat.reset()
        festivalSight = false
        missions.reset(if (restored) flight.totalTime else 0f)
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
        if (teamFlight && !restored) {
            traffic.startTeam(flight)
            teamSmoke?.forEach { it.reset(it.plane) }
        }
        // Před odletem dvojice nech partnera přiletět znovu z bezpečného odstupu.
        if (pairFlight && flight.airTime < 30f) {
            traffic.startPair(flight)
            traffic.partner?.let { partnerSmoke?.reset(it) }
        }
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
        deckView = if (flight.deckRun) 1f else 0f
        cloudK = 0f
        pullUpHold = 0f
        // zorné pole se nastaví hned po prvním umístění kamery (během odpočtu se nehýbe)
        snapFov = true
        missions.refreshObjective(flight)
    }

    /** Výsledek právě probíhajícího letu (při odchodu do menu z pauzy). */
    fun currentResult(retrySeconds: Int = 0): FlightResult = FlightResult(
        world.map, aircraft, flight.crashReason ?: CrashReason.TERRAIN,
        flight.airTime, flight.distance, flight.maxAltitudeAgl, flight.hasTakenOff, victims,
        missions.score, summary(), flight.maxSpeed, missions.bestMultiplier,
        app.letadlo.game.FlightStats(
            aircraft, flight.hasTakenOff, flight.airTime, flight.distance, missions.score, flight.maxSpeed,
            missions.bestMultiplier, missions.rings, missions.targets, missions.rescued, missions.landingsScored,
            missions.bestLandingStars, missions.gates, missions.laps, missions.aerobatics, missions.nearMisses,
            missions.trafficPasses, missions.airlinerFlights,
        ),
        missions.bestLap, retrySeconds,
    )

    fun release() {
        mapUpdates.close()
        chunks.shutdown()
        far.shutdown()
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        firstFrameDrawn = false
        terrainHorizon.update(flight.y - world.airportHeight, quality, (chunks.radius - .8f) * World.CHUNK, 0f, fogEnd)
        far.range = terrainHorizon.range
        far.onContextCreated(flight.x, flight.z, flight.heading)
        // První podklad se vejde za přípravu devíti polí startu, ještě před
        // dlouhou frontu podrobné krajiny z prvního snímku.
        buildMinimap()
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glFrontFace(GLES30.GL_CCW)
        GLES30.glCullFace(GLES30.GL_BACK)

        worldProg = GlProgram(Shaders.WORLD_VS, Shaders.WORLD_FS)
        skyProg = GlProgram(Shaders.SKY_VS, Shaders.SKY_FS)
        softProg = GlProgram(Shaders.SOFT_VS, Shaders.SOFT_FS)
        backdrop = Backdrop(world.map)
        fleet.clear()
        for (type in AirTraffic.TYPES + world.parkedAircraft.map { it.type } + aircraft) {
            fleet.getOrPut(type) { FlightMeshes(type, animateRotors = type == aircraft && !flight.floats) }
        }
        player = if (flight.floats) FlightMeshes(aircraft, floats = true, animateRotors = true) else fleet.getValue(aircraft)
        shadows = SunShadows(chase.distance * CRAFT_SHADOW)
        SurfaceNoise.upload()
        cockpitMesh = GpuMesh(cabin.panel())
        instruments.init()
        shadow = GpuMesh(AircraftMeshes.shadow(aircraft, flight.floats))
        airport = GpuMesh(ChunkMesher.airport(world))
        if (world.hasCity) {
            bridges = Array(RiverBridge.all.size) { i ->
                val mesh = MeshBuilder(3500, 5500)
                RiverBridge.all[i].addTo(mesh)
                GpuMesh(mesh.build())
            }
        }
        if (world.map == MapType.MOUNTAINS) {
            viaduct = GpuMesh(AlpineRail.mesh())
            cableway = GpuMesh(CableMesh.build())
        }
        lighthouse = world.light?.let { GpuMesh(it.mesh()) }
        carrier = if (world.map == MapType.ISLANDS) GpuMesh(CarrierMesh.build()) else null
        // V horách je i dno údolí nad úrovní moře.
        if (world.map != MapType.MOUNTAINS) water = GpuMesh(waterQuad(Horizon.MAX_RANGE + 1500f))
        dynamic.init()
        decals.init()
        trails.init()
        precipMesh.init()
        glass = null
        softMesh.init()
        scorchCount = -1
        if (fighter) coneMesh = GpuMesh(vaporCone())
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
        reticleEdge = GpuMesh(LifeMeshes.reticle(0.05f))
        if (!freeFlight) {
            ringMesh = GpuMesh(CourseMeshes.ring())
            gateMesh = GpuMesh(CourseMeshes.gate())
            diamondMesh = GpuMesh(LifeMeshes.diamond())
            if (fighter || aircraft.airship) brackets = GpuMesh(LifeMeshes.brackets())
        }
        val ids = IntArray(1)
        GLES30.glGenVertexArrays(1, ids, 0)
        skyVao = ids[0]
        target = RenderTarget(skyVao)
        coast = if (world.map == MapType.ISLANDS) CoastReflection() else null

        chunks.onContextCreated()
        chunks.loadNow(flight.x, flight.z, 1)
        lastNanos = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        screenWidth = width
        screenHeight = height
        GLES30.glViewport(0, 0, width, height)
        aspect = width.toFloat() / max(1, height)
        Matrix.perspectiveM(proj, 0, fov, aspect, nearPlane, fogEnd + 800f)
        Matrix.perspectiveM(projNear, 0, CABIN_FOV, aspect, 0.05f, 120f)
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
            orbit != null -> 44f
            vm == 2 -> 64f
            aircraft.drone && cockpit -> 78f + 10f * (flight.speed / FlightModel.DRONE_DIVE)
            aircraft.drone -> 58f + 8f * (flight.speed / FlightModel.DRONE_DIVE) + chase.extraFov(flight)
            cockpit -> 56f + 10f * speedK
            else -> 49f + 14f * speedK + chase.extraFov(flight)
        }
    }

    /** Kužel kondenzované páry, který se objeví při průrazu zvukové bariéry. */
    private fun vaporCone(): app.letadlo.game.MeshData {
        val seg = 48
        val slope = (7.1f - 1.1f) / (5.9f + 2.9f)
        return MeshBuilder((seg + 1) * 2, seg * 6).apply {
            // RG = obvod a délka pláště. Stejná pozice na švu potřebuje U = 0 i U = 1.
            for (i in 0..seg) {
                val u = i.toFloat() / seg
                val angle = if (i == seg) 0f else (2.0 * PI * u).toFloat()
                val x = cos(angle)
                val y = sin(angle)
                val b = vertex(x * 1.1f, y * 1.1f, -2.9f, x, y, -slope, u, 0f, 0f)
                vertex(x * 7.1f, y * 7.1f, 5.9f, x, y, -slope, u, 1f, 0f)
                if (i > 0) {
                    tri(b - 2, b, b + 1)
                    tri(b - 2, b + 1, b - 1)
                }
            }
        }.build()
    }

    /** Oko FPV kamery je při vzletu 9 cm nad zemí. Delší ořez by odkryl vodu pod dráhou, ve výšce zase zpřesní hloubku. */
    private var nearPlane = when {
        aircraft.drone -> 0.065f
        // při dalekém dohledu přesnější hloubka (jinak v dálce problikávají břehy)
        fighter -> 2.2f
        else -> 1.5f
    }

    override fun onDrawFrame(gl: GL10?) {
        // GLSurfaceView předá hotový snímek displeji až po návratu z onDrawFrame.
        // Spustit odpočet dřív by při pomalejším startu odkrylo černou plochu.
        if (firstFrameDrawn && !firstFrameReported) {
            firstFrameReported = true
            listener.onFirstFrame()
        }
        val now = System.nanoTime()
        val rawDt = (now - lastNanos) / 1_000_000_000f
        lastNanos = now
        val frameDt = rawDt.coerceIn(0f, 0.05f)
        orbit = freeView
        vm = if (orbit != null) 4 else viewMode
        tod = timeOfDay.coerceIn(0, 3)
        val running = !paused
        val dt = if (running) frameDt else 0f
        time += dt

        if (running) {
            val calibrating = controls.calibrating
            val roll = if (calibrating) 0f else controls.roll
            val stick = if (calibrating) 0f else controls.pitch
            val pitch = traffic.team?.trim(flight, roll, stick) ?: stick
            val sub = 3
            for (i in 0 until sub) flight.update(dt / sub, roll, pitch)
            if (carrierRig != null) {
                deckView = if (flight.deckRun) min(1f, deckView + dt * 1.5f) else max(0f, deckView - dt * .64f)
            }
            if (player.retractable && !flight.ditching) {
                // vysune se jen před přistáním, ne při nízkém průletu
                val landing = flight.speed < 1.6f * aircraft.rotateSpeed ||
                    abs(flight.x) < 300f && abs(flight.z) < World.RUNWAY_HALF_LENGTH + 1200f
                val gearTarget = when {
                    flight.landingFlaps || flight.deckRun -> 1f
                    landing -> 1f - World.smoothstep(3f, 27f, flight.altitudeAgl)
                    else -> 0f
                }
                gearExtension += (gearTarget - gearExtension).coerceIn(-dt, 1.8f * dt)
                if (flight.phase == FlightPhase.ROLLING) gearExtension = 1f
            }
        }

        if (running && flight.phase == FlightPhase.CRASHED) {
            if (!impactReported) {
                impactReported = true
                victims = combat.explosion(flight.x, flight.y, flight.z, aircraft.blastRadius)
                combat.booms = 0 // zvuk havárie obstará onImpact
                combat.igniteWreck(flight, 3f * camScale)
                listener.onImpact()
            }
            crashTime += dt
            if (!crashReported && crashTime > 1.4f) {
                crashReported = true
                listener.onCrash(currentResult(retry?.prepare(flight) ?: 0))
            }
        }

        // na zemi bomba nikam neletí – kruh by jen zakrýval letadlo a palubní desku
        bombImpactValid = weapon == Weapon.BOMBS && flight.phase == FlightPhase.AIRBORNE &&
            (!hideHud || vm == 2) && combat.predictBombImpact(flight, bombImpact)
        if (running) response?.step(dt, flight)
        updateCamera(dt)
        if (running) {
            life.update(dt, camX, camZ, flight)
            dolphins?.update(dt, flight)
            wake.fly(dt, flight)
            floatSpray?.update(dt, flight)
            scoop?.let {
                val falling = it.airborne
                val burning = it.burning
                it.update(dt)
                if (!falling && it.airborne) listener.onWaterDrop(false)
                if (burning && !it.burning) listener.onWaterDrop(true)
            }
            touchdown?.step(dt)
            for (boat in life.boats) boat.wake.sail(dt, boat)
            combat.update(dt, flight, weapon)
            traffic.update(dt, flight)
            traffic.flyby?.let { listener.onTrafficPass(it) }
            missions.update(dt, flight, combat, traffic)
            retry?.record(flight)
            wingPose?.update(flight, dt)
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
        val level = pacing.sample(rawDt, running && flight.phase != FlightPhase.CRASHED)
        if (quality != level) setQuality(level)
        coast?.fade(quality, frameDt)
        val flyBy = vm == 3 && flight.phase != FlightPhase.CRASHED
        val wantFov = targetFov()
        // dohled se mění plynule (adaptivní kvalita, dopočítaná vzdálená krajina) – s ním i daleká ořezová rovina
        var projDirty = false
        val previousRange = far.range
        val detail = (chunks.radius - 0.8f) * World.CHUNK
        fogEndTarget = terrainHorizon.update(flight.y - world.airportHeight, quality, detail, far.reach, fogEnd)
        far.range = terrainHorizon.range
        if (previousRange != far.range) traffic.setViewDistance(if (far.range > 0f) FAR_TRAFFIC else detail)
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
        if (aircraft.drone) {
            val n = (0.065f + 0.2f * flight.altitudeAgl).coerceIn(0.065f, 0.3f)
            if (abs(n - nearPlane) > 0.004f) {
                nearPlane = n
                projDirty = true
            }
        }
        if (projDirty) Matrix.perspectiveM(proj, 0, fov, aspect, nearPlane, fogEnd + 800f)
        if (combat.dirtyChunks.isNotEmpty()) {
            for (k in combat.dirtyChunks) {
                chunks.rebuild((k shr 32).toInt(), k.toInt())
                far.rebuild((k shr 32).toInt(), k.toInt())
            }
            combat.dirtyChunks.clear()
        }
        if (combat.launches > 0 || combat.booms > 0) {
            if (balloonFlight && combat.launches > 0) festivalSight = true
            listener.onWeapons(combat.launches, combat.booms)
            combat.launches = 0
            combat.booms = 0
        }
        chunks.update(camX, camZ)
        if (far.range > 0f) {
            far.setView(-view[2], -view[10], TerrainView.halfCosine(proj[0], proj[5], view[6]))
        }
        far.update(camX, camZ, chunks)
        val coverage = if (far.reach >= detail) far.reach
            else max(far.reach, min(detail, chunks.coverage(camX, camZ)))
        curFogEnd = terrainHorizon.visible(frameDt, detail, coverage, curFogEnd)
        curFogStart = min(curFogStart, curFogEnd * .28f)
        refreshCaches()
        Matrix.multiplyMM(cullVP, 0, proj, 0, view, 0)
        extractFrustum(cullVP)
        missions.winchGoal?.let { winchPose.update(it, flight, missions.winch) }
        buildBatch()
        readyToDrop = bombImpactValid && combat.readyToFire && missions.bombOnTarget(bombImpact)
        cannonReady = cannonSight?.update(flight, combat, missions.goals) == true
        target.prepare(screenWidth, screenHeight, quality == 0)
        buildSoft(dt)
        buildCablesAndContacts()
        render()
        target.present()
        firstFrameDrawn = true
        // stojící hra se kreslí jen na požádání – dokud se dočítá okolí, požádat o další snímek
        if (!running && (!firstFrameReported || chunks.busy || far.busy || abs(fogEnd - fogEndTarget) > 1f)) listener.onRequestRedraw()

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
                    agl = max(0f, if (flight.deckRun) flight.y - Carrier.DECK - flight.gearHeight else flight.altitudeAgl).toInt(),
                    vario = flight.soaring?.vario ?: 0f,
                    airBrake = flight.airBrake,
                    tow = flight.soaring?.tow ?: 0f,
                    spray = max(wake.intensity, floatSpray?.intensity ?: 0f),
                    floatsOverWater = flight.floatsOverWater,
                    overDeck = flight.deckRun || world.onCarrier(flight.x, flight.z),
                    overWater = world.isWater(flight.x, flight.z),
                    waterDistance = flight.waterDistance,
                    winch = if (running) missions.winch else 0f,
                    rain = running && rain,
                    rainOnGlass = rainOnGlass,
                    seaHint = missions.raft?.hint(flight, missions.winch),
                    burnerVolume = festival?.volume ?: 0f,
                    trainDistance = if (viaduct != null) AlpineRail.distance(flight) else Float.POSITIVE_INFINITY,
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
                    approachCue = if (flight.landingFlaps && (freeFlight || missions.landingCorridor))
                        ApproachCue.read(flight) else null,
                    brake = flight.brake,
                    deckCue = Carrier.cue(flight),
                    scoopCue = scoop?.cue(),
                    slalomHint = missions.slalom?.hint(flight),
                    riverCue = RiverGlide.cue(flight),
                    riverTime = if (flight.ditching) flight.totalTime else -1f,
                    waterLoad = scoop?.let { (it.level * 100f).toInt() } ?: -1,
                    landings = flight.landings,
                    touchdownVs = flight.touchdownVs,
                    readyToDrop = readyToDrop,
                    cannonReady = cannonReady,
                    roofHint = missions.landingPad?.hint(flight),
                    roofClearance = missions.landingPad?.clearance?.takeIf { it >= 0 } ?: flight.roofClearance(),
                    partnerHeight = when {
                        traffic.team != null && flight.airTime < 10f && traffic.formationSeconds < 1.5f -> traffic.team?.left?.y?.toInt()
                        flight.airTime < 7f -> traffic.partner?.y?.toInt()
                        else -> null
                    },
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
        if (!hideHud && mapTimer > 0.4f) {
            mapTimer = 0f
            buildMinimap()
        }
    }

    // ------------------------------------------------------------------ mapa

    private var mapTimer = 1f
    private val mapN = (if (world.hasCity) 112 else 84) + (if (fighter) 8 else 0)
    // Mezi dvěma aktualizacemi se stíhačka posune až o 288 m. Podklad má
    // přesah i pro zarovnání na pixel a krátké čekání na pracovní vlákno.
    private val mapMargin = aircraft.maxSpeed * 0.5f + 36f
    /**
     * Poloměr minimapy (m). Větroně vedeme blíž, aby byl čitelný celý obrat v termice. Dál by byla většina mapy
     * prázdná (terén je spočítaný jen asi 4 km kolem letadla); vzdálené cíle ukazují
     * tečky na okraji mapy.
     */
    private val closeRange = if (aircraft == AircraftType.GLIDER) 600f else 1500f
    @Volatile var mapRange = if (aircraft == AircraftType.GLIDER) closeRange else 3000f
        private set
    @Volatile private var mapDirty = false

    /** Přiblíží nebo oddálí minimapu (volá UI vlákno). */
    fun zoomMap() {
        mapRange = if (mapRange > 2000f) closeRange else 3000f
        mapDirty = true
    }
    private val mapUi = Handler(Looper.getMainLooper())
    private val mapUpdates = MapUpdates(world, mapN, chunks.worker, { mapUi.post(it) }, listener::onMinimap)

    private fun buildMinimap() {
        mapUpdates.request(chunks.version, flight.x, flight.z, mapRange + mapMargin)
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
        if (m.arches > 0) parts += "pod obloukem ${m.arches}×"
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

    private fun trafficModel(out: FloatArray, ap: AiPlane) {
        Matrix.setIdentityM(out, 0)
        Matrix.translateM(out, 0, ap.x, ap.y, ap.z)
        Matrix.rotateM(out, 0, -deg(ap.heading), 0f, 1f, 0f)
        Matrix.rotateM(out, 0, deg(ap.pitch), 1f, 0f, 0f)
        Matrix.rotateM(out, 0, -deg(ap.bank), 0f, 0f, 1f)
    }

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
        // Letový model udává sklon trajektorie. Vztlak při nízké rychlosti
        // vyžaduje vyšší úhel náběhu, po dotyku se příď postupně položí.
        Matrix.rotateM(out, 0, deg(f.pitch - lean) + (touchdown?.nose ?: 0f), 1f, 0f, 0f)
        Matrix.rotateM(out, 0, -deg(f.bank + f.flipRoll), 0f, 0f, 1f)
    }

    // ------------------------------------------------------------------ kamera

    private fun updateCamera(dt: Float) {
        val f = flight
        val crashed = f.phase == FlightPhase.CRASHED
        if (vm != lastVm) {
            // po přepnutí pohledu kamera skočí rovnou na místo (nepřelétá přes půl mapy)
            lastVm = vm
            chase.reset()
            rescueCam?.reset()
            camInit = false
            flyInit = false
            bombLookInit = false
            snapFov = true
            precipInit = false
        }
        orbit?.let {
            val angle = it.yaw - f.heading
            val radius = chase.distance * it.distance * (1.85f / aspect).coerceIn(1f, 1.3f)
            val hor = radius * cos(it.pitch)
            camX = f.x + sin(angle) * hor
            camZ = f.z + cos(angle) * hor
            camY = max(f.y + radius * sin(it.pitch), world.surfaceHeight(camX, camZ) + if (aircraft.drone) 0.16f else 2f)
            Matrix.setLookAtM(view, 0, camX, camY, camZ, f.x, f.y, f.z, 0f, 1f, 0f)
            fwdX = -sin(angle)
            fwdZ = -cos(angle)
            setSteep(f.y - camY, hor)
            return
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
            val lx = v4[0]
            val ly = v4[1]
            val lz = v4[2]
            val hl = sqrt(v4[0] * v4[0] + v4[2] * v4[2])
            if (hl > 0.05f) {
                fwdX = v4[0] / hl
                fwdZ = v4[2] / hl
            }
            setSteep(v4[1], hl)
            v4b[0] = 0f; v4b[1] = 1f; v4b[2] = 0f; v4b[3] = 0f
            Matrix.multiplyMV(v4, 0, model, 0, v4b, 0)
            // směr a posun zvlášť: přičtený k poloze by se směr daleko od letiště zaokrouhloval a pohled by se otáčel trhaně
            Matrix.setLookAtM(view, 0, 0f, 0f, 0f, lx, ly, lz, v4[0], v4[1], v4[2])
            Matrix.translateM(view, 0, -camX, -camY, -camZ)
            offX = camX - f.x; offY = camY - f.y; offZ = camZ - f.z
            camInit = true
            return
        }

        val course = f.heading + chase.turnLead(f.bank, f.pitch)
        val hx = sin(course)
        val hz = -cos(course)
        val s = camScale
        var tx: Float
        var ty: Float
        var tz: Float
        var lx: Float
        var ly: Float
        var lz: Float
        if (crashed) {
            val ang = f.heading + PI.toFloat() + crashTime * 0.22f
            val dist = (42f + min(crashTime, 4f) * 7f) * (0.6f + 0.4f * s)
            tx = f.x + sin(ang) * dist
            tz = f.z - cos(ang) * dist
            ty = f.y + 14f + min(crashTime, 4f) * 5f
            lx = f.x; ly = f.y + 4f; lz = f.z
        } else {
            // V loopingu sledujeme nos přes vrchol. Při výkrutu se vnější kamera
            // nepřetáčí s letadlem – divák vidí manévr a udrží horizont.
            val aero = World.smoothstep(0.90f, 1.35f, abs(f.pitch))
            aeroCam += (aero - aeroCam) * (1f - exp(-dt * if (aero > aeroCam) 6f else 3f))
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
            val intro = chase.intro(f)
            chase.update(dt, intro, aeroCam)
            // Stejné místo na obrazovce pro trup i během otáčení kolem stroje.
            // Při nízkém průletu nech v záběru vodu přímo pod křídly.
            val skim = if (aircraft.vertical) 0f else
                (1f - World.smoothstep(3f, 18f, f.y - f.gearHeight)) * (1f - aeroCam) * (1f - chase.focus)
            // Při zvednutí nosu má vrtulník dlouhý ocas těsně pod kamerou.
            val flare = if (aircraft.helicopter) World.smoothstep(-0.04f, 0.12f, f.pitch) * (1f - chase.focus) else 0f
            // Na přiblížení rozhled nad vysokou směrovkou dopravního stroje.
            val runway = when {
                deckView > 0f -> .62f * deckView * (1f - chase.focus)
                f.ditching -> .96f * (1f - chase.focus)
                f.landingFlaps || f.brake -> (1f - chase.focus) * World.smoothstep(0f, 54f, f.speed)
                else -> 0f
            }
            val back = chase.distance * (1.85f / aspect).coerceIn(1f, 1.3f) *
                (1f + skim * 0.38f + flare * 0.22f + runway * 0.16f + .38f * deckView)
            // Nad mraky sklonit pohled k zemi, zachovat ale v záběru obzor i trup.
            val high = World.smoothstep(530f, 1650f, f.y - world.airportHeight) *
                (1f - aeroCam) * (1f - chase.focus)
            // Při nízkém náletu vyhlédnout nad ocas, ať se cíl neschová za trupem.
            val bombing = if (firefighting || aircraft == AircraftType.BOMBER && !freeFlight)
                World.smoothstep(12f, 90f, f.altitudeAgl) * (1f - chase.focus) else 0f
            // Nad obalem vzducholodi ponechat prostor pro piráta, výstřel i předstih.
            val gunnery = if (aircraft.airship && !freeFlight)
                World.smoothstep(4f, 27f, f.altitudeAgl) * (1f - chase.focus) else 0f
            // Nech nad letkou prostor pro bílou stopu a odlet vedoucího stroje.
            val display = if (traffic.team != null)
                (1f - World.smoothstep(18f, 22f, f.airTime)) * (1f - chase.focus) * (1f - aeroCam) *
                    (1f - World.smoothstep(.22f, .8f, abs(f.bank))) else 0f
            val lift = back * (chase.lift - display * .087f + intro * 0.05f - skim * 0.05f + high * 0.16f +
                runway * 0.18f + bombing * .245f + gunnery * .085f)
            tx = f.x - cfx * back + ux * lift
            ty = f.y - cfy * back + uy * lift
            tz = f.z - cfz * back + uz * lift
            // Krátký předstih ve směru kamery udrží ocas v záběru i v prudkém stoupání.
            val ahead = back * (0.43f - 0.36f * skim - 0.18f * high - 0.21f * flare - runway * 0.065f) * (1f - chase.focus)
            val up = back * World.lerp(chase.aim, 0.035f, chase.focus) * (1f - skim - 0.36f * high - 0.60f * flare - runway * 0.62f)
            lx = f.x + cfx * ahead + ux * up
            ly = f.y + cfy * ahead + uy * up
            lz = f.z + cfz * ahead + uz * up
            if (cableway != null && aircraft.helicopter && freeFlight) {
                ly += back * .185f * Cableway.lookUp(f, hx, hz) * (1f - chase.focus)
            }
            if (balloonFlight && !festivalSight && f.phase == FlightPhase.AIRBORNE) {
                ly += back * .21f * BalloonFestival.lookUp(f, hx, hz) * (1f - chase.focus) *
                    (1f - aeroCam) * (1f - World.smoothstep(.22f, .8f, abs(f.bank)))
            }
            // Při shozu ustoupit nad křídlo, aby v záběru zůstal i proud vody pod strojem.
            if (scoop != null && scoop.camera > 0f && f.phase == FlightPhase.AIRBORNE) {
                val w = scoop.camera * (1f - chase.focus) * (1f - aeroCam) *
                    (1f - World.smoothstep(.22f, .90f, abs(f.bank)))
                val height = (f.y - scoop.y).coerceIn(0f, 125f)
                val lag = ((f.x - scoop.x) * hx + (f.z - scoop.z) * hz).coerceIn(0f, 125f)
                val rear = back + height + lag
                val side = rear * .78f
                tx = World.lerp(tx, f.x - hx * rear - hz * side, w)
                ty = World.lerp(ty, f.y + .42f * rear, w)
                tz = World.lerp(tz, f.z - hz * rear + hx * side, w)
                lx = World.lerp(lx, f.x - hx * lag * .45f, w)
                ly = World.lerp(ly, f.y - height * .36f, w)
                lz = World.lerp(lz, f.z - hz * lag * .45f, w)
            }
            if (f.onRiver && response != null) {
                // Záď uvolní výhled na člun. Během dojezdu kamera obletí křídlo.
                val t = f.splashTime
                val phase = World.smoothstep(.45f, 14f, t)
                val w = World.smoothstep(.25f, 4f, t) * (1f - chase.focus)
                val angle = phase * 2.11f
                val rear = cos(angle)
                val side = response.side * sin(angle)
                val span = (back * .86f) * (1f - .15f * phase)
                tx = World.lerp(tx, f.x - span * (hx * rear + hz * side), w)
                ty = World.lerp(ty, f.y + 14f - 4.4f * phase, w)
                tz = World.lerp(tz, f.z - span * (hz * rear - hx * side), w)
                lx = World.lerp(lx, f.x + hx * 2f, w)
                ly = World.lerp(ly, f.y + 1.5f, w)
                lz = World.lerp(lz, f.z + hz * 2f, w)
            }
            rescueCam?.let { rc ->
                rc.update(dt, f, missions.primaryGoal(f), chase.focus, missions.landingPad?.focus, missions.raft?.target)
                val w = rc.blend
                if (w > 0f) {
                    tx = World.lerp(tx, f.x - (hx * rc.rear + hz * rc.side) * rc.back, w)
                    ty = World.lerp(ty, f.y + rc.lift, w)
                    tz = World.lerp(tz, f.z - (hz * rc.rear - hx * rc.side) * rc.back, w)
                    lx = World.lerp(lx, f.x + rc.offsetX, w)
                    ly = World.lerp(ly, f.y - rc.down, w)
                    lz = World.lerp(lz, f.z + rc.offsetZ, w)
                }
            }
        }
        if (!camInit) {
            offX = tx - f.x; offY = ty - f.y; offZ = tz - f.z
            camInit = true
        }
        val k = 1f - exp(-dt * if (crashed) 1.5f else if (aircraft.drone) 11f else 5.5f)
        offX += (tx - f.x - offX) * k
        offY += (ty - f.y - offY) * k
        offZ += (tz - f.z - offZ) * k
        camX = f.x + offX
        camY = f.y + offY
        camZ = f.z + offZ
        if (!crashed && (abs(chase.azimuth) > 0.0001f || abs(chase.elevation) > 0.0001f)) {
            // Otáčet úhel, ne interpolovat dva body – kamera nikdy neprojede trupem.
            val c = cos(chase.azimuth)
            val sn = sin(chase.azimuth)
            val ground = sqrt(offX * offX + offZ * offZ).coerceAtLeast(0.001f)
            val radius = sqrt(ground * ground + offY * offY)
            val angle = (atan2(offY, ground) + chase.elevation).coerceIn(-1.38f, 1.38f)
            val scale = radius * cos(angle) / ground
            camX = f.x + (offX * c + offZ * sn) * scale
            camY = f.y + radius * sin(angle)
            camZ = f.z + (offZ * c - offX * sn) * scale
            val ax = lx - f.x
            val az = lz - f.z
            lx = f.x + ax * c + az * sn
            lz = f.z + az * c - ax * sn
        }
        if (viaduct != null && !crashed && abs(camZ - AlpineRail.Z) < 125f) {
            camY = AlpineRail.cameraY(camX, f.y, camZ, camY)
        }
        if (world.hasCity && !crashed) camY = RiverBridge.cameraY(camX, f.y, camZ, camY)
        val minY = world.surfaceHeight(camX, camZ) + if (aircraft.drone) 0.28f else 2.5f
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
            val lean = 0.37f * (1f - World.smoothstep(1.38f, 2.65f, abs(f.bank)))
            val k2 = lean + (1f - lean) * aeroCam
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
            precipInit = false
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
                if (world.hitObstacleCached(cx, cy, cz, 3f, ObstacleKind.BUILDING) != null) continue
                flyCam[0] = cx; flyCam[1] = cy; flyCam[2] = cz
                placed = true
                break
            }
            if (!placed) {
                // I třetí stanoviště může být uvnitř výškové budovy nebo mostu.
                flyCam[0] = ax
                flyCam[1] = chase.clearHeight(world, ax, ay + 8f * s, az)
                flyCam[2] = az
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
    private fun extractFrustum(m: FloatArray, out: FloatArray = frustum) {
        for (i in 0 until 4) {
            val row = i / 2
            val sign = if (i % 2 == 0) 1f else -1f
            val a = m[3] + sign * m[row]
            val b = m[7] + sign * m[4 + row]
            val c = m[11] + sign * m[8 + row]
            val d = m[15] + sign * m[12 + row]
            val l = sqrt(a * a + b * b + c * c).coerceAtLeast(1e-6f)
            out[i * 4] = a / l
            out[i * 4 + 1] = b / l
            out[i * 4 + 2] = c / l
            out[i * 4 + 3] = d / l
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
        var want = 0f
        for (c in clouds) {
            want = max(want, c.mistAt(camX, camY, camZ))
            if (want >= 1f) break
        }
        // I při rychlém průletu musí náběh proběhnout na pár metrech, výstup může doznívat.
        val rate = if (want > cloudK) 9f + flight.speed * 0.15f else 5f + flight.speed * 0.02f
        cloudK += (want - cloudK) * (1f - exp(-dt * rate))
        if (want == 0f && cloudK < 0.001f) cloudK = 0f
        val sk = sky
        val cr = if (tod == 2) 0.13f else if (tod == 1) 0.86f else 0.93f
        val cg = if (tod == 2) 0.14f else if (tod == 1) 0.76f else 0.94f
        val cb = if (tod == 2) 0.17f else if (tod == 1) 0.74f else 0.96f
        curFog[0] = sk.fog[0] + (cr - sk.fog[0]) * cloudK
        curFog[1] = sk.fog[1] + (cg - sk.fog[1]) * cloudK
        curFog[2] = sk.fog[2] + (cb - sk.fog[2]) * cloudK
        // Městská záře u horizontu se pomalu vytratí cestou z centra i uvnitř mraků.
        if (tod == 2 && world.hasCity) {
            val glow = (1f - cloudK) * (1f - World.smoothstep(2200f, 5300f, world.distToCity(camX, camZ))) *
                (1f - World.smoothstep(600f, 1900f, camY))
            curFog[0] += 0.19f * glow
            curFog[1] += 0.025f * glow
            curFog[2] += 0.045f * glow
        }
        val cloudFar = max(46f, chase.distance * 2.85f)
        // v dešti / sněžení je vidět jen na kratší vzdálenost
        val wk = if (tod != 3) 1f else if (fighter) 0.42f else 0.6f
        curFogEnd = fogEnd * wk + (cloudFar - fogEnd * wk) * cloudK
        curFogStart = fogStart * wk * (1f - cloudK)
    }

    /** Akrobatická stopa kouře – kousek za každých pár metrů letu. */
    private fun updateSmoke(dt: Float) {
        val team = traffic.team
        if (team != null && teamSmoke != null) {
            for (trail in teamSmoke) trail.update(trail.plane, dt, team.smokeOn && trail.plane.active)
        }
        if (aircraft != AircraftType.SPORT) return
        traffic.partner?.let { partnerSmoke?.update(it, dt) }
        for (a in smoke) for (i in 0 until smokeN) a[i * 4 + 3] += dt
        val f = flight
        if (!smokeOn || f.phase != FlightPhase.AIRBORNE) return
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
        val tip = vaporTip ?: return
        for (a in vapor) for (i in 0 until vaporN) a[i * 5 + 3] += dt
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
        // z konců křídel sportovního letadla už táhne barevný kouř, bílá pára by se s ním jen střídala
        if (turnAccel < vaporAccel || smokeOn) {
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

    /** Kouř, oheň, stopy střel, výbuchy i kondenzace jako měkké částice, seřazené odzadu. */
    private fun buildSoft(dt: Float) {
        val pixel = tan(FlightModel.rad(fov) * 0.5f) / target.height * 1.3f
        soft.begin(camX, camY, camZ, pixel, when (quality) { 2 -> 6f; 1 -> 3.5f; else -> 2f }, frustum)
        for (b in combat.blasts) {
            if (!near(b.x, b.y, b.z, 6000f, 90f * b.size)) continue
            val far = near2(b.x, b.y, b.z) > sq(900f * max(1f, b.size))
            effects.blast(b, quality > 0 && !far)
        }
        for (r in combat.rockets) if (near(r.x, r.y, r.z, 5000f)) effects.exhaust(r)
        if (quality > 0) {
            for (r in combat.rockets) effects.trailHead(r.trail, r.x, r.y, r.z)
            for (b in combat.bombs) effects.trailHead(b.trail, b.x, b.y, b.z)
            for (sh in combat.shells) effects.trailHead(sh.trail, sh.x, sh.y, sh.z)
        }
        for (f in combat.fires) {
            if (near(f.x, f.y, f.z, 3000f)) effects.fire(f, time, quality > 0 && near2(f.x, f.y, f.z) < sq(900f))
        }
        for (pf in combat.puffs) if (near(pf.x, pf.y, pf.z, 3500f * rangeK, 30f + pf.length)) effects.puff(pf)
        if (vaporTip != null) for (a in vapor) {
            softTrail(a, 5, vaporN, vaporHead, VAPOR_LIFE, 0.22f * camScale, 1.35f * camScale, 0.62f, WHITE, 0f, 0.2f)
        }
        val jet = aircraft == AircraftType.FIGHTER && flight.phase != FlightPhase.CRASHED && !cockpit
        if (jet || contrailOn || smokeOn) planeModel(model2)
        if (jet) {
            val idle = flight.deckRun && (!flight.onDeck || flight.brake)
            effects.afterburner(model2, flight.speed / aircraft.maxSpeed, time, if (idle) 1f else flight.airBrake)
        }
        if (aircraft.helicopter) effects.downwash(flight, time)
        missions.raft?.let { boat ->
            val g = boat.target
            if (boat.waiting && near(g.x, g.y, g.z, 1700f * rangeK, 8f)) {
                val x = g.x - 1.52f * cos(boat.yaw)
                val z = g.z + 1.52f * sin(boat.yaw)
                val size = (sqrt((x - camX) * (x - camX) + (z - camZ) * (z - camZ)) * .036f).coerceIn(2f, 27f)
                val blink = abs((flight.totalTime % 1.1f) - .55f)
                val lamp = .4f + .6f * (1f - World.smoothstep(.04f, .29f, blink))
                soft.puff(x, g.y + .96f, z, size, SoftBatch.GLOW, 0f, 1f, .039f, .015f, lamp)
                soft.puff(x, g.y + .96f, z, size * .29f, SoftBatch.GLOW, 0f, 1f, .6f, .32f, lamp)
                if (tod > 0 && flight.phase == FlightPhase.AIRBORNE && flight.hoverAssist > 0f) {
                    planeModel(model2)
                    val sx = flight.x + model2[4] * HeliCabin.LIGHT_Y + model2[8] * HeliCabin.LIGHT_Z
                    val sy = flight.y + model2[5] * HeliCabin.LIGHT_Y + model2[9] * HeliCabin.LIGHT_Z
                    val sz = flight.z + model2[6] * HeliCabin.LIGHT_Y + model2[10] * HeliCabin.LIGHT_Z
                    val beam = flight.hoverAssist * World.smoothstep(3f, 14f, sy) *
                        (1f - World.smoothstep(30f, 80f, sy))
                    soft.streak(sx, sy, sz, .20f, .25f * beam, 0f,
                        g.x, g.y, g.z, .23f * sy, .048f * beam, 1f, .66f, .82f, 1f, SoftBatch.SPARK)
                    soft.puff(sx, sy, sz, 1.1f, SoftBatch.GLOW, 0f, .74f, .93f, 1f, .66f * beam)
                }
            }
        }
        wake.draw(soft, quality > 0)
        dolphins?.draw(soft, quality)
        festival?.flames(soft, flight.totalTime)
        floatSpray?.draw(soft, quality)
        response?.draw(soft)
        scoop?.draw(soft, quality)
        touchdown?.draw(soft)
        for (boat in life.boats) {
            if (near(boat.x, World.SEA_LEVEL, boat.z, 900f * rangeK, 45f)) boat.wake.draw(soft, false)
        }
        val lines = contrailSrc
        if (lines != null) for (k in lines.indices) {
            softTrail(
                contrail[k], 5, contrailN, contrailHead, CONTRAIL_LIFE, 0.55f, 5f, 0.7f, WHITE, 0f, 0.4f,
                if (contrailOn) lines[k] else null,
            )
        }
        val smoking = smokeOn && flight.phase == FlightPhase.AIRBORNE
        if (aircraft == AircraftType.SPORT) for (k in 0 until 3) {
            softTrail(
                smoke[k], 4, smokeN, smokeHead, SMOKE_LIFE, 0.45f, 2.7f, 0.9f, smokeColor[k], 0.55f, 0.5f,
                if (smoking) smokeSrc[k] else null,
            )
        }
        val partner = traffic.partner
        if (partnerSmoke != null && partner != null && near(partner.x, partner.y, partner.z, 1700f)) {
            Matrix.setIdentityM(model2, 0)
            softTrail(
                partnerSmoke.points, 4, PartnerSmoke.N, partnerSmoke.head, partnerSmoke.life, 0.6f, 3.1f, 0.94f,
                partnerSmoke.color, 0.57f, 0.5f, partnerSmoke.tip,
            )
        }
        for (jet in traffic.planes) {
            if (jet.type != AircraftType.FIGHTER || !jet.active || !near(jet.x, jet.y, jet.z, 900f, 13f)) continue
            trafficModel(model2, jet)
            effects.afterburner(model2, jet.speed / jet.type.maxSpeed, time)
        }
        val team = traffic.team
        if (team != null && teamSmoke != null) {
            Matrix.setIdentityM(model2, 0)
            for (trail in teamSmoke) {
                if (trail.remaining <= 0f) continue
                softTrail(
                    trail.points, 4, PartnerSmoke.N, trail.head, trail.life, .76f, 4.2f, .92f,
                    trail.color, 0f, .22f, if (team.smokeOn && trail.plane.active) trail.tip else null,
                )
            }
        }
        if (tod == 1 || tod == 2) world.light?.let { light ->
            if (near(light.x, light.lampY, light.z, curFogEnd, 28f)) {
                light.glow(soft, camX, camY, camZ, time, if (tod == 2) 1f else .5f)
            }
        }
        updatePrecip(dt)
        val tug = life.baggage.units[0]
        if (tug.active && tug.state == Agent.NORMAL && near(tug.x, tug.y, tug.z, 390f * zoomK, 4f)) {
            val flash = World.smoothstep(.55f, .99f, cos(time * 9.5f))
            if (flash > .01f) {
                val x = tug.x - .555f * tug.dirZ - .365f * tug.dirX
                val z = tug.z + .555f * tug.dirX - .365f * tug.dirZ
                soft.puff(x, tug.y + 2.16f, z, .84f, SoftBatch.GLOW, 0f, 1f, .44f, .035f, flash)
            }
        }
        soft.finish()
        softMesh.upload(soft)
    }

    /**
     * Stopa uložená v kruhovém poli (x, y, z, stáří[, začátek stopy]): pruh, který se časem
     * rozšiřuje a bledne. S [puffs] > 0 k němu patří i chuchvalce – hustý kouř je vidět i při
     * pohledu podél stopy. Mezi body starými přes [gap] sekund od sebe se nespojuje.
     *
     * Body se ukládají jen párkrát za sekundu a mezera by za letadlem poblikávala. Dokud stopa
     * vzniká, dotáhne se proto od posledního bodu až k místu [src] na letadle (v jeho
     * souřadnicích, matice v [model2]).
     */
    private fun softTrail(
        a: FloatArray, stride: Int, n: Int, head: Int, life: Float, w0: Float, w1: Float, alpha: Float,
        c: FloatArray, puffs: Float, gap: Float, src: FloatArray? = null,
    ) {
        if (src != null) {
            v4b[0] = src[0]; v4b[1] = src[1]; v4b[2] = src[2]; v4b[3] = 1f
            Matrix.multiplyMV(v4, 0, model2, 0, v4b, 0)
        }
        var last = -1
        var lastW = 0f
        var lastAlpha = 0f
        for (k in 0 until n) {
            val i = (head + k) % n
            val o = i * stride
            val age = a[o + 3]
            if (age > life) {
                last = -1
                continue
            }
            val u = age / life
            val w = w0 + (w1 - w0) * sqrt(u)
            val x = a[o]
            val y = a[o + 1]
            val z = a[o + 2]
            val p = last * stride
            val joined = last >= 0 && a[p + 3] - age < gap && (stride < 5 || a[o + 4] < 0.5f)
            val q = (i + 1) % n * stride
            val next = k + 1 < n && age - a[q + 3] < gap && (stride < 5 || a[q + 4] < 0.5f)
            val tip = src != null && k == n - 1 && age < 0.3f
            // oba konce stopy se rozplynou, jinak by končila rovným řezem
            val al = if (joined && (next || tip)) alpha * (1f - u) * (1f - u * 0.5f) else 0f
            // směr stopy v tomhle bodě: od předchozího bodu k následujícímu
            bend[3] = (if (next) a[q] else if (tip) v4[0] else x) - (if (joined) a[p] else x)
            bend[4] = (if (next) a[q + 1] else if (tip) v4[1] else y) - (if (joined) a[p + 1] else y)
            bend[5] = (if (next) a[q + 2] else if (tip) v4[2] else z) - (if (joined) a[p + 2] else z)
            if (joined) {
                val along = last * STREAK_STEP
                soft.streak(
                    a[p], a[p + 1], a[p + 2], lastW, lastAlpha, along,
                    x, y, z, w, al, along + STREAK_STEP, c[0], c[1], c[2], bend = bend,
                )
            }
            if (puffs > 0f && near(x, y, z, 1200f)) {
                soft.puff(x, y, z, w * 1.25f, SoftBatch.SMOKE, Noise.hash01(i, stride, 31), c[0], c[1], c[2], al * puffs)
            }
            System.arraycopy(bend, 3, bend, 0, 3)
            if (tip) {
                val along = i * STREAK_STEP
                bend[3] = v4[0] - x; bend[4] = v4[1] - y; bend[5] = v4[2] - z
                soft.streak(x, y, z, w, al, along, v4[0], v4[1], v4[2], w0 * 0.35f, alpha, along + STREAK_STEP, c[0], c[1], c[2], bend = bend)
            }
            last = i
            lastW = w
            lastAlpha = al
        }
    }

    private val bend = FloatArray(6)

    private fun sq(v: Float) = v * v
    private fun near2(x: Float, y: Float, z: Float) = sq(x - camX) + sq(y - camY) + sq(z - camZ)

    private val winchPose = WinchPose()

    /** Konec lana i zraněný používají stejnou polohu i při visu mimo střed kruhu. */
    private fun buildCablesAndContacts() {
        trailBatch.clear()
        if (flight.soaring != null && (flight.soaring.tow > 0f ||
                (flight.phase == FlightPhase.ROLLING && !flight.brake))) {
            val forward = cos(flight.heading)
            line(trailBatch, flight.x, flight.y - .38f, flight.z - forward * 1.15f,
                0f, world.airportHeight + .8f, if (forward > 0f) -World.START_Z else World.START_Z,
                .037f, .22f, .16f, .09f, .95f)
        }
        if (missions.winchGoal != null && missions.winch > 0f && flight.phase == FlightPhase.AIRBORNE) {
            val top = winchPose.mountY
            val by = winchPose.y + if (missions.winchGoal === missions.raft?.target) 1.39f else 1.6f
            if (top > by) line(trailBatch, winchPose.mountX, top, winchPose.mountZ, winchPose.x, by, winchPose.z, 0.07f, 0.37f, 0.31f, 0.22f, 0.95f)
        }
        val road = world.airportHeight + .13f
        val bus = life.shuttle.bus
        if (bus.active && bus.state == Agent.NORMAL && near(bus.x, bus.y, bus.z, 500f * zoomK, 7f))
            trailBatch.add(busShadow, bus.x, road, bus.z, bus.yaw)
        for (a in life.baggage.units) {
            if (a.active && a.state == Agent.NORMAL && near(a.x, a.y, a.z, 290f * zoomK, 4f))
                trailBatch.add(if (a.variant == 0) tugShadow else cartShadow, a.x, road, a.z, a.yaw)
        }
        trails.upload(trailBatch)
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
        val src = contrailSrc ?: return
        for (a in contrail) for (i in 0 until contrailN) a[i * 5 + 3] += dt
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
        if (rainOnGlass) {
            val pass = glass ?: GlassPass().also { glass = it }
            pass.update(dt, flight.speed, flight.bank, aspect)
        } else glass?.clear()
        val box = 32f
        val boxY = 22f
        if (tod != 3) {
            precipInit = false
            return
        }
        // Po návratu v čase nebo přepnutí na vzdálenou kameru se celý objem přesune.
        // Předchozí kamera se nesmí promítnout do délky šmouh.
        if (!precipInit || abs(camX - prevCamX) > box || abs(camY - prevCamY) > boxY || abs(camZ - prevCamZ) > box) {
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
        // Délka stopy kapky za 1/50 s je pro celý snímek společná.
        val ex = -cvx * 0.02f
        val ey = (-fall - cvy) * 0.02f
        val ez = -cvz * 0.02f
        val longDrop = sqrt(ex * ex + ey * ey + ez * ez) > 0.25f
        val dx = if (longDrop) ex else 0f
        val dy = if (longDrop) ey else -0.25f
        val dz = if (longDrop) ez else 0f
        val maxSnow = .095f
        val halfRain = 0.012f
        if (snowing) precipClip.prepare(frustum, maxSnow * 1.415f) // polovina úhlopříčky
        else precipClip.prepare(frustum, halfRain, dx, dy, dz)
        precipBatch.clear()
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
            // Polohy se aktualizují i za kamerou. Vynecháme jen neviditelnou geometrii.
            if (!precipClip.visible(x, y, z)) continue
            if (snowing) {
                val scale = ((i * 73) and 255) / 255f
                soft.puff(x, y, z, .049f + .046f * scale, SoftBatch.SNOW, scale,
                    .94f, .97f, 1f, .68f + scale * .31f)
            } else {
                line(precipBatch, x, y, z, x + dx, y + dy, z + dz, halfRain, 0.75f, 0.8f, 0.88f, 0.42f)
            }
        }
        if (!snowing) precipMesh.upload(precipBatch)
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

    private fun setQuality(q: Int) {
        quality = q
        val r = (radius - (2 - q)).coerceAtLeast(4)
        chunks.radius = r
        fogEndTarget = (r - 0.8f) * World.CHUNK
        if (far.range == 0f) traffic.setViewDistance(fogEndTarget)
        rangeK = when (q) {
            2 -> 1f
            1 -> 0.8f
            else -> 0.6f
        }
    }

    /** Pro minimapu: cíle misí a k nim cizí letadla (druh 8). */
    private fun mapMarkers(): FloatArray {
        val air = flight.soaring
        val boat = missions.raft
        val goals = when {
            nightRescue && boat != null && boat.waiting -> boat.target.let {
                floatArrayOf(it.x, it.z, GoalKind.PICKUP.ordinal.toFloat())
            }
            scoop != null && scoop.burning -> floatArrayOf(scoop.fireX, scoop.fireZ, 9f)
            air != null && air.tow <= 0f && flight.phase == FlightPhase.AIRBORNE &&
                air.distance.isFinite() && flight.altitudeAgl > 30f && flight.y < 3650f ->
                floatArrayOf(air.centreX, air.centreZ, 10f)
            else -> missions.markers()
        }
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
        if (f.phase != FlightPhase.AIRBORNE || f.airTime < 2f) return false
        if (aircraft.vertical && !(aircraft.drone && world.map == MapType.MOUNTAINS)) return false
        val horizon = when (aircraft) {
            AircraftType.DRONE -> 2.45f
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
            val clearance = f.y + f.verticalSpeed * t - f.gearHeight - world.surfaceHeight(px, pz)
            if (clearance < 2f) {
                if (f.ditching && world.isWater(px, pz)) continue
                // mírný sestup na dráhu je přistání, ne nebezpečí
                if (world.onRunway(px, pz) && f.verticalSpeed > -6f) return false
                if (f.deckRun && world.onCarrier(px, pz) && f.verticalSpeed > -5.7f) return false
                return (agl - clearance) / t > 5f
            }
        }
        return false
    }

    private fun buildBatch() {
        batch.clear()
        response?.append(batch)
        festival?.append(batch, flight, camX, camY, camZ, zoomK, ::near)
        val course = missions.slalom
        if (course != null && pylons != null && abs(camX - WaterSlalom.AXIS) < 1800f) {
            for (i in 0 until WaterSlalom.COUNT) {
                val x = WaterSlalom.x(i)
                val z = WaterSlalom.z(i)
                if (near(x, 15f, z, 1720f, 53f))
                    batch.add(pylons[i and 1], x, World.SEA_LEVEL, z, 0f, course.bend(i, flight.totalTime))
            }
        }
        val airfieldTime = flight.totalTime + crashTime
        val air = flight.soaring
        if (air != null && air.distance < 700f && flight.altitudeAgl > 55f && flight.y < 3650f &&
            near(air.centreX, flight.y + 17f, air.centreZ, 650f * zoomK, 78f)) {
            ThermalBirds.add(batch, air.centreX, flight.y, air.centreZ, flight.totalTime)
        }
        for (side in -1..1 step 2) {
            if (near(side * WindSock.X, world.airportHeight + WindSock.HEIGHT, side * WindSock.Z,
                    1600f * zoomK, 8f)) {
                windSock.append(batch, world.airportHeight, side, airfieldTime)
            }
        }
        val bus = life.shuttle.bus
        if (bus.active && near(bus.x, bus.y, bus.z, 900f * zoomK, 7f)) {
            batch.add(carT[bus.variant], bus.x, bus.y, bus.z, bus.yaw, bus.pitch, bus.roll)
        }
        for (a in life.baggage.units) {
            if (a.active && near(a.x, a.y, a.z, 610f * zoomK, 3.5f))
                batch.add(baggageT[a.variant], a.x, a.y, a.z, a.yaw, a.pitch, a.roll)
        }
        if (pennants != null && !cockpit && (flight.phase != FlightPhase.CRASHED || crashTime < .12f)) {
            pennants.append(batch, flight)
        }
        if (viaduct != null) {
            val x = AlpineRail.trainX(flight.totalTime)
            if (near(x, AlpineRail.TRACK, AlpineRail.Z, 1950f * rangeK, 45f)) {
                batch.add(AlpineTrain.mesh, x, AlpineRail.TRACK, AlpineRail.Z, 0f)
            }
            val red = Cableway.redX(flight.totalTime)
            for (s in -1..1 step 2) {
                val cx = if (s < 0) red else 2f * Cableway.MID - red
                val cy = Cableway.height(cx)
                val cz = Cableway.Z + s * Cableway.OFFSET
                if (near(cx, cy - 3f, cz, 1500f * rangeK * zoomK, 6f)) {
                    batch.add(if (s < 0) CableMesh.red else CableMesh.yellow, cx, cy, cz, 0f)
                }
            }
        }
        if (world.hasCity) Avenues.append(batch, camX, camY, camZ, rangeK) { x, z, range ->
            near(x, World.CITY_HEIGHT + 4f, z, range, 5f)
        }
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
        if (dolphins != null && near(Islands.LANE_X, 1f, Islands.LIGHT_Z, 700f, 64f)) dolphins.append(batch)
        for (b in life.boats) {
            if (near(b.x, World.SEA_LEVEL, b.z, 1500f * rangeK)) {
                batch.add(boatT[if (b.sail) 1 else 0], b.x, World.SEA_LEVEL + sin(b.bob * 1.3f) * 0.08f, b.z,
                    -b.heading, 0f, sin(b.bob) * 0.05f)
            }
        }
        for (t in turbines) {
            if (!near(t.x, t.y + t.hubHeight, t.z, 3500f, 45f)) continue
            TurbineRotor.addTo(batch, bladesT, t, airfieldTime)
        }
        missions.raft?.let { boat ->
            val g = boat.target
            if (near(g.x, g.y, g.z, 1700f * rangeK, 5f)) {
                batch.add(RescueRaft.mesh, g.x, g.y - .25f, g.z, boat.yaw)
                if (boat.waiting) {
                    if (missions.winchGoal === g && missions.winch > 0f) {
                        batch.add(RescueRaft.survivor, winchPose.x, winchPose.y, winchPose.z, boat.yaw)
                    } else batch.add(RescueRaft.survivor, g.x, g.y, g.z, boat.yaw)
                }
            }
        }
        // cíle misí
        for (g in missions.goals) {
            if (g === missions.raft?.target) continue
            if (g.dead || !near(g.x, g.y, g.z, 6000f, 60f)) continue
            when (g.kind) {
                GoalKind.GROUND_TARGET -> {
                    val yaw = if (g.vx != 0f || g.vz != 0f) Rot.yawFor(g.vx, g.vz) else g.x * 0.01f
                    batch.add(targetT.getValue(g.style), g.x, g.y, g.z, yaw)
                }
                GoalKind.AIR_TARGET -> if (g.style == TargetStyle.PIRATE) {
                    batch.add(pirateT, g.x, g.y, g.z, Rot.yawFor(g.vx, g.vz), 0f, sin(g.age * 0.6f) * 0.03f, 0.58f)
                } else {
                    batch.add(targetT.getValue(TargetStyle.BALLOON), g.x, g.y - 2f, g.z, g.age * 0.2f)
                }
                GoalKind.GEAR -> batch.add(gearT, g.x, g.y, g.z, time * 1.6f + g.order * 0.5f)
                GoalKind.PICKUP, GoalKind.DROPOFF -> {
                    if (g.kind == GoalKind.DROPOFF) batch.add(helipadT, g.x, g.y + 0.15f, g.z, 0f)
                    if (missions.winchGoal === g && missions.winch > 0f) {
                        batch.add(rescueeT, winchPose.x, winchPose.y, winchPose.z, time * 0.8f)
                    } else if (g.kind == GoalKind.PICKUP) batch.add(rescueeT, g.x, g.y, g.z, time * 0.8f)
                }
                else -> Unit
            }
        }

        // letící střely
        for (r in combat.rockets) {
            val v = sqrt(r.vx * r.vx + r.vy * r.vy + r.vz * r.vz).coerceAtLeast(1f)
            batch.add(rocketT, r.x, r.y, r.z, Rot.yawFor(r.vx, r.vz), kotlin.math.asin((r.vy / v).coerceIn(-1f, 1f)))
        }
        for (sh in combat.shells) batch.add(shellT, sh.x, sh.y, sh.z, 0f, 0f, 0f, 1.6f)
        for (bm in combat.bombs) {
            val v = sqrt(bm.vx * bm.vx + bm.vy * bm.vy + bm.vz * bm.vz).coerceAtLeast(1f)
            batch.add(bombT, bm.x, bm.y, bm.z, Rot.yawFor(bm.vx, bm.vz), kotlin.math.asin((bm.vy / v).coerceIn(-1f, 1f)), 0f, 2.2f)
        }
        carrierRig?.append(batch, flight, gearExtension)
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
        setAloft(p)
        // z výšky a v dešti splyne město s oparem celé, vzdálená silueta se tam taky nekreslí
        val towers = if (world.hasCity && tod != 3) 1f - World.smoothstep(70f, 245f, camY - horizon) else 0f
        p.set("uCityHaze", Shaders.HAZE_BLUE * towers * (1f - cloudK))
        val f = flight
        if (tod > 0 && f.phase != FlightPhase.CRASHED) {
            // přistávací světlo míří kousek pod osu letadla
            planeModel(model2)
            v4b[0] = 0f
            v4b[1] = if (aircraft.helicopter) HeliCabin.LIGHT_Y else -.5f
            v4b[2] = if (aircraft.helicopter) HeliCabin.LIGHT_Z else -3f * camScale
            v4b[3] = 1f
            Matrix.multiplyMV(v4, 0, model2, 0, v4b, 0)
            spot[0] = v4[0]; spot[1] = v4[1]; spot[2] = v4[2]; spot[3] = if (tod == 2) 1.8f else 0.9f
            v4b[0] = 0f; v4b[1] = -0.22f; v4b[2] = -1f; v4b[3] = 0f
            Matrix.multiplyMV(v4, 0, model2, 0, v4b, 0)
            val l2 = sqrt(v4[0] * v4[0] + v4[1] * v4[1] + v4[2] * v4[2])
            spot[4] = v4[0] / l2; spot[5] = v4[1] / l2; spot[6] = v4[2] / l2
            // Při přiblížení přebírá pátrací světlomet záchranář pod trupem.
            val rescue = missions.raft
            if (rescue != null && rescue.waiting) {
                val g = rescue.target
                val dx = g.x - spot[0]
                val dy = g.y - spot[1]
                val dz = g.z - spot[2]
                val d = sqrt(dx*dx + dy*dy + dz*dz).coerceAtLeast(.1f)
                val aim = (1f - World.smoothstep(130f, 240f, d)) * World.smoothstep(2f, 12f, -dy)
                if (aim > 0f) {
                    val ax = World.lerp(spot[4], dx / d, aim)
                    val ay = World.lerp(spot[5], dy / d, aim)
                    val az = World.lerp(spot[6], dz / d, aim)
                    val length = sqrt(ax*ax + ay*ay + az*az).coerceAtLeast(.001f)
                    spot[4] = ax / length; spot[5] = ay / length; spot[6] = az / length
                    spot[3] += .8f * aim
                }
            }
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

    /**
     * Barva, do které blednou stěny a hory nad obzorem: obloha za nimi. V noci a v dešti ne –
     * světlejší silueta tam prozradí překážku dřív.
     */
    private fun setAloft(p: GlProgram) {
        val z = sky.zenith
        val s = sky.skyColor
        p.set("uAloft", (z[0] + s[0]) * 0.5f, (z[1] + s[1]) * 0.5f, (z[2] + s[2]) * 0.5f, if (tod < 2) 1f - cloudK else 0f)
    }

    /** Z hloubky v pohledu a ohniska v pixelech. Rozlišení telefonu i zoom přímo ovlivní přepnutí. */
    private fun distant(detail: TrafficDetail): Boolean {
        val depth = (camX - model[12]) * view[2] + (camY - model[13]) * view[6] + (camZ - model[14]) * view[10]
        return detail.distant(depth, .5f * screenHeight * proj[5])
    }

    private fun drawParked(p: GlProgram) {
        // Mapa stínů krajiny má přibližně pixel na metr. Detail blízkého hráčova stroje řeší vlastní mapa.
        val shade = p !== worldProg
        fun visible(x: Float, y: Float, z: Float, range: Float, r: Float) = if (shade)
            boxVisible(lightFrustum, x - r, y - r, z - r, x + r, y + r, z + r)
        else near(x, y, z, range, r)
        val seen = min(curFogEnd, 4000f)
        if (carrier != null && abs(camX - Carrier.X) < 1600f && abs(camZ - Carrier.Z) < 1800f) {
            val fighter = AircraftType.FIGHTER
            for (i in 0..1) {
                val z = Carrier.PARK_Z + i * Carrier.PARK_STEP
                if (!visible(Carrier.PARK_X, Carrier.DECK, z, 1600f, 16f)) continue
                Matrix.setIdentityM(model, 0)
                Matrix.translateM(model, 0, Carrier.PARK_X, Carrier.DECK + fighter.gearHeight, z)
                fleet.getValue(fighter).drawOther(p, model, 0f, true, shade || distant(deckDetail[i]))
            }
        }
        if (abs(camX) > seen + 300f || abs(camZ) > seen + 1000f) return
        for ((i, pa) in world.parkedAircraft.withIndex()) {
            if (world.parkedDestroyed[i]) continue
            if (!visible(pa.x, world.airportHeight, pa.z, seen, 50f)) continue
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, pa.x, world.airportHeight + pa.type.gearHeight, pa.z)
            Matrix.rotateM(model, 0, deg(pa.yaw), 0f, 1f, 0f)
            fleet.getValue(pa.type).drawOther(p, model, 0f, true, shade || distant(parkedDetail[i]))
        }
    }

    /** Přiblížený filmový záběr ukazuje dálku zblízka – detail i stromy dál. */
    private val zoomK: Float get() = (52f / fov).coerceIn(1f, 4f)

    // Při roztáčení vrtulníku ještě rozeznáváme jednotlivé listy.
    private var rotorBlur = 0f
    private val blurRotors get() = rotorBlur > 0f

    private fun renderShadows() {
        val f = flight
        shadows.render(screenWidth, screenHeight, sky.dir, camX, camY, camZ, chunks.version,
            quality > 0 && tod != 3, f.phase != FlightPhase.CRASHED,
            drawLand = { p, vp ->
                extractFrustum(vp, lightFrustum)
                p.setMatrix("uModel", identity)
                chunks.drawTerrain(camX, camZ, lightFrustum, fineTerrain * rangeK * zoomK, 1600f)
                chunks.drawObjects(camX, camZ, lightFrustum, 1600f, 1600f)
                drawLandmarks(1600f)
                if (abs(camX) < 2800f && abs(camZ) < 4300f) airport.draw()
                drawParked(p)
            },
            drawCraft = { p ->
                bodyModel(model, droneLean(), f.x, f.y, f.z)
                player.draw(p, model, f.propeller, gearExtension, wingPose, f.airBrake, blurRotors)
            })
    }

    private fun drawLandmarks(range: Float) {
        if (carrier != null && abs(camX - Carrier.X) < range + 45f &&
            abs(camZ - Carrier.Z) < range + Carrier.HALF) carrier?.draw()
        world.light?.let { light ->
            if (abs(camX - light.x) <= range + 25f && abs(camZ - light.z) <= range + 25f) lighthouse?.draw()
        }
        if (viaduct != null && abs(camZ - AlpineRail.Z) < range &&
            camX >= AlpineRail.WEST - range && camX <= AlpineRail.EAST + range) viaduct?.draw()
        if (cableway != null && abs(camZ - Cableway.Z) < range + 12f &&
            camX >= Cableway.WEST - range - 12f && camX <= Cableway.EAST + range + 12f) cableway?.draw()
        for (i in bridges.indices) {
            val bridge = RiverBridge.all[i]
            if (abs(camZ - bridge.z) < range && abs(camX - bridge.x) < range + RiverBridge.HALF_LENGTH) {
                bridges[i].draw()
            }
        }
    }

    private fun renderCoast(): Float {
        val mirror = coast ?: return 0f
        val strength = mirror.begin(viewProj, sky, camX, camY, camZ)
        if (strength <= 0f) return 0f
        extractFrustum(mirror.matrix, mirror.frustum)
        chunks.drawTerrain(camX, camZ, mirror.frustum, 0f, CoastReflection.RANGE)
        chunks.drawObjects(camX, camZ, mirror.frustum, 560f, CoastReflection.RANGE)
        drawLandmarks(CoastReflection.RANGE)
        dynamic.draw()
        mirror.end(screenWidth, screenHeight)
        return strength
    }

    private fun render() {
        rotorBlur = when {
            !player.canBlur -> 0f
            aircraft.helicopter -> World.smoothstep(.32f, .75f, flight.rotorSpin)
            aircraft.drone -> World.smoothstep(.12f, .38f, flight.rotorSpin)
            else -> 1f
        }
        renderShadows()
        Matrix.multiplyMM(viewProj, 0, proj, 0, view, 0)
        val reflection = renderCoast()
        target.bind()
        val sk = sky
        val fog = curFog
        GLES30.glClearColor(fog[0], fog[1], fog[2], 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // obloha
        System.arraycopy(view, 0, viewRot, 0, 16)
        viewRot[12] = 0f; viewRot[13] = 0f; viewRot[14] = 0f
        Matrix.multiplyMM(skyVP, 0, proj, 0, viewRot, 0)
        val deepMist = cloudK >= .995f
        if (!deepMist) Matrix.invertM(invSky, 0, skyVP, 0)

        // svět
        val p = worldProg
        p.use()
        p.setMatrix("uViewProj", viewProj)
        p.setMatrix("uModel", identity)
        p.set("uCamPos", camX, camY, camZ)
        setLighting(p)
        val dx = camX - flight.x
        val dy = camY - flight.y
        val dz = camZ - flight.z
        val craftDistance = sqrt(dx * dx + dy * dy + dz * dz)
        shadows.bind(p, craftDistance)
        p.set("uWeather", tod)
        p.set("uAlpine", if (snowing) 1f else 0f)
        p.set("uIslands", if (world.map == MapType.ISLANDS) 1f else 0f)
        p.set("uCoast", if (reflection > 0f) CoastReflection.UNIT else 0)
        p.set("uMirror", 1f / target.width, 1f / target.height, reflection)
        p.set("uCanyon", if (world.map == MapType.CANYONS) 1f else 0f)
        p.set("uCraftOrigin", flight.x, flight.y, flight.z)
        p.set("uWorldOffset", 0f, 0f, 0f)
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
        p.set("uMode", Shaders.MODE_TERRAIN)
        chunks.drawTerrain(camX, camZ, frustum, fineTerrain * rangeK * zoomK, maxDist)
        far.drawTerrain(camX, camZ, frustum, maxDist)

        p.set("uMode", Shaders.MODE_OBJECTS)
        chunks.drawObjects(camX, camZ, frustum, 2300f * rangeK * zoomK, maxDist)
        far.drawTowers(camX, camZ, frustum, maxDist)
        drawLandmarks(maxDist)
        if (abs(camX) < maxDist + 400f && abs(camZ) < maxDist + 1900f) airport.draw()
        water?.let {
            p.set("uMode", Shaders.MODE_WATER)
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, camX, World.SEA_LEVEL, camZ)
            p.setMatrix("uModel", model)
            it.draw()
        }

        // odstavená letadla, auta, lidé, ptáci, lodě
        p.set("uMode", Shaders.MODE_PLANE)
        drawParked(p)
        // cizí letadla na obloze
        for ((i, ap) in traffic.planes.withIndex()) {
            if (!ap.active || !near(ap.x, ap.y, ap.z, curFogEnd + 40f, 40f)) continue
            val mesh = fleet[ap.type] ?: continue
            trafficModel(model, ap)
            mesh.drawOther(p, model, ap.propeller, false, distant(trafficDetail[i]))
        }
        p.setMatrix("uModel", identity)
        dynamic.draw()

        val f = flight
        val crashed = f.phase == FlightPhase.CRASHED
        val inCockpit = cockpit && !crashed
        val showBody = !inCockpit && (!crashed || crashTime < 0.12f)
        if (showBody) {
            // vlastní letadlo v souřadnicích kolem kamery (malá čísla) – daleko od letiště
            // by se jinak kvůli přesnosti čísel třáslo
            bodyModel(model, droneLean(), camX, camY, camZ)
            p.setMatrix("uViewProj", skyVP)
            p.set("uCamPos", 0f, 0f, 0f)
            p.set("uSpot", 0f, 0f, 0f, 0f)
            p.set("uWorldOffset", camX, camY, camZ)
            p.set("uCraftOrigin", f.x - camX, f.y - camY, f.z - camZ)
            player.draw(p, model, f.propeller, gearExtension, wingPose, f.airBrake, blurRotors)
            p.set("uWorldOffset", 0f, 0f, 0f)
            p.set("uCraftOrigin", f.x, f.y, f.z)
            p.setMatrix("uViewProj", viewProj)
            p.set("uCamPos", camX, camY, camZ)
            applySpot(p)
        }

        GLES30.glDepthMask(false)
        // V hustém oblaku už pozadí vyplnil glClear barvou mlhy.
        if (!deepMist) {
            // Až po neprůhledné geometrii: vrcholy oblohy leží v hloubce 1, takže
            // GL_LEQUAL vynechá výpočet mraků tam, kde už je terén nebo letadlo.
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
            skyProg.set("uTime", time)
            skyProg.set("uWeather", tod)
            skyProg.set("uAlpine", if (snowing) 1f else 0f)
            skyProg.set("uCamPos", camX, camY, camZ)
            GLES30.glBindVertexArray(skyVao)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
            backdrop.draw(skyVP, camX, camY, camZ, curFogEnd, fogEnd, camY - horizon,
                sk.dir, fog, sk.zenith, sk.skyColor, sk.light,
                if (tod == 3) 0f else 1f - cloudK)
            p.use()
        }
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        if (!deepMist) {
            // V dálce prosvítá skutečná obloha včetně záře a vysokých mraků.
            // Hloubka dál chrání přístroje, světla a kouř za blízkým mrakem.
            p.setMatrix("uModel", identity)
            GLES30.glDepthMask(true)
            if (cloudK == 0f) GLES30.glEnable(GLES30.GL_CULL_FACE)
            p.set("uMode", Shaders.MODE_CLOUD)
            p.set("uCloudMix", cloudK)
            val cloudDepth = if (vm == 0 && orbit == null && flight.phase != FlightPhase.CRASHED) {
                val behind = craftDistance + chase.distance * 0.85f
                // Mez v normalizované hloubce podle stejné projekce jako letadlo.
                -proj[10] + proj[14] / behind
            } else 0f
            p.set("uCloudDepth", cloudDepth)
            val range = max(Shaders.CLOUD_MIN_RANGE, curFogEnd) * Shaders.CLOUD_EDGE
            chunks.drawClouds(camX, camY, camZ, frustum, range)
            far.drawClouds(camX, camY, camZ, frustum, range)
            if (cloudK == 0f) GLES30.glDisable(GLES30.GL_CULL_FACE)
            GLES30.glDepthMask(false)
        }

        // Průsvitné listy až po obloze. Model je stále ve stejné soustavě jako trup.
        p.set("uMode", Shaders.MODE_DECAL)
        if (showBody && blurRotors) {
            p.setMatrix("uViewProj", skyVP)
            p.set("uCamPos", 0f, 0f, 0f)
            player.drawBlur(p, model, f.propeller, rotorBlur)
            p.set("uCamPos", camX, camY, camZ)
            p.setMatrix("uViewProj", viewProj)
        }

        // ohořelá zem po výbuších
        p.setMatrix("uModel", identity)
        GLES30.glEnable(GLES30.GL_POLYGON_OFFSET_FILL)
        GLES30.glPolygonOffset(-2f, -4f)
        decals.draw()
        GLES30.glDisable(GLES30.GL_POLYGON_OFFSET_FILL)

        // kondenzace z konců křídel a ve výšce (stejný průhledný režim jako spálená zem), déšť / sníh
        trails.draw()
        if (rain) precipMesh.draw()

        // zvuková bariéra: kužel páry kolem stíhačky, rychle zmizí
        if (fighter && sonicTime < SONIC_LIFE && !crashed && !inCockpit) {
            val k = sonicTime / SONIC_LIFE
            val sc = 0.86f + 0.18f * World.smoothstep(0f, 0.3f, k) + 0.12f * k
            val opacity = 0.79f * World.smoothstep(0f, 0.075f, k) * (1f - World.smoothstep(0.22f, 1f, k))
            bodyModel(model, 0f, camX, camY, camZ)
            Matrix.translateM(model, 0, 0f, 0f, -0.35f + 1.15f * k)
            Matrix.scaleM(model, 0, sc, sc, sc)
            p.setMatrix("uViewProj", skyVP)
            p.set("uCamPos", 0f, 0f, 0f)
            p.setMatrix("uModel", model)
            p.set("uMode", Shaders.MODE_EFFECT)
            p.set("uTint", k, 1f, 1f, opacity)
            coneMesh.draw()
            p.setMatrix("uViewProj", viewProj)
            p.set("uCamPos", camX, camY, camZ)
            p.setMatrix("uModel", identity)
        }

        // stín pod letadlem
        val agl = f.altitudeAgl
        if (!crashed && agl < 220f) {
            // vržený stín dosáhne jen pár metrů, výš ho vystřídá skvrna přímo pod letadlem – podle ní se odhaduje výška
            val reach = (agl + f.gearHeight) / sk.dir[1] / (2f * chase.distance * CRAFT_SHADOW)
            val blob = if (shadows.craftOn) World.smoothstep(0.58f, 0.97f, reach) else 1f
            shadowModel(f.x, f.z, f.heading)
            p.setMatrix("uModel", model)
            p.set("uMode", Shaders.MODE_SHADOW)
            p.set("uTint", 0f, 0f, 0f, blob * 0.38f * (1f - agl / 220f) * when (tod) { 2 -> 0.35f; 1 -> 0.7f; 3 -> 0.45f; else -> 1f })
            GLES30.glEnable(GLES30.GL_POLYGON_OFFSET_FILL)
            GLES30.glPolygonOffset(-2f, -4f)
            shadow.draw()
            GLES30.glDisable(GLES30.GL_POLYGON_OFFSET_FILL)
        }

        if (!freeFlight && orbit == null) drawGoals(p)
        drawSoft()
        if (rainOnGlass) {
            glass?.draw()
            p.use()
        }

        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)

        drawPapi(p)
        drawStrobes(p)
        if (orbit != null) {
            GLES30.glBindVertexArray(0)
            return
        }
        // Zaměřovač a značky před kabinou: co je za palubní deskou, to deska zakryje
        // (a k takovému cíli pak vede šipka).
        if (!hideHud && weapon != Weapon.NONE && !crashed && !flight.deckRun) drawReticle(p)
        if (!freeFlight && !crashed) drawMarkers(p)
        if (inCockpit) drawCockpit(p)
        if (!freeFlight && !crashed) drawGoalArrow(p)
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
            // Mimo letový koridor se světla nemají vznášet nad obzorem za hranou vykreslené dráhy.
            if (freeFlight && (before > curFogEnd || abs(f.x) > before * 0.18f)) continue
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
        v4b[0] = g.x
        v4b[1] = if (g.kind == GoalKind.GATE || g.kind == GoalKind.RING) g.y else markerY(g)
        v4b[2] = g.z
        v4b[3] = 1f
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
            // z kabiny ho může zakrývat i palubní deska
            val behindPanel = cockpit && !aircraft.drone && ny < cabin.top / TAN_CABIN
            if (abs(nx) < 0.92f && abs(ny) < 0.88f && !underHud && !behindPanel) return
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

    /** Výška značky nad cílem. Šipka při letu bránou nebo kruhem sleduje přímo otvor. */
    private fun markerY(g: Goal): Float = when (g.kind) {
        GoalKind.THERMAL -> g.y
        GoalKind.GEAR -> g.y + 12f
        GoalKind.GATE -> g.y + g.radius * 2.2f
        GoalKind.RING -> g.y + g.radius * 1.6f
        GoalKind.GROUND_TARGET -> g.y + if (g.style == TargetStyle.BUOY) 25f else g.radius * 2f + 14f
        GoalKind.AIR_TARGET -> if (g.style == TargetStyle.BALLOON) g.y else g.y + 22f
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
            GoalKind.THERMAL -> p.set("uTint", .38f, 1f, .82f, alpha)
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

    /** Pohled z kabiny: vlastní letadlo a palubní deska ve zvláštním průchodu s blízkou ořezovou rovinou. */
    private fun drawCockpit(p: GlProgram) {
        if (aircraft.drone) return
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        // Vše v souřadnicích letadla: daleko od počátku světa by velká čísla
        // způsobila chvění a problikávání budíků.
        Matrix.setLookAtM(localView, 0, eye[0], eye[1], eye[2], eye[0], eye[1], eye[2] - 1f, 0f, 1f, 0f)
        Matrix.multiplyMM(cabinVP, 0, projNear, 0, localView, 0)
        p.setMatrix("uViewProj", cabinVP)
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
        p.set("uShadows", 0f, 0f)
        player.draw(p, model, f.propeller, gearExtension, wingPose, blur = blurRotors)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        if (blurRotors) {
            GLES30.glDepthMask(false)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            p.set("uMode", Shaders.MODE_DECAL)
            p.set("uTint", 1f, 1f, 1f, 1f)
            player.drawBlur(p, model, f.propeller, rotorBlur)
            p.set("uMode", Shaders.MODE_PLANE)
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glDepthMask(true)
        }
        p.setMatrix("uModel", identity)
        // Palubní deska je před nosem letadla i v kabinách s odlišným měřítkem.
        GLES30.glDepthRangef(0f, 0.75f)
        cockpitMesh.draw()
        instruments.upload(cabin.instruments(f, displayBank(), displayPitch()))
        instruments.draw()
        GLES30.glDepthRangef(0f, 1f)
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
                    if (g.preview) p.set("uTint", 0.4f, 0.9f, 1f, 0.4f) else {
                        val aim = CourseLine.aim(g, flight)
                        p.set("uTint", 1f - 0.81f * aim, 0.8f + 0.2f * aim, 0.15f + 0.43f * aim, 0.94f)
                    }
                }
                GoalKind.PICKUP, GoalKind.DROPOFF -> {
                    flatRingModel(g.x, g.y + 0.6f, g.z, g.radius * pulse)
                    if (g.kind == GoalKind.PICKUP) p.set("uTint", 0.3f, 1f, 0.4f, 0.85f) else p.set("uTint", 0.35f, 0.65f, 1f, 0.85f)
                }
                GoalKind.GATE -> {
                    ringModel(g, 1f)
                    if (g.preview) p.set("uTint", 0.3f, 0.9f, 1f, 0.5f) else {
                        val aim = CourseLine.aim(g, flight)
                        p.set("uTint", 1f - 0.81f * aim, 0.25f + 0.75f * aim, 0.85f - 0.27f * aim, 0.87f + 0.1f * sin(time * 8f))
                    }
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
        // značky za dalekou ořezovou rovinou se přisunou ke kameře (na obrazovce vypadají stejně)
        val far = fogEnd * 0.9f
        for (g in missions.goals) {
            if (g.dead || g.preview) continue
            if (g.kind == GoalKind.GEAR && g !== missions.nextGear) continue
            // U piráta v dostřelu ukazují rohy budoucí polohu, ne střed dnešního modelu.
            val lead = cannonSight?.takeIf { it.target === g }
            val dx = (lead?.leadX ?: g.x) - camX
            val dy = (if (lead != null) g.y else markerY(g)) - camY
            val dz = (lead?.leadZ ?: g.z) - camZ
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d < 40f) continue
            val k = if (d > far) far / d else 1f
            val balloon = fighter && g.kind == GoalKind.AIR_TARGET && g.style == TargetStyle.BALLOON
            val s = when {
                lead != null -> max(13f, d * 0.021f) * k
                balloon -> max(10.3f, d * 0.021f) * k
                else -> d * k * 0.017f
            }
            Matrix.setIdentityM(model, 0)
            model[0] = view[0] * s; model[1] = view[4] * s; model[2] = view[8] * s
            model[4] = view[1] * s; model[5] = view[5] * s; model[6] = view[9] * s
            model[8] = view[2] * s; model[9] = view[6] * s; model[10] = view[10] * s
            model[12] = camX + dx * k; model[13] = camY + dy * k; model[14] = camZ + dz * k
            p.setMatrix("uModel", model)
            if (balloon || lead != null) {
                val aligned = if (lead != null) cannonReady else combat.aligned(flight, g)
                if (aligned) p.set("uTint", 0.23f, 1f, 0.57f, 0.98f)
                else p.set("uTint", 1f, 0.57f, 0.12f, 0.92f)
                brackets.draw()
                continue
            }
            val framing = rescueCam?.blend ?: 0f
            if (framing < 0.85f) {
                goalTint(p, g.kind, 0.88f * (1f - World.smoothstep(0.24f, 0.85f, framing)))
                diamondMesh.draw()
            }
        }
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    /** Průhledný zelený zaměřovač v místě, kam míří nos (a kam poletí rakety). */
    private fun drawReticle(p: GlProgram) {
        // Na vyhlídkovém letu mezi balóny se zaměřovač objeví až s prvním výstřelem.
        if (balloonFlight && !festivalSight) return
        val f = flight
        Matrix.multiplyMM(viewProj, 0, proj, 0, view, 0)
        p.setMatrix("uViewProj", viewProj)
        p.set("uCamPos", camX, camY, camZ)
        Matrix.setIdentityM(model, 0)
        if (weapon == Weapon.CANNON) {
            val impact = checkNotNull(cannonSight).aim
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
            val s = sqrt(dx * dx + dy * dy + dz * dz) * 0.031f
            // billboard natočený ke kameře (pravá a horní osa z pohledové matice)
            model[0] = view[0] * s; model[1] = view[4] * s; model[2] = view[8] * s
            model[4] = view[1] * s; model[5] = view[5] * s; model[6] = view[9] * s
            model[8] = view[2] * s; model[9] = view[6] * s; model[10] = view[10] * s
            model[12] = ax; model[13] = ay; model[14] = az
        }
        p.setMatrix("uModel", model)
        // bez mlhy – zaměřovač musí být vidět i na dálku a v oparu
        p.set("uMode", Shaders.MODE_GLOW)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        // tmavý obrys pod světlými čarami – samotná zelená na sněhu a v mlze zanikala
        p.set("uTint", 0f, 0.09f, 0.05f, 0.5f)
        reticleEdge.draw()
        when {
            readyToDrop || cannonReady -> p.set("uTint", 0.26f, 1f, 0.53f, 1f)
            weapon == Weapon.CANNON || (weapon == Weapon.BOMBS && !freeFlight) ->
                p.set("uTint", 1f, 0.66f, 0.26f, 0.93f)
            else -> p.set("uTint", 0.3f, 1f, 0.42f, 0.9f)
        }
        reticle.draw()
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    /** Kouř, oheň, stopy a výbuchy ([buildSoft]) – průhledné, zápis hloubky je vypnutý. */
    private fun drawSoft() {
        if (soft.count == 0) return
        val sk = sky
        val p = softProg
        p.use()
        p.setMatrix("uViewProj", skyVP)
        p.set("uSunDir", sk.dir[0], sk.dir[1], sk.dir[2])
        p.set("uFogColor", curFog[0], curFog[1], curFog[2])
        setSkyColor(p, "uSkyColor", sk.skyColor)
        setAloft(p)
        p.set("uFog", curFogStart, curFogEnd)
        p.set("uLightColor", sk.light[0], sk.light[1], sk.light[2])
        p.set("uAmbSky", sk.ambSky[0], sk.ambSky[1], sk.ambSky[2])
        p.set("uTime", time)
        p.set("uNear", nearPlane)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        softMesh.draw()
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        worldProg.use()
    }

    private fun waterQuad(half: Float) = MeshBuilder(4).apply {
        quad(-half, 0f, half, half, 0f, half, half, 0f, -half, -half, 0f, -half, 0.1f, 0.3f, 0.4f)
    }.build()
}
