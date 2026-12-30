package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class MissionGuidanceTest {
    private val dt = 1f / 60f

    private fun start(type: AircraftType, z: Float = 50f): Pair<FlightModel, Missions> {
        val w = World(MapType.COUNTRYSIDE)
        val f = FlightModel(w, type)
        val m = Missions(w, type, 5)
        f.placeInAir(0f, 600f, z, 0f, type.cruise)
        m.update(dt, f, null)
        m.goals.clear()
        return f to m
    }

    private fun fly(f: FlightModel, m: Missions, step: Float = dt, roll: Float = 0f) {
        repeat(3) { f.update(step / 3f, roll, 0f) }
        m.update(step, f, null)
    }

    @Test fun droneFirstGateIsVisibleFromTheRunway() {
        for (map in MapType.entries) {
            val w = World(map)
            val f = FlightModel(w, AircraftType.DRONE)
            val m = Missions(w, f.type)
            m.update(dt, f, null)
            val g = m.primaryGoal(f)!!
            assertEquals(0f, g.x, 0f)
            assertTrue(g.z < f.z)
            assertTrue(w.onRunway(g.x, g.z))
            assertTrue(g.y - g.radius > w.groundHeight(g.x, g.z))
        }
    }

    @Test fun obliqueGateDoesNotLeaveArrowPointingBackForTenSeconds() {
        val (f, m) = start(AircraftType.DRONE, 115f)
        val gate = Goal(GoalKind.GATE, 220f, f.y, 0f, 3.5f)
        gate.nx = 0.887f
        gate.nz = -0.462f
        m.goals.add(gate)
        repeat(5 * 60) { fly(f, m) }
        assertFalse(m.goals.contains(gate))
        assertEquals(0, m.score)
        assertTrue(m.primaryGoal(f)!!.z < f.z)
    }

    @Test
    fun wideMissReplacesCourseAheadWithoutPointsOrRestartingLap() {
        for (type in listOf(AircraftType.SPORT, AircraftType.DRONE)) for (hz in listOf(20, 60)) {
            val dist = if (type.drone) 200f else 650f
            val (f, m) = start(type, dist + 25f)
            val kind = if (type.drone) GoalKind.GATE else GoalKind.RING
            val radius = if (type.drone) 3.5f else 17f
            val missed = Goal(kind, if (type.drone) 15f else 52f, 600f, 0f, radius)
            missed.preview = true
            missed.spawnDist = dist
            m.goals.add(Goal(kind, 0f, 600f, dist, radius))
            m.goals.add(missed)
            while (f.z > 0f && f.airTime < 10f) fly(f, m, 1f / hz)
            assertTrue(f.z <= 0f)
            assertSame(missed, m.primaryGoal(f))
            assertEquals(2, m.multiplier)
            val crossed = f.airTime
            while (missed in m.goals && f.airTime - crossed < 2f) fly(f, m, 1f / hz)
            assertTrue("$type · $hz Hz · ${f.airTime - crossed} s", f.airTime - crossed in 1.35f..1.55f)
            assertTrue(m.primaryGoal(f)!!.z < f.z)
            assertTrue(m.goals.any { it.preview && it.z < f.z })
            assertEquals(1, m.multiplier)
            assertEquals(1, m.rings + m.gates)
            assertEquals(if (type.drone) 120 else 200, m.score)
            assertEquals(1, m.popups.count { it.fx == Fx.BAD })
            if (type.drone) {
                m.refreshObjective(f)
                assertTrue(m.objective.contains("Brána 2/10"))
                assertTrue(m.objective.contains("Čas 0:06"))
            }
        }
    }

    @Test
    fun deliberateTurnKeepsTargetAndScoresOnceOnReturn() {
        for (type in listOf(AircraftType.SPORT, AircraftType.DRONE)) {
            val (f, m) = start(type)
            // Cíl posunutý přibližně o průměr zatáčky na plný náklon.
            val g = if (type.drone) Goal(GoalKind.GATE, 32f, 600f, 0f, 3.5f)
                else Goal(GoalKind.RING, 350f, 600f, 0f, 17f)
            m.goals.add(g)
            while (f.z >= 0f && f.airTime < 2f) fly(f, m)
            assertTrue(f.z < 0f)
            repeat(5) { fly(f, m) }
            while (f.z < 0f && f.airTime < 10f) {
                assertSame(g, m.primaryGoal(f))
                fly(f, m, roll = 1f)
            }
            assertEquals(1, m.rings + m.gates)
            assertEquals(if (type.drone) 120 else 200, m.score)
            assertFalse(m.popups.any { it.fx == Fx.BAD })
        }
    }

    @Test
    fun noEarlyRerouteForAirlinerOrTargetAlreadyBehindAtActivation() {
        for (type in listOf(AircraftType.AIRLINER, AircraftType.SPORT)) {
            val (f, m) = start(type, if (type == AircraftType.SPORT) -10f else 50f)
            val g = Goal(GoalKind.RING, 250f, 600f, 0f, 55f)
            m.goals.add(g)
            repeat(180) { fly(f, m) }
            assertTrue(f.z < 0f)
            assertSame(g, m.primaryGoal(f))
        }
    }

    @Test
    fun rescueGuidanceUsesRoofHeightAndActualWinchWindowAtBothEnds() {
        val (f, m) = start(AircraftType.HELICOPTER)
        val roof = Goal(GoalKind.PICKUP, 0f, f.world.airportHeight + 50f, 0f, 10f, 1)
        m.goals.add(roof)
        fun hint(g: Goal, height: Float, offset: Float = 0f, speed: Float = 0f): String {
            f.placeInAir(g.x + offset, g.y + f.gearHeight + height, g.z, 0f, speed)
            m.update(dt, f, null)
            m.refreshObjective(f)
            return m.objective
        }
        assertTrue(hint(roof, -10f, 90f).contains("Vystoupej"))
        assertFalse(hint(roof, 55f, 90f).contains("Klesni"))
        assertTrue(hint(roof, 55f).contains("Klesni o 40"))
        assertTrue(hint(roof, 1f).contains("Vystoupej o 14"))
        assertTrue(hint(roof, 18f, speed = 8f).contains("brzdím"))
        assertEquals(0f, m.winch, 0f)
        assertTrue(hint(roof, 18f).contains("Naviják"))
        repeat(30) { m.update(dt, f, null) }
        assertTrue(m.winch > 0.1f)
        assertTrue(hint(roof, 40f).contains("Klesni"))
        hint(roof, 18f)
        repeat(180) { m.update(dt, f, null) }
        assertTrue(m.carrying)
        val hospital = m.primaryGoal(f)!!
        assertTrue(hint(hospital, 55f).contains("Nemocnice\nKlesni"))
        assertTrue(hint(hospital, 18f).contains("Naviják"))
        repeat(180) { m.update(dt, f, null) }
        assertEquals(1, m.rescued)
    }
}
