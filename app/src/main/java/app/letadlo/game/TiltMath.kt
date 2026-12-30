package app.letadlo.game

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Náklon telefonu z gravitace v souřadnicích displeje (x doprava, y nahoru, z ven z displeje).
 * Úhly jsou ve stupních vůči poloze uložené při kalibraci.
 */
class TiltMath {
    /** Natočení „volantu", kladné doprava. */
    var roll = 0f
        private set

    /** Sklon, kladný = telefon víc naležato než při kalibraci. */
    var pitch = 0f
        private set

    /** Sklon bez kalibrace: 0 = svisle, 90 = naplocho displejem nahoru, −90 displejem dolů. */
    var rawPitch = 0f
        private set

    /**
     * Uložené natočení se odečítá otočením gravitace v rovině displeje ještě před výpočtem
     * úhlu, takže sedí i při velkém zaklonění telefonu.
     */
    private var neutralCos = 1f
    private var neutralSin = 0f

    /** Co z náklonu do strany zbylo po otočení (jen u telefonu drženého skoro naplocho). */
    private var neutralRest = 0f
    private var neutralPitch = 0f

    /** Telefon je překlopený přes vodorovnou polohu, horní hranou dolů (třeba nad hlavou vleže). */
    private var over = false
    private var fresh = true

    /** Nové měření: po pauze nebo když se obraz otočil na druhou stranu. */
    fun restart() {
        fresh = true
    }

    fun update(gx: Float, gy: Float, gz: Float) {
        roll = rollAt(gx, gy, gz, neutralCos, neutralSin) - neutralRest
        rawPitch = pitchAt(gx, gy, gz)
        pitch = (rawPitch - neutralPitch).let { if (it > 180f) it - 360f else if (it < -180f) it + 360f else it }
    }

    /** Uloží rovný let: průměrná gravitace při kalibraci a průměrný [rawPitch]. */
    fun calibrate(gx: Float, gy: Float, gz: Float, meanPitch: Float) {
        val g = sqrt(gx * gx + gy * gy + gz * gz).coerceAtLeast(0.1f)
        // Naplocho (třeba na stole) nemá úhel volantu smysl, o natočení by rozhodl půlstupňový sklon desky.
        val wheel = if (gx == 0f && gy == 0f) 0f else atan2(-gx, gy) * upright(gy / g)
        neutralRest = rollAt(gx, gy, gz, cos(wheel), sin(wheel)).coerceIn(-MAX_REST, MAX_REST)
        // nejvýš ±25°, ať se nedá zkalibrovat do zatáčky
        val kept = wheel.coerceIn(-MAX_WHEEL, MAX_WHEEL)
        neutralCos = cos(kept)
        neutralSin = sin(kept)
        neutralPitch = meanPitch
    }

    private fun rollAt(gx: Float, gy: Float, gz: Float, c: Float, s: Float): Float {
        val g = sqrt(gx * gx + gy * gy + gz * gz).coerceAtLeast(0.1f)
        val rx = gx * c + gy * s
        val ry = gy * c - gx * s
        // úhel volantu v rovině displeje nezávisí na tom, jak moc je telefon zakloněný
        val wheel = deg(atan2(-rx, ry))
        val edge = deg(asin((-rx / g).coerceIn(-1f, 1f)))
        // telefon skoro naplocho: úhel volantu je nestabilní, plynule přejít na náklon hrany
        return edge + (wheel - edge) * upright(ry / g)
    }

    private fun pitchAt(gx: Float, gy: Float, gz: Float): Float {
        val g = sqrt(gx * gx + gy * gy + gz * gz).coerceAtLeast(0.1f)
        val flat = sqrt(gx * gx + gy * gy)
        // Na kterou stranu je telefon překlopený: mezi 60° a 120° natočení volantu to z gravitace
        // poznat nejde, tam platí poslední známý stav. Úhel tak pokračuje plynule i za 90°.
        if (fresh || flat < 0.3f * g || abs(gy) > 0.5f * flat) {
            over = gy < 0f
            fresh = false
        }
        // Vleže při současné zatáčce nesmí boční náklon rozhodit výškovku
        // při průchodu přes gy = 0. Při otočení na bok dál drž sklon volantu.
        val k = maxOf(upright(abs(gy) / g), World.smoothstep(.5f, .8f, abs(gx) / g))
        return deg(atan2(gz, gy + ((if (over) -flat else flat) - gy) * k))
    }

    /** 1 = úhel volantu jde změřit, 0 = telefon leží skoro naplocho nebo je horní hranou dolů. */
    private fun upright(vertical: Float) = World.smoothstep(.23f, .42f, vertical)

    private fun deg(rad: Float) = Math.toDegrees(rad.toDouble()).toFloat()

    companion object {
        private const val MAX_WHEEL = 0.4363f
        private const val MAX_REST = 12f
        private const val DEAD_ZONE = 1.2f

        /** Stejná odezva na různých frekvencích senzoru. Samotný akcelerometr potřebuje víc tlumit. */
        fun filterAlpha(elapsedNs: Long, rawAccelerometer: Boolean): Float {
            val tauNs = if (rawAccelerometer) 115_000_000f else 32_000_000f
            return 1f - exp(-elapsedNs.coerceAtLeast(0L) / tauNs)
        }

        /** Citlivost mění sklon křivky kolem středu. Na konci necháme víc místa pro utažení zatáčky. */
        fun fullTilt(reference: Float) = reference + minOf(3.5f, (reference - DEAD_ZONE) * .25f)

        /** Od plné zatáčky k nejrychlejšímu výkrutu, ve stupních telefonu při každé citlivosti. */
        const val EXTRA_TILT = 13f

        fun shape(deg: Float, reference: Float): Float {
            val a = abs(deg)
            if (a <= DEAD_ZONE) return 0f
            val span = reference - DEAD_ZONE
            val v = (a - DEAD_ZONE) / span
            if (v <= .5f) {
                val center = maxOf(0f, 1f - 4f * v)
                return sign(deg) * v * (.8f + .2f * v) * (1f - center * center)
            }
            val full = fullTilt(reference)
            if (a >= full) {
                val over = ((a - full) / EXTRA_TILT).coerceAtMost(1f)
                return sign(deg) * (1f + (FlightModel.MAX_INPUT - 1f) * over)
            }
            // Kubická interpolace naváže v polovině původní hodnotou 0,45 a stejnou
            // derivací. U nejostřejší stabilní zatáčky klesne citlivost plynule k nule.
            val start = DEAD_ZONE + .5f * span
            val t = (a - start) / (full - start)
            val slope = (full - start) / span
            val left = 1f - t
            return sign(deg) * (1f - left * left * (.55f + (1.1f - slope) * t))
        }
    }
}
