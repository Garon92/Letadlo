package app.letadlo.game

import kotlin.math.abs
import kotlin.math.max

/** Čtyři normalizované boční roviny pohledu, rozšířené o rozměry kapky nebo vločky. */
internal class PrecipitationClip {
    private val planes = FloatArray(16)

    fun prepare(frustum: FloatArray, radius: Float, dx: Float = 0f, dy: Float = 0f, dz: Float = 0f) {
        // Všechny kapky mají v daném snímku stejný posun od začátku ke konci.
        // Rozšíření o kladný průmět posunu zachová i kapku zasahující do záběru jen koncem.
        val extent = radius + (abs(dx) + abs(dy) + abs(dz)) * 1e-6f
        for (i in 0 until 16 step 4) {
            val x = frustum[i]
            val y = frustum[i + 1]
            val z = frustum[i + 2]
            planes[i] = x
            planes[i + 1] = y
            planes[i + 2] = z
            planes[i + 3] = frustum[i + 3] + extent + max(0f, x * dx + y * dy + z * dz)
        }
    }

    fun visible(x: Float, y: Float, z: Float): Boolean {
        // Světové souřadnice srážek mohou být po dlouhém letu velké.
        val margin = .01f + (abs(x) + abs(y) + abs(z)) * 1e-6f
        val p = planes
        for (i in 0 until 16 step 4) {
            if (p[i] * x + p[i + 1] * y + p[i + 2] * z + p[i + 3] < -margin) return false
        }
        return true
    }
}
