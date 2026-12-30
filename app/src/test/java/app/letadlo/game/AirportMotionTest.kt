package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class AirportMotionTest {
    private val world = World(MapType.COUNTRYSIDE)
    private val ground = world.airportHeight

    @Test fun shuttleStaysOnTheTaxiwayAcrossBothTurnsAndRestart() {
        val route = AirportShuttle(ground)
        val a = route.bus
        val initial = a.z
        var near = 0f
        var far = Float.MAX_VALUE
        repeat(2100) {
            val x = a.x
            val z = a.z
            route.update(.1f, null)
            assertTrue(a.x in -62f..-46f)
            assertTrue(a.z in 280f..1265f)
            assertTrue(hypot(a.x - x, a.z - z) in .38f..1.21f)
            assertTrue((a.x - x) * a.dirX + (a.z - z) * a.dirZ > 0f)
            near = max(near, a.z)
            far = min(far, a.z)
            // I bok a oba konce autobusu mají na zpevněné ploše místo.
            for (sx in intArrayOf(-1, 1)) for (sz in intArrayOf(-1, 1)) {
                val edge = a.x + sx * 1.25f * a.dirZ + sz * 5.5f * a.dirX
                assertTrue(edge in -65f..-43f)
            }
        }
        assertTrue(near > 1253f && far < 287f)
        route.reset()
        assertEquals(initial, a.z, 0f)
    }

    @Test fun shuttleStopsBeforeALowHelicopterAndLeavesAfterItClimbs() {
        val route = AirportShuttle(ground)
        val a = route.bus
        val f = FlightModel(world, AircraftType.HELICOPTER)
        val ahead = a.z + 24f
        f.placeInAir(a.x, ground + 4f, ahead, 0f, 0f)
        repeat(60) { route.update(.05f, f) }
        val waiting = a.z
        assertTrue(ahead - waiting > 10f)
        repeat(40) { route.update(.05f, f) }
        assertEquals(waiting, a.z, 0f)
        f.placeInAir(a.x, ground + 25f, ahead, 0f, 0f)
        repeat(100) { route.update(.05f, f) }
        assertTrue(a.z > ahead)
    }

    @Test fun apronBlastUsesTheSamePhysicsAsOtherTraffic() {
        val life = Life(world)
        val bus = life.shuttle.bus
        assertEquals(1, life.explode(bus.x, bus.y, bus.z, 15f))
        life.update(.1f, bus.x, bus.z)
        assertEquals(Agent.FLYING, bus.state)
        assertTrue(bus.y > ground + .5f)
        life.reset()
        assertEquals(Agent.NORMAL, bus.state)
        assertEquals(ground + .055f, bus.y, .01f)
    }

    @Test fun windChangesTheTailWithoutSeparatingStripesOrMovingTheRoot() {
        val sock = WindSock()
        val out = DynamicBatch()
        val stride = MeshBuilder.STRIDE
        var bottom = Float.MAX_VALUE
        var top = -bottom
        repeat(80) {
            out.clear()
            sock.append(out, ground, 1, it * .14f)
            assertEquals(80, out.vertexCount)
            val v = out.vertices
            assertEquals(WindSock.X, v[0], .001f)
            assertEquals(WindSock.Z, v[2], .001f)
            for (band in 1..4) for (j in 0..7) {
                val start = (16 * band + j) * stride
                for (k in 0..5) assertEquals(v[start + k], v[start - 8 * stride + k], .0001f)
            }
            val y = v[72 * stride + 1]
            bottom = min(bottom, y)
            top = max(top, y)
        }
        assertTrue(top - bottom > 1f)
    }
}
