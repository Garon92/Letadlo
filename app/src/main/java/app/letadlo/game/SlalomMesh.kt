package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Nafukovací pylon a krajní bóje v jediném meshi. Obě šipky míří k téže bóji. */
internal object SlalomMesh {
    private val white = floatArrayOf(1f, .98f, .94f)
    private val red = floatArrayOf(1f, .115f, .025f)
    private val blue = floatArrayOf(.025f, .32f, 1f)
    private val rubber = floatArrayOf(.045f, .093f, .16f)
    private const val LIGHT = .05f // svítící plocha v MODE_OBJECTS

    fun gate(side: Int): MeshData {
        require(side == -1 || side == 1)
        val mesh = MeshBuilder(496, 1302)
        val color = if (side > 0) blue else red
        val tower = Shell(mesh, 0f, 12)
        with(tower) {
            band(-.72f, 3.06f, .31f, 3.36f, rubber)
            band(.31f, 3.36f, .65f, 3.36f, white)
            band(.65f, 3.36f, 1.6f, radius(1.6f), color)
            band(1.6f, radius(1.6f), 3.45f, radius(3.45f), color)
            band(3.45f, radius(3.45f), 6.2f, radius(6.2f), white)
            arrow(side, color, back = false)
            arrow(side, color, back = true)
            band(16.2f, radius(16.2f), 20.1f, radius(20.1f), white)
            band(20.1f, radius(20.1f), 23.6f, radius(23.6f), color)
            band(23.6f, radius(23.6f), 24.25f, radius(24.25f), color, LIGHT)
            band(24.25f, radius(24.25f), 27.3f, radius(27.3f), white)
            band(27.3f, radius(27.3f), 30.85f, radius(30.85f), color)
            band(30.85f, radius(30.85f), 31.68f, .78f, color, LIGHT)
            cap(31.68f, .78f, 32f, color)
        }
        with(Shell(mesh, 45f * side, 8)) {
            band(-.58f, 1.52f, .28f, 1.87f, rubber)
            band(.28f, 1.87f, 1.14f, 1.68f, color)
            band(1.14f, 1.68f, 1.52f, 1.32f, white)
            band(1.52f, 1.32f, 2.15f, .45f, color)
            band(2.15f, .45f, 2.31f, .45f, rubber)
            band(2.31f, .45f, 2.94f, .41f, color, LIGHT)
            cap(2.94f, .41f, 3.04f, color)
        }
        return mesh.build()
    }

    private const val TAPER = .064f
    private fun radius(h: Float) = 3.12f - (h - 1.6f) * TAPER

    /** Vrcholy po obvodu sdílejí hladké normály. Každý pruh má vlastní hranu a barvu. */
    private class Shell(val m: MeshBuilder, val cx: Float, val n: Int) {
        private val x = FloatArray(n) { sin(2 * PI * it / n).toFloat() }
        private val z = FloatArray(n) { cos(2 * PI * it / n).toFloat() }

        private fun ring(h: Float, r: Float, slope: Float, c: FloatArray, alpha: Float): Int {
            val first = m.vertexCount
            val k = 1f / sqrt(1f + slope * slope)
            for (i in 0 until n) m.vertex(cx + x[i] * r, h, z[i] * r,
                x[i] * k, slope * k, z[i] * k, c[0], c[1], c[2], alpha)
            return first
        }

        fun band(y0: Float, r0: Float, y1: Float, r1: Float, c: FloatArray, alpha: Float = 1f) {
            val slope = (r0 - r1) / (y1 - y0)
            val a = ring(y0, r0, slope, c, alpha)
            val b = ring(y1, r1, slope, c, alpha)
            for (i in 0 until n) {
                val j = (i + 1) % n
                m.tri(a + i, a + j, b + i)
                m.tri(a + j, b + j, b + i)
            }
        }

        fun cap(y: Float, r: Float, top: Float, c: FloatArray) {
            val edge = ring(y, r, r / (top - y), c, LIGHT)
            val apex = m.vertex(cx, top, 0f, 0f, 1f, 0f, c[0], c[1], c[2], LIGHT)
            for (i in 0 until n) m.tri(edge + i, edge + (i + 1) % n, apex)
        }

        /** Čtyři čelní stěny rozdělíme podle obrysu šipky, bez další vrstvy nad pláštěm. */
        fun arrow(side: Int, color: FloatArray, back: Boolean) {
            val k = 1f / sqrt(1f + TAPER * TAPER)
            // Při pohledu v protisměru je bóje na opačné straně obrazovky.
            val center = if (back) n / 2 else 0
            val dir = if (back) -side else side
            fun point(index: Int, h: Float, c: FloatArray, alpha: Float): Int {
                val i = (n + center + dir * index) % n
                val r = radius(h)
                return m.vertex(x[i] * r, h, z[i] * r, x[i] * k, TAPER * k, z[i] * k,
                    c[0], c[1], c[2], alpha)
            }
            fun piece(i: Int, bottomL: Float, bottomR: Float, topL: Float, topR: Float,
                      c: FloatArray, alpha: Float = 1f) {
                val a = point(i, bottomL, c, alpha)
                val b = point(i + 1, bottomR, c, alpha)
                val d = point(i, topL, c, alpha)
                if (dir > 0) m.tri(a, b, d) else m.tri(a, d, b)
                if (bottomR == topR) return // špička
                val e = point(i + 1, topR, c, alpha)
                if (dir > 0) m.tri(b, e, d) else m.tri(b, d, e)
            }
            for (i in -2..1) {
                val left = when (i) {
                    0 -> 4.12f
                    1 -> 1.78f
                    else -> 1.22f
                }
                val right = when (i) {
                    0 -> 1.78f
                    1 -> 0f
                    else -> 1.22f
                }
                piece(i, 6.2f, 6.2f, 11.2f - left, 11.2f - right, color)
                piece(i, 11.2f - left, 11.2f - right, 11.2f + left, 11.2f + right, white, LIGHT)
                piece(i, 11.2f + left, 11.2f + right, 16.2f, 16.2f, color)
            }
            piece(-3, 6.2f, 6.2f, 16.2f, 16.2f, color)
            piece(2, 6.2f, 6.2f, 16.2f, 16.2f, color)
        }
    }
}
