package app.letadlo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class AirshipPennantsTest {
    private val f = FlightModel(World(MapType.COUNTRYSIDE), AircraftType.AIRSHIP)
    private val ribbons = AirshipPennants()
    private val batch = DynamicBatch(128)

    private fun draw() {
        batch.clear()
        ribbons.append(batch, f)
    }

    /** Střed mezi vnějšími rohy lemu, mimo zářez na konci. */
    private fun center(first: Int, axis: Int): Float {
        val o = first * MeshBuilder.STRIDE + axis
        return (batch.vertices[o] + batch.vertices[o + 4 * MeshBuilder.STRIDE]) * .5f
    }

    @Test
    fun stationaryClothHangsClearOfGroundAndSpeedPullsItAft() {
        draw()
        assertEquals(100, batch.vertexCount)
        assertEquals(432, batch.indexCount)
        for (root in intArrayOf(0, 50)) {
            val end = root + 45
            assertEquals(12.45f, abs(center(root, 0) - f.x), .001f)
            assertEquals(f.y, center(root, 1), .001f)
            assertEquals(f.z + 28.74f, center(root, 2), .001f)
            assertTrue(center(root, 1) - center(end, 1) > 7.4f)
            assertTrue(center(end, 1) > f.y - f.gearHeight + 4f)
            assertTrue(abs(center(root, 2) - center(end, 2)) < .20f)
        }
        f.placeInAir(0f, 900f, 0f, 0f, 35f)
        draw()
        val cruising = center(45, 1)
        assertTrue(center(45, 2) - center(0, 2) > 6f)
        f.placeInAir(0f, 900f, 0f, 0f, FlightModel.AIRSHIP_BOOST)
        draw()
        assertTrue(center(45, 1) > cruising + .25f)
    }

    @Test
    fun turningAndClimbingPreserveTheMountsNormalsAndPausedGeometry() {
        f.placeInAir(0f, 900f, 0f, (PI / 2).toFloat(), 35f)
        repeat(120) { f.update(1f / 60f, 1f, .5f) }
        draw()
        val r = FloatArray(9)
        Rot.ypr(-f.heading, f.pitch, -f.bank, r)
        var lateral = 0f
        for (root in intArrayOf(0, 50)) {
            val x = if (root == 0) -12.45f else 12.45f
            assertEquals(f.x + r[0] * x + r[2] * 28.74f, center(root, 0), .001f)
            assertEquals(f.y + r[3] * x + r[5] * 28.74f, center(root, 1), .001f)
            assertEquals(f.z + r[6] * x + r[8] * 28.74f, center(root, 2), .001f)
            val dx = center(root + 45, 0) - center(root, 0)
            val dz = center(root + 45, 2) - center(root, 2)
            lateral += dx * cos(f.heading) + dz * sin(f.heading)
        }
        assertTrue("při pravé zatáčce stuhy za zádí zaostanou doprava", lateral * .5f > .5f)
        val v = batch.vertices
        for (i in 0 until batch.vertexCount) {
            val n = i * MeshBuilder.STRIDE + 3
            assertEquals(1f, v[n]*v[n] + v[n+1]*v[n+1] + v[n+2]*v[n+2], .001f)
        }
        assertTrue((0 until batch.indexCount).all { batch.indices[it] in 0 until batch.vertexCount })
        val before = v.copyOf()
        draw()
        assertTrue(before.contentEquals(batch.vertices))
    }
}
