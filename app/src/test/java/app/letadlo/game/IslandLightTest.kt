package app.letadlo.game

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandLightTest {
    private val light = IslandLight(1300f, 16f, -5200f)

    private fun hit(x: Float, y: Float, z: Float, radius: Float) =
        light.hit(light.x + x, light.y + y, light.z + z, radius)

    @Test fun meshFitsTheRockAndOnlyTheLanternEmitsLight() {
        val mesh = light.mesh()
        assertEquals(light.y + 45f, mesh.top, .001f)
        assertTrue(mesh.indexCount > 0 && mesh.indexCount % 3 == 0)
        assertTrue(mesh.indices.all { it in 0 until mesh.vertexCount })
        val v = mesh.vertices
        assertTrue(v.all { it.isFinite() })
        var lit = 0
        for (i in v.indices step MeshBuilder.STRIDE) {
            val dx = v[i] - light.x
            val dz = v[i + 2] - light.z
            val distance2 = dx * dx + dz * dz
            assertTrue(distance2 < 25f * 25f)
            assertTrue(v[i + 1] >= light.y - .71f)
            val nx = v[i + 3]
            val ny = v[i + 4]
            val nz = v[i + 5]
            assertEquals(1f, nx * nx + ny * ny + nz * nz, .001f)
            if (v[i + 9] < .2f) {
                assertTrue(distance2 < 9f)
                assertTrue(abs(v[i + 1] - light.lampY) < 1.71f)
                lit++
            }
        }
        assertTrue(lit > 0)
    }

    @Test fun towerNarrowsThenWidensAtTheGallery() {
        assertTrue(hit(5.35f, 10f, 0f, .20f))
        assertFalse(hit(5.35f, 10f, 0f, .05f))
        assertFalse(hit(4.1f, 32f, 0f, .25f))
        assertTrue(hit(0f, 35.2f, -5.1f, .30f))
        assertFalse(hit(0f, 35.2f, -5.3f, .20f))
        assertTrue(hit(-3.1f, 39f, 0f, .25f))
        assertFalse(hit(-3.2f, 39f, 0f, .20f))
        assertTrue(hit(0f, 45.4f, 0f, .45f))
        assertFalse(hit(0f, 45.6f, 0f, .45f))
    }

    @Test fun cottageHasAClearGapSlopingRoofAndChimney() {
        assertFalse(hit(9f, 2f, 0f, 1f))
        assertTrue(hit(17f, 2f, 0f, .1f))
        assertFalse(hit(23.8f, 2f, 1.8f, 1f))
        assertTrue(hit(23.8f, 2f, 1.8f, 1.2f))
        assertTrue(hit(17f, 7.4f, -3f, .25f))
        assertFalse(hit(17f, 7.4f, 0f, .25f))
        assertTrue(hit(20.5f, 8.24f, -3.9f, .12f))
        assertFalse(hit(21.5f, 8.24f, -3.9f, .12f))
    }

    @Test fun singleGlowPeaksTowardCameraAndVanishesAboveRoof() {
        val out = SoftBatch()
        val camX = light.x + 1000f
        fun sample(time: Float, camY: Float = light.lampY): Float {
            out.begin(camX, camY, light.z)
            light.glow(out, camX, camY, light.z, time, 1f)
            if (out.count == 0) return 0f
            assertEquals(1, out.count)
            assertEquals(SoftBatch.GLOW, out.vertices[5].toInt())
            return out.vertices[9]
        }
        val peak = sample(0f)
        val away = sample(2.85f)
        assertTrue(away > 0f && peak > 4f * away)
        assertEquals(0f, sample(0f, light.lampY + 700f), 0f)
    }
}
