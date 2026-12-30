package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class FormationTest {
    private class PairFlight(val hz: Int = 60) {
        val world = World(MapType.CANYONS)
        val f = FlightModel(world, AircraftType.SPORT)
        val traffic = AirTraffic(world)
        val p: AiPlane
        val dt = 1f / hz

        init {
            f.startFreeFlight(alternate = true)
            traffic.startPair(f)
            p = traffic.partner!!
        }

        fun step(roll: Float = 0f, pitch: Float = 0f) {
            repeat(3) { f.update(dt / 3f, roll, pitch) }
            traffic.update(dt, f)
        }

        fun placeBesidePartner(side: Float, height: Float, turn: Float = 0f) {
            f.placeInAir(p.x + side * cos(p.heading), p.y + height, p.z + side * sin(p.heading),
                p.heading + FlightModel.rad(turn), p.speed)
        }
    }

    @Test
    fun neutralPilotGetsTwentySecondsAlongsideButNoAutomaticFormation() {
        for (rate in listOf(20, 60, 120)) with(PairFlight(rate)) {
            assertEquals(1, traffic.activeCount())
            assertTrue(p in traffic.planes)
            var bankIn = 0f
            var bankOut = 0f
            repeat(hz * 46) { i ->
                val before = p.bank
                step()
                assertSame(p, traffic.partner)
                assertEquals(FlightPhase.AIRBORNE, f.phase)
                assertEquals(0f, traffic.formationSeconds, 0f)
                assertTrue(traffic.distanceTo(p, f) > 65f)
                assertTrue(abs(p.bank - before) < dt * 1.5f)
                if (i < 10 * hz) bankIn = maxOf(bankIn, p.bank)
                if (i >= 30 * hz) bankOut = maxOf(bankOut, p.bank)
                if (i in 10 * hz until 30 * hz) {
                    val dx = p.x - f.x
                    val dz = p.z - f.z
                    assertTrue(dx * sin(f.heading) - dz * cos(f.heading) in 55f..70f)
                    assertTrue(dx * cos(f.heading) + dz * sin(f.heading) in 25f..36f)
                    assertEquals(20f, p.y - f.y, 0.01f)
                    assertEquals(f.heading, p.heading, 0.001f)
                }
            }
            assertTrue(bankIn > FlightModel.rad(15f))
            assertTrue(bankOut > FlightModel.rad(40f))
            assertTrue(p.y > f.y + 90f)
            assertTrue(traffic.distanceTo(p, f) > 750f)
        }
    }

    @Test
    fun pilotCanClimbIntoFormationAndLeaveWithoutMovingPartner() {
        val straight = PairFlight()
        with(PairFlight()) {
            repeat(hz * 15) { i ->
                straight.step()
                step(pitch = if (i in 6 * hz until 10 * hz) 0.08f else 0f)
            }
            assertTrue(traffic.formationSeconds > 5f)
            repeat(hz * 3) { straight.step(); step(roll = 0.6f) }
            assertEquals(0f, traffic.formationSeconds, 0f)
            assertEquals(straight.p.x, p.x, 0f)
            assertEquals(straight.p.y, p.y, 0f)
            assertEquals(straight.p.z, p.z, 0f)
        }
    }

    @Test
    fun freePairOnlyCelebratesAnIntentionalJoinOnce() {
        for (climb in listOf(false, true)) with(PairFlight()) {
            val missions = Missions(world, f.type, freeFlight = true)
            repeat(hz * 16) { i ->
                step(pitch = if (climb && i in 6 * hz until 10 * hz) 0.08f else 0f)
                missions.update(dt, f, null, traffic)
            }
            assertEquals(0, missions.score)
            assertEquals(0, missions.trafficPasses)
            assertEquals(if (climb) 1 else 0, missions.popups.count { it.text == "Ve formaci!" })
        }
    }

    @Test
    fun formationRequiresSafeSpacingSimilarHeightAndCourse() {
        fun joined(side: Float, height: Float = 0f, turn: Float = 0f) = with(PairFlight()) {
            placeBesidePartner(side, height, turn)
            step()
            traffic.formationSeconds > 0f
        }
        assertTrue(joined(40f, 11f, 11f))
        assertFalse(joined(15f))
        assertFalse(joined(86f))
        assertFalse(joined(40f, 13f))
        assertFalse(joined(40f, turn = -13f))
    }

    @Test
    fun earlyTurnAwayFromEitherSideKeepsRealCollision() {
        for (side in listOf(-21f, 21f)) with(PairFlight()) {
            placeBesidePartner(side, 0f)
            repeat(3 * hz) { step() }
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            assertTrue(side * p.bank < 0f)
            assertTrue(p.y > f.y + 12f)
            assertTrue(traffic.distanceTo(p, f) > 32f)
        }
        with(PairFlight()) {
            placeBesidePartner(0f, 0f)
            step()
            assertEquals(CrashReason.MIDAIR, f.crashReason)
            assertNull(traffic.partner)
            assertFalse(p.active)
        }
    }

    @Test
    fun pairEndsOutsideViewAndResetDoesNotAffectOrdinaryFlights() {
        with(PairFlight(20)) {
            repeat(120 * hz) { step() }
            assertEquals(FlightPhase.AIRBORNE, f.phase)
            assertNull(traffic.partner)
            traffic.reset()
            f.startFreeFlight(alternate = true)
            traffic.startPair(f)
            placeBesidePartner(40f, 0f)
            step()
            assertTrue(traffic.formationSeconds > 0f)
            traffic.reset()
            assertEquals(0f, traffic.formationSeconds, 0f)
            assertEquals(0, traffic.activeCount())
            f.startFreeFlight(alternate = false)
            traffic.startPair(f)
            assertNull(traffic.partner)
        }
    }
}
