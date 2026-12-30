package app.letadlo.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class CloudFlightTest {
    private val stride = MeshBuilder.STRIDE

    @Test
    fun bothCloudSurfacesAreClosedOutwardAndInsideTheirMist() {
        for (c in listOf(Cloud(-240f, 1300f, 40f, 76f, 70f, 0.96f), Cloud(370f, 910f, -21f, 50f, 24f, 0.89f))) {
            val near = ChunkMesher.clouds(listOf(c))
            val mb = ChunkMesher.cloudBuilder(1, CloudLod.FAR)
            LandscapeMeshes.cloud(mb, c, CloudLod.FAR)
            val far = mb.build()
            assertEquals(62, near.vertexCount)
            assertEquals(360, near.indexCount)
            assertEquals(34, far.vertexCount)
            assertEquals(192, far.indexCount)
            checkSurface(c, near)
            checkSurface(c, far)
        }
    }

    private fun checkSurface(c: Cloud, mesh: MeshData) {
        val v = mesh.vertices
        val idx = mesh.indices
        // Každá orientovaná hrana má protějšek v sousedním trojúhelníku, včetně spodku.
        val edges = HashSet<Pair<Int, Int>>()
        for (i in idx.indices step 3) {
            val a = idx[i] * stride
            val b = idx[i + 1] * stride
            val d = idx[i + 2] * stride
            val ux = v[b] - v[a]
            val uy = v[b + 1] - v[a + 1]
            val uz = v[b + 2] - v[a + 2]
            val vx = v[d] - v[a]
            val vy = v[d + 1] - v[a + 1]
            val vz = v[d + 2] - v[a + 2]
            val nx = uy * vz - uz * vy
            val ny = uz * vx - ux * vz
            val nz = ux * vy - uy * vx
            assertTrue(nx * (v[a] - c.x) + ny * (v[a + 1] - c.y) + nz * (v[a + 2] - c.z) > 0f)
            for (j in 0..2) {
                assertTrue(edges.add(idx[i + j] to idx[i + (j + 1) % 3]))
                val o = idx[i + j] * stride
                assertTrue(nx * v[o + 3] + ny * v[o + 4] + nz * v[o + 5] > 0f)
            }
        }
        for ((a, b) in edges) assertTrue((b to a) in edges)
        for (i in v.indices step stride) {
            assertTrue(c.mistAt(v[i], v[i + 1], v[i + 2]) > 0.4f)
            val nx = v[i + 3]
            val ny = v[i + 4]
            val nz = v[i + 5]
            assertEquals(1f, nx * nx + ny * ny + nz * nz, 0.0001f)
        }
        assertEquals(c.y + c.ry, mesh.top, 0.001f)
        assertEquals(c.y - 0.37f * c.ry, (0 until mesh.vertexCount).minOf { v[it * stride + 1] }, 0.001f)
    }

    @Test
    fun mistBuildsContinuouslyFromBelowAndFromTheSide() {
        val c = Cloud(0f, 1300f, 0f, 67f, 41f, 0.93f)
        assertEquals(1f, c.mistAt(c.x, c.y, c.z), 0f)
        for (vertical in listOf(false, true)) {
            var last = 0f
            for (i in -140..140) {
                val t = i * 0.01f
                val m = if (vertical) c.mistAt(c.x, c.y + t * c.ry, c.z) else c.mistAt(c.x + t * c.rx, c.y, c.z)
                assertTrue(m in 0f..1f && abs(m - last) < 0.06f)
                last = m
            }
            assertEquals(0f, last, 0f)
        }
    }

    @Test
    fun farTileKeepsCloudPositionsShadesAndSilhouettes() {
        val w = World(MapType.COUNTRYSIDE)
        val far = FarMesher.build(w, 0, 0)
        val index = far.cloudStart.indices.first { it + 1 < far.cloudStart.size && far.cloudStart[it + 1] > far.cloudStart[it] }
        val clouds = w.content(index % FarMesher.TILE, index / FarMesher.TILE).clouds
        val near = ChunkMesher.clouds(clouds)
        assertEquals(clouds.size * 192, far.cloudStart[index + 1] - far.cloudStart[index])
        val start = far.cloudStart[index] / 192 * 34
        for ((i, c) in clouds.withIndex()) {
            val a = i * 62
            val b = start + i * 34
            // Oba póly včetně odstínu a normál jsou totožné.
            for (j in 0 until 2 * stride) {
                assertEquals(near.vertices[a * stride + j], far.clouds.vertices[b * stride + j], 0f)
            }
            // Okraj siluety z více směrů, včetně středu hran osmiúhelníku.
            for (angle in 0 until 48) {
                val dx = cos(angle * PI / 24).toFloat()
                val dz = sin(angle * PI / 24).toFloat()
                fun extent(mesh: MeshData, from: Int, count: Int) = (from until from + count).maxOf {
                    val o = it * stride
                    (mesh.vertices[o] - c.x) * dx + (mesh.vertices[o + 2] - c.z) * dz
                }
                val limit = if (angle % 12 == 0) 0.025f else 0.07f
                assertEquals(extent(near, a, 62), extent(far.clouds, b, 34), limit * c.rx)
            }
        }
    }
}
