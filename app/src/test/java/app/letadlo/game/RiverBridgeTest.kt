package app.letadlo.game

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RiverBridgeTest {
    @Test
    fun spansTheRiverAndKeepsBothTrafficLanesOpen() {
        val city = World(MapType.CITY)
        for (b in RiverBridge.all) {
            assertTrue(city.isWater(b.x, b.z))
            val row = (b.z - World.CITY_Z - World.ROAD / 2f) / World.BLOCK
            assertEquals(row.toInt().toFloat(), row, 0.001f)
            for (s in listOf(-1f, 1f)) {
                assertEquals(World.CITY_HEIGHT, city.groundHeight(b.x + s * RiverBridge.HALF_LENGTH, b.z), 0.15f)
                for (u in -170..170) {
                    assertFalse(b.hit(b.x + u, RiverBridge.TOP + 1.6f, b.z + s * 5.5f, 1.5f))
                }
                assertFalse(b.hit(b.x + s * 58f, 14f, b.z, 6f))
                assertTrue(b.hit(b.x + s * 72f, 14f, b.z, 1f))
                assertTrue(b.hit(b.x + s * 72f, 51f, b.z, 1f))
                assertFalse(b.hit(b.x + s * 72f, 45f, b.z, 3f))
            }
            assertTrue(b.hit(b.x, RiverBridge.BOTTOM - 2f, b.z, 2f))
            assertFalse(b.hit(b.x, RiverBridge.BOTTOM - 2.1f, b.z, 2f))
            assertFalse(b.hit(b.x, RiverBridge.TOP + 3.1f, b.z, 3f))
        }
    }

    @Test
    fun suspensionIsNotASolidWall() {
        for (b in RiverBridge.all) for (side in listOf(-1f, 1f)) {
            val v = b.z + side * 9.35f
            assertTrue(b.hit(b.x, 39f, v, 0.1f))
            assertTrue(b.hit(b.x + side * 24f, 36f, v, 0.1f))
            assertFalse(b.hit(b.x + side * 28f, 36f, v, 0.5f))
            assertFalse(b.hit(b.x, 41f, v, 1f))
            assertTrue(b.hit(b.x + side * 72f, 79f, v, 0.5f))
        }
    }

    @Test
    fun meshMatchesItsCollisionEnvelopeIncludingCablesAndLights() {
        val b = RiverBridge.all.first()
        val m = MeshBuilder().also { b.addTo(it) }.build()
        assertEquals(RiverBridge.TOWER_TOP, m.top, 0.001f)
        assertTrue(m.indexCount / 3 in 1..2200)
        assertTrue(m.indices.all { it in 0 until m.vertexCount })
        val v = m.vertices
        var lights = 0
        for (i in v.indices step MeshBuilder.STRIDE) {
            val u = v[i]
            val y = v[i + 1]
            val z = v[i + 2]
            assertTrue(abs(u - b.x) <= RiverBridge.HALF_LENGTH + 0.1f)
            assertTrue(abs(z - b.z) <= RiverBridge.HALF_WIDTH + 0.1f)
            assertTrue("mimo kolizi u ${u - b.x}, $y, ${z - b.z}", b.hit(u, y, z, 0.1f))
            if (v[i + 9] < 0.1f) lights++
        }
        assertTrue(lights > 0)
    }
}
