package app.letadlo.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

enum class FlightPhase { ROLLING, AIRBORNE, CRASHED }

enum class CrashReason(val text: String) {
    TERRAIN("Náraz do země."),
    MOUNTAIN("Náraz do hory."),
    ROCK("Náraz do skály."),
    BUILDING("Náraz do budovy."),
    BRIDGE("Náraz do mostu."),
    CARRIER("Náraz do letadlové lodi."),
    DECK("Minul jsi záchytná lana."),
    TRAIN("Srážka s vlakem."),
    CABLE("Náraz do lanovky."),
    TUNNEL("Náraz v tunelu."),
    TREE("Zachycení o stromy."),
    CACTUS("Náraz do kaktusu."),
    TURBINE("Náraz do větrné elektrárny."),
    WATER("Pád do vody."),
    SHORE("Náraz do břehu."),
    HARD_SPLASH("Tvrdý dopad. Těsně nad řekou přitáhni."),
    WATER_SPEED("Nevhodná rychlost pro přistání na řece."),
    WING("Křídlo zachytilo hladinu."),
    OFF_RUNWAY("Sjetí z dráhy."),
    BALLOON("Srážka s balónem."),
    MIDAIR("Srážka s jiným letadlem."),
}

/**
 * Jednoduchý arkádový letový model. Žádné palivo – motor táhne pořád.
 * Náklon telefonu určuje cílový náklon křídel a cílový sklon nosu
 * (u vrtulníku stoupání/klesání).
 *
 * Souřadnice: Y nahoru, kurz 0 = let směrem -Z, kladný kurz = doprava (+X).
 */
class FlightModel(val world: World, val type: AircraftType = AircraftType.SPORT) {

    companion object {
        const val G = 9.81f
        /** Rychlost stíhačky při průletu mezi skalami v m/s. */
        const val CANYON_CRUISE = 165f
        const val ROLL_FRICTION = 0.25f
        const val HELI_SPIN_UP = 2.5f
        const val HELI_CLIMB = 28f
        const val HELI_SINK = 30f
        /** Kolem neutrální polohy vrtulník drží výšku. */
        const val HELI_HOLD = 0.18f
        const val AIRSHIP_CLIMB = 14f
        const val AIRSHIP_SINK = 16f
        /** Rychlost vzducholodi s párou naplno. */
        const val AIRSHIP_BOOST = 60f
        /** Dron: nejvyšší rychlost ve střemhlavém letu. */
        const val DRONE_DIVE = 58f
        const val FLIP_TIME = 0.45f
        /** Rychlost zvuku (m/s) – stíhačka nad ní prorazí zvukovou bariéru. */
        const val SPEED_OF_SOUND = 340f
        /** Vstup z náklonu může jít za plnou výchylku až sem. */
        const val MAX_INPUT = 1.6f
        /** Rezerva za plnou zatáčkou, než začne výkrut nebo looping (asi 3,5° telefonu). */
        const val FREE_START = 1.16f
        private val TWO_PI = (2.0 * PI).toFloat()

        fun wrapPi(a: Float): Float {
            var v = a
            while (v > PI.toFloat()) v -= TWO_PI
            while (v < -PI.toFloat()) v += TWO_PI
            return v
        }

        fun rad(deg: Float): Float = (deg * PI / 180.0).toFloat()
    }

    private val maxBank = rad(type.maxBankDeg)
    private val maxPitchUp = rad(type.maxPitchUpDeg)
    private val maxPitchDown = rad(type.maxPitchDownDeg)
    private val maxRotatePitch = rad(12f)
    private val maxTurn = rad(type.maxTurnDeg)
    private val sinMaxBank = sin(maxBank).coerceAtLeast(0.2f)
    private val rollRate = rad(type.rollRateDeg)
    private val bankSlew = rad(type.bankSlewDeg)
    private val loopRate = rad(type.loopRateDeg)
    private val rollSpin = Rotation(type.bankRate)
    private val loopSpin = Rotation(type.pitchRate)

    /** Limit zrychlení kolmo k dráze letu. FPV a stroje se svislým vzletem mají vlastní odezvu. */
    val maxManeuverG = when (type) {
        AircraftType.FIGHTER -> 9f
        AircraftType.SPORT -> 6f
        AircraftType.AIRLINER -> 2.8f
        AircraftType.BOMBER, AircraftType.GLIDER -> 4f
        else -> Float.POSITIVE_INFINITY
    }
    private val maxNormalAccel = G * maxManeuverG
    private val maxLongitudinal = min(5f * G, .6f * maxNormalAccel)
    private var longitudinal = 0f
    private var rollDrive = 0f
    private var recoveringRoll = false
    private var pitchDrive = 0f
    private var pullDrag = 0f
    private var yawSpeed = 0f
    private var normalG = 0f

    /** Skutečná rychlost změny kurzu v rad/s bez přepisu úhlů při půlobratu. */
    val turnRate: Float get() = if (phase == FlightPhase.AIRBORNE) yawSpeed else 0f
    /** Normálové zrychlení v násobcích g, v přímém letu nula. */
    val maneuverG: Float get() = if (phase == FlightPhase.AIRBORNE) normalG else 0f

    /** Celkové zrychlení stroje pro ukazatel při manévru, včetně tahu a brzdění. */
    val accelerationG: Float get() {
        if (phase != FlightPhase.AIRBORNE) return 0f
        val along = longitudinal / G
        return sqrt(normalG * normalG + along * along)
    }

    /** Dokončené výkruty a loopingy (pro body). */
    val rolls: Int get() = rollSpin.turns
    val loops: Int get() = loopSpin.turns

    var x = 0f; private set
    var y = 0f; private set
    var z = 0f; private set
    var heading = 0f; private set
    var pitch = 0f; private set
    var bank = 0f; private set
    var speed = 0f; private set
    var verticalSpeed = 0f; private set
    var phase = FlightPhase.ROLLING; private set
    var crashReason: CrashReason? = null; private set

    /** Čas od startu (včetně rozjezdu). */
    var totalTime = 0f; private set
    /** Čas strávený ve vzduchu. */
    var airTime = 0f; private set
    private val turbineSweep = if (type.drone && (world.map == MapType.COUNTRYSIDE || world.hasCity))
        TurbineRotor.Sweep(this) else null
    val rotorPasses: Int get() = turbineSweep?.passes ?: 0
    /** Uletěná vodorovná vzdálenost ve vzduchu (m). */
    var distance = 0f; private set
    var maxAltitudeAgl = 0f; private set
    /** Nejvyšší rychlost ve vzduchu (m/s). */
    var maxSpeed = 0f; private set
    /** Kolikrát letadlo překročilo rychlost zvuku. */
    var machCrossings = 0; private set
    private var supersonic = false
    var hasTakenOff = false; private set
    /** Otáčky vrtule/rotoru (počet otáček, jen pro animaci). */
    var propeller = 0f; private set
    /** Roztočení rotoru vrtulníku 0..1. */
    var rotorSpin = 0f; private set

    /** Počet přistání a svislá rychlost při posledním dosednutí (pro hodnocení). */
    var landings = 0; private set
    var touchdownVs = 0f; private set
    var lastLandingOnRunway = false; private set

    /** Brzdění na zemi (dopravní letadlo po dokončeném letu). */
    var brake = false
    /** Vysunuté klapky a snížený tah v koridoru. Kurz a sklon stále řídí pilot. */
    var landingFlaps = false
        internal set
    /** Nouzové přistání dopraváku na řece. */
    internal var ditching = false
    internal val onRiver get() = ditching && phase == FlightPhase.ROLLING
    internal var splashTime = 0f
        private set
    /** Palubní přiblížení stíhačky, záchyt a start po přitažení. */
    internal var deckRun = false
    internal val onDeck get() = deckRun && phase == FlightPhase.ROLLING
    internal var wireZ = Float.NaN
        private set
    private var arrest = 0f

    /** Kurz, na který se stojící letadlo na dráze otočí (pojíždění před dalším vzletem); NaN = nic. */
    var taxiTarget = Float.NaN

    /**
     * Skutečný směr letu: v půlce loopingu (nos přes svislici) míří uložený kurz
     * opačně, než kam letadlo letí.
     */
    val travelHeading: Float get() = if (cos(pitch) < 0f) wrapPi(heading + PI.toFloat()) else heading

    /** Kurz podél dráhy tím směrem, kde zbývá víc dráhy (na další rozjezd). */
    fun bestTakeoffHeading(): Float =
        if (z + World.RUNWAY_HALF_LENGTH >= World.RUNWAY_HALF_LENGTH - z) 0f else PI.toFloat()

    /** Pára vzducholodi 0..1 – tlačítkem se z ní zrychluje, ozubená kola ji doplňují. */
    var steam = 1f; private set

    /** Hráč drží tlačítko páry. */
    @Volatile var boostInput = false

    /** Přepínač v pauze. Platí také po restartu a při návratu před nehodu. */
    @Volatile var canyonAssist = true
    private val canyonJet = type == AircraftType.FIGHTER && world.map == MapType.CANYONS
    // Absolutní výška zabraňuje přidání plynu při přiblížení ke stěně.
    // Nad plošinou se výkon nemění, takže se pilot může držet letky.
    private val canyonBlend: Float get() = if (canyonJet && canyonAssist && !landingFighter)
        1f - World.smoothstep(250f, Canyon.PLATEAU, y) else 0f
    val canyonLimited: Boolean get() = phase == FlightPhase.AIRBORNE && canyonBlend > .95f

    val approach = FighterApproach()
    internal val landingFighter: Boolean
        get() = type == AircraftType.FIGHTER && (deckRun || approach.active || brake)

    internal val soaring = if (type == AircraftType.GLIDER) Soaring(world.map) else null
    /** Odpor i kresba používají skutečné vysunutí štítu. */
    @Volatile var airBrakeInput = false
    var airBrake = 0f
        private set

    /** Držením hráč zabrzdí vrtulník do visu. Pomoc při záchraně řídí mise odděleně. */
    @Volatile var hoverInput = false
    private var pedalTurn = 0f

    /** Vrtulník u cíle záchrany sám zpomalí (0 nic … 1 zastaví) – nastavují mise. */
    var hoverAssist = 0f

    /** Salto dronu: zbývající čas a natočení kolem podélné osy (jen vizuálně). */
    var flipTime = 0f; private set
    var flipRoll = 0f; private set
    private var flipDir = 1f
    /** Počet dokončených salt (pro body). */
    var flips = 0; private set

    /** Dron udělá přemet o 360°. Vrací false, když to teď nejde. */
    fun startFlip(): Boolean {
        if (!type.drone || phase != FlightPhase.AIRBORNE || flipTime > 0f) return false
        flipTime = FLIP_TIME
        flipDir = if (bank < 0f) -1f else 1f
        return true
    }

    val boosting: Boolean
        get() = type.airship && boostInput && steam > 0f && phase == FlightPhase.AIRBORNE

    fun addSteam(v: Float) {
        steam = (steam + v).coerceIn(0f, 1f)
    }

    /** Plováky zůstávají nasazené po celý volný let včetně restartu. */
    var floats = false
        internal set
    var floatsOverWater = false
        private set
    val onWater: Boolean get() = floats && floatsOverWater && phase == FlightPhase.ROLLING
    internal var tank = 0f
    var waterDistance = 0f
        private set
    val gearHeight: Float get() = when {
        ditching -> if (onRiver) y - World.SEA_LEVEL else RiverGlide.CONTACT
        !floats -> type.gearHeight
        floatsOverWater -> SportFloats.WATER_HEIGHT
        else -> SportFloats.GEAR_HEIGHT
    }

    val altitudeAgl: Float get() = y - world.surfaceHeight(x, z) - gearHeight

    /** Je možné vzlétnout (letadlo má rychlost, vrtulník roztočený rotor)? */
    val readyForTakeoff: Boolean
        get() = if (type.vertical) rotorSpin >= 1f else !ditching && !brake && speed >= type.rotateSpeed

    init {
        reset()
    }

    fun reset() {
        x = 0f
        z = World.START_Z
        heading = 0f
        pitch = 0f
        bank = 0f
        speed = 0f
        verticalSpeed = 0f
        floatsOverWater = false
        ditching = false
        splashTime = 0f
        waterDistance = 0f
        y = world.groundHeight(x, z) + gearHeight
        phase = FlightPhase.ROLLING
        crashReason = null
        totalTime = 0f
        turbineSweep?.reset()
        soaring?.reset()
        approach.reset()
        airTime = 0f
        distance = 0f
        maxAltitudeAgl = 0f
        hasTakenOff = false
        rotorSpin = 0f
        brake = false
        landingFlaps = false
        deckRun = false
        tank = 0f
        wireZ = Float.NaN
        arrest = 0f
        steam = 1f
        boostInput = false
        airBrakeInput = false
        airBrake = 0f
        hoverInput = false
        pedalTurn = 0f
        flipTime = 0f
        flipRoll = 0f
        flips = 0
        rollSpin.reset()
        loopSpin.reset()
        clearManeuver()
        // po restartu nesmí zůstat staré přistání (mise by ho započítaly znovu)
        landings = 0
        touchdownVs = 0f
        lastLandingOnRunway = false
        taxiTarget = Float.NaN
        maxSpeed = 0f
        machCrossings = 0
        supersonic = false
        hoverAssist = 0f
    }

    private fun clearManeuver() {
        longitudinal = 0f
        rollDrive = 0f
        recoveringRoll = false
        pitchDrive = 0f
        pullDrag = 0f
        yawSpeed = 0f
        normalG = 0f
    }

    /** Srážka ve vzduchu s jiným letadlem. */
    fun collideMidAir() {
        if (phase != FlightPhase.CRASHED) crash(CrashReason.MIDAIR)
    }

    /** Umístí letadlo rovnou do vzduchu pro volný let i pro testy. */
    fun placeInAir(px: Float, py: Float, pz: Float, headingRad: Float, spd: Float) {
        reset()
        x = px; y = py; z = pz
        floatsOverWater = floats && world.isWater(x, z)
        heading = headingRad
        speed = spd
        phase = FlightPhase.AIRBORNE
        hasTakenOff = true
        rotorSpin = 1f
    }

    /** Obnoví polohu a průběh letu, vstupy po odpočtu už patří pilotovi. */
    internal fun resumeAt(p: FlightRetry.Point) {
        placeInAir(p.x, p.y, p.z, p.heading, p.speed)
        bank = p.bank
        pitch = p.pitch
        verticalSpeed = p.vertical
        totalTime = p.time
        airTime = p.air
        distance = p.distance
        maxSpeed = p.fastest
        maxAltitudeAgl = p.highest
        steam = p.steam
        airBrake = p.brake
        landingFlaps = p.flaps
        deckRun = p.deck
        ditching = p.ditching
        tank = p.tank
        supersonic = speed > SPEED_OF_SOUND
    }

    /** Zhruba půl minuty k dotyku. Světla PAPI míří 300 metrů za práh. */
    internal fun startFinalApproach() {
        val toLights = 2200f
        val height = world.airportHeight + type.gearHeight + 1.2f + toLights * 0.0524f
        placeInAir(0f, height, World.RUNWAY_HALF_LENGTH - 300f + toLights, 0f, 78f)
        landingFlaps = true
    }

    /**
     * @param rollIn  ±MAX_INPUT, kladné = zatáčka doprava
     * @param pitchIn ±MAX_INPUT, kladné = nos nahoru / stoupání
     */
    fun update(dt: Float, rollIn: Float, pitchIn: Float) {
        if (phase == FlightPhase.CRASHED || dt <= 0f) return
        val r = rollIn.coerceIn(-MAX_INPUT, MAX_INPUT)
        val p = pitchIn.coerceIn(-MAX_INPUT, MAX_INPUT)
        // vrtulník a vzducholoď akrobacii neumí – berou jen běžný rozsah
        val r1 = r.coerceIn(-1f, 1f)
        val p1 = p.coerceIn(-1f, 1f)
        turbineSweep?.beginStep()
        totalTime += dt
        propeller += when {
            type.helicopter -> dt * 6.5f * rotorSpin
            type.airship -> dt * rotorSpin * (1.5f + speed * 0.06f)
            type.drone -> dt * rotorSpin * (35f + speed * 0.8f)
            else -> dt * (20f + speed * 0.6f)
        }
        if (propeller > 1000f) propeller -= 1000f
        if (type.vertical) {
            when (phase) {
                FlightPhase.ROLLING -> updateHeliGround(dt, p1)
                FlightPhase.AIRBORNE -> when {
                    type.airship -> updateAirshipAir(dt, r1, p1)
                    type.drone -> updateDroneAir(dt, r, p)
                    else -> updateHeliAir(dt, r1, p1)
                }
                FlightPhase.CRASHED -> Unit
            }
        } else {
            when (phase) {
                FlightPhase.ROLLING -> when {
                    onRiver -> updateRiver(dt)
                    onWater -> updateWater(dt, r1, p1)
                    onDeck -> updateDeck(dt, p1)
                    else -> updateGround(dt, p1)
                }
                FlightPhase.AIRBORNE -> updateAir(dt, r, p)
                FlightPhase.CRASHED -> Unit
            }
        }
        if (phase == FlightPhase.AIRBORNE) {
            maxSpeed = max(maxSpeed, speed)
            if (!supersonic && speed > SPEED_OF_SOUND) {
                supersonic = true
                machCrossings++
            } else if (supersonic && speed < SPEED_OF_SOUND - 25f) {
                supersonic = false
            }
        }
    }

    private fun approach(current: Float, target: Float, dt: Float, rate: Float): Float =
        current + (target - current) * (1f - exp(-rate * dt))

    private fun wrapHeading() {
        if (heading > PI.toFloat()) heading -= (2 * PI).toFloat()
        if (heading < -PI.toFloat()) heading += (2 * PI).toFloat()
    }

    // ------------------------------------------------------------------ letadla

    private fun updateRiver(dt: Float) {
        splashTime += dt
        val before = speed
        speed = max(0f, speed - RiverGlide.drag(speed) * dt)
        val step = .5f * (before + speed) * dt
        x += sin(heading) * step
        z -= cos(heading) * step
        distance += step
        waterDistance += step
        val settle = World.smoothstep(0f, 1.65f, splashTime)
        y = World.SEA_LEVEL + RiverGlide.CONTACT - settle * (.98f - .09f * sin(2.6f * splashTime))
        pitch = approach(pitch, rad(1.3f) + .008f * sin(2.6f * splashTime), dt, 2.1f)
        bank = approach(bank, .012f * sin(1.8f * splashTime), dt, 2.8f)
        if (before == 0f) return
        if (!world.isWater(x, z) || !RiverGlide.clear(this)) crash(CrashReason.SHORE)
        else aircraftHit()?.let { crash(it) }
    }

    /** Skluz po hladině. Potlačením se plováky zaboří, přitažením se stroj znovu odlepí. */
    private fun updateWater(dt: Float, r: Float, p: Float) {
        val drag = 0.0026f + max(0f, -p) * 0.008f + abs(r) * 0.001f
        speed += (type.groundThrust - drag * speed * speed) * dt
        val rudder = r * World.smoothstep(0f, 20f, speed)
        bank = approach(bank, rudder * rad(3f), dt, 3f)
        heading = wrapPi(heading + rudder * min(rad(23f), 12f / max(1f, speed)) * dt)
        val step = speed * dt
        x += sin(heading) * step
        z -= cos(heading) * step
        distance += step
        waterDistance += step
        if (!world.isWater(x, z)) {
            floatsOverWater = false
            crash(CrashReason.SHORE)
            return
        }
        aircraftHit()?.let { crash(it); return }
        val rotate = readyForTakeoff && p > 0.12f
        val wanted = if (rotate) min(p * maxPitchUp, maxRotatePitch) else rad(0.9f)
        pitch = approach(pitch, wanted, dt, 3f)
        if (rotate && pitch > rad(2.5f)) {
            phase = FlightPhase.AIRBORNE
            hasTakenOff = true
            verticalSpeed = speed * sin(pitch)
        }
    }

    private fun updateDeck(dt: Float, p: Float) {
        val shuttle = Carrier.Z + 15f
        val before = speed
        if (brake) {
            if (speed == 0f) {
                // Po zachycení vyčkat na úmyslné přitažení. Pak už katapult zabere celý zdvih.
                if (p > .22f) brake = false
                return
            }
            if (arrest == 0f && z + 6f <= Carrier.Z + wireZ) {
                arrest = speed * speed / (2f * max(1f, z - shuttle))
            }
            speed = max(0f, speed - arrest * dt)
            z -= .5f * (before + speed) * dt
            // Při dojezdu se příď srovná na vodicí lištu.
            val align = (speed / before).coerceIn(0f, 1f)
            x = Carrier.X + (x - Carrier.X) * align
            heading *= align
            bank = approach(bank, 0f, dt, 7f)
            pitch = approach(pitch, 0f, dt, 5f)
            if (speed <= .15f || z <= shuttle) {
                speed = 0f
                x = Carrier.X
                z = shuttle
                heading = 0f
                wireZ = Float.NaN
            }
            return
        }
        speed += 34f * dt
        z -= .5f * (before + speed) * dt
        pitch = rad(10f) * World.smoothstep(69f, 96f, speed)
        if (speed >= 96f) {
            phase = FlightPhase.AIRBORNE
            deckRun = false
            verticalSpeed = speed * sin(pitch)
            y += verticalSpeed * dt
        }
    }

    private fun updateGround(dt: Float, p: Float) {
        if (!taxiTarget.isNaN() && speed < 3f) {
            // pomalé otočení na místě do osy dráhy
            val d = wrapPi(taxiTarget - heading)
            val turn = rad(70f) * dt
            if (abs(d) <= turn) {
                heading = taxiTarget
                taxiTarget = Float.NaN
            } else {
                heading = wrapPi(heading + sign(d) * turn)
            }
        }
        val relaunch = soaring != null || type == AircraftType.FIGHTER
        if (relaunch && brake && speed == 0f && taxiTarget.isNaN() && p > .22f) brake = false
        val accel = if (brake) {
            // Na zemi hráč nemá směrovku. Při dojezdu srovnávej kola s osou
            // pozvolna, bez přesouvání stroje i bez zásahu do samotného letu.
            if (speed > 3f && (type == AircraftType.AIRLINER || relaunch)) {
                val forward = cos(heading) >= 0f
                val axis = if (forward) 0f else PI.toFloat()
                val steer = ((if (forward) -x else x) / 150f).coerceIn(-0.1f, 0.1f)
                val correction = wrapPi(axis + steer - heading) * (1f - exp(-1.6f * dt))
                val limit = rad(5f) * dt
                heading = wrapPi(heading + correction.coerceIn(-limit, limit))
            }
            // Nechat rezervu na dojezd. Při příliš rychlém ručním dosednutí
            // nemůže stíhačka zastavit na pár metrech.
            val left = World.RUNWAY_HALF_LENGTH + z * cos(heading) - 100f
            val decel = max(7f, speed * speed / (2f * max(40f, left)))
            -if (type == AircraftType.FIGHTER) min(decel, G) else decel
        } else {
            type.groundThrust - type.drag * speed * speed - ROLL_FRICTION
        }
        val rolling = speed > 0f
        speed = max(0f, speed + accel * dt)
        if (rolling && speed == 0f && brake && type == AircraftType.FIGHTER) {
            taxiTarget = bestTakeoffHeading()
        }
        bank = approach(bank, 0f, dt, 6f)
        if (soaring != null) speed = min(speed, 41f)
        val canRotate = readyForTakeoff
        val wantPitch = if (canRotate && p > 0.12f) min(p * maxPitchUp, maxRotatePitch) else 0f
        pitch = approach(pitch, wantPitch, dt, 3f)
        val step = speed * dt
        x += sin(heading) * step
        z -= cos(heading) * step
        y = world.groundHeight(x, z) + gearHeight
        verticalSpeed = 0f
        if (canRotate && pitch > rad(2f)) {
            soaring?.launch()
            if (type == AircraftType.FIGHTER) approach.reset(departing = true)
            phase = FlightPhase.AIRBORNE
            hasTakenOff = true
            return
        }
        if (!world.onRunway(x, z)) crash(CrashReason.OFF_RUNWAY)
    }

    /**
     * I při mírném přetažení musí křídla nebo nos reagovat přinejmenším jako při plné výchylce.
     * Po úvodním náklonu už otáčíme stálou rychlostí, a to i při průchodu úhlem 0°.
     */
    private class Rotation(private val response: Float) {
        var turns = 0
            private set
        private var progress = 0f
        private var entering = true

        fun release() {
            progress = 0f
            entering = true
        }

        fun reset() {
            release()
            turns = 0
        }

        /** Při povolování rotace postupně přidá srovnání. Za svislicí má úhel
         * po průchodu ±π opačné znaménko. Ani tam nesmí lehké přidání
         * roztočit stroj plnou rychlostí překlápění křídel. */
        fun assist(input: Float, angle: Float, limit: Float): Float {
            if (abs(input) <= 1f || abs(angle) <= limit) return 1f
            val outside = if (angle * input > 0f) 1f
                else World.smoothstep(limit, (PI / 2).toFloat(), abs(angle))
            return 1f - outside * World.smoothstep(1f, FREE_START, abs(input))
        }

        fun request(dt: Float, input: Float, angle: Float, limit: Float, rate: Float): Float {
            // Půl výkrutu tam a zase zpátky není celý výkrut.
            if (progress * input < 0f) release()
            val direction = sign(input)
            // Při přejetí okraje nezačni rovnou zlomkem maximální rychlosti.
            val strength = World.smoothstep(FREE_START, MAX_INPUT, abs(input))
            var step = rate * strength * dt
            if (entering) {
                // I při obrácení směru těsně za protějším dorazem plynule
                // naváže stejné překlápění křídel jako při běžné zatáčce.
                val error = (limit - direction * angle).coerceAtMost(limit)
                val normal = error * (1f - exp(-response * assist(input, angle, limit) * dt))
                if (normal > step) step = normal else entering = false
            }
            return direction * step
        }

        /** Bodovat jen skutečně provedený úhel po omezení přetížení. */
        fun record(step: Float) {
            progress += step
            if (abs(progress) >= TWO_PI) {
                progress -= sign(progress) * TWO_PI
                turns++
            }
        }
    }

    /**
     * Řízení náklonu a sklonu. V běžném rozsahu vstupu (±1) se letadlo drží
     * cílového úhlu (stabilní a snadné). Za plnou výchylkou se volně točí:
     * výkrut kolem podélné osy, looping přes hlavu (nebo dolů). Po puštění zpět
     * do běžného rozsahu se srovná nejkratší cestou (z půl loopingu vznikne obrat).
     */
    private fun steer(dt: Float, r: Float, p: Float, stallLimit: Boolean) {
        val freeRoll = abs(r) > FREE_START && rollRate > 0f
        val pIn = if (y > type.ceiling) min(p, 1f) else p
        val freePitch = abs(pIn) > FREE_START && loopRate > 0f
        // Tah a odpor už v tomto kroku vyčerpaly část dostupného přetížení.
        val available = sqrt(maxNormalAccel * maxNormalAccel - longitudinal * longitudinal)
        val rateLimit = available / max(1f, speed)
        val pitchStep = if (freePitch) {
            val limit = if (pIn < 0f) maxPitchDown else maxPitchUp
            val rate = min(rateLimit, loopRate) * if (pIn < 0f) .75f else 1f
            loopSpin.request(dt, pIn, pitch, limit, rate)
        } else {
            loopSpin.release()
            // Při přepisu sklonu se změní i znaménko jeho časové derivace.
            if (abs(pitch) > (PI / 2).toFloat()) pitchDrive = -pitchDrive
            normalizeUpright()
            val pc = pIn.coerceIn(-1f, 1f)
            val requested = if (pc >= 0f) pc * maxPitchUp else pc * maxPitchDown
            var targetPitch = requested
            if (y > type.ceiling) targetPitch = min(targetPitch, -rad(3f))
            val stall = type.stallSpeed
            if (stallLimit && speed < stall + 6f) {
                // při malé rychlosti padá nos dolů
                val k = ((stall + 6f - speed) / 12f).coerceIn(0f, 1f)
                targetPitch = min(targetPitch, lerpF(targetPitch, -rad(25f), k))
            }
            val assist = if (loopRate > 0f && targetPitch == requested)
                loopSpin.assist(pIn, pitch, abs(requested)) else 1f
            (targetPitch - pitch) * (1f - exp(-type.pitchRate * assist * dt))
        }

        val bankStep = if (freeRoll) {
            rollSpin.request(dt, r, bank, maxBank, rollRate)
        } else {
            rollSpin.release()
            val targetBank = r.coerceIn(-1f, 1f) * maxBank
            val error = wrapPi(targetBank - bank).coerceIn(-maxBank, maxBank)
            val assist = if (rollRate > 0f) rollSpin.assist(r, bank, maxBank) else 1f
            error * (1f - exp(-type.bankRate * assist * dt))
        }
        // Po povolení nebo obrácení výkrutu nemohou křídla v jednom kroku změnit
        // rotaci z plné rychlosti na opačnou. Menší korekce zůstávají přímé.
        val requestedRoll = bankStep / dt
        rollDrive = when {
            rollRate == 0f -> requestedRoll
            type.drone -> requestedRoll.coerceIn(-rollRate, rollRate)
            else -> {
                // Po překročení běžného náklonu drž tempo výkrutu až do
                // srovnání. Jinak by se křídla uprostřed návratu náhle rozjela.
                if (abs(bank) > maxBank + .01f) recoveringRoll = true
                else if (!freeRoll && abs(requestedRoll) < rollRate * .75f) recoveringRoll = false
                val limit = if (recoveringRoll) rollRate else bankSlew
                val desired = requestedRoll.coerceIn(-limit, limit)
                val change = limit * 14f * dt
                rollDrive + (desired - rollDrive).coerceIn(-change, change)
            }
        }
        bank = wrapPi(bank + rollDrive * dt)
        if (freeRoll && rollDrive * r > 0f) rollSpin.record(rollDrive * dt)

        // Drobné korekce bez prodlevy. Plné přitažení nabíhá 1/8 s, obdobně i povolení.
        val wanted = (pitchStep / dt).coerceIn(-rateLimit, rateLimit)
        val rise = rateLimit * (8f * dt)
        pitchDrive += (wanted - pitchDrive).coerceIn(-rise, rise)

        // Poblíž svislice se znaménko zatáčení mění spojitě. Náklon křídel sám
        // směr letu nemění, do limitu patří sklon a vodorovná složka změny kurzu.
        val cp = cos(pitch + .5f * pitchDrive * dt)
        val pole = (cp * 3f).coerceIn(-1f, 1f)
        val turnSign = pole * (1.5f - .5f * pole * pole)
        val yaw = min(maxTurn, rateLimit) * (sin(bank) / sinMaxBank) * turnSign
        val horizontal = cp * yaw
        val rate = sqrt(pitchDrive * pitchDrive + horizontal * horizontal)
        val scale = if (rate > rateLimit) rateLimit / rate else 1f
        val dp = pitchDrive * scale * dt
        yawSpeed = yaw * scale
        normalG = speed * min(rate, rateLimit) / G
        if (freePitch && dp * pIn > 0f) loopSpin.record(dp)
        pitch = wrapPi(pitch + dp)
        heading += yawSpeed * dt
        wrapHeading()

        // Ve výrazném loopingu musí rychlý stroj ztratit energii, aby se oblouk
        // vešel pod dostup. Krátká běžná korekce sklonu nebrzdí.
        val pull = abs(pitchDrive * scale) / rateLimit
        pullDrag = if (freePitch) World.smoothstep(FREE_START, MAX_INPUT, abs(pIn)) * pull * pull else 0f
    }

    /** Stejná poloha zapsaná s nosem nad/pod obzorem (|sklon| ≤ 90°) – po loopingu. */
    private fun normalizeUpright() {
        val half = (PI / 2).toFloat()
        if (abs(pitch) <= half) return
        pitch = if (pitch > 0f) PI.toFloat() - pitch else -PI.toFloat() - pitch
        heading = wrapPi(heading + PI.toFloat())
        bank = wrapPi(bank + PI.toFloat())
    }

    private fun poweredAcceleration(): Float {
        // v zatáčce trochu víc odporu, ve stoupání ubývá rychlost, v klesání přibývá
        val bankDrag = 1f + 0.35f * abs(sin(bank))
        // S klapkami při sestupu 3° vychází rovnováha tahu a odporu kolem 78 m/s.
        val thrust = if (landingFlaps || deckRun) 1.65f else type.thrust
        val drag = if (landingFlaps || deckRun) 0.00034f else if (floats) type.drag * 1.15f else type.drag
        var accel = thrust - drag * bankDrag * speed * speed - G * sin(pitch) * 0.85f
        var decel = pullDrag * min(maxNormalAccel, max(0f, speed - type.rotateSpeed * 1.65f) * .70f)
        if (type == AircraftType.FIGHTER) {
            // Při plném vysunutí se vodorovný let ustálí na 175 m/s. Omezení
            // brzdné síly chrání před skokem rychlosti i nad Mach 1.
            val limit = if (deckRun) max(0f, speed - 72f) else 104f
            decel = max(decel, airBrake * min(limit, 6f + 0.0007f * bankDrag * speed * speed))
        }
        accel -= decel
        if (approach.active) accel = approach.accel(speed, accel)
        val valley = canyonBlend
        if (valley > 0f) {
            // Omezujeme tah, přímo neměníme rychlost ani směr. Brzda zůstává
            // účinná i při rychlosti pod rovnováhou vysunutého štítu.
            val target = lerpF(type.maxSpeed, CANYON_CRUISE - 60f * airBrake, valley)
            accel = min(accel, max(-30f, (target - speed) * .85f))
        }
        return accel.coerceIn(-maxLongitudinal, maxLongitudinal)
    }

    private fun poweredClimb(dt: Float): Float {
        speed = (speed + longitudinal * dt).coerceIn(type.minSpeed, type.maxSpeed)

        val stall = type.stallSpeed
        val sink = if (speed < stall) (stall - speed) * 1.3f else 0f
        return sin(pitch) * speed * dt - sink * dt
    }

    private fun updateAir(dt: Float, r: Float, p: Float) {
        airTime += dt
        // Při výrazném přitažení nebo odletu od dráhy vrať cestovní výkon.
        if (landingFlaps && (p > 0.42f || abs(r) > 0.7f || abs(x) > 320f ||
                z < -World.RUNWAY_HALF_LENGTH || abs(heading) > rad(45f))) landingFlaps = false
        if (type == AircraftType.FIGHTER && world.map == MapType.ISLANDS) {
            // Při dalším okruhu lze zpomalení zapnout brzdou v ose lodi.
            val dz = z - Carrier.Z
            if (!deckRun && airBrakeInput && dz in 950f..3100f && abs(x - Carrier.X) < 85f &&
                y < 230f && speed < 225f && abs(heading) < rad(10f)) deckRun = true
            if (deckRun && (p > .38f || abs(r) > .72f || abs(x - Carrier.X) > 125f ||
                    dz < 47f || abs(heading) > rad(18f))) deckRun = false
        }
        if (type == AircraftType.FIGHTER) approach.update(this, dt, airBrakeInput, r, p)
        val towing = soaring?.towing(dt, r, p, airBrakeInput) == true
        if (type == AircraftType.FIGHTER || soaring != null) {
            airBrake = if (airBrakeInput) min(1f, airBrake + dt * 2.5f) else max(0f, airBrake - dt * 3.5f)
        }
        // Vypočítat síly z výchozí polohy a vysunutí štítu. Stejná hodnota
        // určí jak prostor na zatáčení, tak skutečnou změnu rychlosti.
        longitudinal = if (ditching || soaring != null) 0f else poweredAcceleration()
        if (towing) {
            steer(dt, r * .15f, max(.84f, p), stallLimit = false)
        } else if (ditching) {
            steer(dt, r.coerceIn(-1f, 1f) * .52f, RiverGlide.pitchInput(y, p), stallLimit = true)
        } else if (deckRun) {
            steer(dt, r * .27f, Carrier.slope(this, p) / type.maxPitchDownDeg, stallLimit = true)
        } else if (approach.active) {
            steer(dt, approach.roll, approach.pitch, stallLimit = true)
        } else if (landingFlaps) {
            steer(dt, r * 0.65f, p * (12f / type.maxPitchDownDeg), stallLimit = true)
        } else if (floats && floatsOverWater && y < 18f && p < -0.05f && p > -0.4f) {
            // Více prostoru pro měkké přistání na telefonu. Výrazné potlačení dál dovolí střemhlavý let.
            val ease = (1f - World.smoothstep(10f, 18f, y)) * (1f - World.smoothstep(0.19f, 0.4f, -p))
            steer(dt, r, lerpF(p, -0.05f + (p + 0.05f) * 0.17f, ease), stallLimit = true)
        } else steer(dt, r, p, stallLimit = true)
        val dy = if (ditching) {
            // Ztráty v klouzání, bez výkonu motoru. Potlačením se zrychlí za cenu výšky.
            val lift = sin(pitch)
            val drag = (speed * speed) / 5800f
            speed = (speed - (drag + G * lift) * dt).coerceIn(type.minSpeed, type.maxSpeed)
            (speed * lift - RiverGlide.sink(this)) * dt
        } else if (soaring != null) {
            speed = soaring.step(this, dt, towing)
            soaring.rate * dt
        } else {
            poweredClimb(dt)
        }
        val cp = cos(pitch)
        val dx = sin(heading) * cp * speed * dt
        val dz = -cos(heading) * cp * speed * dt
        // Při 720 m/s může být mezi vzorky polohy 12 m. Otestuj i průlet
        // uvnitř kroku včetně letu podél lana nebo kolmo dolů.
        if (world.map == MapType.MOUNTAINS && speed * dt > type.radius &&
            abs(z - Cableway.Z) < 12f + type.radius + abs(dz)) {
            val parts = (speed * dt / type.radius).toInt() + 1
            for (i in 1 until parts) {
                val t = i.toFloat() / parts
                val u = x + t * dx
                val v = y + t * dy
                val w = z + t * dz
                if (Cableway.hit(u, v, w, type.radius) ||
                    Cableway.hitCar(u, v, w, type.radius, totalTime - (1f - t) * dt)) {
                    x = u
                    y = v
                    z = w
                    crash(CrashReason.CABLE)
                    return
                }
            }
        }
        // U rychlé stíhačky může jediný podkrok obsáhnout celou šířku střechy vlaku.
        if (world.map == MapType.MOUNTAINS && abs(dz) > 3f && abs(z - AlpineRail.Z) <= abs(dz)) {
            val t = (AlpineRail.Z - z) / dz
            if (t in 0f..1f && AlpineRail.hitTrain(x + t * dx, y + t * dy, AlpineRail.Z,
                    type.radius, totalTime - (1f - t) * dt)) {
                x += t * dx
                y += t * dy
                z = AlpineRail.Z
                crash(CrashReason.TRAIN)
                return
            }
        }
        x += dx
        y += dy
        z += dz
        verticalSpeed = dy / dt
        distance += sqrt(dx * dx + dz * dz)

        checkCollisions()
        if (phase == FlightPhase.AIRBORNE) maxAltitudeAgl = max(maxAltitudeAgl, altitudeAgl)
    }

    // ------------------------------------------------------------------ vrtulník

    private fun updateHeliGround(dt: Float, p: Float) {
        pedalTurn = 0f
        rotorSpin = min(1f, rotorSpin + dt / if (type.drone) 1f else HELI_SPIN_UP)
        speed = approach(speed, 0f, dt, 1.5f)
        bank = approach(bank, 0f, dt, 6f)
        pitch = approach(pitch, 0f, dt, 4f)
        val base = y - type.gearHeight
        x += sin(heading) * speed * dt
        z -= cos(heading) * speed * dt
        val lh = landingHeight()
        if (lh > base + 1.2f) {
            // ve skluzu narazil do zdi – nevyskočí na střechu
            crash(CrashReason.BUILDING)
            return
        }
        if (lh < base - 1.5f) {
            // sjel ze střechy – zase letí
            phase = FlightPhase.AIRBORNE
            verticalSpeed = 0f
            return
        }
        y = lh + type.gearHeight
        verticalSpeed = 0f
        if (speed > 1f) {
            // klouže po zemi – stromy a sloupy elektráren pořád překáží
            aircraftHit(if (type.drone) world.roofTop(x, z) else null)?.let { crash(it); return }
        }
        if (rotorSpin >= 1f && p > HELI_HOLD) {
            phase = FlightPhase.AIRBORNE
            hasTakenOff = true
            verticalSpeed = 1.5f
            y += 0.05f
        }
    }

    private fun updateHeliAir(dt: Float, r: Float, p: Float) {
        airTime += dt
        rotorSpin = 1f
        val hold = hoverInput
        // kolem neutrálu drží výšku, mimo něj rychle stoupá/klesá
        val pp = if (abs(p) < HELI_HOLD) 0f else (p - sign(p) * HELI_HOLD) / (1f - HELI_HOLD)
        // Při visu jde jemněji dávkovat dosednutí na střechu, plná výchylka zůstává stejná.
        val lift = if (hold) pp * (0.35f + 0.65f * abs(pp)) else pp
        var targetVy = if (lift >= 0f) lift * HELI_CLIMB else lift * HELI_SINK
        if (y > type.ceiling) targetVy = min(targetVy, -1f)
        verticalSpeed = approach(verticalSpeed, targetVy, dt, 3.2f)

        val before = speed
        if (hold) {
            // Z plné rychlosti do visu za necelé 2 s na cca 40 m. Záporný cíl
            // dojezd opravdu ukončí a omezení zpomalení zjemní začátek manévru.
            speed = max(0f, max(speed - 84f * dt, approach(speed, -2f, dt, 2f)))
        } else {
            // U země a nad střechami letí pomalu. U cíle záchrany zastaví i bez tlačítka.
            val assist = hoverAssist.coerceIn(0f, 1f)
            val targetSpeed = type.maxSpeed * World.smoothstep(2f, 25f, heightAboveLanding()) * (1f - assist)
            speed = approach(speed, targetSpeed, dt, 0.35f + 2f * assist)
        }

        // Ve visu přebírá zatáčení ocasní rotor, trup se srovná a otáčí na místě.
        val pedals = if (hold) 1f - World.smoothstep(0f, 28f, speed) else 0f
        bank = approach(bank, r * maxBank * (1f - pedals), dt, type.bankRate)
        if (hold || pedalTurn != 0f) {
            val yaw = rad(70f) * r * pedals
            pedalTurn = approach(pedalTurn, yaw, dt, if (abs(yaw) < abs(pedalTurn)) 14f else 8f)
            if (abs(pedalTurn) < 0.0001f) pedalTurn = 0f
        }
        heading += (maxTurn * (bank / maxBank) + pedalTurn) * dt
        wrapHeading()

        // Při brzdění zvednout nos, před zastavením ho zase plynule srovnat.
        val lean = if (hold) rad(13f) * World.smoothstep(0f, 32f, speed) else -rad(8f) * (speed / type.maxSpeed)
        pitch = approach(pitch, lean + verticalSpeed * 0.008f, dt, if (hold) 4f else 2f)

        val travelSpeed = if (hold) (before + speed) * 0.5f else speed
        val dx = sin(heading) * travelSpeed * dt
        val dz = -cos(heading) * travelSpeed * dt
        x += dx
        z += dz
        y += verticalSpeed * dt
        distance += sqrt(dx * dx + dz * dz)

        checkCollisions()
        if (phase == FlightPhase.AIRBORNE) maxAltitudeAgl = max(maxAltitudeAgl, altitudeAgl)
    }

    // ------------------------------------------------------------------ vzducholoď

    private fun updateAirshipAir(dt: Float, r: Float, p: Float) {
        airTime += dt
        rotorSpin = 1f
        // S otevřeným ventilem se pára nehromadí. Prázdný kotel tak necuká při každém dotopení.
        steam = if (boostInput) max(0f, steam - dt * 0.16f) else min(1f, steam + dt * 0.025f)
        bank = approach(bank, r * maxBank, dt, type.bankRate)
        val pp = if (abs(p) < HELI_HOLD) 0f else (p - sign(p) * HELI_HOLD) / (1f - HELI_HOLD)
        var targetVy = if (pp >= 0f) pp * AIRSHIP_CLIMB else pp * AIRSHIP_SINK
        if (y > type.ceiling) targetVy = min(targetVy, -1f)
        verticalSpeed = approach(verticalSpeed, targetVy, dt, 1.1f)

        val cruise = if (boosting) AIRSHIP_BOOST else type.maxSpeed
        val targetSpeed = cruise * World.smoothstep(3f, 20f, heightAboveLanding())
        speed = approach(speed, targetSpeed, dt, if (boosting) 0.6f else 0.3f)

        heading += maxTurn * (bank / maxBank) * dt
        wrapHeading()
        // líné houpání velkého balonu
        pitch = approach(pitch, verticalSpeed * 0.012f + sin(totalTime * 0.7f) * 0.012f, dt, 1.5f)

        val dx = sin(heading) * speed * dt
        val dz = -cos(heading) * speed * dt
        x += dx
        z += dz
        y += verticalSpeed * dt
        distance += sqrt(dx * dx + dz * dz)

        checkCollisions()
        if (phase == FlightPhase.AIRBORNE) maxAltitudeAgl = max(maxAltitudeAgl, altitudeAgl)
    }

    // ------------------------------------------------------------------ FPV dron

    private fun updateDroneAir(dt: Float, r: Float, p: Float) {
        airTime += dt
        rotorSpin = 1f
        steer(dt, r, p, stallLimit = false)
        // střemhlav zrychluje, do kopce zpomaluje; nikdy nepadá
        val targetSpeed = (type.maxSpeed - 18f * sin(pitch)).coerceIn(22f, DRONE_DIVE)
        speed = approach(speed, targetSpeed, dt, 1.6f)

        if (flipTime > 0f) {
            flipTime -= dt
            // Plynulý rozběh a dobrzdění salta v pohledu z FPV kamery.
            val t = (1f - flipTime / FLIP_TIME).coerceAtMost(1f)
            flipRoll = flipDir * TWO_PI * lerpF(t, t * t * (3f - 2f * t), 0.65f)
            if (flipTime <= 0f) {
                flipTime = 0f
                flipRoll = 0f
                flips++
            }
        }

        val cp = cos(pitch)
        val dx = sin(heading) * cp * speed * dt
        val dz = -cos(heading) * cp * speed * dt
        val dy = sin(pitch) * speed * dt
        x += dx
        y += dy
        z += dz
        verticalSpeed = dy / dt
        distance += sqrt(dx * dx + dz * dz)

        checkCollisions()
        if (phase == FlightPhase.AIRBORNE) maxAltitudeAgl = max(maxAltitudeAgl, altitudeAgl)
    }

    /** Stejné kontaktní body při letu i dojezdu, pohyblivá souprava je v čase simulace. */
    private fun aircraftHit(roof: Float? = null): CrashReason? {
        // Koule dronu přesahuje podvozek. Vyrovnat ji jen těsně nad střechou,
        // aby při průletu okolo stěn a lopatek zůstal skutečný střed dronu.
        if (type.drone && roof != null) {
            return contact(x, max(y, roof + type.radius + 0.002f), z, type.radius)
        }
        if (type.helicopter) return contact(x, y + 1.5f, z, 3f)
        if (!type.airship) return contact(x, y, z, type.radius)
        val gondolaRadius = 3.5f
        val fx = sin(heading) * 19f
        val fz = -cos(heading) * 19f
        return contact(x, y, z, 8.5f)
            ?: contact(x + fx, y, z + fz, 6.5f)
            ?: contact(x - fx, y, z - fz, 6.5f)
            ?: contact(x, y - gearHeight + gondolaRadius + 0.02f, z, gondolaRadius)
    }

    private fun contact(x: Float, y: Float, z: Float, r: Float): CrashReason? {
        if (world.map == MapType.COUNTRYSIDE && BalloonFestival.hit(x, y, z, r, totalTime)) return CrashReason.BALLOON
        if (world.map == MapType.MOUNTAINS && AlpineRail.hitTrain(x, y, z, r, totalTime)) return CrashReason.TRAIN
        if (world.map == MapType.MOUNTAINS && Cableway.hitCar(x, y, z, r, totalTime)) return CrashReason.CABLE
        return when (world.hitAircraft(x, y, z, r, turbineSweep)) {
            ObstacleKind.CABLE -> CrashReason.CABLE
            ObstacleKind.BUILDING -> CrashReason.BUILDING
            ObstacleKind.CARRIER -> CrashReason.CARRIER
            ObstacleKind.BRIDGE -> if (world.map == MapType.MOUNTAINS && RailMouth.hit(x, y, z, r))
                CrashReason.TUNNEL else CrashReason.BRIDGE
            ObstacleKind.TREE -> CrashReason.TREE
            ObstacleKind.TURBINE -> CrashReason.TURBINE
            ObstacleKind.ROCK -> CrashReason.ROCK
            ObstacleKind.CACTUS -> CrashReason.CACTUS
            null -> null
        }
    }

    // ------------------------------------------------------------------ kolize

    private fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t

    /** Výška nad místem, kam by svislý stroj dosedl (terén nebo střecha) – nad střechou jde zpomalit. */
    private fun heightAboveLanding(): Float = y - landingHeight() - type.gearHeight

    /** Při pomalém přiblížení ukázat vzdálenost podvozku od plochy pod strojem. */
    internal fun roofClearance(): Int {
        if (!type.vertical || speed > verticalTouchdownSpeed || phase == FlightPhase.CRASHED) return -1
        val roof = world.roofTop(x, z) ?: return -1
        val height = y - gearHeight - roof
        return if (height in -0.5f..65f) height.roundToInt().coerceAtLeast(0) else -1
    }

    /** Kam může dosednout svislý stroj, včetně rovných střech. */
    private fun landingHeight(): Float {
        val gh = max(world.groundHeight(x, z), World.SEA_LEVEL)
        if (!type.vertical) return gh
        val roof = world.roofTop(x, z) ?: return gh
        return max(gh, roof)
    }

    private fun checkCollisions() {
        val heli = type.vertical
        if (!heli && world.onCarrier(x, z) && y - gearHeight <= Carrier.DECK) {
            if (type != AircraftType.FIGHTER || y < Carrier.DECK || abs(x - Carrier.X) > 18f) {
                crash(CrashReason.CARRIER)
                return
            }
            wireZ = Carrier.catchWire(z + 6f)
            if (wireZ.isNaN() || abs(x - Carrier.X) > 13f || abs(heading) > rad(9f) ||
                abs(bank) > rad(14f) || abs(pitch) > rad(8f) || verticalSpeed < -5.7f ||
                speed !in 62f..105f) {
                crash(CrashReason.DECK)
                return
            }
            deckRun = true
            phase = FlightPhase.ROLLING
            touchdownVs = verticalSpeed
            landings++
            lastLandingOnRunway = false
            verticalSpeed = 0f
            y = Carrier.DECK + gearHeight
            airBrakeInput = false
            airBrake = 0f
            rollSpin.release()
            loopSpin.release()
            clearManeuver()
            brake = true
            arrest = 0f
            return
        }
        val roof = if (heli) world.roofTop(x, z) else null
        val terrain = world.groundHeight(x, z)
        val sea = roof == null && terrain < World.SEA_LEVEL
        floatsOverWater = floats && sea
        val gh = if (floatsOverWater) World.SEA_LEVEL else if (roof != null) max(roof, terrain) else terrain
        if (ditching && sea && y <= World.SEA_LEVEL + RiverGlide.CONTACT) {
            val fail = RiverGlide.touchdown(this)
            if (fail != null) {
                crash(fail)
                return
            }
            touchdownVs = verticalSpeed
            verticalSpeed = 0f
            y = World.SEA_LEVEL + RiverGlide.CONTACT
            landings++
            lastLandingOnRunway = false
            phase = FlightPhase.ROLLING
            return
        }
        if (sea && !floats && y - gearHeight * 0.5f <= World.SEA_LEVEL) {
            crash(CrashReason.WATER)
            return
        }
        if (roof != null && y - type.gearHeight < roof - 2.5f) {
            // do budovy vletěl ze strany (hluboko pod střechou) – na střechu se nepřenese
            crash(CrashReason.BUILDING)
            return
        }
        if (y - gearHeight <= gh) {
            // svislé stroje musí dosednout pomalu, zpříma a ne uprostřed salta
            val upright = abs(bank) < rad(15f) && if (heli) abs(pitch) < rad(35f) else pitch > -rad(8f)
            val slowEnough = !heli || speed * abs(cos(pitch)) <= verticalTouchdownSpeed
            val gentle = verticalSpeed > -4.5f && upright && slowEnough && flipTime <= 0f
            if (gentle && !ditching && (heli || floatsOverWater || world.onRunway(x, z))) {
                // Po měkkém dosednutí převezmou u stíhačky brzdění kola.
                flipTime = 0f
                flipRoll = 0f
                rollSpin.release()
                loopSpin.release()
                clearManeuver()
                touchdownVs = verticalSpeed
                lastLandingOnRunway = world.onRunway(x, z)
                airBrakeInput = false
                airBrake = 0f
                if (type == AircraftType.FIGHTER) {
                    approach.reset()
                    brake = true
                }
                if (soaring != null) {
                    soaring.reset()
                    brake = true
                    taxiTarget = if (z >= 0f) 0f else PI.toFloat()
                }
                if (landingFlaps) {
                    brake = true
                    landingFlaps = false
                }
                landings++
                waterDistance = 0f
                y = gh + gearHeight
                phase = FlightPhase.ROLLING
                pitch = 0f
                verticalSpeed = 0f
                return
            }
            crash(
                when {
                    floatsOverWater -> CrashReason.WATER
                    world.map == MapType.MOUNTAINS && gh > world.airportHeight + 150f -> CrashReason.MOUNTAIN
                    // stěna kaňonu: kousek vedle je terén o hodně výš nebo níž
                    world.map == MapType.CANYONS && world.steepness(x, z) > 0.9f -> CrashReason.ROCK
                    else -> CrashReason.TERRAIN
                }
            )
            y = gh + 0.5f
            return
        }
        aircraftHit(roof)?.let { crash(it) }
    }

    /** Nejvyšší vodorovná rychlost, při které svislý stroj ještě přistane (m/s). */
    private val verticalTouchdownSpeed = when (type) {
        AircraftType.HELICOPTER -> 25f
        AircraftType.AIRSHIP -> 22f
        AircraftType.DRONE -> 30f
        else -> Float.MAX_VALUE
    }

    private fun crash(reason: CrashReason) {
        hoverInput = false
        phase = FlightPhase.CRASHED
        crashReason = reason
        speed = 0f
        verticalSpeed = 0f
    }
}
