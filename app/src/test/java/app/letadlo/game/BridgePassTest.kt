package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class BridgePassTest {
    private val world = World(MapType.CITY)
    private val f = FlightModel(world, AircraftType.SPORT)
    private val pass = BridgePass()
    private val b = RiverBridge.all.first()

    @Test fun draggingTheChaseCameraDoesNotPushItThroughTheDeck() {
        for (bridge in RiverBridge.all) {
            val x = bridge.x
            for (z in -12..12) {
                val cz = z + bridge.z
                val under = RiverBridge.cameraY(x, 13.5f, cz, 29.08f)
                val over = RiverBridge.cameraY(x, 50f, cz, 15f)
                assertFalse(bridge.hit(x, under, cz, 2f))
                assertFalse(bridge.hit(x, over, cz, 2f))
                assertTrue(under < RiverBridge.BOTTOM && over > RiverBridge.TOP)
            }
            var last = 23.5f
            for (i in 0..125) {
                val y = RiverBridge.cameraY(x, 13.5f, bridge.z - i, 29.08f)
                assertTrue(y - last in 0f..0.1f)
                last = y
            }
            assertEquals(29.08f, last, .001f)
            assertEquals(18f, RiverBridge.cameraY(x, 12f, bridge.z, 18f), 0f)
        }
    }

    @Test fun flyByStationCanEscapeADeckAndARoof() {
        val chase = ChaseCamera(AircraftType.BOMBER)
        val y = chase.clearHeight(world, b.x, 28f, b.z)
        assertTrue(y > RiverBridge.TOP && !b.hit(b.x, y, b.z, 3f))
        val c = world.content(World.chunkOf(World.CITY_X), World.chunkOf(World.CITY_Z))
        val tower = c.buildings.maxBy { it.top }
        val x = (tower.minX + tower.maxX) * .5f
        val z = (tower.minZ + tower.maxZ) * .5f
        val high = chase.clearHeight(world, x, World.CITY_HEIGHT, z)
        assertTrue(high > tower.top)
        assertNull(world.hitObstacle(x, high, z, 3f))
    }

    @Test fun cameraAboveTheBridgeClearsTowersAndHangersAlongTheCable() {
        val z = b.z + 9.35f
        for (i in -173..173) {
            val x = b.x + i
            val y = RiverBridge.cameraY(x, 100f, z, 20f)
            assertFalse("x = $i, y = $y", b.hit(x, y, z, 2f))
        }
    }

    private fun sample(z: Float, y: Float = 12f, offset: Float = 0f): Boolean {
        f.placeInAir(b.x + offset, y, b.z + z, 0f, 85f)
        return pass.update(f)
    }

    @Test fun onlyCompleteCrossingsCountInEitherDirection() {
        assertFalse(sample(0f))
        assertFalse(sample(20f))
        assertFalse(sample(6f))
        assertFalse(sample(0f))
        assertFalse(sample(13f)) // vycouval stejnou stranou
        assertTrue(sample(-18f)) // obě hrany v jednom kroku
        assertFalse(sample(-20f))
        assertFalse(sample(-3f))
        assertTrue(sample(15f))
        pass.reset()
        assertFalse(sample(-4f))
        assertFalse(sample(25f))
    }

    @Test fun flyingOverOrBesideDoesNotCount() {
        assertFalse(sample(-20f, 90f))
        assertFalse(sample(20f, 90f))
        pass.reset()
        assertFalse(sample(-20f, offset = 90f))
        assertFalse(sample(20f, offset = 90f))
    }

    @Test fun collisionIsRealBeforeLoadingAndDoesNotBlockTheRiver() {
        for (bridge in RiverBridge.all) {
            assertEquals(ObstacleKind.BRIDGE, world.hitObstacleCached(bridge.x, 28f, bridge.z, 1f, null))
            assertTrue(world.towerBeyond(bridge.x, 28f, bridge.z, 1f))
            assertNull(world.hitObstacle(bridge.x, 13f, bridge.z, 3f))
            f.placeInAir(bridge.x, 28f, bridge.z + 24f, 0f, 83f)
            repeat(60) { f.update(1f / 180f, 0f, 0f) }
            assertEquals(CrashReason.BRIDGE, f.crashReason)
        }
    }

    @Test fun rasterShowsOnlyLoadedBridges() {
        val px = IntArray(1)
        MapRaster.draw(world, px, 1, b.x, b.z, 28f)
        assertEquals(0, px[0])
        world.content(World.chunkOf(b.x), World.chunkOf(b.z))
        MapRaster.draw(world, px, 1, b.x, b.z, 28f)
        assertEquals(0xFFFF8056.toInt(), px[0])
    }
}
