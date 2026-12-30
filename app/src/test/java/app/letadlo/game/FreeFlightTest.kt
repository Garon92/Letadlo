package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeFlightTest {
    @Test
    fun fighterInCountrysideCanChooseLakeOrClearRunwayApproach() {
        val world = World(MapType.COUNTRYSIDE)
        val f = FlightModel(world, AircraftType.FIGHTER)
        f.startFreeFlight()
        assertEquals("Nad jezerem", freeStartName(world.map, f.type, false))
        assertEquals(-1500f, f.x, 0f)
        assertEquals(6150f, f.z, 0f)

        f.startFreeFlight(alternate = true)
        assertEquals("Nácvik přistání", freeStartName(world.map, f.type, true))
        assertEquals(0f, f.x, 0f)
        assertEquals(0f, f.heading, 0f)
        assertEquals(155f, f.speed, 0f)
        assertTrue(f.altitudeAgl in 100f..115f)
        assertTrue(f.z > World.RUNWAY_HALF_LENGTH + 1650f)

        // Zkontroluj přímý sestup od startu ke světlům 300 metrů za prahem dráhy.
        val lights = World.RUNWAY_HALF_LENGTH - 300f
        val runway = world.airportHeight + f.gearHeight
        for (z in f.z.toInt() downTo World.RUNWAY_HALF_LENGTH.toInt() step 8) {
            val y = runway + (f.y - runway) * (z - lights) / (f.z - lights)
            assertTrue("Terén u z=$z", y - f.gearHeight > world.surfaceHeight(0f, z.toFloat()))
            assertTrue("Překážka u z=$z", world.hitObstacle(0f, y, z.toFloat(), 8f) == null)
        }
    }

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
