package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class FloatFlightTest {
    private val world = World(MapType.ISLANDS)
    private fun floatplane() = FlightModel(world, AircraftType.SPORT).apply { startFreeFlight() }

    @Test fun flySlideAndRotateAtPhoneFrameRates() {
        for (rate in listOf(20, 30, 60, 120)) {
            val f = floatplane()
            val m = Missions(world, f.type, freeFlight = true)
            val dt = 1f / rate
            fun frame(pitch: Float) {
                repeat(3) { f.update(dt / 3, 0f, pitch) }
                m.update(dt, f, null)
            }
            assertTrue(f.floats && f.floatsOverWater && !f.onWater)
            assertEquals(0, f.landings)
            for (step in 1..rate * 7) {
                frame(-.12f)
                if (f.phase != FlightPhase.AIRBORNE) break
            }
            assertTrue("přistání $rate Hz při vs=${f.verticalSpeed}, ${f.crashReason}", f.onWater)
            assertTrue(f.touchdownVs in -4.5f..-1f)
            assertFalse(f.lastLandingOnRunway)
            val z = f.z
            val alreadySkimmed = f.waterDistance // dosednutí mohlo nastat v prvním ze tří podkroků
            val v = f.speed
            repeat(rate * 3) { frame(0f) }
            assertTrue(f.onWater && f.readyForTakeoff)
            assertEquals(World.SEA_LEVEL + SportFloats.WATER_HEIGHT, f.y, 0.001f)
            assertEquals(0f, f.altitudeAgl, .001f)
            assertTrue(f.speed < v && f.waterDistance > 140f)
            assertEquals(z - f.z, f.waterDistance - alreadySkimmed, .25f)
            repeat(rate * 3) { frame(.4f) }
            assertEquals(1, f.landings)
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            assertTrue(f.verticalSpeed > 0f && f.altitudeAgl > 10f)
            assertEquals(1, m.popups.count { it.text.startsWith("Skluz po vodě") })
            assertTrue(m.goals.isEmpty() && m.score == 0)
            f.startFreeFlight(alternate = true)
            assertTrue(f.floats && !f.onWater)
            assertEquals(0f, f.waterDistance, 0f)
        }
    }

    @Test fun steeringAndDragOnTheStep() {
        val f = floatplane()
        f.placeInAir(Islands.LANE_X, SportFloats.WATER_HEIGHT, -4100f, 0f, 56f)
        f.update(1f / 60f, 0f, 0f)
        assertTrue(f.onWater)
        repeat(180) { f.update(1f / 60f, -.65f, -1f) }
        assertTrue(f.onWater && f.heading < -.2f && f.x < Islands.LANE_X - 10f)
        assertFalse(f.readyForTakeoff)
        repeat(180) { f.update(1f / 60f, 0f, .4f) }
        assertEquals(FlightPhase.AIRBORNE, f.phase)
    }

    @Test fun shoreStopsTheSkid() {
        val f = floatplane()
        f.placeInAir(Islands.LANE_X, SportFloats.WATER_HEIGHT, Islands.LIGHT_Z, FlightModel.rad(90f), 55f)
        repeat(3 * 60) { f.update(1f / 60f, 0f, 0f) }
        assertEquals(FlightPhase.CRASHED, f.phase)
        assertEquals(CrashReason.SHORE, f.crashReason)
        assertEquals(1, f.landings)
    }

    @Test fun divingAndStandardWheelsStillCrashInWater() {
        val standard = FlightModel(world, AircraftType.SPORT)
        val equipped = floatplane()
        for (f in listOf(standard, equipped)) {
            f.placeInAir(Islands.LANE_X, if (f.floats) 15f else 2f, -3980f, 0f, 60f)
            repeat(180) { f.update(1f / 60f, 0f, if (f.floats) -.8f else -.05f) }
            assertEquals(CrashReason.WATER, f.crashReason)
            assertEquals(0, f.landings)
        }
    }

    @Test fun wheelsRemainUsableOnTheRunway() {
        val f = floatplane()
        f.placeInAir(0f, world.airportHeight + SportFloats.GEAR_HEIGHT, World.START_Z, 0f, 45f)
        repeat(60) { f.update(1f / 60f, 0f, 0f) }
        assertTrue(f.lastLandingOnRunway && !f.onWater)
        assertEquals(FlightPhase.ROLLING, f.phase)
        assertEquals(SportFloats.GEAR_HEIGHT, f.gearHeight, .001f)
        repeat(60) { f.update(1f / 60f, 0f, .4f) }
        assertEquals(FlightPhase.AIRBORNE, f.phase)
    }
}
