package app.letadlo.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

enum class FlightPhase { ROLLING, AIRBORNE, CRASHED }

enum class CrashReason(val text: String) {
    TERRAIN("Náraz do země."),
    MOUNTAIN("Náraz do hory."),
    BUILDING("Náraz do budovy."),
    TREE("Zachycení o stromy."),
    TURBINE("Náraz do větrné elektrárny."),
    WATER("Pád do vody."),
    OFF_RUNWAY("Sjetí z dráhy."),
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
        /** Od tohoto vstupu se letadlo volně točí (výkrut, looping). */
        const val FREE_START = 1.05f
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
    private val loopRate = rad(type.loopRateDeg)
    private var rollAcc = 0f
    private var loopAcc = 0f

    /** Dokončené výkruty a loopingy (pro body). */
    var rolls = 0; private set
    var loops = 0; private set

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
        get() = type.airship && boostInput && steam > 0.02f && phase == FlightPhase.AIRBORNE

    fun addSteam(v: Float) {
        steam = (steam + v).coerceIn(0f, 1f)
    }

    val gearHeight: Float get() = type.gearHeight

    val altitudeAgl: Float get() = y - max(world.groundHeight(x, z), World.SEA_LEVEL) - type.gearHeight

    /** Je možné vzlétnout (letadlo má rychlost, vrtulník roztočený rotor)? */
    val readyForTakeoff: Boolean
        get() = if (type.vertical) rotorSpin >= 1f else speed >= type.rotateSpeed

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
        y = world.groundHeight(x, z) + type.gearHeight
        phase = FlightPhase.ROLLING
        crashReason = null
        totalTime = 0f
        airTime = 0f
        distance = 0f
        maxAltitudeAgl = 0f
        hasTakenOff = false
        rotorSpin = 0f
        brake = false
        steam = 1f
        boostInput = false
        flipTime = 0f
        flipRoll = 0f
        flips = 0
        rolls = 0
        loops = 0
        rollAcc = 0f
        loopAcc = 0f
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

    /** Srážka ve vzduchu s jiným letadlem. */
    fun collideMidAir() {
        if (phase != FlightPhase.CRASHED) crash(CrashReason.MIDAIR)
    }

    /** Umístí letadlo rovnou do vzduchu (pro testy). */
    fun placeInAir(px: Float, py: Float, pz: Float, headingRad: Float, spd: Float) {
        reset()
        x = px; y = py; z = pz
        heading = headingRad
        speed = spd
        phase = FlightPhase.AIRBORNE
        hasTakenOff = true
        rotorSpin = 1f
    }

    /**
     * @param rollIn  -1..1, kladné = zatáčka doprava
     * @param pitchIn -1..1, kladné = nos nahoru / stoupání
     */
    fun update(dt: Float, rollIn: Float, pitchIn: Float) {
        if (phase == FlightPhase.CRASHED || dt <= 0f) return
        val r = rollIn.coerceIn(-MAX_INPUT, MAX_INPUT)
        val p = pitchIn.coerceIn(-MAX_INPUT, MAX_INPUT)
        // vrtulník a vzducholoď akrobacii neumí – berou jen běžný rozsah
        val r1 = r.coerceIn(-1f, 1f)
        val p1 = p.coerceIn(-1f, 1f)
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
                FlightPhase.ROLLING -> updateGround(dt, p1)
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
        val accel = if (brake) -7f else type.groundThrust - type.drag * speed * speed - ROLL_FRICTION
        speed = max(0f, speed + accel * dt)
        bank = approach(bank, 0f, dt, 6f)
        val canRotate = speed >= type.rotateSpeed && !brake
        val wantPitch = if (canRotate && p > 0.12f) min(p * maxPitchUp, maxRotatePitch) else 0f
        pitch = approach(pitch, wantPitch, dt, 3f)
        val step = speed * dt
        x += sin(heading) * step
        z -= cos(heading) * step
        y = world.groundHeight(x, z) + type.gearHeight
        verticalSpeed = 0f
        if (canRotate && pitch > rad(2f)) {
            phase = FlightPhase.AIRBORNE
            hasTakenOff = true
            return
        }
        if (!world.onRunway(x, z)) crash(CrashReason.OFF_RUNWAY)
    }

    /**
     * Řízení náklonu a sklonu. V běžném rozsahu vstupu (±1) se letadlo drží
     * cílového úhlu (stabilní a snadné). Za plnou výchylkou se volně točí:
     * výkrut kolem podélné osy, looping přes hlavu (nebo dolů). Po puštění zpět
     * do běžného rozsahu se srovná nejkratší cestou (z půl loopingu vznikne obrat).
     */
    private fun steer(dt: Float, r: Float, p: Float, stallLimit: Boolean) {
        val freeRoll = abs(r) > FREE_START && rollRate > 0f
        if (freeRoll) {
            val k = ((abs(r) - FREE_START) / (MAX_INPUT - FREE_START)).coerceIn(0.15f, 1f)
            val d = sign(r) * rollRate * k * dt
            bank = wrapPi(bank + d)
            rollAcc += abs(d)
            if (rollAcc >= TWO_PI) {
                rollAcc -= TWO_PI
                rolls++
            }
        } else {
            rollAcc = 0f
        }

        val pIn = if (y > type.ceiling) min(p, 1f) else p
        val freePitch = abs(pIn) > FREE_START && loopRate > 0f
        if (freePitch) {
            val k = ((abs(pIn) - FREE_START) / (MAX_INPUT - FREE_START)).coerceIn(0.15f, 1f)
            val d = sign(pIn) * loopRate * k * dt * if (pIn < 0f) 0.75f else 1f
            pitch = wrapPi(pitch + d)
            loopAcc += abs(d)
            if (loopAcc >= TWO_PI) {
                loopAcc -= TWO_PI
                loops++
            }
        } else {
            loopAcc = 0f
            normalizeUpright()
            val pc = pIn.coerceIn(-1f, 1f)
            var targetPitch = if (pc >= 0f) pc * maxPitchUp else pc * maxPitchDown
            if (y > type.ceiling) targetPitch = min(targetPitch, -rad(3f))
            val stall = type.stallSpeed
            if (stallLimit && speed < stall + 6f) {
                // při malé rychlosti padá nos dolů
                val k = ((stall + 6f - speed) / 12f).coerceIn(0f, 1f)
                targetPitch = min(targetPitch, lerpF(targetPitch, -rad(25f), k))
            }
            pitch = approach(pitch, targetPitch, dt, type.pitchRate)
        }

        if (!freeRoll) {
            val targetBank = r.coerceIn(-1f, 1f) * maxBank
            bank = wrapPi(bank + wrapPi(targetBank - bank) * (1f - exp(-type.bankRate * dt)))
        }

        // kurz mění vodorovná složka vztlaku; vzhůru nohama se zatáčí obráceně
        val turnSign = if (cos(pitch) >= 0f) 1f else -1f
        heading += maxTurn * (sin(bank) / sinMaxBank) * turnSign * dt
        wrapHeading()
    }

    /** Stejná poloha zapsaná s nosem nad/pod obzorem (|sklon| ≤ 90°) – po loopingu. */
    private fun normalizeUpright() {
        val half = (PI / 2).toFloat()
        if (abs(pitch) <= half) return
        pitch = if (pitch > 0f) PI.toFloat() - pitch else -PI.toFloat() - pitch
        heading = wrapPi(heading + PI.toFloat())
        bank = wrapPi(bank + PI.toFloat())
    }

    private fun updateAir(dt: Float, r: Float, p: Float) {
        airTime += dt
        steer(dt, r, p, stallLimit = true)
        val stall = type.stallSpeed

        // v zatáčce trochu víc odporu, ve stoupání ubývá rychlost, v klesání přibývá
        val bankDrag = 1f + 0.35f * abs(sin(bank))
        val accel = type.thrust - type.drag * bankDrag * speed * speed - G * sin(pitch) * 0.85f
        speed = (speed + accel * dt).coerceIn(type.minSpeed, type.maxSpeed)

        val sink = if (speed < stall) (stall - speed) * 1.3f else 0f
        val cp = cos(pitch)
        val dx = sin(heading) * cp * speed * dt
        val dz = -cos(heading) * cp * speed * dt
        val dy = sin(pitch) * speed * dt - sink * dt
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
            val hit = when {
                type.airship -> airshipHit()
                type.drone -> world.hitObstacle(x, y, z, type.radius)
                else -> world.hitObstacle(x, y + 1.5f, z, 3f)
            }
            when (hit) {
                ObstacleKind.BUILDING -> { crash(CrashReason.BUILDING); return }
                ObstacleKind.TREE -> { crash(CrashReason.TREE); return }
                ObstacleKind.TURBINE -> { crash(CrashReason.TURBINE); return }
                null -> Unit
            }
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
        bank = approach(bank, r * maxBank, dt, type.bankRate)
        // kolem neutrálu drží výšku, mimo něj rychle stoupá/klesá
        val pp = if (abs(p) < HELI_HOLD) 0f else (p - sign(p) * HELI_HOLD) / (1f - HELI_HOLD)
        var targetVy = if (pp >= 0f) pp * HELI_CLIMB else pp * HELI_SINK
        if (y > type.ceiling) targetVy = min(targetVy, -1f)
        verticalSpeed = approach(verticalSpeed, targetVy, dt, 3.2f)

        // u země (i nad střechou) se vrtulník vznáší a jen pomalu popojíždí, výš zrychlí
        val agl = heightAboveLanding()
        val targetSpeed = type.maxSpeed * World.smoothstep(2f, 25f, agl) * (1f - hoverAssist.coerceIn(0f, 1f))
        // u cíle záchrany (hoverAssist) přibrzdí rychleji, ať nad ním jde zastavit
        speed = approach(speed, targetSpeed, dt, 0.35f + 2f * hoverAssist.coerceIn(0f, 1f))

        heading += maxTurn * (bank / maxBank) * dt
        wrapHeading()

        // nos se při letu dopředu sklopí
        pitch = approach(pitch, -rad(8f) * (speed / type.maxSpeed) + verticalSpeed * 0.008f, dt, 2f)

        val dx = sin(heading) * speed * dt
        val dz = -cos(heading) * speed * dt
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
        // kotel páru pomalu doplňuje, zrychlení ji spotřebovává
        steam = if (boosting) max(0f, steam - dt * 0.16f) else min(1f, steam + dt * 0.025f)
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
            flipRoll = flipDir * (1f - max(0f, flipTime) / FLIP_TIME) * (2f * PI.toFloat())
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

    /** Vzducholoď je dlouhá – kontroluje se příď, střed, záď balonu a gondola. */
    private fun airshipHit(): ObstacleKind? {
        val fx = sin(heading)
        val fz = -cos(heading)
        return world.hitObstacle(x, y, z, 8.5f)
            ?: world.hitObstacle(x + fx * 19f, y, z + fz * 19f, 6.5f)
            ?: world.hitObstacle(x - fx * 19f, y, z - fz * 19f, 6.5f)
            ?: world.hitObstacle(x, y - 10.5f, z, 3.5f)
    }

    // ------------------------------------------------------------------ kolize

    private fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t

    /** Výška nad místem, kam by svislý stroj dosedl (terén nebo střecha) – nad střechou jde zpomalit. */
    private fun heightAboveLanding(): Float = y - landingHeight() - type.gearHeight

    /** Kam může dosednout: terén, u vrtulníku i rovné střechy. */
    private fun landingHeight(): Float {
        val gh = max(world.groundHeight(x, z), World.SEA_LEVEL)
        if (!type.vertical) return gh
        val roof = world.roofTop(x, z) ?: return gh
        return max(gh, roof)
    }

    private fun checkCollisions() {
        val heli = type.vertical
        val roof = if (heli) world.roofTop(x, z) else null
        val gh = if (roof != null) max(roof, world.groundHeight(x, z)) else world.groundHeight(x, z)
        if (roof == null && gh < World.SEA_LEVEL && y - type.gearHeight * 0.5f <= World.SEA_LEVEL) {
            crash(CrashReason.WATER)
            return
        }
        if (roof != null && y - type.gearHeight < roof - 2.5f) {
            // do budovy vletěl ze strany (hluboko pod střechou) – na střechu se nepřenese
            crash(CrashReason.BUILDING)
            return
        }
        if (y - type.gearHeight <= gh) {
            // svislé stroje musí dosednout pomalu, zpříma a ne uprostřed salta
            val upright = abs(bank) < rad(15f) && if (heli) abs(pitch) < rad(35f) else pitch > -rad(8f)
            val slowEnough = !heli || speed * abs(cos(pitch)) <= verticalTouchdownSpeed
            val gentle = verticalSpeed > -4.5f && upright && slowEnough && flipTime <= 0f
            if (gentle && (heli || world.onRunway(x, z))) {
                // přistání – letadlo pokračuje po dráze (motor táhne dál), vrtulník stojí
                flipTime = 0f
                flipRoll = 0f
                touchdownVs = verticalSpeed
                lastLandingOnRunway = world.onRunway(x, z)
                landings++
                y = gh + type.gearHeight
                phase = FlightPhase.ROLLING
                pitch = 0f
                verticalSpeed = 0f
                return
            }
            crash(if (world.map == MapType.MOUNTAINS && gh > world.airportHeight + 150f) CrashReason.MOUNTAIN else CrashReason.TERRAIN)
            y = gh + 0.5f
            return
        }
        // vrtulník: kolizní koule nad ližinami, aby šlo sednout na střechu i z ní vzlétnout
        val hit = when {
            type.airship -> airshipHit()
            type.drone -> world.hitObstacle(x, y, z, type.radius)
            heli -> world.hitObstacle(x, y + 1.5f, z, 3f)
            else -> world.hitObstacle(x, y, z, type.radius)
        }
        when (hit) {
            ObstacleKind.BUILDING -> crash(CrashReason.BUILDING)
            ObstacleKind.TREE -> crash(CrashReason.TREE)
            ObstacleKind.TURBINE -> crash(CrashReason.TURBINE)
            null -> Unit
        }
    }

    /** Nejvyšší vodorovná rychlost, při které svislý stroj ještě přistane (m/s). */
    private val verticalTouchdownSpeed = when (type) {
        AircraftType.HELICOPTER -> 25f
        AircraftType.AIRSHIP -> 22f
        AircraftType.DRONE -> 30f
        else -> Float.MAX_VALUE
    }

    private fun crash(reason: CrashReason) {
        phase = FlightPhase.CRASHED
        crashReason = reason
        speed = 0f
        verticalSpeed = 0f
    }
}
