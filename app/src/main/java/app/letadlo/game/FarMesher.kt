package app.letadlo.game

import kotlin.math.sqrt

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
    val yMin: Float,
    val yMax: Float,
)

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

    fun build(world: World, tx: Int, tz: Int): FarTile {
        val cell = World.CELL * STEP
        val x0 = tx * SIZE
        val z0 = tz * SIZE
        val b = GRID + 2 // okraj navíc pro výpočet normál
        val h = FloatArray(b * b) { world.rawHeight(x0 + (it % b - 1) * cell, z0 + (it / b - 1) * cell) }
        val vertices = FloatArray(grid.vertexCount * MeshBuilder.STRIDE)
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        for (j in 0 until GRID) for (i in 0 until GRID) {
            val o = (j + 1) * b + i + 1
            val y = h[o]
            lo = minOf(lo, y)
            hi = maxOf(hi, y)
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

        val towers = MeshBuilder(64)
        val towerStart = IntArray(TILE * TILE + 1)
        val groups = Array(TILE * TILE) { world.cloudsOf(tx * TILE + it % TILE, tz * TILE + it / TILE) }
        val clouds = ChunkMesher.cloudBuilder(groups.sumOf { it.size })
        val cloudStart = IntArray(TILE * TILE + 1)
        for (cj in 0 until TILE) for (ci in 0 until TILE) {
            val cx = tx * TILE + ci
            val cz = tz * TILE + cj
            for (t in world.towersOf(cx, cz, MIN_TOWER)) {
                tower(towers, t)
                hi = maxOf(hi, t.maxY)
            }
            if (world.map == MapType.CANYONS) for (a in Canyon.arches(cx, cz)) {
                Canyon.addArch(towers, a)
                hi = maxOf(hi, a.top * 1.15f)
            }
            for (c in groups[cj * TILE + ci]) {
                LandscapeMeshes.cloud(clouds, c)
                hi = maxOf(hi, c.y + c.ry)
            }
            towerStart[cj * TILE + ci + 1] = towers.indexCount
            cloudStart[cj * TILE + ci + 1] = clouds.indexCount
        }
        return FarTile(
            tx, tz, grid.finish(vertices), towers.build(), towerStart, clouds.build(), cloudStart,
            minOf(lo, World.SEA_LEVEL) - SKIRT_DEPTH, hi + 5f,
        )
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
