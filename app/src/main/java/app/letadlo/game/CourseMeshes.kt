package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Průletový kruh a brána FPV mají stejný profil. Barvu trasy dodává renderer. */
object CourseMeshes {
    fun ring(): MeshData = frame(square = false)
    fun gate(): MeshData = frame(square = true)

    private fun frame(square: Boolean): MeshData {
        val count = if (square) 32 else 64
        val mb = MeshBuilder(count * 32 + 64)
        // Hrany rámu v řezu. Světlé čelo a zkosení jsou vidět z obou stran.
        val radius = floatArrayOf(0.935f, 0.953f, 1.047f, 1.065f, 1.065f, 1.047f, 0.953f, 0.935f)
        val depth = floatArrayOf(-0.035f, -0.058f, -0.058f, -0.035f, 0.035f, 0.058f, 0.058f, 0.035f)
        val glow = floatArrayOf(1.70f, 1.08f, 0.66f, 0.46f, 0.66f, 1.08f, 1.70f, 0.84f)
        fun x(i: Int): Float {
            if (!square) return cos(2 * PI * i / count).toFloat()
            val f = (i % count) * 4f / count
            return when {
                f < 1f -> 1f
                f < 2f -> 3f - 2f * f
                f < 3f -> -1f
                else -> 2f * f - 7f
            }
        }
        // Čtverec je vzorkovaný rovnoměrně po stranách, bez mezer v rozích.
        for (i in 0 until count) {
            val x0 = x(i)
            val y0 = x(i + count * 3 / 4)
            val x1 = x(i + 1)
            val y1 = x(i + 1 + count * 3 / 4)
            val joint = i % (count / 8) == 0
            for (j in radius.indices) {
                val k = (j + 1) % radius.size
                val a = radius[j]
                val b = radius[k]
                val light = if (joint) 0.72f * glow[j] else glow[j]
                mb.quad(x0 * a, y0 * a, depth[j], x0 * b, y0 * b, depth[k],
                    x1 * b, y1 * b, depth[k], x1 * a, y1 * a, depth[j],
                    light, light, if (joint) 1.6f else light)
            }
        }
        if (square) for (side in -1..1 step 2) {
            mb.box(side - 0.045f, -5f, -0.04f, side + 0.045f, -1.05f, 0.04f, 0.16f, 0.29f, 0.32f)
            for (k in 1..3) {
                val h = -1.1f - k * 0.15f
                mb.box(side - 0.05f, h, -0.05f, side + 0.05f, h + 0.045f, 0.05f, 1f, 1f, 1f)
            }
        }
        return mb.build()
    }
}
