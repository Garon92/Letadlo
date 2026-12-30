package app.letadlo.game

import kotlin.math.max
import kotlin.math.min

/**
 * Podrobná krajina končí podle výkonu telefonu mezi dvěma a čtyřmi kilometry.
 * Ve výšce by první paprsek přes dolní okraj displeje dopadl až do mlhy.
 * Zvětšíme proto jen prstenec hrubého terénu. Při sestupu nejdřív přiblížíme
 * opar a teprve poté dlaždice uvolníme.
 */
internal class Horizon(private val fighter: Boolean) {
    companion object {
        const val MAX_RANGE = 10500f
        private val jet = floatArrayOf(6000f, 8000f, MAX_RANGE)
        private val high = floatArrayOf(5500f, 7000f, 8400f)
    }

    private var aloft = false
    private var aboveClouds = false
    var range = if (fighter) MAX_RANGE else 0f
        private set
    private var opening = Float.POSITIVE_INFINITY

    /** Překrytí okraje během načítání. Nemění dohled, podle kterého se objednává krajina. */
    fun visible(dt: Float, detail: Float, available: Float, fog: Float): Float {
        // Při rychlém otočení do méně načteného směru uzavřít výhled hned.
        // Podrobné okolí má vlastní pokrytí, pro vzdálené dlaždice necháme rezervu na pohyb.
        val cap = when {
            available < detail -> max(available, 100f)
            fog > detail -> max(detail, available - 150f)
            else -> Float.POSITIVE_INFINITY
        }
        opening = min(cap, opening + 2600f * dt)
        if (opening >= fog && cap.isInfinite()) opening = Float.POSITIVE_INFINITY
        return min(fog, opening)
    }

    fun update(height: Float, quality: Int, detail: Float, loaded: Float, fog: Float): Float {
        // Pevné stupně s rezervou pro vlnění letu, bez nové objednávky každý snímek.
        aloft = height > if (aloft) 220f else 360f
        aboveClouds = height > if (aboveClouds) 1500f else 1750f
        val desired = when {
            aboveClouds -> MAX_RANGE
            fighter -> jet[quality]
            aloft -> high[quality]
            else -> 0f
        }
        // Na pokrytí zbývá rezerva 150 m, než se znovu prověří okolí kamery.
        val target = max(detail, min(loaded, desired) - 150f)
        if (desired >= range || fog <= max(detail, desired) + 1f) range = desired
        return target
    }
}
