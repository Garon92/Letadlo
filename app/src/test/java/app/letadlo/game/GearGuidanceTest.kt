package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

class GearGuidanceTest {
    private val dt = 1f / 60f

    @Test
    fun liftToFortyMetresReachesFirstGearOnEveryRunway() {
        for (map in MapType.entries) {
            val w = World(map)
            val f = FlightModel(w, AircraftType.AIRSHIP)
            val m = Missions(w, f.type)
            m.update(dt, f, null)
            val first = m.nextGear!!
            assertEquals(f.x, first.x, .1f)
            assertTrue(m.objective.contains("↑"))
            repeat(60 * 15) {
                f.update(dt, 0f, if (f.altitudeAgl < 39.5f) .65f else 0f)
                m.update(dt, f, null)
            }
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            assertFalse(first in m.goals)
            assertTrue(m.score >= 60)
            assertTrue(m.popups.any { it.text == "Ozubené kolo +60" && it.points == 60 })
        }
    }

    @Test
    fun missedGearCanBeCollectedOnReturnWithoutSendingPilotBackPrematurely() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, AircraftType.AIRSHIP)
        val m = Missions(w, f.type)
        m.update(dt, f, null)
        val first = m.nextGear!!
        f.placeInAir(first.x, first.y + 45f, first.z - 46f, 0f, 35f)
        m.update(dt, f, null)
        m.refreshObjective(f)
        assertSame(m.nextGear, m.primaryGoal(f))
        assertEquals(1, m.nextGear!!.order)
        assertTrue(m.objective.contains("↓"))
        assertTrue(first in m.goals)
        f.placeInAir(f.x, f.y, f.z, PI.toFloat(), 35f)
        m.update(dt, f, null)
        assertSame(first, m.nextGear)
        f.placeInAir(first.x, first.y, first.z, f.heading, 35f)
        f.addSteam(-.7f)
        m.update(dt, f, null)
        assertFalse(first in m.goals)
        assertEquals(.42f, f.steam, .001f)
        assertTrue(m.popups.any { it.text.contains("pára") })
        m.reset()
        assertNull(m.nextGear)
    }

    @Test
    fun freeFlightDoesNotGenerateGearOrPirates() {
        val w = World(MapType.CITY)
        val f = FlightModel(w, AircraftType.AIRSHIP)
        val m = Missions(w, f.type, freeFlight = true)
        f.startFreeFlight()
        m.update(dt, f, null)
        assertTrue(m.goals.isEmpty())
        assertNull(m.nextGear)
    }
}
