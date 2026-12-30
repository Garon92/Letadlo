package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class BalloonMeshTest {
    private data class Point(val x: Float, val y: Float, val z: Float)

    @Test
    fun allPatternsFitTheBatchAndBurnerMask() {
        for (close in listOf(false, true)) {
            val colours = HashSet<Int>()
            for (style in 0..4) {
                val m = BalloonMesh.model(style, close)
                assertSame(m, BalloonMesh.model(style, close))
                assertTrue(m.vertexCount <= if (close) 800 else 180)
                assertEquals(10.4f, m.top, .001f)
                val v = m.vertices
                var radius = 0f
                var bottom = 0f
                var colour = 0
                var reachedBasket = false
                for (i in 0 until m.vertexCount) {
                    val o = i * MeshBuilder.STRIDE
                    val y = v[o+1]
                    val r = sqrt(v[o]*v[o] + v[o+2]*v[o+2])
                    bottom = minOf(bottom, y)
                    radius = maxOf(radius, r)
                    val n2 = v[o+3]*v[o+3] + v[o+4]*v[o+4] + v[o+5]*v[o+5]
                    assertEquals(1f, n2, .002f)
                    assertEquals(1f, v[o+9], 0f)
                    if (y < -14.4f) {
                        reachedBasket = true
                        // Čtvercový průřez lana přesahuje ústí vnějším rohem o 7,5 mm.
                        assertTrue(r <= 1.66f)
                    } else {
                        assertFalse(reachedBasket)
                        if (y == -14.4f) assertEquals(1.65f, r, .001f)
                        if (r > 10.1f) assertTrue(abs(y) < .001f)
                        for (k in 6..8) colour = 31*colour + v[o+k].toBits()
                    }
                }
                assertEquals(-19f, bottom, .001f)
                assertEquals(10.2f, radius, .001f)
                assertTrue(colours.add(colour))
            }
        }
    }

    @Test
    fun allSeamsCloseAndWindingFacesOutward() {
        for (style in 0..4) for (close in listOf(false, true)) {
            val m = BalloonMesh.model(style, close)
            val points = Array(m.vertexCount) { i ->
                val o = i * MeshBuilder.STRIDE
                Point(m.vertices[o], m.vertices[o+1], m.vertices[o+2])
            }
            val edges = HashSet<Pair<Point, Point>>()
            fun edge(a: Point, b: Point) {
                if (!edges.remove(b to a)) assertTrue(edges.add(a to b))
            }
            for (i in 0 until m.indexCount step 3) {
                val a = points[m.indices[i]]
                val b = points[m.indices[i+1]]
                val c = points[m.indices[i+2]]
                if (a.y < -14.4f) continue
                assertTrue(b.y >= -14.4f && c.y >= -14.4f)
                edge(a, b)
                edge(b, c)
                edge(c, a)
                val nx = (b.y-a.y)*(c.z-a.z) - (b.z-a.z)*(c.y-a.y)
                val ny = (b.z-a.z)*(c.x-a.x) - (b.x-a.x)*(c.z-a.z)
                val nz = (b.x-a.x)*(c.y-a.y) - (b.y-a.y)*(c.x-a.x)
                if (a.y == -14.4f && b.y == -14.4f) assertTrue(ny < 0f)
                else assertTrue(nx*(a.x+b.x+c.x) + nz*(a.z+b.z+c.z) > 0f)
            }
            assertTrue("style=$style close=$close", edges.isEmpty())
        }
    }
}
