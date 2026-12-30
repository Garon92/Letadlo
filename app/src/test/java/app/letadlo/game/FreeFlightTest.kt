package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeFlightTest {
    @Test
    fun allAlternativeStartsCanBeFlownAndRestarted() {
        val failures = mutableListOf<String>()
        for (area in MapType.entries) {
            val world = World(area)
            for (type in AircraftType.entries) {
                val f = FlightModel(world, type)
                val missions = Missions(world, type, freeFlight = true)
                f.startFreeFlight(alternate = true)
                val label = "$type / $area"
                val startZ = f.z
                assertTrue(label, freeStartName(area, type, false) != freeStartName(area, type, true))
                for (tick in 1..720) {
                    repeat(3) { f.update(1f / 180f, 0f, 0f) }
                    missions.update(1f / 60f, f, null)
                    if (f.phase != FlightPhase.AIRBORNE) {
                        failures.add("$label – ${f.crashReason} v ${f.airTime}, ${f.x}/${f.y}/${f.z}")
                        break
                    }
                }
                assertTrue(label, missions.score == 0 && missions.goals.isEmpty())
                if (area == MapType.CITY && f.y < RiverBridge.BOTTOM) {
                    val expected = if (type == AircraftType.BOMBER) 2 else 1
                    assertEquals(label, expected, missions.popups.count { it.text == "Pod mostem!" })
                    assertTrue(label, missions.popups.none { it.text == "Těsně!" })
                }
                f.startFreeFlight(alternate = true)
                assertEquals(startZ, f.z, 0f)
            }
        }
        assertTrue(failures.joinToString(), failures.isEmpty())
    }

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
