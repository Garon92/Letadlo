package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AirshipRoofTest {
    private val world = World(MapType.COUNTRYSIDE)
    // První hangár je široký 55 m v ose X. Při kurzu 90° se vejde příď i záď.
    private val hangar = world.airportBoxes.first()
    private val x = hangar.centerX
    private val z = hangar.centerZ

    @Test
    fun gentleTouchdownRestAndVerticalTakeoff() {
        assertEquals(hangar.top, requireNotNull(world.roofTop(x, z)), 0.001f)
        val f = FlightModel(world, AircraftType.AIRSHIP)
        val parkedY = hangar.top + f.gearHeight
        for (rate in listOf(30, 60, 120)) {
            val dt = 1f / rate
            // Do 3 m nad střechou je cílová rychlost vpřed nulová.
            f.placeInAir(x, parkedY + 2f, z, FlightModel.rad(90f), 0f)
            assertEquals(2, f.roofClearance())
            for (step in 0 until 3 * rate) {
                f.update(dt, 0f, -0.30f)
                if (f.phase != FlightPhase.AIRBORNE) break
            }
            assertEquals("sestup $rate Hz, nad střechou ${f.y - parkedY} m, ${f.crashReason}",
                FlightPhase.ROLLING, f.phase)
            assertTrue(f.touchdownVs > -4.5f && f.touchdownVs < 0f)
            assertFalse(f.lastLandingOnRunway)
            repeat(rate) { f.update(dt, 0f, 0f) }
            assertEquals(FlightPhase.ROLLING, f.phase)
            assertEquals(parkedY, f.y, 0.001f)
            assertEquals(0, f.roofClearance())
            assertEquals(x, f.x, 0.001f)
            assertEquals(z, f.z, 0.001f)

            repeat(rate * 2) { f.update(dt, 0f, 0.60f) }
            assertEquals("vzlet $rate Hz, ${f.crashReason}", FlightPhase.AIRBORNE, f.phase)
            assertTrue(f.y > parkedY + 3f && f.verticalSpeed > 0f)
            assertEquals(1, f.landings)
        }
    }

    @Test
    fun gondolaClipsHangarWallBeforeCentreReachesRoof() {
        val f = FlightModel(world, AircraftType.AIRSHIP)
        // Z volné strany od dráhy je obal nad střechou, jen gondola zasahuje 2 m pod ni.
        val wall = hangar.maxX
        f.placeInAir(wall + 14f, hangar.top + f.gearHeight - 2f, z, FlightModel.rad(-90f), 10f)
        repeat(30) { f.update(1f / 60f, 0f, 0f) }
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        repeat(120) { f.update(1f / 60f, 0f, 0f) }
        assertEquals(FlightPhase.CRASHED, f.phase)
        assertEquals(CrashReason.BUILDING, f.crashReason)
        assertTrue("poloha při kontaktu x=${f.x}", f.x > wall && f.x < wall + 5f)
        assertEquals(0, f.landings)
    }

    @Test
    fun tinyDroneCanTouchDownAndLiftWithoutHittingTheRoof() {
        val f = FlightModel(world, AircraftType.DRONE)
        val parkedY = hangar.top + f.gearHeight
        f.placeInAir(x, parkedY + 0.07f, z, FlightModel.rad(90f), 0f)
        for (frame in 0 until 60) {
            f.update(1f / 60f, 0f, -0.3f)
            if (f.phase != FlightPhase.AIRBORNE) break
        }
        assertEquals(FlightPhase.ROLLING, f.phase)
        repeat(30) { f.update(1f / 60f, 0f, 0f) }
        assertEquals(0, f.roofClearance())
        repeat(15) { f.update(1f / 60f, 0f, 0.6f) }
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        assertTrue(f.y > parkedY)
    }

    @Test
    fun onlyShowClearanceWhenTheRoofIsALandingOption() {
        val f = FlightModel(world, AircraftType.AIRSHIP)
        val above = hangar.top + f.gearHeight + 1f
        f.placeInAir(x, above, z, 0f, 29f)
        assertEquals(-1, f.roofClearance())
        f.placeInAir(x, above + 70f, z, 0f, 0f)
        assertEquals(-1, f.roofClearance())
        f.placeInAir(0f, above, z, 0f, 0f)
        assertEquals(-1, f.roofClearance())
        val plane = FlightModel(world, AircraftType.SPORT)
        plane.placeInAir(x, hangar.top + plane.gearHeight + 1f, z, 0f, 20f)
        assertEquals(-1, plane.roofClearance())
    }
}
