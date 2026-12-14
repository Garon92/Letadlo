package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapRasterTest {
    private val world = World(MapType.CITY)
    private val close = 3000f / 112f
    private val far = 6000f / 112f

    private fun sample(x: Float, z: Float, step: Float): Int {
        val px = IntArray(1)
        MapRaster.draw(world, px, 1, x, z, step)
        return px[0]
    }

    private fun red(c: Int) = c ushr 16 and 255
    private fun green(c: Int) = c ushr 8 and 255
    private fun blue(c: Int) = c and 255

    @Test
    fun clearsOldPixelsWithoutLoadingMissingChunks() {
        val px = IntArray(112 * 112) { -1 }
        MapRaster.draw(world, px, 112, World.CITY_X, World.CITY_Z, far)
        assertTrue(px.all { it == 0 })
        assertFalse(world.hasContent(World.chunkOf(World.CITY_X), World.chunkOf(World.CITY_Z)))
    }

    @Test
    fun nearViewResolvesTheCourtyardAndFarViewGroupsRoofsByHeight() {
        val x = World.CITY_X
        val z = World.CITY_Z
        val c = world.content(World.chunkOf(x), World.chunkOf(z))
        val tower = c.buildings.first { it.minX in x..x + World.BLOCK && it.minZ in z..z + World.BLOCK }
        val tx = (tower.minX + tower.maxX) / 2f
        val tz = (tower.minZ + tower.maxZ) / 2f
        val middle = (World.BLOCK + World.ROAD) / 2f
        val courtyard = sample(x + middle, z + middle, close)
        val roof = sample(tx, tz, close)
        assertTrue(red(roof) > red(courtyard))
        val block = sample(x + middle, z + middle, far)
        // Roh střechy uprostřed bloku, mimo vyhlazené okraje sousedních ulic.
        assertEquals(block, sample(tower.maxX - 4f, tower.maxZ - 4f, far))
        for (step in listOf(close, far)) {
            val road = sample(x + World.ROAD / 2f, tz, step)
            assertTrue(red(road) < red(courtyard))
        }
        for (b in c.buildings) b.destroyed = true
        assertTrue(red(sample(tx, tz, far)) < red(block))
    }

    @Test
    fun showsParksAndWaterInBothZoomLevels() {
        val park = (-2..2).asSequence().flatMap { dx ->
            world.content(World.chunkOf(World.CITY_X) + dx, World.chunkOf(World.CITY_Z)).trees
        }.first { it.kind == PropKind.DECIDUOUS }
        world.content(World.chunkOf(park.x), World.chunkOf(park.z))
        val riverX = World.riverX(World.CITY_Z)
        world.content(World.chunkOf(riverX), World.chunkOf(World.CITY_Z))
        for (step in listOf(close, far)) {
            val lawn = sample(park.x, park.z, step)
            val water = sample(riverX, World.CITY_Z, step)
            assertTrue(green(lawn) > red(lawn) && green(lawn) > blue(lawn))
            assertTrue(blue(water) > green(water) && green(water) > red(water))
        }
    }

    @Test
    fun readsBuildingsWhoseBlockStartsInPreviousChunk() {
        val x = World.CITY_X + 2 * World.BLOCK
        val z = World.CITY_Z
        val cx = World.chunkOf(x)
        val cz = World.chunkOf(z)
        val owner = world.content(cx, cz)
        world.content(cx + 1, cz)
        val tower = owner.buildings.first { it.minX in x..x + World.BLOCK && it.minZ in z..z + World.BLOCK }
        val tx = tower.maxX - 10f
        val tz = (tower.minZ + tower.maxZ) / 2f
        assertNotEquals(cx, World.chunkOf(tx))
        val roof = sample(tx, tz, close)
        tower.destroyed = true
        assertTrue(red(sample(tx, tz, close)) < red(roof))
    }
}
