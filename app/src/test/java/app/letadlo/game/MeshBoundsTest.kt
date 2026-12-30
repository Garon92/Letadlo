package app.letadlo.game

import app.letadlo.gl.boxVisible
import org.junit.Assert.*
import org.junit.Test

class MeshBoundsTest {
    @Test
    fun emptyGeometryHasNoBoxAndUnusedCapacityIsIgnored() {
        val b = MeshBuilder(64)
        assertNull(MeshBounds.of(b.build()))
        b.box(601f, -300f, -900f, 732f, -220f, -620f, .8f, .5f, .3f)
        val data = b.build()
        val spare = data.vertices.copyOf(data.vertices.size + MeshBuilder.STRIDE)
        val box = MeshBounds.of(MeshData(spare, data.vertexCount, data.indices, data.indexCount))!!
        assertEquals(600f, box.minX, 0f)
        assertEquals(733f, box.maxX, 0f)
        assertEquals(-301f, box.minY, 0f)
        assertEquals(-219f, box.maxY, 0f)
        assertEquals(-901f, box.minZ, 0f)
        assertEquals(-619f, box.maxZ, 0f)
        assertTrue(box.within(600f, -250f, -800f, 0f))
        assertTrue(box.within(597f, -215f, -700f, 5f))
        assertFalse(box.within(597f, -215f, -700f, 4.9f))
        assertFalse(box.within(601f, 1000f, -800f, 1200f))
    }

    @Test
    fun buildingOverhangingTileStaysVisibleUntilLastEdgeLeaves() {
        val mesh = MeshBuilder().apply {
            box(-7f, 9f, -100f, 162f, 105f, -30f, .2f, .3f, .4f)
        }.build()
        val b = MeshBounds.of(mesh)!!
        val planes = FloatArray(16)
        planes[0] = 1f
        fun clippedAt(x: Float): Boolean {
            planes[3] = -x
            return !boxVisible(planes, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ)
        }
        assertFalse(clippedAt(162f))
        assertTrue(clippedAt(163.5f))
        assertFalse(clippedAt(163f))
    }

    @Test
    fun allGeneratedObjectVerticesAreInsideTheirLayer() {
        fun check(mesh: MeshData, b: MeshBounds?) {
            if (mesh.isEmpty) return assertNull(b)
            checkNotNull(b)
            for (i in 0 until mesh.vertexCount) {
                val k = i * MeshBuilder.STRIDE
                val v = mesh.vertices
                assertTrue(v[k] >= b.minX && v[k] <= b.maxX)
                assertTrue(v[k+1] >= b.minY && v[k+1] <= b.maxY)
                assertTrue(v[k+2] >= b.minZ && v[k+2] <= b.maxZ)
            }
        }
        for (map in MapType.entries) {
            val w = World(map)
            val x = if (map == MapType.CITY) World.chunkOf(World.CITY_X) else -4
            val z = if (map == MapType.CITY) World.chunkOf(World.CITY_Z) else -6
            for (i in x-1..x+1) {
                val tile = ChunkMesher.build(w, w.content(i, z))
                check(tile.trees, tile.treeBounds)
                check(tile.buildings, tile.buildingBounds)
                check(tile.clouds, tile.cloudBounds)
            }
        }
    }
}
