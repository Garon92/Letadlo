package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class BridgePassTest {
    private val world = World(MapType.CITY)
    private val f = FlightModel(world, AircraftType.SPORT)
    private val pass = BridgePass()
    private val b = RiverBridge.all.first()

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
