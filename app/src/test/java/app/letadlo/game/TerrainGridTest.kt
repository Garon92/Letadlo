package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TerrainGridTest {
    @Test
    fun detailLevelsSharePositionsAndRetainTheSameDiagonalAndSkirts() {
        val world = World(MapType.CANYONS)
        val a = ChunkMesher.build(world, world.content(-3, 5))
        val b = ChunkMesher.build(world, world.content(-2, 5))
        assertSame(a.terrainNear.vertices, a.terrainFar.vertices)
        assertNotSame(a.terrainNear.vertices, b.terrainNear.vertices)
        assertSame(a.terrainNear.indices, b.terrainNear.indices)
        assertSame(a.terrainFar.indices, b.terrainFar.indices)

        for (step in 1..2) {
            val m = if (step == 1) a.terrainNear else a.terrainFar
            val n = World.CELLS / step
            assertEquals((n * n + 4 * n) * 6, m.indexCount)
            var k = 0
            for (j in 0 until n) for (i in 0 until n) {
                val p = (j * World.VERTS + i) * step
                val q = p + World.VERTS * step
                for (idx in intArrayOf(p, q, p + step, p + step, q, q + step)) {
                    assertEquals(idx, m.indices[k++])
                }
            }
            while (k < m.indexCount) {
                val top = m.indices[k] * MeshBuilder.STRIDE
                val bottom = m.indices[k + 5] * MeshBuilder.STRIDE
                assertEquals(m.vertices[top], m.vertices[bottom], 0f)
                assertEquals(m.vertices[top + 1] - 45f, m.vertices[bottom + 1], 0f)
                assertEquals(m.vertices[top + 2], m.vertices[bottom + 2], 0f)
                k += 6
            }
        }
    }

    @Test
    fun farTilesShareOnlyTheTopology() {
        val world = World(MapType.MOUNTAINS)
        val a = FarMesher.build(world, 1, -3).terrain
        val b = FarMesher.build(world, 0, -3).terrain
        assertSame(a.indices, b.indices)
        assertNotSame(a.vertices, b.vertices)
        assertTrue(a.indices.all { it in 0 until a.vertexCount && it < 65535 })
    }
}
