package app.letadlo.game

import app.letadlo.game.World.Companion.lerp
import app.letadlo.game.World.Companion.smoothstep
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Souostroví s průlivem mezi útesy, dvěma písečnými kosami a letištěm v moři. */
internal object Islands {
    const val LANE_X = -2800f
    const val LIGHT_X = LANE_X + 140f
    const val LIGHT_Y = 16f
    const val LIGHT_Z = -4440f
    private const val DEEP = -24f
    private const val CELL = 1680f

    // Ostrůvky u letiště. Na každém je uprostřed mýtina pro záchranáře.
    class Cay(val x: Float, val z: Float, val radius: Float)
    val cays = listOf(Cay(-920f, 520f, 172f), Cay(1320f, 120f, 225f), Cay(-1420f, -960f, 245f))

    private fun island(x: Float, z: Float, rx: Float, rz: Float, peak: Float, ox: Float, oz: Float): Float {
        val u = x / rx
        val v = z / rz
        val d2 = u * u + v * v
        if (d2 >= 1.65f) return DEEP
        // Zakřivené zátoky a hřbety. Jen souš potřebuje jemný reliéf.
        val d = sqrt(d2)
        val relief = Noise.fbm(ox / 310f, oz / 310f, 2, 818)
        val edge = 1f - d + 0.24f * relief
        if (edge < 0f) return max(DEEP, edge * 105f)
        val shore = min(9f, edge * 46f)
        if (edge < 0.1f) return shore
        val ridge = Noise.ridged(ox / 220f, oz / 220f, 3, 848)
        val slope = (edge - 0.1f).coerceIn(0f, 0.94f)
        return shore + peak * slope * smoothstep(0f, 0.28f, slope) * (0.66f + 0.48f * ridge)
    }

    /** Jedno souostroví v buňce. Poloměr i posun středu mají rezervu až k jejímu okraji. */
    private fun offshore(x: Float, z: Float): Float {
        val i = floor(x / CELL).toInt()
        val j = floor(z / CELL).toInt()
        val u = x - (i + 0.405f + 0.19f * Noise.hash01(i, j, 811)) * CELL
        val v = z - (j + 0.405f + 0.19f * Noise.hash01(i, j, 812)) * CELL
        val rx = 220f + 300f * Noise.hash01(i, j, 813)
        val rz = 225f + 300f * Noise.hash01(i, j, 814)
        val peak = 55f + 320f * Noise.hash01(i, j, 815)
        return island(u, v, rx, rz, peak, x, z)
    }

    private fun lagoon(x: Float, z: Float): Float {
        val dx = x - LANE_X
        val side = abs(dx)
        // Dva výběžky po levoboku, členitá stěna napravo a dvojice štítů za průlivem.
        var h = if (dx < 0f) {
            max(island(dx + 695f, z + 4250f, 555f, 830f, 315f, x, z),
                island(dx + 835f, z + 5650f, 592f, 935f, 495f, x, z))
        } else {
            max(island(dx - 850f, z + 3930f, 537f, 685f, 253f, x, z),
                island(dx - 860f, z + 5380f, 593f, 818f, 413f, x, z))
        }
        // Bílé pláže na úpatí a prostor pro průlet podél lodí.
        val width = 87f + 124f * smoothstep(4420f, 4600f, -z) * smoothstep(5650f, 5300f, -z)
        h = min(h, (side - width) * 0.48f)
        if (abs(z - LIGHT_Z) < 188f && abs(x - LIGHT_X) < 164f) {
            val a = x - LIGHT_X
            val b = z - LIGHT_Z
            val radius = sqrt(a * a + b * b) + max(0f, -a - 46f) * 0.9f
            // Patka věže s domkem leží na rovině i po triangulaci po 20 m.
            val rock = LIGHT_Y - 13f * smoothstep(46f, 72f, radius) - 27f * smoothstep(67f, 130f, radius)
            h = max(h, rock)
        }
        return max(DEEP, min(h, (side - 72f) * 0.60f))
    }

    fun height(x: Float, z: Float): Float {
        val ax = abs(x)
        val az = abs(z)
        // Volný přílet od jihu i odlet od dráhy.
        if (ax < 280f && az < 9800f) return DEEP
        val lane = abs(x - LANE_X)
        if (lane < 31f && z in -11600f..-3000f) return DEEP
        if (ax < 1990f && z in -1520f..1270f) {
            for (i in cays.indices) {
                val cay = cays[i]
                val u = (x - cay.x) / cay.radius
                val v = (z - cay.z) / (cay.radius * 0.76f)
                val d2 = u * u + v * v
                if (d2 > 2.3f) continue
                val d = sqrt(d2) + 0.22f * Noise.noise(x / 127f, z / 127f, 919)
                return 6f - 3f * smoothstep(0.42f, 0.81f, d) - 27f * smoothstep(0.8f, 1.32f, d)
            }
            return DEEP
        }

        if (lane < 1490f && z in -6710f..-2880f) return lagoon(x, z)
        // Vně ručně tvarovaných zálivů zapustit náhodné vrcholy do moře
        // plynule. Na hranicích oblastí by jinak vznikaly kolmé stěny.
        val outsideCays = max(ax - 1990f, abs(z + 125f) - 1395f)
        val outsideBay = max(lane - 1490f, abs(z + 4795f) - 1915f)
        val approach = max(ax - 280f, az - 9800f)
        val channel = max(lane - 70f, abs(z + 7300f) - 4300f)
        val margin = min(min(outsideCays, outsideBay), min(approach, channel))
        return lerp(DEEP, offshore(x, z), smoothstep(0f, 520f, margin))
    }

    fun forest(x: Float, z: Float): Float {
        if (abs(x - LIGHT_X) < 31f && abs(z - LIGHT_Z) < 32f) return 0f
        for (i in cays.indices) {
            val c = cays[i]
            if (abs(x - c.x) < 56f && abs(z - c.z) < 56f) return 0f
        }
        return smoothstep(235f, 320f, abs(x)) * (0.79f + 0.32f * Noise.noise(x / 164f, z / 164f, 832))
    }

    fun ground(x: Float, z: Float, h: Float, ny: Float, out: FloatArray, o: Int) {
        val cover = smoothstep(3.1f, 7.5f, h)
        val moss = if (h > 3f) Noise.noise(x / 188f, z / 188f, 881) else 0f
        val cliff = smoothstep(0.84f, 0.49f, ny + moss * 0.2f)
        out[o] = lerp(0.99f, lerp(0.18f + 0.21f * moss, 0.32f, cliff), cover)
        out[o + 1] = lerp(0.91f, lerp(0.51f + 0.17f * moss, 0.32f, cliff), cover)
        out[o + 2] = lerp(0.68f, lerp(0.22f - 0.09f * moss, 0.31f, cliff), cover)
        out[o + 3] = 1f
    }
}
