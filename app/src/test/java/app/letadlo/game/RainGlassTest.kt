package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test

class RainGlassTest {
    @Test fun pausedDropsStayStillAndDryWeatherClearsTheGlass() {
        val glass = RainGlass()
        val q = glass.quads
        assertTrue(glass.update(0f, 60f, 0f, 2f))
        repeat(30) { glass.update(.033f, 110f, .8f, 2f) }
        val vertices = q.vertices.clone()
        val n = q.vertexCount
        repeat(12) { assertFalse(glass.update(0f, 110f, .8f, 2f)) }
        assertEquals(n, q.vertexCount)
        assertArrayEquals(vertices, q.vertices, 0f)
        assertTrue(glass.update(0f, 110f, .8f, 1.6f))
        glass.clear()
        assertEquals(0, q.indexCount)
        assertTrue(glass.update(0f, 0f, 0f, 1.6f))
        assertTrue(q.indexCount > 0)
    }

    @Test fun dropsLeaveAnAimWindowAndNeverResizeTheBatch() {
        val glass = RainGlass()
        val q = glass.quads
        val v = q.vertices
        val indices = q.indices
        var center = 0
        var bright = 0
        for (frame in 0 until 360) {
            val aspect = if (frame < 180) 1.33f else 2.45f
            glass.update(.033f, frame * 1.7f, frame * .05f, aspect)
            assertSame(v, q.vertices)
            assertSame(indices, q.indices)
            assertEquals(6 * (q.vertexCount / 4), q.indexCount)
            for (i in 0 until q.vertexCount * 10 step 40) {
                val x = (v[i+20] + v[i+30]) * aspect * .5f
                val y = (v[i+21] + v[i+31]) * .5f
                assertTrue(x.isFinite() && y.isFinite())
                val alpha = v[i+8]
                assertTrue(alpha in 0f..1f)
                if (x*x + 2.4f*y*y < .02f) {
                    assertTrue(alpha < .08f)
                    center++
                }
                if (alpha >= .7f) bright++
            }
        }
        assertTrue(center > 10 && bright > 5000)
    }

    @Test fun airflowDrivesLongerTrailsThanGravity() {
        fun average(speed: Float): Float {
            val glass = RainGlass()
            var length = 0f
            var count = 0
            repeat(120) {
                glass.update(1f / 60, speed, 0f, 2f)
                val q = glass.quads
                for (i in 9 until q.vertexCount * 10 step 40) {
                    length -= q.vertices[i]
                    count++
                }
            }
            return length / count
        }
        assertTrue(average(310f) > 3 * average(0f))
    }
}
