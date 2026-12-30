package app.letadlo.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Portály nad stávajícím kolejovým ložem viaduktu. Vzdálenost d roste od čela do svahu. */
internal object RailMouth {
    const val WEST_X = -848f
    const val EAST_X = 662f
    private const val WEST_LENGTH = 21f
    private const val EAST_LENGTH = 30f
    private const val STOP = 5f
    private const val BASE = -.28f
    private const val SPRING = 3.25f
    private const val R = 3.35f
    private const val OUTER = 4.25f
    private const val WALL = 5.3f
    private const val LINTEL = 8.05f
    private const val CAP = 8.72f
    private const val LEDGE = 5.72f
    private const val STONE = 2f
    private const val N = 14
    private const val STEP = PI / N
    private val apothem = R * cos(STEP * .5).toFloat()
    private val side = FloatArray(N / 2) { cos((it + .5) * STEP).toFloat() }
    private val up = FloatArray(N / 2) { sin((it + .5) * STEP).toFloat() }

    fun addTo(m: MeshBuilder) {
        m.portal(WEST_X, 1f, WEST_LENGTH)
        m.portal(EAST_X, -1f, EAST_LENGTH)
    }

    /** Kolize s římsou, zdivem včetně skutečných rovin klenby a tmavou zadní stěnou. */
    fun hit(x: Float, y: Float, z: Float, r: Float): Boolean {
        if (x > WEST_X + r && x < EAST_X - r) return false
        val d = if (x < 0f) WEST_X - x else x - EAST_X
        val length = if (x < 0f) WEST_LENGTH else EAST_LENGTH
        val h = y - AlpineRail.TRACK
        val w = abs(z - AlpineRail.Z)
        if (d < -r || d > length + r || w > LEDGE + r || h < BASE - r || h > CAP + r) return false

        val dx = d - d.coerceIn(0f, length)
        val section = r * r - dx * dx
        val lipY = h - h.coerceIn(LINTEL, CAP)
        val lipZ = (w - LEDGE).coerceAtLeast(0f)
        if (lipY * lipY + lipZ * lipZ <= section) return true
        val dy = h - h.coerceIn(BASE, LINTEL)
        val dz = (w - WALL).coerceAtLeast(0f)
        val rr = section - dy * dy
        if (rr < dz * dz) return false
        if (d >= STOP || (STOP - d) * (STOP - d) + dy * dy + dz * dz <= r * r) return true

        val gap = R - w
        if (gap <= 0f || gap * gap <= rr) return true
        if (h <= SPRING) return false
        for (i in side.indices) {
            val clearance = apothem - side[i] * w - up[i] * (h - SPRING)
            if (clearance <= 0f || clearance * clearance <= rr) return true
        }
        return false
    }

    private fun MeshBuilder.portal(origin: Float, dir: Float, length: Float) {
        fun x(d: Float) = origin - dir * d
        fun z(w: Float) = AlpineRail.Z + dir * w
        fun y(h: Float) = AlpineRail.TRACK + h

        fun face(a: Float, b: Float, low: Float, high: Float,
                 r: Float, g: Float, blue: Float, alpha: Float = 1f, depth: Float = 0f) {
            val plane = x(depth)
            quad(plane, y(low), z(a), plane, y(high), z(a),
                plane, y(high), z(b), plane, y(low), z(b), r, g, blue, alpha)
        }

        // Ostění z obou stran až k zadní stěně. Klenba se po prvním metru ztrácí ve stínu.
        fun lining(u: Float, v: Float, h0: Float, h1: Float, tone: Float) {
            quad(x(0f), y(h0), z(u), x(0f), y(h1), z(v),
                x(1f), y(h1), z(v), x(1f), y(h0), z(u), .49f * tone, .38f * tone, .31f * tone)
            quad(x(1f), y(h0), z(u), x(1f), y(h1), z(v),
                x(STOP), y(h1), z(v), x(STOP), y(h0), z(u), .115f, .09f, .08f)
        }

        val low = y(BASE)
        val high = y(LINTEL)
        val back = x(length)
        // Hladina terénu protíná trať až za přepážkou. Před ní má souprava volný profil.
        face(-R, R, BASE, SPRING + R, .026f, .022f, .021f, .14f, STOP)
        // Červené světelné pásy na čele označují konec letového koridoru.
        face(-4.8f, -1.6f, 7.72f, 8.0f, 1f, .045f, .01f, .05f, -.06f)
        face(1.6f, 4.8f, 7.72f, 8.0f, 1f, .045f, .01f, .05f, -.06f)
        lining(-R, -R, BASE, SPRING, 1f)
        lining(R, R, SPRING, BASE, 1f)
        for (i in 0 until N) {
            val a = i * STEP
            val b = a + STEP
            val u = -cos(a).toFloat()
            val v = -cos(b).toFloat()
            val p = sin(a).toFloat()
            val q = sin(b).toFloat()
            val h0 = SPRING + R * p
            val h1 = SPRING + R * q
            val t0 = SPRING + OUTER * p
            val t1 = SPRING + OUTER * q
            val tone = when (i) {
                N / 2 - 1, N / 2 -> 1.11f
                else -> if (i % 2 == 0) 1f else .86f
            }
            // Jednotlivé klenáky a výplň mezi nimi a horní římsou.
            quad(origin, y(h0), z(R * u), origin, y(t0), z(OUTER * u),
                origin, y(t1), z(OUTER * v), origin, y(h1), z(R * v),
                .9f * tone, .795f * tone, .66f * tone)
            quad(origin, y(t0), z(OUTER * u), origin, high, z(OUTER * u),
                origin, high, z(OUTER * v), origin, y(t1), z(OUTER * v), .63f, .495f, .41f, STONE)
            lining(R * u, R * v, h0, h1, tone)
        }
        for (s in -1..1 step 2) {
            val a = if (s < 0) -OUTER else R
            val b = if (s < 0) -R else OUTER
            for (i in 0..3) {
                val h = BASE + (SPRING - BASE) * .25f * i
                val tone = if (i % 2 == 0) .89f else 1f
                face(a, b, h, h + (SPRING - BASE) * .25f, .87f * tone, .76f * tone, .63f * tone)
            }
            val post = s * .5f * (OUTER + WALL)
            val half = .5f * (WALL - OUTER)
            // Svítilna s bronzovou objímkou je přímo součástí čela, bez překrývání vrstev.
            face(post - half, post + half, BASE, 1.67f, .69f, .54f, .44f, STONE)
            face(post - half, post + half, 3.12f, LINTEL, .69f, .54f, .44f, STONE)
            face(post - half, post - .21f, 1.67f, 3.12f, .49f, .37f, .29f)
            face(post + .21f, post + half, 1.67f, 3.12f, .49f, .37f, .29f)
            face(post - .21f, post + .21f, 1.67f, 1.9f, .18f, .13f, .095f)
            face(post - .21f, post + .21f, 2.89f, 3.12f, .18f, .13f, .095f)
            face(post - .21f, post + .21f, 1.9f, 2.89f, 1f, .63f, .24f, .05f)

            // Boční zdivo včetně nárožního kvádru. Vysoký svah pohltí vzdálený konec.
            fun flank(d0: Float, d1: Float, w: Float, y0: Float, y1: Float, r: Float, g: Float, blue: Float) {
                val a0 = if (s > 0) x(d1) else x(d0)
                val a1 = if (s > 0) x(d0) else x(d1)
                val e = z(s * w)
                quad(a0, y0, e, a1, y0, e, a1, y1, e, a0, y1, e, r, g, blue, if (w == WALL) STONE else 1f)
            }
            flank(0f, 1.7f, WALL, low, high, .78f, .65f, .53f)
            flank(1.7f, length, WALL, low, high, .62f, .49f, .4f)
            flank(0f, length, LEDGE, high, y(CAP), .87f, .76f, .64f)
        }
        // Tmavší pole odlišuje střed střechy od světlé obvodové římsy.
        face(-LEDGE, LEDGE, LINTEL, CAP, .87f, .76f, .64f)
        face(LEDGE, -LEDGE, LINTEL, CAP, .87f, .76f, .64f, depth = length)
        quad(origin, high, z(LEDGE), back, high, z(LEDGE), back, high, z(-LEDGE),
            origin, high, z(-LEDGE), .48f, .385f, .31f)
        fun roof(d0: Float, d1: Float, a: Float, b: Float, r: Float, g: Float, blue: Float) {
            val h = y(CAP)
            quad(x(d0), h, z(a), x(d1), h, z(a), x(d1), h, z(b), x(d0), h, z(b), r, g, blue)
        }
        roof(0f, 1.5f, -LEDGE, LEDGE, .87f, .76f, .64f)
        roof(1.5f, length, -LEDGE, -4.83f, .78f, .65f, .53f)
        roof(1.5f, length, 4.83f, LEDGE, .78f, .65f, .53f)
        roof(1.5f, length, -4.83f, 4.83f, .46f, .405f, .34f)
        quad(back, low, z(WALL), back, high, z(WALL), back, high, z(-WALL), back, low, z(-WALL),
            .59f, .46f, .38f)
    }
}
