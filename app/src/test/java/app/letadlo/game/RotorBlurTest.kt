package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot

class RotorBlurTest {
    private val stride = MeshBuilder.STRIDE

    private fun radius(mesh: MeshData) = (0 until mesh.vertexCount).maxOf {
        hypot(mesh.vertices[it * stride], mesh.vertices[it * stride + 1])
    }

    @Test
    fun fitsOriginalRotorsAndLeavesSlowPropellersAlone() {
        for (type in AircraftType.entries) {
            val specs = AircraftMeshes.rotors(type)
            assertNull(RotorBlur.mesh(type, -1))
            assertNull(RotorBlur.mesh(type, specs.size))
            for ((i, spec) in specs.withIndex()) {
                val blur = RotorBlur.mesh(type, i)
                if (type == AircraftType.AIRSHIP) {
                    assertNull(blur)
                    continue
                }
                val m = requireNotNull(blur)
                val r = radius(m)
                assertTrue(spec.hubStart in 1 until spec.mesh.indexCount)
                for (j in spec.hubStart until spec.mesh.indexCount) {
                    val v = spec.mesh.indices[j] * stride
                    assertTrue(hypot(spec.mesh.vertices[v], spec.mesh.vertices[v + 1]) <= r * .16f)
                }
                // Krajní roh šípovité pevné špičky je o něco dál než jmenovitý poloměr.
                assertEquals(type.name, radius(spec.mesh), r, .02f * r)
                assertTrue(m.indexCount / 3 in 1..300)
                assertTrue(m.indices.all { it in 0 until m.vertexCount })
                val v = m.vertices
                for (j in 0 until m.vertexCount) {
                    val p = j * stride
                    assertTrue(hypot(v[p], v[p + 1]) > .03f * r)
                    assertEquals(0f, v[p + 2], 0f)
                    assertEquals(1f, v[p + 5], 0f)
                    assertEquals(0f, v[p + 3] * v[p + 3] + v[p + 4] * v[p + 4], 0f)
                    for (k in 6..9) assertTrue(v[p + k] in 0f..1f)
                }
                for (j in 0 until m.indexCount step 3) {
                    val a = m.indices[j] * stride
                    val b = m.indices[j + 1] * stride
                    val c = m.indices[j + 2] * stride
                    val area = (v[b] - v[a]) * (v[c + 1] - v[a + 1]) -
                        (v[c] - v[a]) * (v[b + 1] - v[a + 1])
                    assertTrue("flipped or empty triangle: $type/$i/$j", area > 0f)
                }
            }
        }
    }

    @Test
    fun fourSeparatedGoldenArcsAndSubtleCockpitRim() {
        val main = requireNotNull(RotorBlur.mesh(AircraftType.HELICOPTER, 0))
        val v = main.vertices
        val tips = (0 until main.vertexCount).map { it * stride }.filter {
            v[it + 6] > .95f && v[it + 8] < .15f && v[it + 9] > .4f
        }
        assertEquals(4, tips.size)
        for (i in tips.indices) {
            val a = tips[i]
            val b = tips[(i + 1) % tips.size]
            assertEquals(0f, v[a] * v[b] + v[a + 1] * v[b + 1], .001f)
        }
        val sport = requireNotNull(RotorBlur.mesh(AircraftType.SPORT, 0))
        val p = sport.vertices
        for (i in 0 until sport.vertexCount) {
            val k = i * stride
            if (hypot(p[k], p[k + 1]) > .85f) assertTrue(p[k + 9] <= .12f)
        }
    }

    @Test
    fun orangeDronePairStaysAtTheFrontEvenWhenTheMotorsCounterRotate() {
        for ((i, spec) in AircraftMeshes.rotors(AircraftType.DRONE).withIndex()) {
            val mesh = requireNotNull(RotorBlur.mesh(AircraftType.DRONE, i))
            val v = mesh.vertices
            val orange = (0 until mesh.vertexCount).any {
                v[it * stride + 6] > .95f && v[it * stride + 8] < .12f
            }
            assertEquals(spec.z < 0f, orange)
        }
    }
}
