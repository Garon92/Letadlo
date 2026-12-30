package app.letadlo.gl

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.ShortBuffer

/**
 * Jeden dočasný buffer pro všechny přenosy sítí v jednom GL vlákně. glBufferData
 * obsah ihned zkopíruje, takže další přenos může přepsat i jinak typovaná data.
 * Při předání hry nové aktivitě se dvě GL vlákna nesmí přepisovat navzájem.
 */
internal class MeshStaging private constructor(private val bytes: Int) {
    private val storage = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
    private val vertices = storage.asFloatBuffer()
    private val indices = storage.asIntBuffer()
    private val compact = storage.asShortBuffer()
    private var scratch = ShortArray(16384)

    fun vertices(data: FloatArray, count: Int): FloatBuffer = vertices.apply {
        clear()
        put(data, 0, count)
        flip()
    }

    fun indices(data: IntArray, count: Int): IntBuffer = indices.apply {
        clear()
        put(data, 0, count)
        flip()
    }

    fun shorts(data: IntArray, count: Int): ShortBuffer = compact.apply {
        if (scratch.size < count) scratch = ShortArray(count + count / 2)
        val out = scratch
        for (i in 0 until count) out[i] = data[i].toShort()
        clear()
        put(out, 0, count)
        flip()
    }

    companion object {
        private val local = ThreadLocal<MeshStaging>()

        fun get(bytes: Int): MeshStaging {
            val current = local.get()
            if (current != null && current.bytes >= bytes) return current
            return MeshStaging(maxOf(256 * 1024, bytes + bytes / 2)).also { local.set(it) }
        }
    }
}
