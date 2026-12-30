package app.letadlo.game

import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/** Vzdálený provoz. Pevný podvozek je součástí sítě, vrtule a rotory kreslí renderer. */
internal object TrafficProps {
    private val WHITE = floatArrayOf(.96f, .97f, 1f)
    private val RED = floatArrayOf(.96f, .09f, .12f)
    private val GOLD = floatArrayOf(1f, .69f, .09f)
    private val NAVY = floatArrayOf(.056f, .105f, .20f)
    private val GLASS = floatArrayOf(.062f, .18f, .28f, .94f)
    private val DARK = floatArrayOf(.063f, .076f, .10f)
    private val STEEL = floatArrayOf(.47f, .54f, .61f, .98f)
    private val BEACON = floatArrayOf(1f, .11f, .055f, .7f)

    fun sport(): MeshData {
        val m = MeshBuilder(739, 335 * 3)
        // Mírné rozšíření poloměrů kompenzuje osmiboký průřez.
        m.loftZ(arrayOf(
            floatArrayOf(-3.62f, .305f, .305f, .05f),
            floatArrayOf(-3.24f, .61f, .61f, .06f),
            floatArrayOf(-2.20f, .66f, .72f, .08f),
            floatArrayOf(-.24f, .65f, .74f, .12f),
            floatArrayOf(2.8f, .265f, .35f, .24f),
            floatArrayOf(4.05f, .086f, .16f, .32f),
        ), 8) { i, angle ->
            val h = sin(angle)
            when {
                i !in 2..3 -> RED
                h < -.8f || (i == 2 && h > .87f) -> NAVY
                abs(h) < .3f || h > .87f -> RED
                else -> WHITE
            }
        }
        m.loftZ(arrayOf(
            floatArrayOf(-1.75f, .35f, .22f, .57f),
            floatArrayOf(-.9f, .57f, .55f, .76f),
            floatArrayOf(-.12f, .57f, .59f, .76f),
            floatArrayOf(1.44f, .31f, .13f, .53f),
        ), 6) { i, a -> if (i > 2) RED else if (sin(a) < -.25f) NAVY else GLASS }

        for (s in -1..1 step 2) {
            m.beam(
                wing(s, .38f, -.24f, -1.17f, .61f, .12f, WHITE),
                wing(s, 2.8f, -.11f, -1.08f, .48f, .10f, NAVY),
                wing(s, 3.14f, -.09f, -1.07f, .47f, .095f, RED),
                wing(s, 3.62f, -.05f, -1.04f, .43f, .09f, WHITE),
                wing(s, 4.48f, .01f, -1f, .34f, .08f, RED),
                wing(s, 5.1f, .055f, -.84f, .21f, .06f, RED),
                wing(s, 5.32f, .09f, -.62f, .06f, .045f, RED),
            )
            m.beam(
                wing(s, 0f, .32f, 3f, 4.04f, .078f, WHITE),
                wing(s, 1.17f, .38f, 3.13f, 4.02f, .06f, NAVY),
                wing(s, 1.49f, .405f, 3.18f, 4f, .052f, RED),
                wing(s, 1.99f, .45f, 3.45f, 3.92f, .035f, RED),
            )
            m.wheel(s * 1.35f, -.65f, .28f, true)
        }
        m.beam(
            fin(.32f, 2.45f, 4.08f, .11f, RED),
            fin(1.02f, 3.18f, 4.15f, .085f, WHITE),
            fin(1.23f, 3.31f, 4.15f, .075f, NAVY),
            fin(1.45f, 3.42f, 4.15f, .065f, RED),
            fin(1.87f, 3.68f, 4.10f, .042f, RED),
        )
        m.wheel(0f, -2.55f, .245f, false)
        return m.build()
    }

    /** Jediný profil pro pneumatiku i bíločervený kryt. Dole sedí přesně na dráze. */
    private fun MeshBuilder.wheel(x: Float, z: Float, r: Float, main: Boolean) {
        val y = -AircraftType.SPORT.gearHeight + r
        beam(post(x, y, z, .065f), post(x, if (main) -.16f else -.3f, z, .084f), tip = false)
        val a = if (main) .41f else .24f
        val b = if (main) .62f else .24f
        val w = if (main) .185f else .103f
        val profile = arrayOf(
            P(x, y-r, z), P(x, y-.5f*r, z+.85f*r), P(x, y+.22f*r, z+b),
            P(x, y+r, z), P(x, y+.22f*r, z-a), P(x, y-.5f*r, z-.85f*r),
        )
        val left = P(x-w, y, z)
        val right = P(x+w, y, z)
        for (i in profile.indices) {
            val c = if (!main || i == 0 || i == 5) DARK else if (i == 1 || i == 4) RED else WHITE
            val p = profile[i]
            val q = profile[(i+1) % 6]
            face(left, p, q, c)
            face(right, q, p, c)
        }
    }

    fun helicopter(): MeshData {
        val m = MeshBuilder(690, 334 * 3)
        m.cabin()
        m.beam(
            fin(.86f, 7.72f, 8.97f, .11f, RED),
            fin(1.8f, 8.29f, 9.15f, .082f, WHITE),
            fin(2.19f, 8.48f, 9.2f, .071f, RED),
            fin(2.54f, 8.68f, 9.25f, .063f, RED),
        )
        for (s in -1..1 step 2) {
            m.beam(
                wing(s, .12f, .85f, 7.31f, 7.96f, .078f, WHITE),
                wing(s, 1.22f, .98f, 7.54f, 8.08f, .05f, RED),
                wing(s, 1.46f, 1.1f, 7.66f, 8.09f, .035f, RED),
            )
            val x = s * 1.05f
            m.beam(
                rail(x, -1.35f, -2.53f, .069f, .06f, GOLD),
                rail(x, -1.67f, -1.94f, .10f, .08f, NAVY),
                rail(x, -1.67f, 2.32f, .09f, .08f, NAVY), root = true,
            )
            for (end in -1..1 step 2) {
                val z = end * 1.22f
                m.beam(post(x, -1.67f, z, .085f), post(s*.55f, -.44f, z, .10f), tip = false)
            }
            // Kapoty na hřbetě doznívají tmavými čely výfuků.
            m.beam(
                rail(s*.48f, 1.2f, -1.04f, .14f, .14f, RED),
                rail(s*.48f, 1.32f, -.25f, .44f, .33f, RED),
                rail(s*.59f, 1.30f, 2.45f, .23f, .22f, DARK), root = true,
            )
        }
        m.beam(post(0f, 1.29f, .1f, .29f), post(0f, 2f, .1f, .12f))
        m.beam(wing(1, 0f, 1.15f, 8.63f, 8.87f, .1f, STEEL),
            wing(1, .28f, 1.15f, 8.68f, 8.82f, .07f, DARK))
        m.beam(wing(1, .76f, .98f, -.27f, .03f, .09f, GOLD),
            wing(1, 1.83f, .96f, -.40f, .15f, .18f, DARK))
        m.octa(0f, -.98f, -2.37f, .24f, .39f, .27f, DARK)
        m.octa(0f, 2.585f, 8.88f, .10f, .119f, .10f, BEACON)
        return m.build()
    }

    private class Frame(val z: Float, val rx: Float, val ry: Float, val y: Float)

    /** Osm vrcholů na řezu. Hrany sledují parapet i horní hranu oken v HeliCabin. */
    private fun MeshBuilder.cabin() {
        val frames = arrayOf(
            Frame(-3.26f, .14f, .18f, .08f), Frame(-2.87f, .76f, .78f, .19f),
            Frame(-2.36f, .98f, 1.03f, .22f), Frame(-1f, 1.10f, 1.15f, .25f),
            Frame(-.84f, 1.11f, 1.16f, .25f), Frame(.64f, 1.11f, 1.16f, .26f),
            Frame(1.34f, 1.02f, 1.10f, .30f), Frame(3.30f, .31f, .35f, .65f),
            Frame(6.27f, .25f, .26f, .80f), Frame(7.36f, .21f, .21f, .86f),
            Frame(8.92f, .15f, .16f, .97f),
        )
        val dx = floatArrayOf(0f, .86f, .99f, .81f, 0f, -.81f, -.99f, -.86f)
        val dy = floatArrayOf(-1f, -.54f, -.17f, .62f, 1f, .62f, -.17f, -.54f)
        fun point(i: Int, k: Int, c: FloatArray): Int {
            val f = frames[i]
            val a = frames[maxOf(i-1, 0)]
            val b = frames[minOf(i+1, frames.lastIndex)]
            val x = dx[k]
            val y = dy[k]
            val z = -((b.rx-a.rx)*x*x + ((b.ry-a.ry)*y + b.y-a.y)*y) / (b.z-a.z)
            val u = 1f / sqrt(x*x + y*y + z*z)
            return vertex(f.rx*x, f.y + f.ry*y, f.z, x*u, y*u, z*u, c[0], c[1], c[2], c.getOrElse(3) { 1f })
        }
        for (i in 0 until frames.lastIndex) {
            for (k in 0..7) {
                val band = minOf(k, 7-k)
                val c = when {
                    i <= 1 -> if (band == 0) NAVY else GLASS
                    i == 8 -> GOLD
                    i == 7 -> if (band == 2) WHITE else RED
                    i == 9 -> RED
                    band == 1 || (i >= 5 && band == 3) -> WHITE
                    band == 2 && (i == 2 || i == 4) -> GLASS
                    else -> RED
                }
                val next = (k + 1) % 8
                val base = point(i, k, c)
                point(i, next, c)
                point(i+1, next, c)
                point(i+1, k, c)
                tri(base, base+1, base+2)
                tri(base, base+2, base+3)
            }
        }
        for (i in intArrayOf(0, frames.lastIndex)) {
            val base = vertexCount
            for (k in 0..7) point(i, k, NAVY)
            for (j in 1..6) {
                if (i == 0) tri(base, base+j+1, base+j) else tri(base, base+j, base+j+1)
            }
        }
    }

    private class P(val x: Float, val y: Float, val z: Float)
    private class Cut(val c: FloatArray, val a: P, val b: P, val d: P)

    // Trojúhelníkový průřez dává plochám tloušťku i při průletu proti obzoru.
    private fun wing(s: Int, span: Float, y: Float, front: Float, back: Float, h: Float, c: FloatArray) =
        Cut(c, P(s*span, y-s*h, front), P(s*span, y+s*h, front), P(s*span, y, back))

    private fun fin(y: Float, front: Float, back: Float, h: Float, c: FloatArray) =
        Cut(c, P(h,y,front), P(-h,y,front), P(0f,y,back))

    private fun rail(x: Float, y: Float, z: Float, w: Float, h: Float, c: FloatArray) =
        Cut(c, P(x-w,y-h,z), P(x+w,y-h,z), P(x,y+h,z))

    private fun post(x: Float, y: Float, z: Float, r: Float) =
        Cut(STEEL, P(x-r,y,z-r), P(x,y,z+r), P(x+r,y,z-r))

    private fun MeshBuilder.face(a: P, b: P, c: P, paint: FloatArray) =
        triangle(a.x,a.y,a.z, b.x,b.y,b.z, c.x,c.y,c.z,
            paint[0], paint[1], paint[2], paint.getOrElse(3) { 1f })

    private fun MeshBuilder.beam(vararg cuts: Cut, root: Boolean = false, tip: Boolean = true) {
        fun side(a: P, b: P, c: P, d: P, paint: FloatArray) =
            quad(a.x,a.y,a.z, b.x,b.y,b.z, c.x,c.y,c.z, d.x,d.y,d.z,
                paint[0], paint[1], paint[2], paint.getOrElse(3) { 1f })
        for (i in 0 until cuts.lastIndex) {
            val f = cuts[i]
            val t = cuts[i+1]
            side(f.a, f.b, t.b, t.a, f.c)
            side(f.b, f.d, t.d, t.b, f.c)
            side(f.d, f.a, t.a, t.d, f.c)
        }
        if (root) cuts.first().let { face(it.a, it.d, it.b, it.c) }
        if (tip) cuts.last().let { face(it.a, it.b, it.d, it.c) }
    }

    private fun MeshBuilder.octa(x: Float, y: Float, z: Float, w: Float, h: Float, r: Float, c: FloatArray) {
        val top = P(x, y+h, z)
        val bottom = P(x, y-h, z)
        val rim = arrayOf(P(x+w,y,z), P(x,y,z+r), P(x-w,y,z), P(x,y,z-r))
        for (i in rim.indices) {
            val j = (i+1) % 4
            face(top, rim[j], rim[i], c)
            face(bottom, rim[i], rim[j], c)
        }
    }
}
