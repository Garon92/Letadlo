package app.letadlo.game

import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.round

/** Jedna rozpracovaná mapa, jeden přepisovatelný požadavek a žádné čekání na GL vlákně. */
internal class MapUpdates(
    private val world: World,
    private val size: Int,
    private val worker: Executor,
    private val ui: Executor,
    private val publish: (IntArray, Int, Float, Float, Float) -> Unit,
) {
    private class Request(val version: Int, val x: Float, val z: Float, val step: Float)

    private val pixels = IntArray(size * size)
    private val overview = MapRaster.Overview(world)
    @Volatile private var newest: Request? = null
    private var busy = false
    private var closed = false

    @Synchronized
    fun request(version: Int, x: Float, z: Float, radius: Float) {
        if (closed) return
        val step = radius * 2f / size
        // MiniMapView už posouvá podklad v jemnějších krocích.
        val cx = round(x / step) * step
        val cz = round(z / step) * step
        val prev = newest
        if (prev != null && prev.version == version && prev.x == cx && prev.z == cz && prev.step == step) return
        val job = Request(version, cx, cz, step)
        newest = job
        if (!busy) submit(job)
    }

    private fun submit(job: Request) {
        busy = true
        worker.execute {
            if (newest == null) return@execute
            MapRaster.draw(world, pixels, size, job.x, job.z, job.step, overview)
            ui.execute { deliver(job) }
        }
    }

    private fun deliver(job: Request) {
        // Přibližování a restart: ukaž jen podklad ve správném měřítku poblíž hráče.
        val next = newest ?: return
        val limit = size * job.step * .25f
        if (job.step == next.step && abs(job.x - next.x) <= limit && abs(job.z - next.z) <= limit) {
            publish(pixels, size, job.x, job.z, job.step)
        }
        // Bitmap.setPixels už zkopírovalo výsledek, teprve teď lze pole znovu naplnit.
        synchronized(this) {
            val current = newest
            if (current == null || current === job) busy = false else submit(current)
        }
    }

    @Synchronized
    fun close() {
        closed = true
        newest = null
    }
}
