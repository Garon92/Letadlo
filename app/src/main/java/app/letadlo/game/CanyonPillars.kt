package app.letadlo.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Izolované zbytky pískovcové plošiny. Sdílený profil pro výškovou síť, mapu i kolize. */
internal object CanyonPillars {
    // Rozhraní buněk s oblouky v Canyon.archZ. Střed oblouku je vždy alespoň 420 m od něj.
    private const val STEP = 2100f
    // Vrchol musí zachytit i nejhrubší síť FarMesher.
    private const val GRID = 4f * World.CELL

    fun height(x: Float, z: Float, fromAxis: Float, riverDistance: Float, rough: Float, h: Float): Float {
        if (fromAxis > 620f || h >= 480f || (z > -5600f && z < 14000f)) return h
        val gap = min(fromAxis, riverDistance)
        if (gap <= 96f) return h

        // Na přímce za obloukem -5 leží průlet mezi věžemi téměř kolmo k náletu.
        // Oblouk -4 a celé předpolí startu stíhačky ponecháme volné.
        if (z > -11400f && z < -7000f) {
            if (z > -10440f || z < -11080f) return h
            return if (x < -680f) {
                rock(x, z, x + 880f, z + 10640f, 143f, 391f, .27f, gap, rough, h)
            } else {
                rock(x, z, x + 480f, z + 10880f, 124f, 262f, -.21f, gap, rough, h)
            }
        }

        val slot = (z / STEP).roundToInt()
        val anchor = slot * STEP
        if (abs(z - anchor) > 320f) return h
        val key = Noise.hash(slot, 0, 317)
        if (slot != -3 && (key and 7) < 3) return h
        val cz = ((anchor / GRID).roundToInt() + ((key ushr 3) and 1)) * GRID
        if (abs(z - cz) > 190f) return h
        val mid = .5f * (Canyon.axis(cz) + Canyon.river(cz))
        val left = x < mid
        val tall = left == ((key and 32) == 0)
        val shape = (key ushr (if (left) 6 else 14)) and 255
        val offset = 216f + (shape ushr 3)
        val cx = ((mid + if (left) -offset else offset) / GRID).roundToInt() * GRID
        val rise = (if (tall) 306f else 182f) + .70f * (shape ushr 1)
        return rock(x, z, x - cx, z - cz, if (tall) 140f else 115f, rise,
            .07f * (shape and 7) - .24f, gap, rough, h)
    }

    private fun rock(
        x: Float, z: Float, dx: Float, dz: Float, radius: Float, rise: Float, skew: Float,
        gap: Float, rough: Float, h: Float,
    ): Float {
        val u = abs(dx + dz * skew)
        val v = abs(dz) * .95f
        val d = max(u, v) + .34f * min(u, v)
        if (d >= radius + 24f) return h

        // Zkosený půdorys, suť u paty, strmá stěna a odolnější čepice s erozní spárou.
        val grain = Noise.noise(x / 82f, z / 77f, 319)
        val t = (d + 13f * grain + 10f * rough) / radius
        if (t >= 1f) return h
        val foot = .19f * (1f - World.smoothstep(.61f, 1f, t))
        val wall = .56f * (1f - World.smoothstep(.47f, .74f, t))
        val split = if (radius > 130f) {
            World.smoothstep(0f, .16f * radius, abs(dx + .23f * dz + .15f * radius))
        } else 1f
        val cap = (.10f + .15f * split) * (1f - World.smoothstep(.30f, .46f, t))
        val relief = rise + 30f * grain + 29f * rough + .15f * dx
        val clear = World.smoothstep(96f, 145f, gap)
        return max(h, 8f + clear * relief * (foot + wall + cap))
    }
}
