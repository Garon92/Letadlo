package app.letadlo.game

import kotlin.math.abs
import kotlin.math.roundToInt

/** Dobrovolná trať za majákem. Start je vždy až mezi krajním pylonem a bójí. */
internal class WaterSlalom {
    companion object {
        const val COUNT = 10
        const val AXIS = Islands.LANE_X - 120f
        const val STEP = 320f
        const val FIRST = Islands.LIGHT_Z - 440f
        private const val LAST = FIRST - (COUNT - 1) * STEP
        private const val PENALTY = 3f
        fun side(i: Int) = if (i % 2 == 0) 1 else -1
        fun x(i: Int) = AXIS + side(i) * 9f
        fun z(i: Int) = FIRST - i * STEP
    }

    private var prevZ = Float.NaN
    private var prevX = 0f
    private var prevY = 0f
    private var prevTime = 0f
    private var start = 0f
    private var direction = 0
    private var next = 0
    private val foldedAt = FloatArray(COUNT) { -10f }
    private val foldSign = IntArray(COUNT)
    val active get() = direction != 0
    var passed = 0
        private set
    var misses = 0
        private set
    var result = 0f
        private set
    private var endTime = -10f

    fun reset() {
        direction = 0
        passed = 0
        misses = 0
        prevZ = Float.NaN
        endTime = -10f
        result = 0f
        foldedAt.fill(-10f)
    }

    /** Nafukovací sloup se pod křídlem ohne ve směru letu a opět se postaví. */
    fun bend(i: Int, time: Float): Float {
        val t = time - foldedAt[i]
        if (t !in 0f..3f) return 0f
        return foldSign[i] * 1.42f * World.smoothstep(0f, .22f, t) * (1f - World.smoothstep(.35f, 3f, t))
    }

    fun sample(x: Float, y: Float, z: Float, time: Float, popups: MutableList<Popup>) {
        val dz = prevZ - z
        if (active && (abs(x - AXIS) > 160f || y > 115f || time - start > 100f ||
                (z - z(next)) * direction > STEP + 95f)) {
            direction = 0
            passed = 0
            misses = 0
        }
        if (abs(dz) > 0f && abs(dz) < STEP * .5f && abs(x - AXIS) < 170f && time >= prevTime) {
            val dir = if (dz > 0f) 1 else -1
            val i = ((FIRST - z) / STEP).roundToInt()
            if (i in 0 until COUNT) {
                val dz0 = prevZ - z(i)
                val u = dz0 / dz
                if (u > 0f && u <= 1f) {
                    val offset = (World.lerp(prevX, x, u) - x(i)) * side(i)
                    val height = World.lerp(prevY, y, u)
                    val t = World.lerp(prevTime, time, u)
                    cross(i, dir, offset, height, t, popups)
                }
            }
        }
        prevX = x
        prevY = y
        prevZ = z
        prevTime = time
    }

    private fun cross(i: Int, dir: Int, offset: Float, height: Float, t: Float, popups: MutableList<Popup>) {
        val touch = abs(offset) < 8f && height <= 32f
        if (touch) {
            foldedAt[i] = t
            foldSign[i] = -dir
        }
        val clean = offset in 8f..45f && height in 3f..32f
        if (!active && clean && (i == 0 && dir > 0 || i == COUNT - 1 && dir < 0)) {
            direction = dir
            next = i
            passed = 0
            misses = 0
            start = t
            result = 0f
        }
        if (dir != direction || next != i) return

        passed++
        if (!clean) misses++
        next += dir
        if (passed == COUNT) {
            result = t - start + PENALTY * misses
            endTime = t
            direction = 0
            popups.add(Popup(if (misses == 0) "Čistý slalom!" else "Slalom · ${COUNT - misses}/$COUNT", 0, Fx.BIG))
        } else if (clean) {
            popups.add(Popup(if (passed == 1) "Start slalomu!" else "$passed/$COUNT", 0, Fx.WHOOSH))
        } else {
            val reason = when {
                touch -> "Zásah pylonu"
                height > 32f -> "Moc vysoko"
                height < 3f -> "Moc nízko"
                offset < 0f -> "Opačná strana"
                else -> "Za bójí"
            }
            popups.add(Popup("$reason  +3 s", 0, Fx.BAD))
        }
    }

    private fun seconds(t: Float): String {
        val tenths = (t * 10f).roundToInt()
        return "${tenths / 10},${tenths % 10} s"
    }

    fun hint(f: FlightModel): String? {
        if (active) {
            val turn = when {
                f.y > 32f -> "Klesni pod 32 m"
                f.y < 3f -> "Stoupej nad 3 m"
                side(next) * direction > 0 -> "Zprava →"
                else -> "← Zleva"
            }
            return "Slalom  ·  ${seconds(f.totalTime - start + misses * PENALTY)}  ·  $turn"
        }
        if (result > 0f && f.totalTime - endTime < 5f) {
            val extra = if (misses == 0) "bez chyby" else "včetně +${(PENALTY * misses).toInt()} s"
            return "Cíl  ·  ${seconds(result)}  ·  $extra"
        }
        if (f.y !in 3f..45f || abs(f.x - AXIS) > 160f) return null
        if (f.z - FIRST in 200f..565f && abs(f.heading) < .64f)
            return "Slalom vlevo · mezi modrý pylon a bóji."
        if (LAST - f.z in 200f..565f && abs(f.heading) > 2.5f)
            return "Slalom · mezi červený pylon a bóji."
        return null
    }
}
