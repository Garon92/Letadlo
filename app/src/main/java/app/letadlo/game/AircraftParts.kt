package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Průřez nosné plochy. Barva platí od této stanice po následující. */
internal class Rib(
    val x: Float, val y: Float, val front: Float, val rear: Float, val thickness: Float,
    val paint: FloatArray,
)

/** Klenutý profil od náběžné hrany přes horní plochu a spáru klapky zpět po spodku. */
private val chord = floatArrayOf(0f, .07f, .32f, .72f, .743f, 1f, 1f, .25f, .06f)
private val camber = floatArrayOf(0f, .72f, 1f, .5f, .46f, .12f, -.16f, -.68f, -.54f)

/**
 * Pravé křídlo, jeho zrcadlový obraz nebo kýlovka. Normála řezu sleduje
 * vzepětí, takže na konci může křídlo plynule přejít do svislého wingletu.
 * Pruhy laku jsou součástí sítě bez druhé vrstvy a blikání při oddálení.
 */
internal fun MeshBuilder.wing(
    side: Float, vararg ribs: Rib, edge: FloatArray? = null,
    trailingEdge: ((Int, Array<FloatArray>, Array<FloatArray>) -> Boolean)? = null,
) {
    val n = chord.size
    val sections = Array(ribs.size) { i ->
        val r = ribs[i]
        val a = ribs[maxOf(i - 1, 0)]
        val b = ribs[minOf(i + 1, ribs.lastIndex)]
        val dx = b.x - a.x
        val dy = b.y - a.y
        val scale = r.thickness / sqrt(dx * dx + dy * dy)
        Array(n) { k ->
            val t = scale * camber[k]
            floatArrayOf(side * (r.x - dy * t), r.y + dx * t, r.front + (r.rear - r.front) * chord[k])
        }
    }
    fun face(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, paint: FloatArray, shade: Float) {
        val b1 = if (side > 0) b else d
        val d1 = if (side > 0) d else b
        quad(a[0], a[1], a[2], b1[0], b1[1], b1[2], c[0], c[1], c[2], d1[0], d1[1], d1[2],
            paint[0] * shade, paint[1] * shade, paint[2] * shade, paint.getOrNull(3) ?: 1f)
    }
    for (i in 0 until ribs.lastIndex) {
        val a = sections[i]
        val b = sections[i + 1]
        // Dělená odtoková část převezme povrch mezi horním bodem 2 a spodním bodem 7.
        val split = trailingEdge?.invoke(i, a, b) == true
        for (k in 0 until n) {
            if (split && k in 2..6) continue
            val j = (k + 1) % n
            val paint = if (edge != null && (k == 0 || j == 0)) edge else ribs[i].paint
            val shade = when (k) {
                3 -> .54f
                4 -> .91f
                5, 6, 7 -> .82f
                else -> 1f
            }
            face(a[k], a[j], b[j], b[k], paint, shade)
        }
    }
    // Uzavřít obě čela, i když kořen obvykle leží uvnitř trupu.
    for (i in intArrayOf(0, ribs.lastIndex)) {
        val s = sections[i]
        val r = ribs[i]
        val center = floatArrayOf(side * r.x, r.y, (r.front + r.rear) * .5f)
        for (k in 0 until n) {
            val j = (k + 1) % n
            val flip = (side > 0) == (i == 0)
            val a = s[if (flip) j else k]
            val b = s[if (flip) k else j]
            val p = r.paint
            triangle(center[0], center[1], center[2], a[0], a[1], a[2], b[0], b[1], b[2], p[0], p[1], p[2])
        }
    }
}

/** Pneumatika se zkosenými boky, kovovým ráfkem a válcovou vzpěrou. */
internal fun MeshBuilder.wheel(
    x: Float, z: Float, bottom: Float, strutTop: Float, r: Float, w: Float,
) {
    val y = bottom + r
    val sides = 12
    cylinderY(x, y, z, w * .5f, strutTop, w * .67f, 6, .54f, .6f, .66f)
    for (i in 0 until sides) {
        val a = (2 * PI * i / sides).toFloat()
        val b = (2 * PI * (i + 1) / sides).toFloat()
        val ya = cos(a) * r
        val yb = cos(b) * r
        val za = sin(a) * r
        val zb = sin(b) * r
        fun band(ax: Float, bx: Float, ra: Float, rb: Float, tone: Float) {
            quad(x + ax * w, y + ya * ra, z + za * ra, x + ax * w, y + yb * ra, z + zb * ra,
                x + bx * w, y + yb * rb, z + zb * rb, x + bx * w, y + ya * rb, z + za * rb,
                tone * .84f, tone * .93f, tone)
        }
        band(-1f, -.65f, .54f, 1f, .15f)
        band(-.65f, .65f, 1f, 1f, .11f)
        band(.65f, 1f, 1f, .54f, .15f)
        for (s in -1..1 step 2) {
            val cx = x + s * w
            triangle(cx, y, z, cx, y + ya * .54f, z + za * .54f * s,
                cx, y + yb * .54f, z + zb * .54f * s, .56f, .62f, .68f, .98f)
        }
    }
}
