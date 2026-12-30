package app.letadlo.game

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class GliderMeshTest {
    private val mesh = GliderMesh.body()
    private val v = mesh.vertices
    private val stride = MeshBuilder.STRIDE
    private val points = 0 until mesh.vertexCount * stride step stride

    @Test
    fun sizeGearAndPaintMatchTheFlightModel() {
        assertTrue(mesh.indexCount in 3..9000)
        assertEquals(0, mesh.indexCount % 3)
        assertEquals(-9f, points.minOf { v[it] }, .0001f)
        assertEquals(9f, points.maxOf { v[it] }, .0001f)
        assertEquals(-2.65f, points.minOf { v[it + 2] }, .0001f)
        assertEquals(4.75f, points.maxOf { v[it + 2] }, .0001f)
        assertEquals(-.78f, points.minOf { v[it + 1] }, .0001f)
        assertTrue(points.filter { v[it + 1] < -.77f }.all { abs(v[it]) < .1f && abs(v[it + 2]) < .1f })
        fun orange(i: Int) = v[i + 6] > .94f && v[i + 7] < .4f && v[i + 8] < .1f
        for (s in listOf(-1f, 1f)) {
            assertTrue(points.any { v[it] * s > 8.95f && v[it + 1] > 1f && orange(it) })
            assertTrue(points.any { v[it] * s > 1.4f && v[it + 2] > 4f && orange(it) })
        }
        // MODE_PLANE rozlišuje poziční světla, sklo, kov a lak podle alfa kanálu.
        assertTrue(points.all { v[it + 9] in .9f..1f })
        assertTrue(points.any { v[it + 1] > .76f && v[it + 2] == -1.05f && v[it + 9] < .96f })
        assertTrue(points.any { v[it + 1] < -.5f && v[it + 9] in 0.96f..0.99f })
    }

    @Test
    fun airbrakeSlotsAreFlushAndFaceUpOnBothWings() {
        for (x in listOf(-3.9f, -1.5f, 1.5f, 3.9f)) {
            val y = .195f + .030f * abs(x)
            for (z in listOf(-.025f, -.013f, .063f, .075f)) {
                assertTrue("slot at $x, $z", points.any {
                    v[it] == x && abs(v[it + 1] - y) < .00001f && v[it + 2] == z && v[it + 4] > .99f
                })
            }
        }
    }

    @Test
    fun normalsAgreeWithWindingAndPilotSeesThroughTheCanopy() {
        for (i in points) {
            for (k in 0..9) assertTrue(v[i + k].isFinite())
            val x = v[i + 3]
            val y = v[i + 4]
            val z = v[i + 5]
            assertEquals(1f, x*x + y*y + z*z, .0001f)
        }
        for (j in 0 until mesh.indexCount step 3) {
            val a = mesh.indices[j] * stride
            val b = mesh.indices[j + 1] * stride
            val c = mesh.indices[j + 2] * stride
            val ux = v[b] - v[a]
            val uy = v[b + 1] - v[a + 1]
            val uz = v[b + 2] - v[a + 2]
            val vx = v[c] - v[a]
            val vy = v[c + 1] - v[a + 1]
            val vz = v[c + 2] - v[a + 2]
            val nx = uy*vz - uz*vy
            val ny = uz*vx - ux*vz
            val nz = ux*vy - uy*vx
            assertTrue("triangle ${j / 3}", nx*v[a + 3] + ny*v[a + 4] + nz*v[a + 5] > 0f)
            // Před okem (0, .60, -1.05) je pouze plášť přídě, z kabiny musí být odvrácený.
            if (minOf(v[a + 2], v[b + 2], v[c + 2]) < -1.05f) {
                val facing = nx*v[a] + ny*(v[a + 1] - .60f) + nz*(v[a + 2] + 1.05f)
                assertTrue("cockpit obstruction ${j / 3}", facing >= 0f)
            }
        }
    }
}
