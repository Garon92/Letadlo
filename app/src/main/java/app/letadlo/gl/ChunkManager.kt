package app.letadlo.gl

import app.letadlo.game.ChunkContent
import app.letadlo.game.ChunkMesher
import app.letadlo.game.ChunkMeshes
import app.letadlo.game.World
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import kotlin.math.sqrt

/**
 * Drží kolem kamery načtené čtverce terénu. Generování běží na pozadí,
 * nahrávání na GPU na GL vlákně (pár chunků za snímek).
 */
class ChunkManager(private val world: World, radius: Int) {

    /** Poloměr načteného okolí v chuncích – adaptivní kvalita ho může zkrátit. */
    var radius = radius

    private class GpuChunk(
        val cx: Int,
        val cz: Int,
        val terrain: GpuMesh,
        val trees: GpuMesh,
        val buildings: GpuMesh,
        val clouds: GpuMesh,
        /** Výškový rozsah terénu a mraků – pro ořez podle zorného pole. */
        val yMin: Float,
        val yMax: Float,
        val cloudMin: Float,
        val cloudMax: Float,
    ) {
        fun release() {
            terrain.release(); trees.release(); buildings.release(); clouds.release()
        }
    }

    private var grid: GpuMesh.GridIndices? = null
    private val loaded = HashMap<Long, GpuChunk>()
    /** Nejnovější zakázka pro každé právě načítané místo. */
    private val pending = HashMap<Long, Int>()
    /** Hotová síť s pořadovým číslem zakázky – starší výsledek nesmí přepsat novější. */
    private class Built(val meshes: ChunkMeshes, val gen: Int)
    private val ready = ConcurrentLinkedQueue<Built>()
    private var sequence = 0
    private val executor: ExecutorService = Executors.newFixedThreadPool(2) { r ->
        Thread(r, "letadlo-chunky").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
        }
    }
    private var frame = 0
    private var centerCx = Int.MIN_VALUE
    private var centerCz = Int.MIN_VALUE
    private val wanted = ArrayList<LongArray>()
    private var nextWanted = 0
    private var scheduledRadius = 0

    val loadedCount: Int get() = loaded.size

    /** Zvýší se při každé změně načtených chunků (renderer si podle toho obnoví své seznamy). */
    var version = 0
        private set

    /** Po ztrátě GL kontextu jsou všechny staré buffery neplatné – jen je zapomeneme. */
    fun onContextCreated() {
        grid = null
        loaded.clear()
        pending.clear()
        ready.clear()
        centerCx = Int.MIN_VALUE
        version++
    }

    private val initial = HashMap<Long, FutureTask<ChunkContent>>()

    /** Během přípravy shaderů a modelů už mohou oba pracovníci počítat okolí
     * startu. Vznikají jen stejná data, která zůstanou v cache světa. */
    fun prepareStart(x: Float, z: Float) {
        val cx = World.chunkOf(x)
        val cz = World.chunkOf(z)
        for (dz in -1..1) for (dx in -1..1) {
            val tx = cx + dx
            val tz = cz + dz
            val job = FutureTask { world.content(tx, tz) }
            initial[World.key(tx, tz)] = job
            executor.execute(job)
        }
    }

    /** Synchronně připraví chunky kolem bodu (na startu, aby nebyla vidět prázdnota). */
    fun loadNow(x: Float, z: Float, r: Int) {
        val ccx = World.chunkOf(x)
        val ccz = World.chunkOf(z)
        for (dz in -r..r) for (dx in -r..r) {
            val k = World.key(ccx + dx, ccz + dz)
            if (loaded.containsKey(k)) continue
            val job = initial.remove(k)
            // Nepřidávat do fronty další požadavek na totéž. Pokud práce
            // ještě nezačala, může ji převzít rovnou GL vlákno.
            job?.run()
            val content = job?.get() ?: world.content(ccx + dx, ccz + dz)
            loaded[k] = upload(ChunkMesher.build(world, content))
            version++
        }
    }

    private fun order(cx: Int, cz: Int, k: Long): Boolean {
        val gen = ++sequence
        pending[k] = gen
        return try {
            executor.execute {
                val m = try {
                    ChunkMesher.build(world, world.content(cx, cz))
                } catch (t: Throwable) {
                    // když generování selže, chunk se zkusí příště znovu
                    ChunkMeshes(cx, cz, EMPTY, EMPTY, EMPTY, EMPTY, EMPTY)
                }
                ready.add(Built(m, gen))
            }
            true
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            pending.remove(k)
            false
        }
    }

    private fun upload(m: ChunkMeshes): GpuChunk {
        var lo = -60f
        var hi = 3500f
        var cLo = 0f
        var cHi = 4000f
        val c = world.cachedContent(m.cx, m.cz)
        if (c != null) {
            lo = Float.MAX_VALUE
            hi = -Float.MAX_VALUE
            for (h in c.heights) {
                if (h < lo) lo = h
                if (h > hi) hi = h
            }
            lo = minOf(lo, World.SEA_LEVEL) - 10f
            hi += 420f // budovy (mrakodrapy s nástavbou až ~360 m), stromy, elektrárny
            cLo = Float.MAX_VALUE
            cHi = -Float.MAX_VALUE
            for (cl in c.clouds) {
                cLo = minOf(cLo, cl.y - cl.ry)
                cHi = maxOf(cHi, cl.y + cl.ry)
            }
        }
        val indices = grid ?: GpuMesh.GridIndices(m.terrainNear, m.terrainFar).also { grid = it }
        return GpuChunk(
            m.cx, m.cz,
            GpuMesh(m.terrainNear, indices), GpuMesh(m.trees), GpuMesh(m.buildings), GpuMesh(m.clouds),
            lo, hi, cLo, cHi,
        )
    }

    /** Ještě se něco načítá (pro překreslení stojícího obrazu). */
    val busy: Boolean get() = pending.isNotEmpty() || !ready.isEmpty()

    fun update(camX: Float, camZ: Float) {
        frame++
        val ccx = World.chunkOf(camX)
        val ccz = World.chunkOf(camZ)

        // 1) nahrát hotové sítě
        // Po průletu do husté zástavby nenechat čtyři drahé uploady
        // spolknout celý snímek. I na pomalém zařízení postoupit o jeden.
        val start = System.nanoTime()
        var uploads = 0
        while (uploads < 4) {
            val b = ready.poll() ?: break
            val m = b.meshes
            val k = World.key(m.cx, m.cz)
            // mezitím objednaná novější verze (např. po dalším výbuchu) má přednost
            if (b.gen != pending[k]) continue
            pending.remove(k)
            if (m.terrainNear.isEmpty) {
                scheduledRadius = 0 // při příštím seřazení zkusit neúspěšný chunk znovu
                continue
            }
            if (Math.abs(m.cx - ccx) > radius + 1 || Math.abs(m.cz - ccz) > radius + 1) continue
            loaded.remove(k)?.release()
            loaded[k] = upload(m)
            version++
            uploads++
            if (System.nanoTime() - start >= 1_500_000L) break
        }

        // 2) objednat chybějící (nejbližší první)
        if (ccx != centerCx || ccz != centerCz || radius != scheduledRadius) {
            scheduledRadius = radius
            nextWanted = 0
            centerCx = ccx
            centerCz = ccz
            wanted.clear()
            val r2 = radius * radius + radius
            for (dz in -radius..radius) for (dx in -radius..radius) {
                val d2 = dx * dx + dz * dz
                if (d2 > r2) continue
                val k = World.key(ccx + dx, ccz + dz)
                if (loaded.containsKey(k)) continue
                wanted.add(longArrayOf(d2.toLong(), (ccx + dx).toLong(), (ccz + dz).toLong()))
            }
            wanted.sortBy { it[0] }
        }
        // Po nahrání blízkých chunků hned doplnit frontu. Dříve se čekalo až
        // 20 snímků, i když ještě chyběl kus obzoru nebo podklad minimapy.
        while (!executor.isShutdown && nextWanted < wanted.size && pending.size < 12) {
            val w = wanted[nextWanted++]
            val cx = w[1].toInt()
            val cz = w[2].toInt()
            val k = World.key(cx, cz)
            if (pending.containsKey(k) || loaded.containsKey(k)) continue
            if (!order(cx, cz, k)) break
        }

        // 3) uvolnit vzdálené
        if (frame % 30 == 0) {
            val it = loaded.entries.iterator()
            while (it.hasNext()) {
                val c = it.next().value
                if (Math.abs(c.cx - ccx) > radius + 1 || Math.abs(c.cz - ccz) > radius + 1) {
                    c.release()
                    it.remove()
                    version++
                }
            }
            world.evictFar(ccx, ccz, radius + 3)
        }
    }

    /**
     * Vzdálenost chunku od kamery, nebo -1, když není vidět: je za dohledem, nebo
     * jeho kvádr (s výškovým rozsahem [y0]–[y1]) leží celý mimo zorné pole.
     * [frustum] = čtyři boční roviny (a, b, c, d) z matice pohledu × projekce.
     */
    private fun visible(
        c: GpuChunk, camX: Float, camZ: Float, frustum: FloatArray, maxDist: Float, y0: Float, y1: Float, margin: Float,
    ): Float {
        val half = World.CHUNK * 0.5f
        val dx = (c.cx * World.CHUNK + half) - camX
        val dz = (c.cz * World.CHUNK + half) - camZ
        val d = sqrt(dx * dx + dz * dz)
        if (d - World.CHUNK * 0.71f > maxDist) return -1f
        if (y1 < y0) return -1f
        // budovy a mraky můžou kus přesahovat přes okraj svého chunku
        val x0 = c.cx * World.CHUNK - margin
        val z0 = c.cz * World.CHUNK - margin
        val size = World.CHUNK + 2f * margin
        return if (boxVisible(frustum, x0, y0, z0, x0 + size, y1, z0 + size)) d else -1f
    }

    fun drawTerrain(camX: Float, camZ: Float, frustum: FloatArray, lodDist: Float, maxDist: Float) {
        for (c in loaded.values) {
            val d = visible(c, camX, camZ, frustum, maxDist, c.yMin, c.yMin + (c.yMax - c.yMin - 410f).coerceAtLeast(20f), 2f)
            if (d < 0f) continue
            if (d < lodDist) c.terrain.draw() else c.terrain.drawCoarse()
        }
    }

    fun drawObjects(camX: Float, camZ: Float, frustum: FloatArray, treeDist: Float, maxDist: Float) {
        for (c in loaded.values) {
            val d = visible(c, camX, camZ, frustum, maxDist, c.yMin, c.yMax, 170f)
            if (d < 0f) continue
            c.buildings.draw()
            if (d < treeDist) c.trees.draw()
        }
    }

    fun drawClouds(camX: Float, camZ: Float, frustum: FloatArray, maxDist: Float) {
        for (c in loaded.values) {
            if (c.clouds.indexCount == 0) continue
            if (visible(c, camX, camZ, frustum, maxDist, c.cloudMin, c.cloudMax, 240f) < 0f) continue
            c.clouds.draw()
        }
    }

    /** Znovu postaví sítě chunku (např. po zničení budov). */
    fun rebuild(cx: Int, cz: Int) {
        val k = World.key(cx, cz)
        if (!loaded.containsKey(k) || executor.isShutdown) return
        order(cx, cz, k)
    }

    /** Projde souřadnice všech načtených chunků. */
    fun forEachLoaded(action: (cx: Int, cz: Int) -> Unit) {
        for (c in loaded.values) action(c.cx, c.cz)
    }

    fun shutdown() {
        executor.shutdownNow()
    }

    companion object {
        private val EMPTY = app.letadlo.game.MeshData(FloatArray(0), 0, IntArray(0), 0)
    }
}

/** Zasahuje kvádr do zorného pole? [frustum] = čtyři boční roviny (a, b, c, d). */
internal fun boxVisible(frustum: FloatArray, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float): Boolean {
    for (i in 0 until 4) {
        val a = frustum[i * 4]
        val b = frustum[i * 4 + 1]
        val c = frustum[i * 4 + 2]
        val x = if (a >= 0f) x1 else x0
        val y = if (b >= 0f) y1 else y0
        val z = if (c >= 0f) z1 else z0
        if (a * x + b * y + c * z + frustum[i * 4 + 3] < 0f) return false
    }
    return true
}
