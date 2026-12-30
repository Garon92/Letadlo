package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class RoofLightsTest {
    private fun tower(x: Float, y: Float = 225f, base: Float = 28f, pad: Boolean = false) =
        Box(x, base, 100f, x + 80f, y, 195f, .4f, .5f, .6f, windows = true, helipad = pad)

    private fun lights(box: Box) = MeshBuilder().apply { RoofLights.append(this, box, 0) }.build()

    @Test fun trimStaysOnOuterRoofAndFacesUp() {
        for (i in -5..5) {
            val b = tower(i * 150f)
            val m = lights(b)
            assertFalse(m.isEmpty)
            assertTrue(m.indexCount <= 36)
            val v = m.vertices
            val stride = MeshBuilder.STRIDE
            for (j in 0 until m.vertexCount) {
                val k = j * stride
                assertTrue(v[k] in b.minX..b.maxX && v[k + 2] in b.minZ..b.maxZ)
                assertTrue(v[k + 1] in b.top..(b.top + .5f))
                assertTrue(kotlin.math.abs(v[k] - b.centerX) > 30f || kotlin.math.abs(v[k + 2] - b.centerZ) > 30f)
                assertEquals(.05f, v[k + 9], .001f)
            }
            for (j in 0 until m.indexCount step 3) {
                val a = m.indices[j] * stride
                val u = m.indices[j + 1] * stride
                val w = m.indices[j + 2] * stride
                val ny = (v[u + 2] - v[a + 2]) * (v[w] - v[a]) - (v[u] - v[a]) * (v[w + 2] - v[a + 2])
                assertTrue("světla musejí být vidět z výšky", ny > 0f)
            }
        }
    }

    @Test fun noTrimOnShortTowersExtensionsHelipadsOrRubble() {
        assertTrue(lights(tower(0f, y = 90f)).isEmpty)
        assertTrue(lights(tower(0f, base = 136f)).isEmpty)
        assertTrue(lights(tower(0f, pad = true)).isEmpty)
        assertTrue(lights(tower(0f).apply { destroyed = true }).isEmpty)
    }
}
