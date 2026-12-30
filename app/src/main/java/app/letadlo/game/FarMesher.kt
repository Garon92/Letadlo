package app.letadlo.game

import kotlin.math.sqrt

/** Po zásahu se mění jen městské věže, terén i obloha zůstávají na GPU. */
internal class FarTowers(val mesh: MeshData, val starts: IntArray)

/**
 * Dlaždice hrubé krajiny pro pohled za podrobně načtené okolí: 4 × 4 chunky s terénem po
 * 80 m, vyššími budovami města, skalními oblouky a mraky. Vše je seřazené po chuncích, aby šlo každý vynechat,
 * jakmile se načte jeho podrobná podoba.
 */
class FarTile(
    val tx: Int,
    val tz: Int,
    /** Povrch všech chunků ([FarMesher.SURFACE] indexů na každý), za ním jejich „sukně" ([FarMesher.SKIRT]). */
    val terrain: MeshData,
    val towers: MeshData,
    val towerStart: IntArray,
    val clouds: MeshData,
    val cloudStart: IntArray,
) {
    // Vrcholy oblaků a staveb mohou přesahovat i do sousední dlaždice.
    internal val terrainBounds = checkNotNull(MeshBounds.of(terrain))
    internal val towerBounds = MeshBounds.of(towers)
    internal val cloudBounds = MeshBounds.of(clouds)
}

/** Počítá [FarTile] na pracovním vlákně – jen z výškové funkce světa, bez obsahu chunků. */
object FarMesher {
    /** Chunků na stranu dlaždice. */
    const val TILE = 4
    const val SIZE = TILE * World.CHUNK
    private const val STEP = 4
    private const val CELLS = World.CELLS / STEP
    private const val GRID = CELLS * TILE + 1
    const val SURFACE = CELLS * CELLS * 6
    const val SKIRT = CELLS * 4 * 6
    private const val SKIRT_DEPTH = 90f
    private val grid = TerrainGrid(CELLS, TILE, SKIRT_DEPTH)
    /** Nižší domy nejsou zdálky vidět. */
    private const val MIN_TOWER = 20f

    @JvmOverloads
    fun build(world: World, tx: Int, tz: Int, buffers: TerrainBuffers? = null): FarTile {
        val cell = World.CELL * STEP
        val x0 = tx * SIZE
        val z0 = tz * SIZE
        val b = GRID + 2 // okraj navíc pro výpočet normál
        val h = TerrainBuffers.heights(b)
        for (j in 0 until b) {
            val z = z0 + (j - 1) * cell
            val axis = world.valleyAxis(z)
            for (i in 0 until b) h[j * b + i] = world.rawHeight(x0 + (i - 1) * cell, z, axis)
        }
        val floats = grid.vertexCount * MeshBuilder.STRIDE
        val vertices = buffers?.take(floats) ?: FloatArray(floats)
        for (j in 0 until GRID) for (i in 0 until GRID) {
            val o = (j + 1) * b + i + 1
            val y = h[o]
            var nx = h[o - 1] - h[o + 1]
            var ny = 2f * cell
            var nz = h[o - b] - h[o + b]
            val l = sqrt(nx * nx + ny * ny + nz * nz)
            nx /= l; ny /= l; nz /= l
            val x = x0 + i * cell
            val z = z0 + j * cell
            val v = (j * GRID + i) * MeshBuilder.STRIDE
            vertices[v] = x; vertices[v + 1] = y; vertices[v + 2] = z
            vertices[v + 3] = nx; vertices[v + 4] = ny; vertices[v + 5] = nz
            world.groundColor(x, z, y, ny, vertices, v + 6)
        }

        val towers = buildTowers(world, tx, tz)
        val groups = Array(TILE * TILE) { world.cloudsOf(tx * TILE + it % TILE, tz * TILE + it / TILE) }
        val cloudLod = CloudLod.FAR
        val clouds = ChunkMesher.cloudBuilder(groups.sumOf { it.size }, cloudLod)
        val cloudStart = IntArray(TILE * TILE + 1)
        for (i in groups.indices) {
            for (c in groups[i]) LandscapeMeshes.cloud(clouds, c, cloudLod)
            cloudStart[i + 1] = clouds.indexCount
        }
        return FarTile(
            tx, tz, grid.finish(vertices), towers.mesh, towers.starts, clouds.build(), cloudStart,
        )
    }

    internal fun buildTowers(world: World, tx: Int, tz: Int): FarTowers {
        val towers = MeshBuilder(64)
        val towerStart = IntArray(TILE * TILE + 1)
        for (cj in 0 until TILE) for (ci in 0 until TILE) {
            val cx = tx * TILE + ci
            val cz = tz * TILE + cj
            for (t in world.towersOf(cx, cz, MIN_TOWER)) {
                tower(towers, t)
            }
            if (world.map == MapType.CANYONS) for (a in Canyon.arches(cx, cz)) {
                Canyon.addArch(towers, a)
            }
            towerStart[cj * TILE + ci + 1] = towers.indexCount
        }
        return FarTowers(towers.build(), towerStart)
    }

    /** Zjednodušený dům: jen stěny (okna podle průhlednosti doplní shader) a střecha. */
    private fun tower(mb: MeshBuilder, b: Box) {
        val windows = if (b.maxY - World.CITY_HEIGHT > 66f) 0.30f else 0.50f
        mb.box(
            b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, b.r, b.g, b.b, windows,
            0.44f, 0.46f, 0.48f, bottom = false,
        )
    }
}
