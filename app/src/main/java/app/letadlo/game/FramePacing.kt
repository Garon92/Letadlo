package app.letadlo.game

/**
 * Krátký zásek nebo změna okna nemá ovlivnit kvalitu celého letu. Dva pomalé
 * intervaly v řadě uberou stupeň. Při výrazném propadu je potřeba reagovat
 * dřív, pro návrat požadujeme delší stabilní běh.
 */
internal class FramePacing {
    var quality = 2
        private set
    private var elapsed = 0f
    private var frames = 0
    private var slow = 0
    private var smooth = 0
    private var overrun = 0f
    private var promotionDelay = 8
    private var sincePromotion = 5

    private fun reduce() {
        quality--
        frames = 0
        elapsed = 0f
        overrun = 0f
        slow = 0
        smooth = 0
        // Po nevydařeném návratu počkat déle. Další pokles už není nový pokus.
        if (sincePromotion <= 4) promotionDelay = minOf(45, promotionDelay * 2)
        sincePromotion = 5
    }

    fun sample(seconds: Float, flying: Boolean): Int {
        if (!flying) {
            frames = 0
            elapsed = 0f
            overrun = 0f
            slow = 0
            smooth = 0
            return quality
        }
        val dt = seconds.coerceIn(0f, 0.1f)
        if (quality > 0) {
            // Při 20 FPS se překročení 25 ms nasčítá za 1,1 s. Krátké
            // zaváhání vyrovná několik rychlejších snímků po něm.
            overrun = maxOf(0f, overrun + dt - .025f)
            if (overrun >= .55f) {
                reduce()
                return quality
            }
        }
        elapsed += dt
        frames++
        if (elapsed < 2f) return quality
        val fps = frames / elapsed
        frames = 0
        elapsed = 0f
        sincePromotion++
        slow = if (fps < (if (quality == 2) 51f else 46f)) slow + 1 else 0
        smooth = if (fps >= 57f) smooth + 1 else 0
        if (quality > 0 && slow >= 2) {
            reduce()
        } else if (quality < 2 && smooth >= promotionDelay) {
            quality++
            smooth = 0
            sincePromotion = 0
        }
        return quality
    }
}
