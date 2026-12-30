package app.letadlo.gl

import android.opengl.GLES30.*
import app.letadlo.game.Noise
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Opakovatelná textura sdílená terénem, vodou a oblohou. Mipmapy drží jemnou
 * kresbu stabilní při pohybu. Po ztrátě GL kontextu jen obnovíme kopii na GPU.
 */
internal object SurfaceNoise {
    private const val SIZE = 256

    /** Řádky se generují popořadě. Každá vrstva si drží jen dvě sousední řady
     * už vyhlazené podél X, mezi kterými pak interpoluje podél Z. */
    private class Layer(private val step: Int) {
        private val side = SIZE / step
        private val weight = FloatArray(step) {
            val t = it / step.toFloat()
            t * (t * (3f - 2f * t))
        }
        private var top = FloatArray(SIZE)
        private var bottom = FloatArray(SIZE).also { fill(it, 0) }
        private var v = 0f

        private fun fill(row: FloatArray, j: Int) {
            var a = Noise.hash01(0, j, step)
            var x = 0
            for (i in 1..side) {
                val b = Noise.hash01(i % side, j, step)
                for (u in weight) row[x++] = a * (1f - u) + u * b
                a = b
            }
        }

        fun beginRow(z: Int) {
            v = weight[z % step]
            if (z % step == 0) {
                val next = top
                top = bottom
                bottom = next
                fill(bottom, (z / step + 1) % side)
            }
        }

        fun sample(x: Int) = top[x] * (1f - v) + v * bottom[x]
    }

    private val pixels: ByteBuffer by lazy {
        val data = ByteBuffer.allocateDirect(SIZE * SIZE * 4)
        val l32 = Layer(32)
        val l16 = Layer(16)
        val l8 = Layer(8)
        val l4 = Layer(4)
        for (z in 0 until SIZE) {
            l32.beginRow(z)
            l16.beginRow(z)
            l8.beginRow(z)
            l4.beginRow(z)
            for (x in 0 until SIZE) {
                val a = l32.sample(x)
                val b = l16.sample(x)
                val c = l8.sample(x)
                val d = l4.sample(x)
                val f = Noise.hash01(x, z, 618)
                data.put(((a * 0.50f + b * 0.26f + c * 0.15f + d * 0.09f) * 255f).toInt().toByte())
                data.put(((b * 0.65f + d * 0.35f) * 255f).toInt().toByte())
                data.put((abs(2f * c - 1f) * 255f).toInt().toByte())
                data.put((f * 255f).toInt().toByte())
            }
        }
        data.rewind()
        data
    }

    fun upload() {
        val id = IntArray(1)
        glGenTextures(1, id, 0)
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_2D, id[0])
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, SIZE, SIZE, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glGenerateMipmap(GL_TEXTURE_2D)
    }
}
