package app.letadlo.gl

import app.letadlo.game.MapType
import app.letadlo.game.World
import org.junit.Assert.*
import org.junit.Test

class SeaChunkTest {
    @Test fun asynchronouslyLoadedSeaIsCompleteEvenWithoutAnyTriangles() {
        val w = World(MapType.ISLANDS)
        // Bezoblačné moře nepotřebuje žádné volání GLES ani při nahrávání.
        val tile = (-11..1).firstNotNullOf { cx ->
            (-13..-1).firstNotNullOfOrNull { cz ->
                w.content(cx, cz).takeIf { it.submerged && it.clouds.isEmpty() }
            }
        }
        val chunks = ChunkManager(w, radius = 0)
        val x = (tile.cx + 0.5f) * World.CHUNK
        val z = (tile.cz + 0.5f) * World.CHUNK
        try {
            fun drain() {
                val deadline = System.nanoTime() + 3_000_000_000L
                do {
                    chunks.update(x, z)
                    if (!chunks.busy) break
                    Thread.sleep(1)
                } while (System.nanoTime() < deadline)
                assertFalse(chunks.busy)
                assertEquals(1, chunks.loadedCount)
                assertEquals(Float.POSITIVE_INFINITY, chunks.coverage(x, z), 0f)
            }
            drain()
            val first = chunks.version
            repeat(60) { chunks.update(x, z) }
            assertEquals(first, chunks.version)
            assertFalse(chunks.busy)
            chunks.rebuild(tile.cx, tile.cz)
            assertTrue(chunks.busy)
            drain()
            assertEquals(first + 1, chunks.version)
            chunks.onContextCreated()
            assertEquals(0, chunks.loadedCount)
            drain()
        } finally {
            chunks.shutdown()
        }
    }
}
