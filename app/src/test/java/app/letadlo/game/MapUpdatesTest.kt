package app.letadlo.game

import java.util.concurrent.Executor
import org.junit.Assert.*
import org.junit.Test

class MapUpdatesTest {
    private class Queue : Executor {
        val tasks = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { tasks.addLast(command) }
        fun next() = tasks.removeFirst().run()
    }

    private val worker = Queue()
    private val ui = Queue()
    private val world = World(MapType.CITY)
    private val images = mutableListOf<IntArray>()
    private val steps = mutableListOf<Float>()
    private val map = MapUpdates(world, 20, worker, ui) { px, _, _, _, step ->
        images.add(px.copyOf())
        steps.add(step)
    }

    @Test fun threadHandoffKeepsTheBufferStableAndSkipsRedundantJobs() {
        val bridge = RiverBridge.all.first()
        world.content(World.chunkOf(bridge.x), World.chunkOf(bridge.z))
        val x = kotlin.math.round(bridge.x / 50f) * 50f
        val z = kotlin.math.round(bridge.z / 50f) * 50f
        map.request(5, x, z, 500f)
        map.request(5, x + 2f, z, 500f)
        assertEquals(1, worker.tasks.size)
        assertTrue(ui.tasks.isEmpty())
        worker.next()
        assertTrue(images.isEmpty())
        repeat(30) { map.request(6 + it, x + 50f, z, 500f) }
        assertTrue(worker.tasks.isEmpty())
        ui.next()
        val expected = IntArray(400)
        val overview = MapRaster.Overview(world)
        MapRaster.draw(world, expected, 20, x, z, 50f, overview)
        assertTrue(expected.any { it != 0 })
        assertArrayEquals(expected, images.single())
        assertEquals(1, worker.tasks.size)
        worker.next()
        ui.next()
        MapRaster.draw(world, expected, 20, x + 50f, z, 50f, overview)
        assertArrayEquals(expected, images.last())
        map.request(35, x + 50f, z, 500f)
        assertTrue(worker.tasks.isEmpty())
    }

    @Test fun fastZoomAndRestartDropOldImagesAndPublishOnlyTheNewest() {
        map.request(0, 0f, 0f, 3000f)
        worker.next()
        repeat(19) { map.request(0, 0f, 0f, if (it % 2 == 0) 1500f else 3000f) }
        ui.next()
        assertTrue(images.isEmpty())
        worker.next()
        map.request(1, 2000f, -3000f, 1500f)
        ui.next()
        assertTrue(images.isEmpty())
        worker.next()
        ui.next()
        assertEquals(listOf(150f), steps)
    }

    @Test fun closingWithAPendingUpdateNeverTouchesTheView() {
        map.request(2, 0f, 0f, 3000f)
        worker.next()
        map.request(3, 0f, 0f, 1500f)
        map.close()
        ui.next()
        map.request(4, 0f, 0f, 1500f)
        assertTrue(images.isEmpty() && worker.tasks.isEmpty())
    }
}
