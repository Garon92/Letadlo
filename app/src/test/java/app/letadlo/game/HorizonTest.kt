package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class HorizonTest {
    private val terrain = Horizon(fighter = false)
    private val near = 3328f

    @Test fun smallInitialCoverageDoesNotRevealTheEdgeOfAnEmptyMountainTile() {
        assertEquals(650f, terrain.visible(.02f, near, 650f, near), 0f)
        assertEquals(702f, terrain.visible(.02f, near, near, near), .01f)
    }

    @Test fun turningBehindThePlaneImmediatelyHidesMissingFarTiles() {
        val jet = Horizon(fighter = true)
        assertEquals(10350f, jet.visible(.02f, near, 10500f, 10350f), 0f)
        assertEquals(4350f, jet.visible(.02f, near, 4500f, 10350f), 0f)
        assertEquals(4402f, jet.visible(.02f, near, 10500f, 9000f), .01f)
        assertEquals(near, jet.visible(.02f, near, near, 8500f), 0f)
    }

    @Test fun startupMaskOpensSmoothlyWithoutShorteningTheStreamingRange() {
        val jet = Horizon(fighter = true)
        assertEquals(1500f, jet.visible(.02f, near, 1500f, near), 0f)
        assertEquals(1552f, jet.visible(.02f, near, 5000f, near), .01f)
        repeat(40) { jet.visible(.02f, near, 5000f, near) }
        assertEquals(near, jet.visible(.02f, near, near, near), 0f)
        assertEquals(7000f, jet.visible(.02f, near, 7400f, 7000f), 0f)
        assertEquals(75f, jet.visible(.02f, near, 0f, 75f), 0f)
        assertEquals(Horizon.MAX_RANGE, jet.range, 0f)
    }

    @Test fun fogOnlyRevealsLandThatHasAlreadyLoaded() {
        assertEquals(near, terrain.update(200f, 2, near, 0f, near), 0f)
        assertEquals(0f, terrain.range, 0f)
        assertEquals(near, terrain.update(480f, 2, near, 0f, near), 0f)
        assertEquals(8400f, terrain.range, 0f)
        assertEquals(5050f, terrain.update(490f, 2, near, 5200f, near), 0f)
        assertEquals(8250f, terrain.update(310f, 2, near, 8400f, 5050f), 0f)
    }

    @Test fun fogClosesBeforeFarTilesAreReleased() {
        terrain.update(900f, 2, near, 0f, near)
        assertEquals(5350f, terrain.update(900f, 0, near, 8400f, 8250f), 0f)
        assertEquals(8400f, terrain.range, 0f)
        terrain.update(900f, 0, near, 8400f, 5450f)
        assertEquals(5500f, terrain.range, 0f)
        assertEquals(near, terrain.update(150f, 0, near, 5500f, 5350f), 0f)
        assertEquals(5500f, terrain.range, 0f)
        terrain.update(160f, 0, near, 5500f, near + 0.9f)
        assertEquals(0f, terrain.range, 0f)
        terrain.update(335f, 0, near, 0f, near)
        assertEquals(0f, terrain.range, 0f)
    }

    @Test fun jetAndHighAltitudeRetainLongRange() {
        val jet = Horizon(fighter = true)
        assertEquals(10350f, jet.update(60f, 2, near, 10500f, near), 0f)
        jet.update(60f, 0, near, 10500f, 5900f)
        assertEquals(6000f, jet.range, 0f)
        for (height in listOf(1900f, 1570f, 4100f)) {
            terrain.update(height, 0, near, 0f, near)
            assertEquals(Horizon.MAX_RANGE, terrain.range, 0f)
        }
    }
}
