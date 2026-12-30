package app.letadlo.game

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerBoundsTest {
    // Ověřit každou stranu přímo podle vrcholů, včetně spodních hran svislých okrajů.
    private fun tight(mesh: MeshData, bounds: MeshBounds?) {
        val b = checkNotNull(bounds)
        val lower = floatArrayOf(b.minX, b.minY, b.minZ)
        val upper = floatArrayOf(b.maxX, b.maxY, b.maxZ)
        for (axis in 0..2) {
            val lo = (0 until mesh.vertexCount).minOf { mesh.vertices[it * MeshBuilder.STRIDE + axis] }
            val hi = (0 until mesh.vertexCount).maxOf { mesh.vertices[it * MeshBuilder.STRIDE + axis] }
            assertTrue("dolní mez osy $axis", lower[axis] in (lo - 1.01f)..lo)
            assertTrue("horní mez osy $axis", upper[axis] in hi..(hi + 1.01f))
        }
    }

    @Test fun mountainTerrainIncludesSkirtsWithoutStretchingToSeaOrClouds() {
        val world = World(MapType.MOUNTAINS)
        val near = ChunkMesher.build(world, world.content(4, -12))
        val far = FarMesher.build(world, 1, -3)
        tight(near.terrainNear, near.terrainBounds)
        tight(far.terrain, far.terrainBounds)
        assertNull(far.towerBounds)
    }

    @Test fun towerAndCloudCanOverhangDifferentEdgesOfTheLastChunk() {
        val end = FarMesher.SIZE
        val terrain = FarMesher.build(World(MapType.COUNTRYSIDE), 0, 0).terrain
        val tower = MeshBuilder().apply {
            box(end - 12f, 28f, end - 80f, end + 37f, 260f, end - 25f, .4f, .5f, .6f)
        }.build()
        val clouds = ChunkMesher.clouds(listOf(Cloud(end - 180f, 1320f, end - 5f, 70f, 50f, .95f)))
        fun starts(mesh: MeshData) = IntArray(FarMesher.TILE * FarMesher.TILE + 1).apply {
            this[lastIndex] = mesh.indexCount
        }
        val tile = FarTile(0, 0, terrain, tower, starts(tower), clouds, starts(clouds))
        tight(terrain, tile.terrainBounds)
        tight(tower, tile.towerBounds)
        tight(clouds, tile.cloudBounds)
        assertTrue(checkNotNull(tile.towerBounds).maxX > end)
        assertTrue(checkNotNull(tile.cloudBounds).maxZ > end)

        val empty = MeshBuilder().build()
        val clear = FarTile(0, 0, terrain, empty, starts(empty), empty, starts(empty))
        assertNull(clear.towerBounds)
        assertNull(clear.cloudBounds)
    }

    @Test fun openSeaHasNoTerrainBoxButKeepsClouds() {
        val sea = ChunkContent(0, -5, FloatArray(World.VERTS * World.VERTS) { -24f },
            FloatArray(0), FloatArray(0), emptyList(), emptyList(), emptyList(),
            listOf(Cloud(320f, 1180f, -2940f, 62f, 45f, .98f)), emptyList())
        val chunk = ChunkMesher.build(World(MapType.ISLANDS), sea)
        assertNull(chunk.terrainBounds)
        tight(chunk.clouds, chunk.cloudBounds)
    }
}
