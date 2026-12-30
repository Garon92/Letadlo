package app.letadlo.gl

import kotlin.concurrent.thread
import org.junit.Assert.*
import org.junit.Test

class MeshStagingTest {
    @Test fun consecutiveUploadsHaveIndependentLengthsAndReuseTheBuffer() {
        val s = MeshStaging.get(16384)
        val first = s.vertices(floatArrayOf(2f, 4f, 9f), 3)
        assertTrue(first.isDirect)
        assertEquals(2f, first.get(), 0f)
        val next = s.vertices(floatArrayOf(3f, 6f), 1)
        assertSame(first, next)
        assertEquals(1, next.remaining())
        assertEquals(3f, next.get(), 0f)
        val large = IntArray(24000) { it * 2 }
        val shorts = MeshStaging.get(large.size * 2).shorts(large, large.size)
        assertEquals(large.last(), shorts.get(large.lastIndex).toInt() and 65535)
        assertEquals(75000, s.indices(intArrayOf(75000), 1).get())
    }

    @Test fun differentThreadsCannotOverwriteEachOther() {
        val a = MeshStaging.get(8192)
        val floats = a.vertices(floatArrayOf(1f, 2f, 3f), 3)
        thread { MeshStaging.get(8192).indices(intArrayOf(999, 888), 2) }.join()
        assertEquals(1f, floats.get(), 0f)
        val large = MeshStaging.get(2 * 1024 * 1024)
        assertSame(large, MeshStaging.get(8))
    }
}
