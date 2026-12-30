package app.letadlo.game

/**
 * Krátký zásek nebo změna okna nemá ovlivnit kvalitu celého letu. Dva pomalé
 * intervaly v řadě uberou stupeň, pro návrat požadujeme delší stabilní běh.
 */
internal class FramePacing {
    var quality = 2
        private set
    private var elapsed = 0f
    private var frames = 0
    private var slow = 0
    private var smooth = 0
    private var promotionDelay = 8
    private var sincePromotion = 5

    fun sample(seconds: Float, flying: Boolean): Int {
        if (!flying) {
            frames = 0
            elapsed = 0f
            slow = 0
            smooth = 0
            return quality
        }
        elapsed += seconds.coerceIn(0f, 0.1f)
        frames++
        if (elapsed < 2f) return quality
        val fps = frames / elapsed
        frames = 0
        elapsed = 0f
        sincePromotion++
        slow = if (fps < (if (quality == 2) 51f else 46f)) slow + 1 else 0
        smooth = if (fps >= 57f) smooth + 1 else 0
        if (quality > 0 && slow >= 2) {
            quality--
            slow = 0
            // Zařízení, které vyšší stupeň opakovaně nezvládá, nepřepíná každých pár sekund.
            if (sincePromotion <= 4) promotionDelay = minOf(45, promotionDelay * 2)
        } else if (quality < 2 && smooth >= promotionDelay) {
            quality++
            smooth = 0
            sincePromotion = 0
        }
        return quality
    }
}
