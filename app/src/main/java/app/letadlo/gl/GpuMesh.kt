package app.letadlo.gl

import android.opengl.GLES30
import app.letadlo.game.MeshBuilder
import app.letadlo.game.MeshData
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Síť nahraná na GPU (VAO + VBO + vlastní nebo společný IBO). */
class GpuMesh(data: MeshData, grid: GridIndices? = null) {

    /** Jeden neměnný IBO pro všechny čtverce stejné mřížky v daném GL kontextu. */
    class GridIndices(mesh: MeshData, coarse: MeshData? = null) {
        val id: Int
        val coarseCount = coarse?.indexCount ?: 0

        init {
            require(mesh.vertexCount <= 65535 && (coarse == null || mesh.vertices === coarse.vertices))
            val ids = IntArray(1)
            GLES30.glGenBuffers(1, ids, 0)
            id = ids[0]
            // Nahrání přes ARRAY_BUFFER nesmí změnit IBO právě aktivního VAO.
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, id)
            val indices = if (coarse == null) mesh.indices else mesh.indices + coarse.indices
            uploadShorts(GLES30.GL_ARRAY_BUFFER, indices, mesh.indexCount + coarseCount)
        }
    }

    private var vao = 0
    private var vbo = 0
    private var ibo = 0
    private val short = data.vertexCount <= 65535
    private val coarseCount = grid?.coarseCount ?: 0
    val indexCount: Int = data.indexCount

    init {
        if (indexCount > 0) {
            val ids = IntArray(3)
            GLES30.glGenVertexArrays(1, ids, 0)
            GLES30.glGenBuffers(if (grid == null) 2 else 1, ids, 1)
            vao = ids[0]
            vbo = ids[1]
            ibo = ids[2]
            GLES30.glBindVertexArray(vao)

            // glBufferData data hned zkopíruje, takže stačí jeden sdílený nativní buffer
            // (nové direct buffery pro každý chunk zatěžovaly paměť a GC)
            val floats = data.vertexCount * MeshBuilder.STRIDE
            val vb = scratch(floats * 4).asFloatBuffer()
            vb.put(data.vertices, 0, floats).position(0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, floats * 4, vb, GLES30.GL_STATIC_DRAW)

            val target = GLES30.GL_ELEMENT_ARRAY_BUFFER
            GLES30.glBindBuffer(target, grid?.id ?: ibo)
            if (grid == null) {
                if (short) {
                    uploadShorts(target, data.indices, indexCount)
                } else {
                    val ib = scratch(indexCount * 4).asIntBuffer()
                    ib.put(data.indices, 0, indexCount).position(0)
                    GLES30.glBufferData(target, indexCount * 4, ib, GLES30.GL_STATIC_DRAW)
                }
            }

            val stride = MeshBuilder.STRIDE * 4
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 12)
            GLES30.glEnableVertexAttribArray(2)
            GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, stride, 24)
            GLES30.glBindVertexArray(0)
        }
    }

    fun draw() = draw(0, indexCount)

    /** Řidší mřížka začíná hned za indexy pro plný detail. */
    fun drawCoarse() = draw(indexCount, coarseCount)

    /** Jen část trojúhelníků: [count] indexů od [first]. */
    fun draw(first: Int, count: Int) {
        if (indexCount == 0 || count <= 0) return
        GLES30.glBindVertexArray(vao)
        if (short) GLES30.glDrawElements(GLES30.GL_TRIANGLES, count, GLES30.GL_UNSIGNED_SHORT, first * 2)
        else GLES30.glDrawElements(GLES30.GL_TRIANGLES, count, GLES30.GL_UNSIGNED_INT, first * 4)
    }

    companion object {
        private var shared: ByteBuffer = ByteBuffer.allocateDirect(1 shl 20).order(ByteOrder.nativeOrder())
        private var shorts = ShortArray(16384)

        /** Převod v obyčejném poli a jedna hromadná kopie přes JNI. */
        private fun uploadShorts(target: Int, indices: IntArray, count: Int) {
            if (shorts.size < count) shorts = ShortArray(count + count / 2)
            val out = shorts
            for (i in 0 until count) out[i] = indices[i].toShort()
            val ib = scratch(count * 2).asShortBuffer()
            ib.put(out, 0, count).position(0)
            GLES30.glBufferData(target, count * 2, ib, GLES30.GL_STATIC_DRAW)
        }

        /** Sdílený buffer pro nahrávání (jen z GL vlákna). */
        private fun scratch(bytes: Int): ByteBuffer {
            if (shared.capacity() < bytes) {
                shared = ByteBuffer.allocateDirect(bytes + bytes / 2).order(ByteOrder.nativeOrder())
            }
            shared.clear()
            return shared
        }
    }

    fun release() {
        if (indexCount == 0) return
        GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
        GLES30.glDeleteBuffers(if (ibo == 0) 1 else 2, intArrayOf(vbo, ibo), 0)
        vao = 0
    }
}
