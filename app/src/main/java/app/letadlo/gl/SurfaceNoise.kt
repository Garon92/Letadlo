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

    private fun sample(x: Int, z: Int, step: Int): Float {
        val mask = SIZE / step - 1
        val i = x / step
        val j = z / step
        var u = x % step / step.toFloat()
        var v = z % step / step.toFloat()
        u *= u * (3f - 2f * u)
        v *= v * (3f - 2f * v)
        fun value(a: Int, b: Int) = Noise.hash01(a and mask, b and mask, step)
        val a = value(i, j) * (1f - u) + u * value(i + 1, j)
        val b = value(i, j + 1) * (1f - u) + u * value(i + 1, j + 1)
        return a * (1f - v) + b * v
    }

    private val pixels: ByteBuffer by lazy {
        val data = ByteBuffer.allocateDirect(SIZE * SIZE * 4)
        for (z in 0 until SIZE) for (x in 0 until SIZE) {
            val a = sample(x, z, 32)
            val b = sample(x, z, 16)
            val c = sample(x, z, 8)
            val d = sample(x, z, 4)
            val f = Noise.hash01(x, z, 618)
            data.put(((a * 0.50f + b * 0.26f + c * 0.15f + d * 0.09f) * 255f).toInt().toByte())
            data.put(((b * 0.65f + d * 0.35f) * 255f).toInt().toByte())
            data.put((abs(2f * c - 1f) * 255f).toInt().toByte())
            data.put((f * 255f).toInt().toByte())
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
