package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class WakeTrailTest {
    private val world = World(MapType.COUNTRYSIDE)
    private val flight = FlightModel(world, AircraftType.SPORT)
    private val wake = WakeTrail()
    private val batch = SoftBatch()

    private fun draw(spray: Boolean = false): Int {
        batch.begin(flight.x, 11f, flight.z + 24f)
        wake.draw(batch, spray)
        batch.finish()
        for (i in 0 until batch.vertexCount) {
            val p = i * MeshBuilder.STRIDE
            assertTrue(batch.vertices[p + 9] in 0f..1f)
            if (!spray) assertEquals(World.SEA_LEVEL + 0.065f, batch.vertices[p + 1] + 11f, 0.001f)
        }
        return batch.count
    }

    @Test fun lowPassStaysOnLakeThenFadesOut() {
        flight.startFreeFlight()
        repeat(150) {
            flight.update(1f / 60f, 0f, 0f)
            wake.fly(1f / 60f, flight)
        }
        assertTrue(wake.intensity in 0.4f..1f)
        val count = draw()
        assertTrue(count in 30..104)
        assertTrue(draw(spray = true) > count)
        flight.placeInAir(flight.x, 50f, flight.z, 0f, flight.speed)
        wake.fly(1f / 60f, flight)
        assertEquals(0f, wake.intensity, 0f)
        assertTrue(draw() > 0)
        repeat(110) { wake.fly(1f / 60f, flight) }
        assertEquals(0, draw())
    }

    @Test fun noWakeOnRunwayOrAfterReset() {
        flight.placeInAir(0f, world.airportHeight + 3f, 0f, 0f, 60f)
        repeat(30) {
            flight.update(0.02f, 0f, 0f)
            wake.fly(0.02f, flight)
        }
        assertEquals(0, draw())
        flight.startFreeFlight()
        repeat(30) {
            flight.update(0.02f, 0f, 0f)
            wake.fly(0.02f, flight)
        }
        assertTrue(draw() > 0)
        wake.reset()
        assertEquals(0f, wake.intensity, 0f)
        assertEquals(0, draw(true))
    }
}
