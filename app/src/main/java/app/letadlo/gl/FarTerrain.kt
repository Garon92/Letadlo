package app.letadlo.gl

import android.opengl.GLES30
import app.letadlo.game.FarMesher
import app.letadlo.game.FarTile
import app.letadlo.game.FarTowers
import app.letadlo.game.MeshBounds
import app.letadlo.game.TerrainBuffers
import app.letadlo.game.World
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Hrubá krajina za podrobně načtenými chunky pro rychlé stroje a pohled z výšky.
 * Místa s již načteným podrobným chunkem se vynechají, aby se obě podoby nepřekrývaly.
 */
internal class FarTerrain(private val world: World) {

    /** Jak daleko má být vidět (m); 0 = vypnuto. */
    var range = 0f

    /** Až kam je krajina kolem kamery opravdu hotová – podle toho se rozestupuje mlha. */
    var reach = 0f
        private set

    private class Tile(t: FarTile, grid: GpuMesh.GridIndices) {
        val x = t.tx * FarMesher.SIZE
        val z = t.tz * FarMesher.SIZE
        val cx = t.tx * FarMesher.TILE
        val cz = t.tz * FarMesher.TILE
        val terrainBounds = t.terrainBounds
        var towerBounds = t.towerBounds
        val cloudBounds = t.cloudBounds
        val terrain = GpuMesh(t.terrain, grid)
        var towers = GpuMesh(t.towers)
        val clouds = GpuMesh(t.clouds)
        var towerStart = t.towerStart
        val cloudStart = t.cloudStart

        /** Bity chunků, které podrobnou podobu nemají, a těch z nich, které s podrobným sousedí. */
        var open = 0
        var edge = 0

        fun release() {
            terrain.release(); towers.release(); clouds.release()
        }
    }

    private class Built(val key: Long, val gen: Int, val tile: FarTile? = null, val towers: FarTowers? = null) {
        val towerBounds = towers?.let { MeshBounds.of(it.mesh) }
    }

    private val buffers = TerrainBuffers(3)
    private var grid: GpuMesh.GridIndices? = null
    private val loaded = HashMap<Long, Tile>()
    private val retired = ArrayDeque<Tile>()
    private val pending = HashMap<Long, Int>()
    private val damaged = HashSet<Long>()
    // Při vypnutí či ztrátě kontextu rozpracované úlohy patří do staré fronty.
    @Volatile private var ready = ConcurrentLinkedQueue<Built>()
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "letadlo-dalky").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 2
        }
    }
    private var sequence = 0
    private var coveredVersion = -1
    private var scannedRange = 0f
    private var scanX = 0f
    private var scanZ = 0f
    private var scanReach = 0f
    private val view = TerrainView()
    private var incomplete = true
    private val preloadRange get() = range + 700f
    private val keepRange get() = preloadRange + FarMesher.SIZE * 0.6f

    val busy: Boolean get() = pending.isNotEmpty() || damaged.isNotEmpty() || retired.isNotEmpty() || range != scannedRange

    fun setView(forwardX: Float, forwardZ: Float, halfCos: Float) {
        if (view.set(forwardX, forwardZ, halfCos) && incomplete && range > 0f) scannedRange = -1f
    }

    /** Po ztrátě GL kontextu jsou všechny buffery neplatné – jen je zapomeneme. */
    fun onContextCreated(x: Float, z: Float, heading: Float) {
        grid = null
        loaded.clear()
        retired.clear()
        pending.clear()
        damaged.clear()
        ready = ConcurrentLinkedQueue()
        reach = 0f
        coveredVersion = -1
        incomplete = true
        scannedRange = 0f
        if (range <= 0f) return

        // Než se zkompilují shadery a nahrají modely, jediný pracovník
        // připraví okolí letadla. Upřednostníme výhled před nosem.
        val tx = Math.floorDiv(World.chunkOf(x), FarMesher.TILE)
        val tz = Math.floorDiv(World.chunkOf(z), FarMesher.TILE)
        val aheadX = x + kotlin.math.sin(heading) * 1750f
        val aheadZ = z - kotlin.math.cos(heading) * 1750f
        order(tx, tz)
        for (i in 1..8) {
            var nearest = Float.MAX_VALUE
            var nextX = tx
            var nextZ = tz
            for (cz in tz - 2..tz + 2) for (cx in tx - 2..tx + 2) {
                if (pending.containsKey(World.key(cx, cz))) continue
                val d = distance(cx, cz, aheadX, aheadZ)
                if (d < nearest) {
                    nearest = d
                    nextX = cx
                    nextZ = cz
                }
            }
            order(nextX, nextZ)
        }
    }

    /** Vzdálenost bodu od nejbližšího místa dlaždice. */
    private fun distance(tx: Int, tz: Int, x: Float, z: Float): Float {
        val x0 = tx * FarMesher.SIZE
        val z0 = tz * FarMesher.SIZE
        val dx = max(0f, max(x0 - x, x - x0 - FarMesher.SIZE))
        val dz = max(0f, max(z0 - z, z - z0 - FarMesher.SIZE))
        return sqrt(dx * dx + dz * dz)
    }

    fun update(camX: Float, camZ: Float, chunks: ChunkManager) {
        if (range <= 0f) {
            damaged.clear()
            if (scannedRange != 0f) {
                scannedRange = 0f
                reach = 0f
                pending.clear()
                ready = ConcurrentLinkedQueue()
                retired.addAll(loaded.values)
                loaded.clear()
            }
            if (retired.isNotEmpty()) releaseRetired()
            return
        }

        // Zpracovat všechny zásahy za snímek najednou, ještě před převzetím starších výsledků.
        if (damaged.isNotEmpty()) {
            for (key in damaged) order((key shr 32).toInt(), key.toInt(), loaded.containsKey(key))
            damaged.clear()
        }

        // 1) nahrát hotové dlaždice
        var changed = false
        for (k in 0 until 2) {
            val b = ready.poll() ?: break
            if (pending[b.key] != b.gen) {
                if (b.tile != null) buffers.recycle(b.tile.terrain)
                continue
            }
            pending.remove(b.key)
            scannedRange = -1f
            if (b.towers != null) {
                val old = loaded[b.key] ?: continue
                old.towers.release()
                old.towers = GpuMesh(b.towers.mesh)
                old.towerStart = b.towers.starts
                old.towerBounds = b.towerBounds
                continue
            }
            val t = b.tile
            if (t == null) {
                if (loaded.containsKey(b.key)) damaged.add(b.key)
                continue
            }
            if (distance(t.tx, t.tz, camX, camZ) > keepRange) {
                buffers.recycle(t.terrain)
                continue
            }
            loaded.remove(b.key)?.let { retired.addLast(it) }
            val indices = grid ?: GpuMesh.GridIndices(t.terrain).also { grid = it }
            loaded[b.key] = Tile(t, indices)
            buffers.recycle(t.terrain)
            changed = true
        }

        // S plnou frontou se pokrytí změní až po převzetí výsledku nebo pohybu či otočení kamery.
        val dx = camX - scanX
        val dz = camZ - scanZ
        if (range != scannedRange || dx * dx + dz * dz >= 120f * 120f) {
            scan(camX, camZ)
            scanReach = reach
        } else if (scanReach < range) {
            // Mezi dvěma kontrolami se nejbližší prázdné místo může přiblížit
            // nejvýš o délku pohybu kamery, a to i při letu pozpátku.
            reach = max(0f, scanReach - sqrt(dx * dx + dz * dz))
        }

        if (retired.isNotEmpty()) releaseRetired()
        if (loaded.isNotEmpty() && (changed || coveredVersion != chunks.version)) {
            coveredVersion = chunks.version
            cover(chunks)
        }
    }

    /** Při zkrácení dohledu mohou zmizet desítky dlaždic naráz. GL volání rozdělíme mezi snímky. */
    private fun releaseRetired() {
        repeat(2) { retired.pollFirst()?.release() }
        if (retired.isEmpty() && loaded.isEmpty()) {
            grid?.let { GLES30.glDeleteBuffers(1, intArrayOf(it.id), 0) }
            grid = null
        }
    }

    private fun scan(camX: Float, camZ: Float) {
        scanX = camX
        scanZ = camZ
        val tx = Math.floorDiv(World.chunkOf(camX), FarMesher.TILE)
        val tz = Math.floorDiv(World.chunkOf(camZ), FarMesher.TILE)
        val want = preloadRange
        reach = range
        incomplete = false
        scannedRange = range
        if (range > 0f) {
            val r = (want / FarMesher.SIZE).toInt() + 1
            var best = Float.MAX_VALUE
            var bestX = 0
            var bestZ = 0
            for (dz in -r..r) for (dx in -r..r) {
                val d = distance(tx + dx, tz + dz, camX, camZ)
                if (d > want) continue
                val key = World.key(tx + dx, tz + dz)
                if (loaded.containsKey(key)) continue
                incomplete = true
                val ahead = view.includes(
                    (tx + dx + .5f) * FarMesher.SIZE - camX,
                    (tz + dz + .5f) * FarMesher.SIZE - camZ,
                )
                // Mezery za zády nezacloní obzor. Blízké okolí doplňujeme i před otočením.
                if (ahead) reach = min(reach, d)
                val priority = if (ahead) d else d * 1.65f + 3800f
                if (priority < best && !pending.containsKey(key)) {
                    best = priority
                    bestX = tx + dx
                    bestZ = tz + dz
                }
            }
            if (best < Float.MAX_VALUE && pending.size < 3) {
                order(bestX, bestZ)
                // Pokud zbývají volná místa, v příštím snímku doplnit další.
                if (pending.size < 3) scannedRange = -1f
            }
        }

        val it = loaded.entries.iterator()
        while (it.hasNext()) {
            val t = it.next().value
            val d = distance(t.cx / FarMesher.TILE, t.cz / FarMesher.TILE, camX, camZ)
            if (d > keepRange) {
                retired.addLast(t)
                it.remove()
            }
        }
    }

    /**
     * Vyznačujeme jen skutečně načtené podrobné chunky a jejich sousedy.
     * Je jich několikrát méně než míst v celé vzdálené krajině.
     */
    private fun cover(chunks: ChunkManager) {
        for (t in loaded.values) {
            t.open = 0xffff
            t.edge = 0
        }
        chunks.forEachLoaded { cx, cz ->
            mark(cx, cz, true)
            mark(cx - 1, cz, false)
            mark(cx + 1, cz, false)
            mark(cx, cz - 1, false)
            mark(cx, cz + 1, false)
        }
        for (t in loaded.values) t.edge = t.edge and t.open
    }

    private fun mark(cx: Int, cz: Int, covered: Boolean) {
        val tx = Math.floorDiv(cx, FarMesher.TILE)
        val tz = Math.floorDiv(cz, FarMesher.TILE)
        val t = loaded[World.key(tx, tz)] ?: return
        val bit = 1 shl ((cz - t.cz) * FarMesher.TILE + cx - t.cx)
        if (covered) t.open = t.open and bit.inv()
        else t.edge = t.edge or bit
    }

    private fun order(tx: Int, tz: Int, towersOnly: Boolean = false) {
        val key = World.key(tx, tz)
        val gen = ++sequence
        pending[key] = gen
        val queue = ready
        try {
            executor.execute {
                if (queue !== ready) return@execute
                val result = try {
                    if (towersOnly) Built(key, gen, towers = FarMesher.buildTowers(world, tx, tz))
                    else Built(key, gen, tile = FarMesher.build(world, tx, tz, buffers))
                } catch (t: Throwable) {
                    Built(key, gen) // zkusí se to znovu
                }
                if (queue === ready) queue.add(result)
                else if (result.tile != null) buffers.recycle(result.tile.terrain)
            }
        } catch (e: RejectedExecutionException) {
            pending.remove(key)
        }
    }

    /** Po zničení budovy v chunku: i zdálky už stát nemá. */
    fun rebuild(cx: Int, cz: Int) {
        if (!world.hasCity || range <= 0f || executor.isShutdown) return
        val tx = Math.floorDiv(cx, FarMesher.TILE)
        val tz = Math.floorDiv(cz, FarMesher.TILE)
        val key = World.key(tx, tz)
        val tile = loaded[key]
        if (tile == null) {
            if (pending.containsKey(key)) damaged.add(key)
            return
        }
        val chunk = (cz - tile.cz) * FarMesher.TILE + cx - tile.cx
        if (tile.towerStart[chunk] != tile.towerStart[chunk + 1]) damaged.add(key)
    }

    private inline fun visibleTiles(
        camX: Float, camZ: Float, frustum: FloatArray, maxDist: Float,
        bounds: (Tile) -> MeshBounds?, action: (Tile) -> Unit,
    ) {
        if (loaded.isEmpty() || range <= 0f) return
        val limit = min(range, maxDist)
        for (t in loaded.values) {
            if (t.open == 0) continue
            val box = bounds(t) ?: continue
            val dx = max(0f, max(t.x - camX, camX - t.x - FarMesher.SIZE))
            val dz = max(0f, max(t.z - camZ, camZ - t.z - FarMesher.SIZE))
            if (dx * dx + dz * dz > limit * limit) continue
            if (box.visible(frustum)) action(t)
        }
    }

    /** Zavolá [draw] (první, za posledním) pro každou souvislou řadu nastavených bitů. */
    private inline fun runs(bits: Int, draw: (Int, Int) -> Unit) {
        var k = 0
        while (k < 16) {
            if (bits shr k and 1 == 0) {
                k++
                continue
            }
            val from = k
            while (k < 16 && bits shr k and 1 == 1) k++
            draw(from, k)
        }
    }

    /** Za [maxDist] (konec mlhy, v dešti mnohem blíž) už není co kreslit. */
    fun drawTerrain(camX: Float, camZ: Float, frustum: FloatArray, maxDist: Float) {
        visibleTiles(camX, camZ, frustum, maxDist, { it.terrainBounds }) { t ->
            runs(t.open) { from, to -> t.terrain.draw(from * FarMesher.SURFACE, (to - from) * FarMesher.SURFACE) }
            val skirts = 16 * FarMesher.SURFACE
            runs(t.edge) { from, to -> t.terrain.draw(skirts + from * FarMesher.SKIRT, (to - from) * FarMesher.SKIRT) }
        }
    }

    fun drawTowers(camX: Float, camZ: Float, frustum: FloatArray, maxDist: Float) {
        visibleTiles(camX, camZ, frustum, maxDist, { it.towerBounds }) { t ->
            runs(t.open) { from, to ->
                t.towers.draw(t.towerStart[from], t.towerStart[to] - t.towerStart[from])
            }
        }
    }

    fun drawClouds(camX: Float, camY: Float, camZ: Float, frustum: FloatArray, maxDist: Float) {
        visibleTiles(camX, camZ, frustum, maxDist + World.CHUNK, { it.cloudBounds }) { t ->
            if (t.cloudBounds?.within(camX, camY, camZ, maxDist) != true) return@visibleTiles
            runs(t.open) { from, to ->
                t.clouds.draw(t.cloudStart[from], t.cloudStart[to] - t.cloudStart[from])
            }
        }
    }

    fun shutdown() {
        executor.shutdownNow()
    }
}
