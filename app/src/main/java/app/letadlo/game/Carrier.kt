package app.letadlo.game

import kotlin.math.abs

/** Kotviště u západního ústí laguny. Příď míří k −Z, osa dráhy je vlevo od můstku. */
internal object Carrier {
    const val X = -5080f
    const val Z = -3060f
    const val DECK = 18f
    const val HALF = 165f
    const val PARK_X = X + 31f
    const val PARK_Z = Z + 78f
    const val PARK_STEP = 32f

    fun over(x: Float, z: Float) = x >= X - 34f && x <= X + 42f && abs(z - Z) <= HALF

    /** Včetně délky trasy náhodného člunu a místa na otočení u zádi. */
    fun reserved(x: Float, z: Float) = abs(x - X) < 80f && abs(z - Z) < 260f

    /** Palubu pod letadlem řeší kola. Po stranách a pro střely má trup plnou výšku. */
    fun hit(x: Float, y: Float, z: Float, r: Float, wheels: Boolean): Boolean {
        if (y - r > 68f || y + r < -6f) return false
        val a = x - X
        val b = z - Z
        if (a + r < -34f || a - r > 42f || abs(b) > HALF + r) return false
        if (y - r <= DECK && (!wheels || y < DECK)) return true
        // Zaparkovaná dvojice, oddělené obálky pro trup a křídla.
        if (y - r < DECK + 6.6f) {
            val dx = abs(x - PARK_X)
            val dz = minOf(abs(z - PARK_Z), abs(z - PARK_Z - PARK_STEP))
            if (dx < 1.65f + r && dz < 10f + r || dx < 6.7f + r && dz < 4.8f + r) return true
        }
        if (a + r < 22f || a - r > 41f || b + r < -12f || b - r > 46f) return false
        // Můstek, přední radomy, radar se stožárem a nízká zadní anténa.
        if (y - r <= 43f) return true
        if (y - r <= 49f && abs(b + 6f) < 2.7f + r &&
            minOf(abs(a - 26f), abs(a - 37f)) < 2.7f + r) return true
        if (y - r <= 61.5f && abs(a - 31.5f) < 8.4f + r && abs(b - 5f) < 6.5f + r) return true
        if (abs(a - 31.5f) < .8f + r && abs(b - 5f) < .8f + r) return true
        if (y - r <= 47.5f && abs(b - 36f) < 6f + r && a - r < 35.5f) return true
        return y - r <= 52f && abs(a - 38f) <= 2.1f + r && abs(b - 37.7f) <= .6f + r
    }
}
