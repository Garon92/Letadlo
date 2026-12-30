package app.letadlo.game

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HelicopterHoverTest {
    @Test
    fun stopRotateInPlaceAndFlyAwayAtDifferentFrameRates() {
        val world = World(MapType.COUNTRYSIDE)
        val f = FlightModel(world, AircraftType.HELICOPTER)
        val height = world.airportHeight + 100f
        for (rate in listOf(30, 60, 180)) {
            val dt = 1f / rate
            f.placeInAir(0f, height, 0f, 0f, f.type.maxSpeed)
            f.hoverInput = true
            repeat(rate / 2) { f.update(dt, 0f, 0f) }
            assertTrue(f.speed in 25f..50f && f.pitch > FlightModel.rad(6f))
            repeat(rate * 3 / 2) { f.update(dt, 0f, 0f) }
            assertEquals(0f, f.speed, 0f)
            assertTrue("dojezd ${f.distance} m při $rate Hz", f.distance in 39f..42f)

            val stop = f.z
            repeat(2 * rate) { f.update(dt, 1f, 0f) }
            assertTrue(f.heading in FlightModel.rad(125f)..FlightModel.rad(140f))
            assertTrue(abs(f.bank) < 0.001f && abs(f.pitch) < 0.001f)
            assertEquals(0f, f.x, 0f)
            assertEquals(stop, f.z, 0f)
            assertEquals(height, f.y, 0f)

            f.hoverInput = false
            f.update(dt, 0f, 0f)
            assertTrue(f.speed in 0.01f..1f)
            repeat(4 * rate) { f.update(dt, 0f, 0f) }
            assertTrue(f.speed > 50f && f.x > 40f && f.z > stop)
            assertEquals(FlightPhase.AIRBORNE, f.phase)
        }
    }

    @Test
    fun descendOntoRoofAndLiftOffVertically() {
        val w = World(MapType.CITY)
        val c = w.content(World.chunkOf(World.CITY_X), World.chunkOf(World.CITY_Z))
        val roof = c.buildings.first { it.maxX - it.minX > 25f && it.maxZ - it.minZ > 25f && it.maxY - it.minY > 50f }
        val x = (roof.minX + roof.maxX) * 0.5f
        val z = (roof.minZ + roof.maxZ) * 0.5f
        val f = FlightModel(w, AircraftType.HELICOPTER)
        val top = w.roofTop(x, z)!! + f.gearHeight
        f.placeInAir(x, top + 32f, z, 0f, 0f)
        f.hoverInput = true
        repeat(60 * 11) { f.update(1f / 60f, 0f, -0.35f) }
        assertEquals(FlightPhase.ROLLING, f.phase)
        assertEquals(top, f.y, 0.01f)
        assertEquals(1, f.landings)
        repeat(60 * 3) { f.update(1f / 60f, 0f, 1f) }
        assertEquals(FlightPhase.AIRBORNE, f.phase)
        assertTrue(f.y > top + 60f)
        assertEquals(x, f.x, 0f)
        assertEquals(z, f.z, 0f)
    }

    @Test
    fun doesNotOverrideRescueAssistOrStickAfterACrashOrRestart() {
        val f = FlightModel(World(MapType.COUNTRYSIDE), AircraftType.HELICOPTER)
        f.placeInAir(0f, 500f, 0f, 0f, 0f)
        f.hoverAssist = 1f
        f.hoverInput = true
        repeat(60) { f.update(1f / 60f, 1f, 0f) }
        f.hoverInput = false
        repeat(60) { f.update(1f / 60f, 0f, 0f) }
        assertEquals(0f, f.speed, 0f)
        f.hoverInput = true
        f.collideMidAir()
        assertFalse(f.hoverInput)
        f.hoverInput = true
        f.placeInAir(0f, 500f, 0f, 0f, 0f)
        assertFalse(f.hoverInput)
        repeat(60) { f.update(1f / 60f, 0f, 0f) }
        assertEquals(0f, f.heading, 0f)
        assertTrue(f.speed > 20f)
    }
}
