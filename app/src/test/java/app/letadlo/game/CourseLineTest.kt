package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class CourseLineTest {
    @Test fun climbingStraightOutGivesOneApproachableFirstRingOnEachRunway() {
        for (map in MapType.entries) {
            val w = World(map)
            val f = FlightModel(w)
            val m = Missions(w, f.type, 15)
            repeat(60 * 22) {
                val climb = if (f.y - w.airportHeight < 30f) 0.30f else 0f
                f.update(1f / 60f, 0f, climb)
                m.update(1f / 60f, f, null)
                if (f.hasTakenOff && m.rings == 0) {
                    val g = m.primaryGoal(f)!!
                    assertEquals(0f, g.x, 0f)
                    assertTrue(w.onRunway(g.x, g.z))
                    assertTrue(g.y - g.radius > w.groundHeight(g.x, g.z))
                }
            }
            assertEquals(map.title, 1, m.rings)
            assertTrue(m.goals.any { it.preview })
        }
    }

    @Test fun cueIsBasedOnTheFlightPathAndTheActualOpening() {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w)
        val g = Goal(GoalKind.RING, 0f, 500f, 0f, 10f)
        f.placeInAir(0f, 500f, 150f, 0f, 70f)
        assertEquals(1f, CourseLine.aim(g, f), 0f)
        g.preview = true
        assertEquals(0f, CourseLine.aim(g, f), 0f)
        g.preview = false
        f.placeInAir(0f, 500f, -100f, 0f, 70f)
        assertEquals(0f, CourseLine.aim(g, f), 0f)
        f.placeInAir(8f, 508f, 150f, 0f, 70f)
        assertEquals(0f, CourseLine.aim(g, f), 0f)
        val square = Goal(GoalKind.GATE, 0f, 500f, 0f, 10f)
        assertTrue(CourseLine.aim(square, f) > 0.5f)
        f.placeInAir(-150f, 500f, 0f, 1.5707964f, 70f)
        g.nx = 1f
        g.nz = 0f
        assertEquals(1f, CourseLine.aim(g, f), 0.001f)
        repeat(15) { f.update(1f / 60f, 0f, 0.8f) }
        assertEquals(0f, CourseLine.aim(g, f), 0f)
    }

    @Test fun crossingBetweenTwoUpdatesCountsAtThePlaneOfTheGate() {
        for (type in listOf(AircraftType.SPORT, AircraftType.DRONE)) {
            val w = World(MapType.COUNTRYSIDE)
            val f = FlightModel(w, type)
            val m = Missions(w, type, 5)
            f.placeInAir(-5f, 500f, 1f, 0f, 42f)
            m.update(0.01f, f, null)
            m.goals.clear()
            m.goals.add(Goal(if (type.drone) GoalKind.GATE else GoalKind.RING, 0f, 500f, 0f, 3.5f))
            m.update(0.01f, f, null)
            f.placeInAir(5f, 500f, -1f, 0f, 42f)
            m.update(0.01f, f, null)
            assertEquals(1, m.rings + m.gates)
            assertTrue(m.popups.any { it.text.contains("střed") })
        }
    }
}
