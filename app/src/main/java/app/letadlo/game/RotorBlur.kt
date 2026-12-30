package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pouze rozmazané listy. Náboj zůstává součástí neprůhledné kresby letadla.
 * Jedna oboustranná vrstva v rovině XY, přímá alfa pro GL_SRC_ALPHA.
 */
internal object RotorBlur {
    private val charcoal = floatArrayOf(.063f, .076f, .10f)
    private val black = floatArrayOf(.15f, .15f, .16f)
    private val orange = floatArrayOf(1f, .45f, .08f)
    private val gold = floatArrayOf(1f, .69f, .09f)
    private val white = floatArrayOf(.96f, .97f, 1f)

    // Ve směru otáčení (+Z) krátká náběžná hrana, za každým listem delší rozmazaná stopa.
    private val crescent = floatArrayOf(1f, .42f, .055f, 0f, 0f, 0f, 0f, .036f, .11f, .26f, .48f, .76f)

    /** Index odpovídá AircraftMeshes.rotors. Volá se při sestavování modelu. */
    fun mesh(type: AircraftType, index: Int): MeshData? = when (type) {
        AircraftType.SPORT -> if (index == 0) {
            // Z místa pilota prochází zlatý okraj těsně nad obzorem.
            disc(1.05f, 2, smooth(20, .92f),
                Ring(.10f, charcoal, .175f), Ring(.88f, charcoal, .048f),
                Ring(.88f, gold, .082f), Ring(.96f, gold, .105f), Ring(1f, gold, .012f))
        } else null
        AircraftType.BOMBER -> if (index in 0..3) {
            disc(1.75f, 3, smooth(10, .83f),
                Ring(.10f, charcoal, .28f), Ring(.88f, charcoal, .081f),
                Ring(.88f, gold, .145f), Ring(.96f, gold, .17f), Ring(1f, gold, .022f))
        } else null
        AircraftType.HELICOPTER -> when (index) {
            0 -> disc(5.6f, 4, crescent,
                Ring(.038f, black, .71f), Ring(.32f, black, .50f), Ring(.88f, black, .32f),
                Ring(.88f, gold, .44f), Ring(.96f, gold, .33f), Ring(1f, gold, .04f), bend = .18f)
            1 -> disc(.95f, 2, smooth(12, .78f),
                Ring(.10f, black, .27f), Ring(.88f, black, .086f),
                Ring(.88f, gold, .14f), Ring(.96f, gold, .19f), Ring(1f, gold, .02f))
            else -> null
        }
        AircraftType.DRONE -> if (index in 0..3) {
            val blade = if (index < 2) orange else black
            disc(.13f, 3, smooth(6, .86f),
                Ring(.12f, blade, .55f), Ring(.88f, blade, .205f),
                Ring(.88f, white, .135f), Ring(1f, white, .025f))
        } else null
        else -> null
    }

    private class Ring(val radius: Float, val paint: FloatArray, val alpha: Float)

    private fun smooth(steps: Int, floor: Float) = FloatArray(steps) {
        val w = .5f + .5f * cos((2.0 * PI * it / steps).toFloat())
        floor + (1f - floor) * w * w
    }

    private fun disc(radius: Float, blades: Int, profile: FloatArray, vararg rings: Ring, bend: Float = 0f): MeshData {
        val n = blades * profile.size
        val mb = MeshBuilder(n * rings.size, n * rings.lastIndex * 6)
        for (k in rings.indices) {
            val ring = rings[k]
            val r = ring.radius
            val paint = ring.paint
            val offset = r * (.055f - bend * r)
            for (i in 0 until n) {
                val angle = (2.0 * PI * i / n).toFloat() + offset
                mb.vertex(radius * r * cos(angle), radius * r * sin(angle), 0f, 0f, 0f, 1f,
                    paint[0], paint[1], paint[2], ring.alpha * profile[i % profile.size])
            }
            // Zlom barvy na 88 % rozpětí sdílí obrys. Žádné překrytí ani druhé přimíchání.
            if (k == 0 || rings[k - 1].radius == r) continue
            for (i in 0 until n) {
                val next = (i + 1) % n
                if (profile[i % profile.size] == 0f && profile[next % profile.size] == 0f) continue
                val a = (k - 1) * n + i
                val b = (k - 1) * n + next
                mb.tri(a, a + n, b + n)
                mb.tri(a, b + n, b)
            }
        }
        return mb.build()
    }
}
