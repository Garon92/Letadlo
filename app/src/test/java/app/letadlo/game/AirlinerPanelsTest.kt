package app.letadlo.game

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class AirlinerPanelsTest {
    @Test
    fun flushWhenRetractedAndNoRedundantUploads() {
        val p = AirlinerPanels()
        val body = AircraftMeshes.airliner(p)
        assertTrue(p.update(0f, 0f))
        val batch = p.batch
        assertTrue(batch.vertexCount in 100..800)
        val start = body.vertexCount - batch.vertexCount
        assertTrue(start > 0)
        assertEquals(body.indexCount - p.fixedCount, batch.indexCount)
        for (i in 0 until batch.vertexCount * MeshBuilder.STRIDE) {
            assertEquals(body.vertices[start * MeshBuilder.STRIDE + i], batch.vertices[i], .0001f)
        }
        for (i in 0 until batch.indexCount) assertEquals(body.indices[i + p.fixedCount] - start, batch.indices[i])
        assertFalse(p.update(0f, 0f))
        assertTrue(p.update(0.5f, 0f))
        assertFalse(p.update(0.5f, 0f))
    }

    @Test
    fun trailingEdgesLowerAndSpoilersRiseOnBothWings() {
        val p = AirlinerPanels()
        AircraftMeshes.airliner(p)
        p.update(0f, 0f)
        val plain = p.batch.vertices.copyOf()
        p.update(1f, 0f)
        val flaps = p.batch.vertices.copyOf()
        p.update(1f, 1f)
        val raised = p.batch.vertices
        for (side in listOf(-1, 1)) {
            var down = 0f
            var up = 0f
            var shifted = 0f
            for (i in 0 until p.batch.vertexCount) {
                val k = i * MeshBuilder.STRIDE
                if (plain[k] * side < 0f) continue
                down = maxOf(down, plain[k+1] - flaps[k+1])
                up = maxOf(up, raised[k+1] - flaps[k+1])
                shifted = maxOf(shifted, abs(raised[k] - plain[k]))
                val x = raised[k+3]; val y = raised[k+4]; val z = raised[k+5]
                assertEquals(1f, x*x + y*y + z*z, 0.001f)
            }
            assertTrue("flap travel $down", down in 0.5f..2f)
            assertTrue("spoiler travel $up", up in 0.2f..2f)
            assertTrue(shifted < 0.7f)
        }
    }

    @Test
    fun liftDumpRequiresGroundContactAndRetractionSurvivesRestart() {
        val f = FlightModel(World(MapType.CANYONS), AircraftType.AIRLINER)
        val pose = AirlinerPose()
        f.startFreeFlight(true)
        pose.reset(f)
        assertTrue(pose.flaps in 0.51f..0.56f)
        repeat(31 * 60) {
            f.update(1f / 60, 0f, -0.25f)
            pose.update(f, 1f / 60)
            if (f.phase == FlightPhase.AIRBORNE) assertEquals(0f, pose.spoilers, 0f)
        }
        assertTrue(f.brake)
        assertEquals(1f, pose.spoilers, .01f)
        assertEquals(1f, pose.flaps, .01f)
        repeat(13 * 60) {
            f.update(1f / 60, 0f, 0f)
            pose.update(f, 1f / 60)
        }
        assertEquals(0f, pose.spoilers, 0f)
        assertEquals(0f, pose.flaps, 0f)
        f.reset()
        pose.reset(f)
        assertEquals(0f, pose.flaps, 0f)
    }
}
