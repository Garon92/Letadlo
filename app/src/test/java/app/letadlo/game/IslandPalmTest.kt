package app.letadlo.game

import app.letadlo.gl.boxVisible
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandPalmTest {
    private fun palm(x: Float, z: Float, yaw: Float, h: Float = 16f) =
        Tree(x, 2.5f, z, h, h * .34f, PropKind.PALM, .95f, yaw)

    @Test
    fun groveHasRepeatableIndependentTreesWithBoundedGeometry() {
        val grove = List(32) { i -> palm(-18000f + i * 8f, 9100f + i, .47f * i, 10f + i % 9) }
        val mesh = ChunkMesher.trees(grove)
        val again = ChunkMesher.trees(grove)
        assertArrayEquals(mesh.vertices, again.vertices, 0f)
        assertArrayEquals(mesh.indices, again.indices)
        assertEquals(grove.size * IslandPalms.VERTICES, mesh.vertexCount)
        assertEquals(grove.size * IslandPalms.INDICES, mesh.indexCount)
        assertTrue(mesh.indexCount <= grove.size * 65 * 3)
        val v = mesh.vertices
        assertTrue(v.all { it.isFinite() })
        for ((i, t) in grove.withIndex()) {
            val start = i * IslandPalms.VERTICES
            val end = start + IslandPalms.VERTICES
            var top = t.y
            for (j in start until end) {
                val k = j * MeshBuilder.STRIDE
                top = maxOf(top, v[k + 1])
                val nx = v[k + 3]
                val ny = v[k + 4]
                val nz = v[k + 5]
                assertEquals(1f, nx * nx + ny * ny + nz * nz, .001f)
            }
            assertEquals(t.y + t.height, top, .001f)
            for (j in 0 until IslandPalms.INDICES) {
                assertTrue(mesh.indices[i * IslandPalms.INDICES + j] in start until end)
            }
        }
    }

    @Test
    fun overhangingLeavesStayVisibleBeyondChunkEdge() {
        val edge = 32 * World.CHUNK
        val t = palm(edge - .1f, 77f, 0f)
        val mesh = ChunkMesher.trees(listOf(t))
        val b = checkNotNull(MeshBounds.of(mesh))
        val tip = (mesh.vertices.indices step MeshBuilder.STRIDE).maxOf { mesh.vertices[it] }
        assertTrue(tip > edge + 2f)
        val planes = FloatArray(16)
        planes[0] = 1f
        fun visibleFrom(x: Float): Boolean {
            planes[3] = -x
            return boxVisible(planes, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ)
        }
        assertTrue(visibleFrom(tip))
        assertFalse(visibleFrom(tip + 2f))
    }

    @Test
    fun contactFollowsTheBentStemAndBurningRemovesOnlyTheCrown() {
        for (yaw in floatArrayOf(0f, 1.57f, -2.35f)) {
            val t = palm(-740f, 123f, yaw)
            t.burnt = true
            val trunk = ChunkMesher.trees(listOf(t))
            val v = trunk.vertices
            val top = (v.indices step MeshBuilder.STRIDE).maxBy { v[it + 1] }
            val cx = v[top]
            val cy = v[top + 1]
            val cz = v[top + 2]
            val sx = -sin(yaw)
            val sz = cos(yaw)
            val x = cx + sx * t.radius * .32f
            val z = cz + sz * t.radius * .32f
            assertFalse(IslandPalms.hit(t, x, cy, z, .1f))
            assertTrue(IslandPalms.hit(t, t.x, t.y, t.z, .1f))
            // Střed protilehlých vrcholů předposledního řezu kmene.
            val a = 8 * MeshBuilder.STRIDE
            val b = 10 * MeshBuilder.STRIDE
            val stemX = (v[a] + v[b]) * .5f
            val stemY = v[a + 1]
            val stemZ = (v[a + 2] + v[b + 2]) * .5f
            for (burnt in listOf(true, false)) {
                t.burnt = burnt
                assertTrue(IslandPalms.hit(t, stemX, stemY, stemZ, .1f))
                assertFalse(IslandPalms.hit(t, stemX + sx * 1.5f, stemY, stemZ + sz * 1.5f, .45f))
            }
            assertTrue(IslandPalms.hit(t, x, cy, z, .1f))
            assertFalse(IslandPalms.hit(t, cx + sx * t.radius, cy, cz + sz * t.radius, .1f))
            assertFalse(IslandPalms.hit(t, cx, t.y + t.height + 1f, cz, .45f))
            assertTrue(ChunkMesher.trees(listOf(t)).indexCount > trunk.indexCount)
        }
    }
}
