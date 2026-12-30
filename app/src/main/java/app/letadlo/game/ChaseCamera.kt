package app.letadlo.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** Kompozice vnějšího pohledu. Vzdálenost vychází z rozpětí i délky stroje. */
class ChaseCamera(type: AircraftType) {
    val distance = when (type) {
        AircraftType.GLIDER -> 19.2f
        AircraftType.SPORT -> 13.6f
        AircraftType.FIGHTER -> 17.5f
        AircraftType.AIRLINER -> 45f
        AircraftType.HELICOPTER -> 16.4f
        AircraftType.BOMBER -> 40f
        AircraftType.AIRSHIP -> 80f
        AircraftType.DRONE -> 1.28f
    }

    val aim = when (type) {
        AircraftType.AIRSHIP -> .018f
        AircraftType.GLIDER -> .04f
        else -> .073f
    }

    /** Nouzové stanoviště filmového pohledu nad střechou, případně nad stromem či obloukem. */
    internal fun clearHeight(world: World, x: Float, y: Float, z: Float): Float {
        val ground = world.surfaceHeight(x, z)
        var height = maxOf(y, ground + 4f, (world.roofTop(x, z) ?: ground) + 4f)
        while (world.hitObstacleCached(x, height, z, 3f, null) != null && height < ground + 400f) {
            height += 10f
        }
        return height
    }
    val lift = when (type) {
        AircraftType.GLIDER -> .395f
        AircraftType.AIRSHIP -> 0.18f
        AircraftType.AIRLINER -> 0.22f
        AircraftType.FIGHTER, AircraftType.BOMBER -> 0.24f
        else -> 0.29f
    }

    // Exponenciální dojezd kamery v zatáčce jinak míří na vnější stěnu kaňonu.
    // Malý předstih ho vyrovná. Při výkrutu a loopingu zůstává osa v trupu.
    private val fullBank = FlightModel.rad(type.maxBankDeg)
    private val lead = min(0.29f, FlightModel.rad(type.maxTurnDeg) * 0.235f)

    /** Kolem horizontu sleduje 60 % sklonu. Přes svislici a při přepisu
     * úhlů po půlce loopingu zůstává směr pohledu v prostoru spojitý. */
    fun followPitch(pitch: Float, aerobatics: Float): Float =
        pitch - .2f * sin(2f * pitch) * (1f - aerobatics)

    fun turnLead(bank: Float, pitch: Float): Float {
        val turn = (bank / fullBank).coerceIn(-1f, 1f)
        val clear = 1f - World.smoothstep(fullBank, fullBank + 0.5f, abs(bank))
        return lead * turn * clear * (1f - World.smoothstep(0.6f, 1f, abs(pitch))) * (1f - focus)
    }

    /** Nárůst zorného pole i pro pomalejší stroje, při klesání a v těsných obratech. */
    fun extraFov(f: FlightModel): Float {
        if (f.phase != FlightPhase.AIRBORNE) return 0f
        val speed = f.speed / f.type.cruise
        val fast = World.smoothstep(0.5f, 1.22f, speed)
        val turn = abs(sin(f.bank))
        val low = 1f - World.smoothstep(8f, 95f, f.altitudeAgl)
        val rush = when {
            f.type.airship -> if (f.boosting) 5f else 0f
            f.type == AircraftType.FIGHTER -> 2f
            else -> 3f
        }
        return (fast * (rush + 2.8f * low) + 2.6f * turn) * (1f - focus)
    }

    // Vstupy z UI jsou poměrné k rozměrům obrazovky. Stav kamery mění jen GL vlákno.
    @Volatile private var targetYaw = 0f
    @Volatile private var targetPitch = 0f
    private var yaw = 0f
    private var pitch = 0f

    fun drag(x: Float, y: Float) {
        targetYaw = x.coerceIn(-0.5f, 0.5f) * (2 * PI).toFloat()
        targetPitch = (y * 2.4f).coerceIn(-1.1f, 1.1f)
    }

    fun release() = drag(0f, 0f)

    fun reset() {
        release()
        pitch = 0f
        yaw = 0f
        elevation = 0f
        azimuth = 0f
        focus = 0f
    }

    var azimuth = 0f
        private set
    var elevation = 0f
        private set
    var focus = 0f
        private set

    fun update(dt: Float, intro: Float, acrobatics: Float) {
        val speed = if (targetYaw == 0f && targetPitch == 0f) 5f else 16f
        val k = 1f - exp(-dt * speed)
        yaw += (targetYaw - yaw) * k
        pitch += (targetPitch - pitch) * k
        val stable = 1f - acrobatics
        azimuth = (yaw - 0.76f * intro) * stable
        elevation = pitch * stable
        focus = World.smoothstep(0f, 0.42f, maxOf(abs(yaw), abs(pitch))) * stable
    }

    /** Během prvního rozjezdu plynule srovnat pohled do osy ještě před vzletem. */
    fun intro(f: FlightModel): Float {
        if (f.hasTakenOff || f.phase != FlightPhase.ROLLING) return 0f
        val progress = if (f.type.vertical) f.rotorSpin else f.speed / f.type.rotateSpeed
        val end = if (f.type.vertical) 0.87f else min(0.87f, 4f * f.type.groundThrust / f.type.rotateSpeed)
        return 1f - World.smoothstep(0.02f, end, progress)
    }
}

/** Pomalý nálet vrtulníku. Spolu s trupem musí být vidět místo pod ním a celé lano.
 * Vzdálenost se odvozuje od místa zásahu, tedy i od střechy, ne od země pod domem. */
internal class RescueCamera {
    var blend = 0f
        private set
    var back = 21f
        private set
    var lift = 13f
        private set
    var down = 0f
        private set
    var offsetX = 0f
        private set
    var offsetZ = 0f
        private set

    var side = .53f
        private set
    var rear = .848f
        private set

    fun reset() { blend = 0f }

    fun update(dt: Float, f: FlightModel, goal: Goal?, focus: Float, pad: Box? = null, raft: Goal? = null) {
        var want = 0f
        val assist = if (pad != null && f.hoverInput) 1f else f.hoverAssist
        if ((goal != null || pad != null) && f.phase == FlightPhase.AIRBORNE && assist > 0f) {
            val targetX: Float
            val targetZ: Float
            val height: Float
            if (pad != null) {
                targetX = pad.centerX
                targetZ = pad.centerZ
                height = pad.top
            } else {
                checkNotNull(goal)
                targetX = goal.x
                targetZ = goal.z
                height = goal.y
            }
            val x = targetX - f.x
            val z = targetZ - f.z
            val near = 1f - World.smoothstep(18f * 18f, 60f * 60f, x * x + z * z)
            want = near * (1f - World.smoothstep(10f, 40f, f.speed)) *
                World.smoothstep(0f, 0.85f, assist)
            if (want > 0f) {
                val h = (f.y - height).coerceIn(0f, 88f)
                // Nad vodou sjet níž k boku trupu, ať je na laně vidět i člověk.
                val sea = raft != null && raft === goal && pad == null
                side = if (sea) .9397f else .530f
                rear = if (sea) .342f else .848f
                back = if (sea) 14.5f + .62f * h else 21f + .20f * h
                lift = if (sea) 3.6f + .12f * h else 13f + .46f * h
                down = if (sea) .434f * h else h * (.42f - .18f * World.smoothstep(0f, 55f, h))
                offsetX = x * 0.4f
                offsetZ = z * 0.4f
            }
        }
        // Po vytažení se cíl přepne na nemocnici. Původní kompozici necháme doznít.
        val rate = if (focus > 0f) 12f else if (want > blend) 3.8f else 2f
        blend += (want * (1f - focus) - blend) * (1f - exp(-dt * rate))
        if (blend < 0.0001f && want == 0f) blend = 0f
    }
}

/** Neměnný snímek volné kamery, předávaný z UI na GL vlákno. */
data class Orbit(val yaw: Float = -0.86f, val pitch: Float = 0.34f, val distance: Float = 1f) {
    fun drag(x: Float, y: Float) = copy(
        yaw = FlightModel.wrapPi(yaw + x * 2f * PI.toFloat()),
        pitch = (pitch + y * 2.4f).coerceIn(-1.35f, 1.35f),
    )

    fun zoom(scale: Float) = if (scale > 0f) copy(distance = (distance / scale).coerceIn(0.7f, 2.4f)) else this
}
