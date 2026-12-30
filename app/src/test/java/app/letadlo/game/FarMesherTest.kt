package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertArrayEquals
import org.junit.Test

/** Hrubá krajina za dohledem podrobných chunků musí ležet přesně tam, kde ten podrobný terén. */
class FarMesherTest {
    private val stride = MeshBuilder.STRIDE

    @Test
    fun damagedSkylineMatchesAFullRebuildAcrossSeveralBlocks() {
        val w = World(MapType.CITY)
        val before = FarMesher.build(w, 0, -3)
        for (z in -11..-9) for (x in 0..2) {
            val b = w.content(x, z).buildings.first { it.maxY - World.CITY_HEIGHT >= 35f }
            w.damage((b.minX + b.maxX) / 2f, b.maxY - 1f, (b.minZ + b.maxZ) / 2f, 1f)
        }
        val update = FarMesher.buildTowers(w, 0, -3)
        val full = FarMesher.build(w, 0, -3)
        assertTrue(update.mesh.indexCount < before.towers.indexCount)
        assertArrayEquals(full.towerStart, update.starts)
        assertArrayEquals(full.towers.vertices, update.mesh.vertices, 0f)
        assertArrayEquals(full.towers.indices, update.mesh.indices)
        assertArrayEquals(before.terrain.vertices, full.terrain.vertices, 0f)
        assertArrayEquals(before.clouds.vertices, full.clouds.vertices, 0f)
    }

    @Test
    fun terrainMatchesTheWorldAndEveryChunkHasItsOwnPart() {
        for (map in MapType.entries) {
            val w = World(map)
            val tx = 1
            val tz = -2
            val m = FarMesher.build(w, tx, tz).terrain
            assertEquals("$map", 16 * (FarMesher.SURFACE + FarMesher.SKIRT), m.indexCount)
            for (chunk in 0 until 16) {
                val x0 = (tx * FarMesher.TILE + chunk % FarMesher.TILE) * World.CHUNK
                val z0 = (tz * FarMesher.TILE + chunk / FarMesher.TILE) * World.CHUNK
                for (k in chunk * FarMesher.SURFACE until (chunk + 1) * FarMesher.SURFACE) {
                    val o = m.indices[k] * stride
                    val x = m.vertices[o]
                    val z = m.vertices[o + 2]
                    assertTrue("$map chunk $chunk", x >= x0 && x <= x0 + World.CHUNK && z >= z0 && z <= z0 + World.CHUNK)
                    assertEquals("$map ($x, $z)", w.rawHeight(x, z), m.vertices[o + 1], 1e-3f)
                }
                val skirt = 16 * FarMesher.SURFACE + chunk * FarMesher.SKIRT
                for (k in skirt until skirt + FarMesher.SKIRT) {
                    val o = m.indices[k] * stride
                    val x = m.vertices[o]
                    val z = m.vertices[o + 2]
                    assertTrue(x >= x0 && x <= x0 + World.CHUNK && z >= z0 && z <= z0 + World.CHUNK)
                    assertTrue(m.vertices[o + 1] <= w.rawHeight(x, z) + 1e-3f)
                }
            }
        }
    }

    @Test
    fun towersAndCloudsAreSortedByChunk() {
        val w = World(MapType.CITY)
        val tx = Math.floorDiv(World.chunkOf(World.CITY_X), FarMesher.TILE)
        val tz = Math.floorDiv(World.chunkOf(World.CITY_Z), FarMesher.TILE)
        val t = FarMesher.build(w, tx, tz)
        assertTrue("v centru stojí věže", t.towers.indexCount > 0)
        assertEquals(t.towers.indexCount, t.towerStart[16])
        assertEquals(t.clouds.indexCount, t.cloudStart[16])
        for (chunk in 0 until 16) {
            val x0 = (tx * FarMesher.TILE + chunk % FarMesher.TILE) * World.CHUNK
            val z0 = (tz * FarMesher.TILE + chunk / FarMesher.TILE) * World.CHUNK
            for (k in t.towerStart[chunk] until t.towerStart[chunk + 1]) {
                val o = t.towers.indices[k] * stride
                // blok patří chunku podle rohu, takže může přesahovat dál
                assertTrue(t.towers.vertices[o] in x0..x0 + World.CHUNK + World.BLOCK)
                assertTrue(t.towers.vertices[o + 2] in z0..z0 + World.CHUNK + World.BLOCK)
                assertTrue(t.towers.vertices[o + 1] <= checkNotNull(t.towerBounds).maxY)
            }
            for (k in t.cloudStart[chunk] until t.cloudStart[chunk + 1]) {
                val o = t.clouds.indices[k] * stride
                assertTrue(t.clouds.vertices[o] in x0 - 240f..x0 + World.CHUNK + 240f)
                assertTrue(t.clouds.vertices[o + 2] in z0 - 240f..z0 + World.CHUNK + 240f)
            }
        }
    }

    /** Vysoká budova je zdálky na stejném místě jako zblízka. */
    @Test
    fun farTowersAreTheRealOnes() {
        val w = World(MapType.CITY)
        val cx = World.chunkOf(World.CITY_X)
        val cz = World.chunkOf(World.CITY_Z)
        val near = w.content(cx, cz).buildings.filter { it.maxY - World.CITY_HEIGHT >= 20f }.map { listOf(it.minX, it.minZ, it.maxX, it.maxZ, it.maxY) }
        val far = World(MapType.CITY).towersOf(cx, cz, 20f).map { listOf(it.minX, it.minZ, it.maxX, it.maxZ, it.maxY) }
        assertTrue(near.isNotEmpty())
        assertEquals(near, far)
    }
}
