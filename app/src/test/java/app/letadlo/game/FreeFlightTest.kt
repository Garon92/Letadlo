package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeFlightTest {
    @Test
    fun levelStartIsSafeAndUnscoredForEveryAircraftOnEveryMap() {
        for (map in MapType.entries) {
            val w = World(map)
            for (type in AircraftType.entries) {
                val f = FlightModel(w, type)
                val m = Missions(w, type, freeFlight = true)
                f.startFreeFlight()
                m.refreshObjective(f)
                val label = "$type / $map"
                assertTrue(label, f.hasTakenOff && f.speed > type.stallSpeed && f.rotorSpin == 1f)
                repeat(12 * 60) {
                    repeat(3) { f.update(1f / 180f, 0f, 0f) }
                    m.update(1f / 60f, f, null)
                    assertEquals("$label at ${f.airTime}s: ${f.crashReason}", FlightPhase.AIRBORNE, f.phase)
                    assertTrue(label, m.goals.isEmpty() && m.objective.isEmpty() && m.score == 0)
                }
                if (map == MapType.CANYONS) {
                    assertTrue(label, m.arches >= 1)
                    assertTrue(label, m.popups.any { it.fx == Fx.WHOOSH && it.points == 0 })
                }
                f.startFreeFlight()
                assertEquals(0f, f.airTime, 0f)
                assertEquals(0f, f.distance, 0f)
            }
        }
    }
}
