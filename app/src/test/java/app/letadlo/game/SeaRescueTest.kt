package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot

class SeaRescueTest {
    private val w = World(MapType.ISLANDS)
    private val type = AircraftType.HELICOPTER

    private fun advance(f: FlightModel, m: Missions, rate: Int, seconds: Float) {
        val dt = 1f / rate
        val steps = 180 / rate
        repeat((seconds * rate).toInt()) {
            repeat(steps) { f.update(dt / steps, 0f, 0f) }
            m.update(dt, f, null)
        }
    }

    @Test fun freeRescueApproachesAtEveryFrameRateAndOnlyHoldingHoverLiftsTheSurvivor() {
        for (rate in listOf(20, 30, 60)) {
            val f = FlightModel(w, type)
            val m = Missions(w, type, freeFlight = true, alternate = true)
            val boat = checkNotNull(m.raft)
            f.startFreeFlight(alternate = true)
            advance(f, m, rate, 13f)
            assertSame(boat.target, m.primaryGoal(f))
            assertTrue(hypot(boat.target.x - f.x, boat.target.z - f.z) < 17f)
            assertTrue(f.speed < .6f)
            assertEquals(0f, m.winch, 0f)
            assertTrue(boat.hint(f, m.winch)!!.contains("podrž H"))
            f.hoverInput = true
            advance(f, m, rate, 1.65f)
            assertTrue(m.winch in 0.5f..0.6f)
            assertSame(boat.target, m.winchGoal)
            f.hoverInput = false
            advance(f, m, rate, 1f)
            assertEquals(0f, m.winch, .001f)
            assertTrue(boat.waiting)
            f.hoverInput = true
            advance(f, m, rate, 3.4f)
            assertFalse(boat.waiting)
            assertNull(m.primaryGoal(f))
            assertNull(m.winchGoal)
            assertTrue(m.goals.isEmpty())
            assertEquals(0, m.score)
            assertEquals(1, m.popups.count { it.text == "Trosečník na palubě!" })
            f.hoverInput = false
            advance(f, m, rate, 2f)
            assertTrue(f.speed > 25f)
            m.reset(f.totalTime - 1f)
            assertFalse(boat.waiting)
            m.reset(f.totalTime - 6f)
            assertTrue(boat.waiting)
        }
    }

    @Test fun tooHighOrFarAwayDoesNotStartTheWinchAndNormalStartHasNoCall() {
        assertNull(Missions(w, type, freeFlight = true).raft)
        val f = FlightModel(w, type)
        val m = Missions(w, type, freeFlight = true, alternate = true)
        val boat = checkNotNull(m.raft)
        f.placeInAir(boat.target.x, 40f, boat.target.z, 0f, 0f)
        f.hoverInput = true
        advance(f, m, 30, 4f)
        assertTrue(boat.waiting)
        assertTrue(boat.hint(f, m.winch)!!.contains("Klesni"))
        f.placeInAir(0f, 20f, 0f, 0f, 0f)
        f.hoverInput = true
        advance(f, m, 30, 4f)
        assertEquals(0f, m.winch, 0f)
        assertNull(boat.hint(f, m.winch))
        assertTrue(boat.waiting)
    }

    @Test fun scoredFlightFollowsTheFirstIslandWithARescueAndHospitalTransfer() {
        val f = FlightModel(w, type)
        val m = Missions(w, type)
        m.update(.01f, f, null)
        fun lift(g: Goal) {
            f.placeInAir(g.x, g.y + 15f, g.z, 0f, 0f)
            f.hoverInput = true
            advance(f, m, 60, 3.25f)
        }
        assertNull(m.raft)
        repeat(2) { i ->
            val g = m.goals.single()
            assertEquals(GoalKind.PICKUP, g.kind)
            if (i == 1) {
                val boat = checkNotNull(m.raft)
                assertSame(g, boat.target)
                assertTrue(w.isWater(g.x, g.z))
            }
            lift(g)
            assertTrue(m.carrying)
            val drop = m.goals.single()
            assertEquals(GoalKind.DROPOFF, drop.kind)
            assertSame(drop, m.primaryGoal(f))
            lift(drop)
            assertEquals(i + 1, m.rescued)
            assertFalse(m.carrying)
        }
        assertNull(m.raft)
        assertFalse(w.isWater(m.goals.single().x, m.goals.single().z))
        assertTrue(m.score >= 2000)
    }
}
