package app.letadlo.game

import java.util.concurrent.Executors
import org.junit.Assert.*
import org.junit.Test

class TerrainBuffersTest {
    @Test fun terrainIsOwnedByTheWorkerUntilUploadAndBothLodsShareIt() {
        val w = World(MapType.MOUNTAINS)
        val scratch = TerrainBuffers(2)
        fun mesh(z: Int) = ChunkMesher.build(w, w.content(2, z), scratch)
        val a = mesh(1)
        val keep = a.terrainNear.vertices.copyOf()
        val b = mesh(2)
        assertSame(a.terrainNear.vertices, a.terrainFar.vertices)
        assertNotSame(a.terrainNear.vertices, b.terrainNear.vertices)
        scratch.recycle(b.terrainNear)
        scratch.recycle(b.terrainFar)
        val c = mesh(3)
        val d = mesh(4)
        assertSame(b.terrainNear.vertices, c.terrainNear.vertices)
        assertNotSame(c.terrainNear.vertices, d.terrainNear.vertices)
        assertArrayEquals(keep, a.terrainNear.vertices, 0f)
    }

    @Test fun terrainAndSkirtsAreRewrittenInFullEvenWhenThePreviousSurfaceWasDifferent() {
        val buffers = TerrainBuffers(2)
        for (map in MapType.entries) {
            val w = World(map)
            val a = ChunkMesher.build(w, w.content(0, 0), buffers)
            val b = FarMesher.build(w, 0, 0, buffers)
            a.terrainNear.vertices.fill(Float.NaN)
            b.terrain.vertices.fill(Float.NaN)
            buffers.recycle(a.terrainNear)
            buffers.recycle(b.terrain)
            val c = ChunkMesher.build(w, w.content(1, -3), buffers)
            val d = FarMesher.build(w, 2, -3, buffers)
            if (!c.terrainNear.isEmpty) assertSame(a.terrainNear.vertices, c.terrainNear.vertices)
            assertSame(b.terrain.vertices, d.terrain.vertices)
            assertArrayEquals(ChunkMesher.build(w, w.content(1, -3)).terrainNear.vertices, c.terrainNear.vertices, 0f)
            assertArrayEquals(FarMesher.build(w, 2, -3).terrain.vertices, d.terrain.vertices, 0f)
        }
    }

    @Test fun twoWorkersAndTheUploadThreadDoNotShareLiveGeometry() {
        val executor = Executors.newFixedThreadPool(2)
        val buffers = TerrainBuffers(6)
        val world = World(MapType.CANYONS)
        try {
            for (row in 0 until 8) {
                val jobs = (0 until 6).map { x ->
                    executor.submit<ChunkMeshes> {
                        ChunkMesher.build(world, world.content(x - 3, -row - 10), buffers)
                    }
                }
                for ((i, job) in jobs.withIndex()) {
                    val m = job.get()
                    val expected = World(MapType.CANYONS)
                    val ref = ChunkMesher.build(expected, expected.content(i - 3, -row - 10))
                    assertArrayEquals(ref.terrainNear.vertices, m.terrainNear.vertices, 0f)
                    buffers.recycle(m.terrainNear)
                }
            }
        } finally {
            executor.shutdownNow()
        }
    }
}
