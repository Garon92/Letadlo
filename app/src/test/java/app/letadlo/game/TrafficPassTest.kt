package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

class TrafficPassTest {
    private val w = World(MapType.COUNTRYSIDE)
    private val f = FlightModel(w).apply { placeInAir(0f, 1000f, 0f, 0f, type.cruise) }
    private val traffic = AirTraffic(w)
    private val m = Missions(w, f.type, freeFlight = true)
    private val plane = traffic.planes.first { it.type == AircraftType.FIGHTER }

    private fun cross(x: Float, z: Float, speed: Float = 640f) {
        plane.x = x
        plane.z = z
        plane.y = f.y
        plane.active = true
        plane.agl = 930f
        plane.heading = PI.toFloat()
        plane.speed = speed
        plane.turnTimer = 40f
    }

    private fun frame(dt: Float) {
        traffic.update(dt, f)
        m.update(dt, f, null, traffic)
    }

    @Test fun respawnDoesNotSweepFromAPreviousLocationAcrossThePlayer() {
        for (p in traffic.planes) {
            p.px = f.x
            p.py = f.y
            p.pz = f.z
        }
        repeat(91) { frame(1f / 60f) }
        val fresh = traffic.planes.single { it.active }
        assertTrue(traffic.distanceTo(fresh, f) > 2500f)
        assertTrue(fresh.py > 0f && !fresh.closeThisFrame)
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        assertEquals(0, m.trafficPasses)
    }

    @Test fun bothEndsCanBeOutsideEightyMetresButTheActualPassCounts() {
        cross(79f, -16f)
        frame(.05f)
        val pass = requireNotNull(traffic.flyby)
        assertEquals(79f, pass.miss, .04f)
        assertEquals(640f, pass.speed, .25f)
        assertEquals(-.025f, pass.eta, .001f)
        assertEquals(AircraftType.FIGHTER, pass.type)
        assertEquals(1, m.trafficPasses)
        assertEquals(0, m.score)
        assertTrue(m.popups.any { it.fx == Fx.AIR_PASS })
        frame(.05f)
        assertNull(traffic.flyby)
    }

    @Test fun oneCuePerApproachAtTwentyAndSixtyFramesPerSecond() {
        for (hz in listOf(20, 60)) {
            traffic.reset()
            m.reset()
            plane.passed = false
            cross(41f, -172f)
            var sounds = 0
            repeat(hz) {
                frame(1f / hz)
                traffic.flyby?.let { pass ->
                    assertTrue(pass.eta > 0f)
                    sounds++
                }
            }
            assertEquals(1, sounds)
            assertFalse(plane.passed)
            assertEquals(1, m.trafficPasses)
            cross(41f, -35f)
            frame(1f / hz)
            assertNotNull(traffic.flyby)
            assertEquals(2, m.trafficPasses)
        }
    }

    @Test fun outOfRangeAndSlowTrafficStayQuiet() {
        cross(80.5f, -16f)
        frame(.05f)
        assertNull(traffic.flyby)
        assertEquals(0, m.trafficPasses)
        cross(35f, 2f, 10f)
        frame(.05f)
        assertNull(traffic.flyby)
    }

    @Test fun collisionSuppressesPassingSound() {
        cross(0f, -16f)
        frame(.05f)
        assertEquals(CrashReason.MIDAIR, f.crashReason)
        assertNull(traffic.flyby)
        assertEquals(0, m.trafficPasses)
    }
}
