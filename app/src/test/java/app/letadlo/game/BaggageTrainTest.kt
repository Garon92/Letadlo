package app.letadlo.game

import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class BaggageTrainTest {
    private val w = World(MapType.COUNTRYSIDE)
    private val ground = w.airportHeight

    @Test fun bothTowBarsStayOnThePinsThroughTwoTightTurns() {
        val route = BaggageTrain(ground)
        val tug = route.units[0]
        var minZ = tug.z
        var maxZ = tug.z
        var bend = 0f
        repeat(5400) {
            route.update(.05f, null)
            minZ = min(minZ, tug.z)
            maxZ = max(maxZ, tug.z)
            for ((i, a) in route.units.withIndex()) {
                assertTrue(a.x in -77f..-67f)
                assertEquals(1f, hypot(a.dirX, a.dirZ), .001f)
                for (b in w.airportBoxes) {
                    val dx = a.x - a.x.coerceIn(b.minX, b.maxX)
                    val dz = a.z - a.z.coerceIn(b.minZ, b.maxZ)
                    assertTrue(dx*dx + dz*dz > 2.5f * 2.5f)
                }
                if (i == 0) continue
                val prev = route.units[i-1]
                val hitch = if (i == 1) 1.8f else 1.5f
                assertEquals(prev.x - hitch * prev.dirX, a.x + 2.5f * a.dirX, .0002f)
                assertEquals(prev.z - hitch * prev.dirZ, a.z + 2.5f * a.dirZ, .0002f)
                bend = max(bend, abs(sin(a.yaw - prev.yaw)))
                assertTrue(cos(a.yaw - prev.yaw) > .3f)
            }
        }
        assertTrue(minZ < 197f && maxZ > 920f && bend > .5f)
    }

    @Test fun tugBrakesAndRestartsWithoutBreakingTheHitch() {
        val route = BaggageTrain(ground)
        val tug = route.units[0]
        val f = FlightModel(w, AircraftType.HELICOPTER)
        val ahead = tug.z - 29f
        f.placeInAir(tug.x, ground + 4f, ahead, 0f, 0f)
        repeat(80) { route.update(.05f, f) }
        val waiting = tug.z
        assertTrue(waiting - ahead > 12f)
        repeat(40) { route.update(.05f, f) }
        assertEquals(waiting, tug.z)
        f.placeInAir(tug.x, ground + 14f, ahead, 0f, 0f)
        repeat(120) { route.update(.05f, f) }
        assertTrue(tug.z < ahead)
    }

    @Test fun blastSeparatesCartsAndResetHitchesThemAgain() {
        val life = Life(w)
        val cars = life.baggage.units
        val z = cars[0].z
        assertEquals(3, life.explode(cars[1].x, cars[1].y, cars[1].z, 10f))
        life.update(.1f, cars[0].x, z)
        assertTrue(cars.all { it.state == Agent.FLYING && it.y > ground + .5f })
        life.reset()
        assertTrue(cars.all { it.state == Agent.NORMAL && it.y == ground + .105f })
        assertEquals(z, cars[0].z)
    }

    @Test fun concreteIsAboveTheTerrainEvenUnderTheBomber() {
        for (map in MapType.entries) {
            val world = World(map)
            for (x in -180..-65 step 5) for (z in 16..956 step 10) {
                assertEquals(world.airportHeight, world.groundHeight(x.toFloat(), z.toFloat()), .01f)
            }
        }
    }
}
