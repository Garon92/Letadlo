package app.letadlo.game

import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneryMeshesTest {
    private fun validate(mesh: MeshData) {
        assertTrue(mesh.indexCount > 0)
        assertEquals(0, mesh.indexCount % 3)
        assertTrue(mesh.indices.all { it in 0 until mesh.vertexCount })
        assertTrue(mesh.vertices.all { it.isFinite() })
        val v = mesh.vertices
        for (i in v.indices step MeshBuilder.STRIDE) {
            val x = v[i + 3]
            val y = v[i + 4]
            val z = v[i + 5]
            assertEquals(1f, x * x + y * y + z * z, 0.01f)
        }
    }

    @Test
    fun airfieldFitsAllMapsAndKeepsRunwayClear() {
        for (map in MapType.entries) {
            val world = World(map)
            val mesh = ChunkMesher.airport(world)
            validate(mesh)
            assertTrue(mesh.vertexCount < 8000)
            val v = mesh.vertices
            for (i in v.indices step MeshBuilder.STRIDE) {
                assertTrue(abs(v[i]) >= World.RUNWAY_HALF_WIDTH)
                assertTrue(v[i + 1] >= world.airportHeight - 1f)
            }
            for (b in world.airportBoxes) {
                assertTrue((v.indices step MeshBuilder.STRIDE).any {
                    v[it] in b.minX..b.maxX && v[it + 2] in b.minZ..b.maxZ && abs(v[it + 1] - b.maxY) < 0.01f
                })
            }
        }
    }

    @Test
    fun vegetationIsRepeatableAndFitsTheCollisionHeight() {
        for (kind in listOf(PropKind.CONIFER, PropKind.BIRCH, PropKind.DECIDUOUS, PropKind.BUSH, PropKind.ROCK)) {
            val tree = Tree(-142.3f, 142f, 583.6f, 17f, 5f, kind, 1f)
            val a = ChunkMesher.trees(listOf(tree))
            val b = ChunkMesher.trees(listOf(tree))
            validate(a)
            assertTrue(a.vertexCount <= 40)
            assertArrayEquals(a.vertices, b.vertices, 0f)
            assertArrayEquals(a.indices, b.indices)
            val maxY = (a.vertices.indices step MeshBuilder.STRIDE).maxOf { a.vertices[it + 1] }
            assertEquals(tree.y + tree.height, maxY, 0.001f)
        }
    }

    @Test
    fun cloudMatchesFogVolume() {
        val c = Cloud(-240f, 1500f, 3700f, 60f, 37f, 0.97f)
        val mesh = ChunkMesher.clouds(listOf(c))
        validate(mesh)
        val y = (mesh.vertices.indices step MeshBuilder.STRIDE).map { mesh.vertices[it + 1] }
        assertEquals(c.y - 0.37f * c.ry, y.min(), 0.001f)
        assertEquals(c.y + c.ry, y.max(), 0.001f)
    }

    @Test
    fun skylineAndGardensSurviveChunkRebuilds() {
        val city = World(MapType.CITY)
        val center = city.content(World.chunkOf(World.CITY_X), World.chunkOf(World.CITY_Z))
        val fringe = city.content(World.chunkOf(World.CITY_X), World.chunkOf(World.CITY_Z + 3450f))
        assertTrue(center.buildings.isNotEmpty())
        assertTrue(fringe.houses.isNotEmpty())
        for (chunk in listOf(center, fringe)) {
            val a = ChunkMesher.build(city, chunk).buildings
            val b = ChunkMesher.build(city, chunk).buildings
            validate(a)
            assertArrayEquals(a.vertices, b.vertices, 0f)
            assertArrayEquals(a.indices, b.indices)
        }
    }
}
