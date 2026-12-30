package app.letadlo.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandLifeTest {
    private val world = World(MapType.ISLANDS)
    private val axis = Islands.LANE_X

    @Test fun freeFlightsOpenBetweenTwoMovingBoatsEvenAfterRestart() {
        val life = Life(world)
        for (type in AircraftType.entries) {
            life.reset()
            val flight = FlightModel(world, type)
            flight.startFreeFlight()
            life.update(1f / 60f, flight.x, flight.z, flight)
            val near = life.boats.filter { flight.z - it.z in 100f..500f && abs(it.x - flight.x) < 60f }
            val sail = near.single { it.sail }
            val motor = near.single { !it.sail }
            assertTrue(sail.x > flight.x && motor.x < flight.x)
            val a = sail.z
            val b = motor.z
            repeat(60) { life.update(1f / 60f, flight.x, flight.z, flight) }
            assertTrue(sail.z < a - 3f && motor.z > b + 5f)
            assertTrue(life.boats.all { abs(it.x - flight.x) >= 27f })
        }
    }

    @Test fun routesKeepTheirSpeedAndHullClearOfShoreThroughFullTurns() {
        for ((x, z) in listOf(axis to -4300f, axis to -6500f, axis to -8600f, 3700f to -1400f)) {
            val life = Life(world)
            repeat(100) { life.update(.1f, x, z) }
            assertTrue(life.boats.size in 1..Life.MAX_BOATS)
            for (b in life.boats) {
                val route = checkNotNull(b.route)
                // Každá loď dokončí nejméně jeden celý okruh včetně obou obrátek.
                repeat(1800) { i ->
                    val px = b.x
                    val pz = b.z
                    val h = b.heading
                    route.advance(b, .5f)
                    val dx = b.x - px
                    val dz = b.z - pz
                    assertEquals(b.speed * .5f, sqrt(dx * dx + dz * dz), .02f)
                    assertTrue(abs(FlightModel.wrapPi(b.heading - h)) < .29f)
                    assertTrue(abs(b.x - axis) >= 27f)
                    if (i % 12 == 0) {
                        assertTrue(world.isWater(b.x, b.z))
                        assertTrue(world.isWater(b.x + sin(b.heading) * 3.35f, b.z - cos(b.heading) * 3.35f))
                        assertTrue(world.isWater(b.x - sin(b.heading) * 3f, b.z + cos(b.heading) * 3f))
                    }
                }
            }
        }
    }

    @Test fun gullsScatterDuringLowPassThroughBay() {
        val life = Life(world)
        val f = FlightModel(world, AircraftType.DRONE)
        f.startFreeFlight()
        val z = f.z
        val speed = f.speed
        life.update(.05f, axis, z, f)
        val gulls = life.flocks.first { it.gull && it.alt < 20f }
        var scattered = false
        repeat(400) { i ->
            f.placeInAir(axis, 7f, z - i * .05f * speed, 0f, speed)
            life.update(.05f, axis, f.z, f)
            if (gulls.scatter > 0f) scattered = true
        }
        assertTrue(scattered)
    }
}
