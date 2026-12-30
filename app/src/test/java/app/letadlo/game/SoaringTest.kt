package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class SoaringTest {
    private val type = AircraftType.GLIDER
    private val dt = 1f / 60f

    private fun FlightModel.fly(seconds: Int, roll: Float = 0f, pitch: Float = 0f, m: Missions? = null) {
        repeat(seconds * 60) {
            repeat(3) { update(dt / 3, roll, pitch) }
            m?.update(dt, this, null)
        }
    }

    @Test fun winchReleasesAndFirstThermalIsStraightAhead() {
        val w = World(MapType.MOUNTAINS)
        val f = FlightModel(w, type)
        val air = requireNotNull(f.soaring)
        val m = Missions(w, type)
        f.fly(5, pitch = .8f, m = m)
        assertTrue(air.tow > 0f)
        assertEquals(0f, air.vario, 0f)
        assertNull(m.primaryGoal(f))
        f.fly(12, m = m)
        assertEquals(0f, air.tow, 0f)
        assertTrue(f.altitudeAgl > 170f)
        assertEquals(GoalKind.THERMAL, m.primaryGoal(f)?.kind)
        assertEquals(0, m.score)
        f.fly(14, m = m)
        assertTrue(air.vario > 6f)
        assertTrue(m.score >= 300)
        assertNull(m.primaryGoal(f))
        f.reset()
        m.reset()
        f.fly(6, pitch = .7f, m = m)
        f.airBrakeInput = true
        f.fly(1, m = m)
        assertEquals(0f, air.tow, 0f)
        assertEquals(1f, f.airBrake, 0f)
        assertEquals(0, m.score)
    }

    @Test fun bankingInTheColumnGainsMoreThanPassingThroughOnEachMap() {
        for (map in MapType.entries) {
            val w = World(map)
            val straight = FlightModel(w, type)
            straight.startFreeFlight()
            straight.fly(42)
            val entry = if (map == MapType.CANYONS) 10 else 6
            for (direction in listOf(-1f, 1f)) {
                val f = FlightModel(w, type)
                val m = Missions(w, type, freeFlight = true)
                f.startFreeFlight()
                f.fly(entry, m = m)
                assertTrue("$map", f.soaring!!.vario > 5f)
                f.fly(42 - entry, roll = direction, m = m)
                assertEquals("$map/$direction", FlightPhase.AIRBORNE, f.phase)
                assertTrue("$map/$direction ${f.y} vs ${straight.y}", f.y > straight.y + 75f)
                assertEquals(0, m.score)
                assertTrue(m.goals.isEmpty())
            }
        }
    }

    @Test fun finalApproachLandsAndPermitsAnotherWinchLaunch() {
        for (map in MapType.entries) {
            val f = FlightModel(World(map), type)
            f.startFreeFlight(alternate = true)
            f.fly(40)
            assertEquals("$map", FlightPhase.ROLLING, f.phase)
            assertEquals(1, f.landings)
            assertTrue(f.lastLandingOnRunway && f.brake)
            assertEquals(0f, f.speed, .01f)
            assertTrue(f.touchdownVs in -1.05f..-.76f)
            f.fly(7, pitch = .7f)
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            assertTrue(f.soaring!!.tow > 0f && f.altitudeAgl > 30f)
        }
    }

    @Test fun pullingUpTradesSpeedForHeightAndCannotSupplyEnergy() {
        val f = FlightModel(World(MapType.ISLANDS), type)
        // Vysoko nad horním koncem termiky. Sleduj součet potenciální a kinetické energie.
        f.placeInAir(0f, 3690f, 0f, 0f, type.cruise)
        fun energy() = f.y + .5f * f.speed * f.speed / FlightModel.G
        val initial = energy()
        f.fly(3, pitch = .85f)
        assertTrue(energy() < initial && f.y > 3700f && f.speed < 30f)
        f.fly(18, pitch = 1f)
        assertTrue(energy() < initial - 13f && f.y < 3730f)
        f.fly(3, pitch = -.9f)
        assertTrue(f.speed > type.cruise && f.y < 3690f)
        assertTrue(energy() < initial - 15f)
    }

    @Test fun brakesSteepenDescentAndRetractWithoutASecondCommand() {
        val f = FlightModel(World(MapType.COUNTRYSIDE), type)
        f.placeInAir(670f, 1000f, 0f, 0f, type.cruise)
        f.fly(2)
        assertEquals(-.9f, f.verticalSpeed, .02f)
        f.airBrakeInput = true
        f.fly(3)
        assertTrue(f.speed < 31f && f.verticalSpeed < -5f)
        val brakes = GliderBrakes()
        assertTrue(brakes.update(f.airBrake))
        assertTrue(brakes.batch.indexCount > 0)
        assertFalse(brakes.update(f.airBrake))
        f.airBrakeInput = false
        f.fly(1)
        assertTrue(brakes.update(f.airBrake))
        assertEquals(0, brakes.batch.indexCount)
        assertTrue(f.verticalSpeed > -3.4f)
    }
}
