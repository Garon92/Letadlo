package app.letadlo.game

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Sever nahoře, jeden pixel odpovídá [step] metrům. Negeneruje žádné chunky. */
internal object MapRaster {
    private const val WATER = 0xFF2085B8.toInt()
    private const val LAGOON = 0xFF127E9A.toInt()
    private const val ROAD = 0xFF182F47.toInt()
    private const val PARK = 0xFF49AD73.toInt()
    private const val SUBURB = 0xFF88A690.toInt()
    private const val PAVEMENT = 0xFF688197.toInt()
    private const val ROOF = 256

    private fun islands(h: Float) = when {
        h < 0f -> if (h < -13f) LAGOON else mix(0xFF3FD8C4.toInt(), LAGOON, -h / 13f)
        h < 5f -> 0xFFF9DE9D.toInt()
        else -> mix(0xFF57B15D.toInt(), 0xFF134744.toInt(), (h / 300f).coerceIn(0f, 1f))
    }

    /**
     * Zatím nenačtené okolí. Pevná mřížka po 256 m pokrývá obě měřítka i přesah
     * stíhačky. Při posunu se dopočítají jen nová místa, po načtení má přednost detail.
     */
    class Overview(private val world: World) {
        private val keys = LongArray(32 * 32) { Long.MIN_VALUE }
        private val heights = FloatArray(keys.size)

        private fun height(x: Int, z: Int): Float {
            val index = (x and 31) + (z and 31) * 32
            val key = World.key(x, z)
            if (keys[index] != key) {
                keys[index] = key
                heights[index] = world.rawHeight(x * 256f, z * 256f)
            }
            return heights[index]
        }

        fun color(x: Float, z: Float, step: Float, river: Float): Int {
            if (world.hasCity && world.distToCity(x, z) < World.CITY_ROAD_RADIUS) {
                // Známá uliční síť, bez odhadu výšky nenačtených budov.
                return if (abs(x - river) < 76f) WATER else city(x, z, step, 1)
            }
            if (world.map == MapType.CANYONS && abs(x - river) < 41f) return WATER
            val gx = x / 256f
            val gz = z / 256f
            val i = floor(gx).toInt()
            val j = floor(gz).toInt()
            val top = World.lerp(height(i, j), height(i + 1, j), gx - i)
            val bottom = World.lerp(height(i, j + 1), height(i + 1, j + 1), gx - i)
            val h = World.lerp(top, bottom, gz - j)
            return when {
                world.map == MapType.ISLANDS -> islands(h)
                h < World.SEA_LEVEL -> WATER
                world.map == MapType.CANYONS ->
                    mix(0xFFA76945.toInt(), 0xFFE5AD74.toInt(), (h / 650f).coerceIn(0f, 1f))
                world.map == MapType.MOUNTAINS ->
                    mix(0xFF5C7842.toInt(), 0xFFE2E5ED.toInt(), ((h - 300f) / 1150f).coerceIn(0f, 1f))
                else -> mix(0xFF677F37.toInt(), 0xFF3C622B.toInt(), (h / 150f).coerceIn(0f, 1f))
            }
        }
    }

    fun draw(
        world: World, px: IntArray, size: Int, centerX: Float, centerZ: Float,
        step: Float, overview: Overview? = null,
    ) {
        val x0 = centerX + (0.5f - size * 0.5f) * step
        val z0 = centerZ + (0.5f - size * 0.5f) * step
        if (world.hasCity) {
            px.fill(0, 0, size * size)
            skyline(world, px, size, x0, z0, step)
        }
        for (j in 0 until size) {
            val z = z0 + j * step
            val cz = World.chunkOf(z)
            val row = ((z - cz * World.CHUNK) / World.CELL + 0.5f).toInt().coerceIn(0, World.CELLS)
            var lastX = Int.MIN_VALUE
            var chunk: ChunkContent? = null
            val vz = floor(z / World.VILLAGE_CELL).toInt()
            var lastVillageX = Int.MIN_VALUE
            var village: World.Village? = null
            var river = Float.NaN
            for (i in 0 until size) {
                val x = x0 + i * step
                val cx = World.chunkOf(x)
                // Většina sousedních pixelů patří do stejného chunku.
                if (cx != lastX) {
                    chunk = world.cachedContent(cx, cz)
                    lastX = cx
                }
                val p = j * size + i
                val c = chunk
                if (c == null) {
                    if (overview != null && river.isNaN()) river = when (world.map) {
                        MapType.CITY -> World.riverX(z)
                        MapType.CANYONS -> Canyon.river(z)
                        else -> 0f
                    }
                    px[p] = overview?.color(x, z, step, river) ?: 0
                    continue
                }
                val col = ((x - cx * World.CHUNK) / World.CELL + 0.5f).toInt().coerceIn(0, World.CELLS)
                val idx = row * World.VERTS + col
                val h = c.heights[idx]
                px[p] = when {
                    world.map == MapType.ISLANDS -> islands(h)
                    h < World.SEA_LEVEL -> WATER
                    world.hasCity && abs(h - World.CITY_HEIGHT) < 0.6f &&
                        world.distToCity(x, z) < World.CITY_ROAD_RADIUS + 40f -> city(x, z, step, px[p])
                    else -> {
                        // Jedno hledání v cache pro celý úsek řádku, i když je bez vesnic.
                        val vx = floor(x / World.VILLAGE_CELL).toInt()
                        if (vx != lastVillageX) {
                            village = world.villageInCell(vx, vz)
                            lastVillageX = vx
                        }
                        terrain(c, idx, village?.contains(x, z, 0f) == true)
                    }
                }
            }
        }
        fun line(z: Float, west: Float, east: Float) {
            val row = floor((z - z0) / step + 0.5f).toInt()
            if (row !in 0 until size) return
            val left = max(0, ceil((west - x0) / step).toInt())
            val right = min(size - 1, floor((east - x0) / step).toInt())
            for (i in left..right) {
                val index = row * size + i
                if (px[index] != 0) px[index] = 0xFFFF8056.toInt()
            }
        }
        world.light?.let { light ->
            line(light.z, light.x - step, light.x + step)
        }
        if (world.hasCity) for (bridge in RiverBridge.all) {
            line(bridge.z, bridge.x - RiverBridge.HALF_LENGTH, bridge.x + RiverBridge.HALF_LENGTH)
        }
        if (world.map == MapType.MOUNTAINS) line(AlpineRail.Z, RailMouth.WEST_X, RailMouth.EAST_X)
    }

    /**
     * Dočasně použijeme cílové pole jako výškovou mapu. Při oddálení zastupuje celý
     * blok jeho nejvyšší dům. Při přiblížení odlišíme i jednotlivé střechy od dvorů.
     * Chunk vlastní blok podle jeho severozápadního rohu, i když přesahuje hranici.
     */
    private fun skyline(world: World, px: IntArray, size: Int, x0: Float, z0: Float, step: Float) {
        val detail = step < World.BLOCK / 4f
        val lastX = World.chunkOf(x0 + (size - 1) * step)
        val lastZ = World.chunkOf(z0 + (size - 1) * step)
        for (cz in World.chunkOf(z0 - World.BLOCK)..lastZ) {
            for (cx in World.chunkOf(x0 - World.BLOCK)..lastX) {
                val boxes = world.cachedContent(cx, cz)?.buildings ?: continue
                for (n in boxes.indices) {
                    val b = boxes[n]
                    val height = (b.top - World.CITY_HEIGHT).toInt().coerceIn(1, ROOF - 1)
                    val x = block(b.minX - World.CITY_X) + World.CITY_X - x0
                    val z = block(b.minZ - World.CITY_Z) + World.CITY_Z - z0
                    val left = max(0, ceil(x / step).toInt())
                    val right = min(size, ceil((x + World.BLOCK) / step).toInt())
                    val top = max(0, ceil(z / step).toInt())
                    val bottom = min(size, ceil((z + World.BLOCK) / step).toInt())
                    for (j in top until bottom) {
                        val wz = z0 + step * j
                        val onRow = detail && wz >= b.minZ && wz <= b.maxZ
                        for (i in left until right) {
                            val wx = x0 + step * i
                            val roof = !detail || onRow && wx >= b.minX && wx <= b.maxX
                            val p = j * size + i
                            px[p] = max(px[p], if (roof) ROOF + height else height)
                        }
                    }
                }
            }
        }
    }

    private fun block(v: Float): Float = floor(v / World.BLOCK) * World.BLOCK

    private fun city(x: Float, z: Float, step: Float, h: Int): Int {
        val dx = x - World.CITY_X
        val dz = z - World.CITY_Z
        val bx = block(dx)
        val bz = block(dz)
        // Bez zástavby je v centru park a za centrem zahrady s domky.
        val land = when {
            h >= ROOF -> mix(0xFF93B2CB.toInt(), 0xFFFFE6B4.toInt(), min(1f, (h - ROOF) / 180f))
            h > 0 -> PAVEMENT
            dx * dx + dz * dz < World.CITY_RADIUS * World.CITY_RADIUS -> PARK
            else -> SUBURB
        }
        // Ulice je v obou měřítkách užší než pixel. Filtrovaná stopa zamezí
        // mizení a blikání jednotlivých ulic při posunu mapy.
        val rx = abs(dx - bx - World.ROAD * 0.5f)
        val rz = abs(dz - bz - World.ROAD * 0.5f)
        val d = min(min(rx, World.BLOCK - rx), min(rz, World.BLOCK - rz))
        val width = max(World.ROAD, step * 0.88f)
        return mix(land, ROAD, (0.5f + (width * 0.5f - d) / step).coerceIn(0f, 1f))
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        val k = (t * 256f).toInt()
        val rb = ((a and 0xFF00FF) * (256 - k) + (b and 0xFF00FF) * k) ushr 8
        val g = ((a and 0xFF00) * (256 - k) + (b and 0xFF00) * k) ushr 8
        return 0xFF000000.toInt() or (rb and 0xFF00FF) or (g and 0xFF00)
    }

    private fun terrain(c: ChunkContent, idx: Int, village: Boolean): Int {
        val i = idx * 4
        var r = c.colors[i]
        var g = c.colors[i + 1]
        var b = c.colors[i + 2]
        if (c.colors[i + 3] < 0.5f) {
            r = r * 0.6f + 0.3f
            g = g * 0.6f + 0.25f
            b = b * 0.6f + 0.08f
        }
        if (village) {
            r = 0.78f
            g = 0.42f
            b = 0.32f
        }
        val n = idx * 3
        val light = -0.55f * c.normals[n] + 0.7f * c.normals[n + 1] - 0.45f * c.normals[n + 2]
        val shade = (0.55f + 0.6f * light).coerceIn(0.45f, 1.25f) * 255f
        return 0xFF000000.toInt() or ((r * shade).toInt().coerceIn(0, 255) shl 16) or
            ((g * shade).toInt().coerceIn(0, 255) shl 8) or (b * shade).toInt().coerceIn(0, 255)
    }
}
