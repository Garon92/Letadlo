package app.letadlo.game

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class CloudFlightTest {
    @Test
    fun closedCloudSurfaceIsInsideItsMist() {
        val c = Cloud(-240f, 1300f, 40f, 76f, 70f, 0.96f)
        val mesh = ChunkMesher.clouds(listOf(c))
        assertEquals(62, mesh.vertexCount)
        assertEquals(360, mesh.indexCount)
        // Každá orientovaná hrana má protějšek v sousedním trojúhelníku, včetně spodku.
        val edges = HashSet<Pair<Int, Int>>()
        for (i in mesh.indices.indices step 3) for (j in 0..2) {
            assertTrue(edges.add(mesh.indices[i + j] to mesh.indices[i + (j + 1) % 3]))
        }
        for ((a, b) in edges) assertTrue((b to a) in edges)
        val v = mesh.vertices
        for (i in v.indices step MeshBuilder.STRIDE) {
            assertTrue(c.mistAt(v[i], v[i + 1], v[i + 2]) > 0.4f)
        }
    }

    @Test
    fun mistBuildsContinuouslyFromBelowAndFromTheSide() {
        val c = Cloud(0f, 1300f, 0f, 67f, 41f, 0.93f)
        assertEquals(1f, c.mistAt(c.x, c.y, c.z), 0f)
        for (vertical in listOf(false, true)) {
            var last = 0f
            for (i in -140..140) {
                val t = i * 0.01f
                val m = if (vertical) c.mistAt(c.x, c.y + t * c.ry, c.z) else c.mistAt(c.x + t * c.rx, c.y, c.z)
                assertTrue(m in 0f..1f && abs(m - last) < 0.06f)
                last = m
            }
            assertEquals(0f, last, 0f)
        }
    }

    @Test
    fun switchingFromFarToNearMeshDoesNotChangeTheClouds() {
        val w = World(MapType.COUNTRYSIDE)
        val far = FarMesher.build(w, 0, 0)
        val index = far.cloudStart.indices.first { it + 1 < far.cloudStart.size && far.cloudStart[it + 1] > far.cloudStart[it] }
        val near = ChunkMesher.clouds(w.content(index % FarMesher.TILE, index / FarMesher.TILE).clouds)
        assertEquals(near.indexCount, far.cloudStart[index + 1] - far.cloudStart[index])
        val start = far.cloudStart[index] / 360 * 62 * MeshBuilder.STRIDE
        assertArrayEquals(near.vertices, far.clouds.vertices.copyOfRange(start, start + near.vertices.size), 0f)
    }
}
