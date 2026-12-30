package app.letadlo.game

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Kvádr (budova) – zároveň slouží jako kolizní těleso. */
class Box(
    val minX: Float, val minY: Float, val minZ: Float,
    val maxX: Float, val maxY: Float, val maxZ: Float,
    val r: Float, val g: Float, val b: Float,
    val windows: Boolean,
    val helipad: Boolean = false,
) {
    val centerX: Float get() = (minX + maxX) * .5f
    val centerZ: Float get() = (minZ + maxZ) * .5f

    /** Zničená budova – zbydou nízké ohořelé trosky. */
    @Volatile var destroyed = false

    val top: Float get() = if (destroyed) minY + 2f + min(7f, (maxY - minY) * 0.1f) else maxY
}

/** Druh drobného objektu v krajině. Kolize mají jen stromy a balvany. */
enum class PropKind(val collides: Boolean, val stone: Boolean = false) {
    CONIFER(true), DECIDUOUS(true), BIRCH(true), BUSH(false), ROCK(true, stone = true), COW(false), SHEEP(false),
    PALM(true), CACTUS(true), SAGE(false), SANDSTONE(true, stone = true),
}

class Tree(
    val x: Float, val y: Float, val z: Float,
    val height: Float, val radius: Float,
    val kind: PropKind, val shade: Float,
    val yaw: Float = 0f,
) {
    val conifer: Boolean get() = kind == PropKind.CONIFER

    /** Ohořelý strom po výbuchu. */
    @Volatile var burnt = false
}

/** Letadlo zaparkované u hangárů. Yaw: příď (-Z šablony) otočená pomocí Ry(yaw). */
class ParkedAircraft(val type: AircraftType, val x: Float, val z: Float, val yaw: Float)

/** Větrná elektrárna – věž s rotorem natočeným po větru. */
class Turbine(val x: Float, val y: Float, val z: Float, val hubHeight: Float, val rotorRadius: Float, val phase: Float)

/** Domek se sedlovou střechou (vesnice, předměstí). Hřeben vede podél X nebo Z. */
class House(
    val x: Float, val y: Float, val z: Float,
    val halfW: Float, val halfD: Float,
    val wallH: Float, val roofH: Float,
    val ridgeAlongX: Boolean,
    val wr: Float, val wg: Float, val wb: Float,
    val rr: Float, val rg: Float, val rb: Float,
) {
    @Volatile var destroyed = false

    val top: Float get() = if (destroyed) y + 1.5f else y + wallH + roofH * 0.6f
}

/** Co výbuch zničil: chunky k přestavění a místa, kde hoří trosky. */
class DamageReport(val chunks: List<Long>, val fires: List<FloatArray>, val anything: Boolean)

/** Jeden „chuchvalec" mraku (zploštělá koule). */
class Cloud(val x: Float, val y: Float, val z: Float, val rx: Float, val ry: Float, val shade: Float) {
    /** Mlha v měkké vrstvě okolo kupy. Na zaoblené základně přechází do spodního oblouku. */
    fun mistAt(px: Float, py: Float, pz: Float): Float {
        val dy = py - y
        if (dy < -0.65f * ry || dy > 1.24f * ry) return 0f
        val dx = px - x
        val dz = pz - z
        val r2 = (dx * dx + dz * dz) / (rx * rx)
        if (r2 >= 1.5f) return 0f
        val h = dy / ry
        val body = 1f - r2 - h * h
        val foot = 2f * (h + 0.37f - 0.19f * r2)
        return World.smoothstep(-0.5f, 0.2f, min(body, foot))
    }
}

enum class ObstacleKind { BUILDING, TREE, TURBINE, ROCK, CACTUS, BRIDGE, CARRIER, CABLE }

/** Vše, co je potřeba pro vykreslení a kolize jednoho čtverce mapy. */
class ChunkContent(
    val cx: Int,
    val cz: Int,
    /** Výšky mřížky (CELLS+1)×(CELLS+1). */
    val heights: FloatArray,
    /** Normály pro viditelný povrch mřížky (xyz), pod širým mořem prázdné. */
    val normals: FloatArray,
    /** Barvy viditelného povrchu (rgba, a = 0 znamená pole). */
    val colors: FloatArray,
    val buildings: List<Box>,
    val trees: List<Tree>,
    val houses: List<House>,
    val clouds: List<Cloud>,
    val turbines: List<Turbine>,
    val arches: List<Arch> = emptyList(),
) {
    internal val submerged: Boolean get() = normals.isEmpty()
    fun h(i: Int, j: Int): Float = heights[j * World.VERTS + i]

    // Vypočteno jednou na pracovním vlákně. Výbuch může výšku překážky
    // snížit, nikdy ale nad tento strop nezvedne trosky. Oblouky se ověřují zvlášť.
    internal val obstacleTop: Float = run {
        var top = Float.NEGATIVE_INFINITY
        for (b in buildings) top = max(top, max(b.maxY, b.minY + 3f))
        for (h in houses) top = max(top, h.y + max(1.5f, h.wallH + h.roofH))
        for (t in turbines) top = max(top, t.y + t.hubHeight + t.rotorRadius)
        for (t in trees) if (t.kind.collides) top = max(top, t.y + t.height)
        top
    }
}

/**
 * Nekonečný procedurální svět. Terén je dán čistou funkcí výšky, takže kolize
 * i vykreslování používají přesně stejná data (stejná triangulace mřížky).
 */
class World(val map: MapType) {

    companion object {
        const val CELL = 20f
        const val CELLS = 32
        const val VERTS = CELLS + 1
        const val CHUNK = CELL * CELLS

        const val RUNWAY_HALF_WIDTH = 25f
        const val RUNWAY_HALF_LENGTH = 1500f
        const val START_Z = 1430f
        /** Volný koridor pro vzlet (bez stromů a vesnic). */
        const val CORRIDOR_Z = 4500f
        const val SEA_LEVEL = 0f

        const val CITY_X = 900f
        const val CITY_Z = -6200f
        const val CITY_RADIUS = 3200f
        const val CITY_HEIGHT = 30f
        const val BLOCK = 150f
        const val ROAD = 22f
        /** Kam až sahají ulice (za centrem jsou předměstí s domky). */
        const val CITY_ROAD_RADIUS = CITY_RADIUS + 850f
        const val VILLAGE_CELL = 2600f

        private const val TREE_GRID = 40f
        /** Směr větru – rotory elektráren se na něj natáčejí. */
        const val TURBINE_DIR_X = 0.8f
        const val TURBINE_DIR_Z = 0.6f
        /** Vítr v m/s – unáší kouř z požárů. */
        const val WIND_X = TURBINE_DIR_X * 2.6f
        const val WIND_Z = TURBINE_DIR_Z * 2.6f
        private const val TREES_PER_SIDE = 16 // CHUNK / TREE_GRID

        fun key(cx: Int, cz: Int): Long = (cx.toLong() shl 32) or (cz.toLong() and 0xffffffffL)
        fun chunkOf(v: Float): Int = floor(v / CHUNK).toInt()

        fun smoothstep(e0: Float, e1: Float, x: Float): Float {
            val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

        /** Interpolace přesně podle triangulace mřížky (úhlopříčka 10–01). */
        fun triInterp(h00: Float, h10: Float, h01: Float, h11: Float, fx: Float, fz: Float): Float =
            if (fx + fz <= 1f) h00 + (h10 - h00) * fx + (h01 - h00) * fz
            else h11 + (h01 - h11) * (1f - fx) + (h10 - h11) * (1f - fz)

        fun riverX(z: Float): Float = 2600f + 700f * sin(z / 1700f) + 300f * sin(z / 650f + 1f)
    }

    val airportHeight: Float = when (map) {
        MapType.MOUNTAINS -> 220f
        MapType.CANYONS -> Canyon.AIRPORT
        MapType.CITY -> CITY_HEIGHT
        MapType.COUNTRYSIDE -> 70f
        MapType.ISLANDS -> 7f
    }

    internal val light = if (map == MapType.ISLANDS) IslandLight(Islands.LIGHT_X, Islands.LIGHT_Y, Islands.LIGHT_Z) else null
    val hasCity: Boolean = map == MapType.CITY

    /** Barva prachu, který zvednou výbuchy. */
    val dust: FloatArray = if (map == MapType.CANYONS) floatArrayOf(0.70f, 0.46f, 0.31f) else floatArrayOf(0.56f, 0.50f, 0.41f)

    /** Hladina, nad kterou se dá letět rovně bez ohledu na terén pod letadlem (0 = žádná není). */
    val openSky: Float = if (map == MapType.CANYONS) Canyon.CLEAR else 0f

    /** Šířka přechodu mezi letištní rovinou a okolím. V kotlině kaňonu za ní teče řeka. */
    private val airportFade = when (map) {
        MapType.CANYONS -> 350f
        MapType.ISLANDS -> 260f
        else -> 700f
    }

    private val cache = ConcurrentHashMap<Long, ChunkContent>()

    // ------------------------------------------------------------------ výška

    fun airportWeight(x: Float, z: Float): Float {
        // Vlevo od dráhy je plocha pro odstavený bombardér, včetně krajní řady vrcholů terénu.
        val dx = max(max(x - 160f, -x - 200f), 0f)
        val dz = max(abs(z) - (RUNWAY_HALF_LENGTH + 150f), 0f)
        val d = sqrt(dx * dx + dz * dz)
        return 1f - smoothstep(0f, airportFade, d)
    }

    fun rawHeight(x: Float, z: Float): Float = rawHeight(x, z, valleyAxis(z))

    /** Poloha údolí je stejná pro celý řádek výškové mřížky v obou detailech. */
    internal fun valleyAxis(z: Float): Float {
        if (map == MapType.CANYONS) return Canyon.axis(z)
        if (map != MapType.MOUNTAINS || abs(z) <= 1500f || abs(z) >= 16000f) return 0f
        return Noise.fbm(z / 5000f, 0.37f, 2, 5) * 1100f * smoothstep(1500f, 5000f, abs(z))
    }

    internal fun rawHeight(x: Float, z: Float, axis: Float): Float {
        val h = when (map) {
            MapType.MOUNTAINS -> mountainsHeight(x, z, axis)
            MapType.CANYONS -> Canyon.height(x, z, axis)
            MapType.CITY -> cityTerrainHeight(x, z)
            MapType.COUNTRYSIDE -> countrysideHeight(x, z)
            MapType.ISLANDS -> Islands.height(x, z)
        }
        val w = airportWeight(x, z)
        return if (w <= 0f) h else lerp(h, airportHeight, w)
    }

    private fun mountainsHeight(x: Float, z: Float, axis: Float): Float {
        val base = 200f + Noise.fbm(x / 3500f, z / 3500f, 4, 11) * 150f
        // Údolí podél osy dráhy, dál od letiště se začne vlnit a nakonec zmizí.
        val dx = abs(x - axis)
        val valley = max(smoothstep(260f, 1700f, dx), smoothstep(9000f, 16000f, abs(z)))
        if (valley == 0f) return base
        val ridge = Noise.ridged(x / 2600f, z / 2600f, 5, 23)
        val massif = 0.55f + 0.45f * Noise.fbm(x / 9000f, z / 9000f, 2, 31)
        val peaks = ridge.pow(1.45f) * 2400f * massif
        return base + peaks * valley
    }

    private fun cityTerrainHeight(x: Float, z: Float): Float {
        val dc = distToCity(x, z)
        val bank = smoothstep(55f, 130f, abs(x - riverX(z)))
        // Městská rovina potřebuje jen profil řeky, oba horské šumy by měly nulovou váhu.
        if (dc <= CITY_ROAD_RADIUS + 60f) return lerp(-7f, CITY_HEIGHT, bank)
        var h = 35f + Noise.fbm(x / 3000f, z / 3000f, 4, 41) * 60f
        // v ose přiblížení na dráhu hřebeny nestojí (sestup vede jen 3° nad terénem)
        val approach = lerp(1f, smoothstep(500f, 1600f, abs(x)), smoothstep(-500f, 1500f, z))
        h += Noise.ridged(x / 4000f, z / 4000f, 4, 43).pow(2f) * 520f * smoothstep(5000f, 12000f, dc) * approach
        h = lerp(CITY_HEIGHT, h, smoothstep(CITY_ROAD_RADIUS + 60f, CITY_ROAD_RADIUS + 1200f, dc))
        return lerp(-7f, h, bank)
    }

    private fun countrysideHeight(x: Float, z: Float): Float {
        var h = 38f + Noise.fbm(x / 2600f, z / 2600f, 5, 61) * 170f
        h += Noise.fbm(x / 700f, z / 700f, 3, 67) * 18f
        h += max(0f, Noise.fbm(x / 6000f, z / 6000f, 3, 71)) * 420f
        return h
    }

    /** Výška povrchu přesně tak, jak je vykreslena (lineárně v trojúhelnících mřížky). */
    fun groundHeight(x: Float, z: Float): Float {
        val gx = floor(x / CELL)
        val gz = floor(z / CELL)
        val fx = x / CELL - gx
        val fz = z / CELL - gz
        val ix = gx.toInt()
        val iz = gz.toInt()
        val c = cachedContent(Math.floorDiv(ix, CELLS), Math.floorDiv(iz, CELLS))
        if (c != null) {
            val li = ix - c.cx * CELLS
            val lj = iz - c.cz * CELLS
            return triInterp(c.h(li, lj), c.h(li + 1, lj), c.h(li, lj + 1), c.h(li + 1, lj + 1), fx, fz)
        }
        val x0 = ix * CELL
        val z0 = iz * CELL
        val x1 = (ix + 1) * CELL
        val z1 = (iz + 1) * CELL
        return triInterp(rawHeight(x0, z0), rawHeight(x1, z0), rawHeight(x0, z1), rawHeight(x1, z1), fx, fz)
    }

    internal fun onCarrier(x: Float, z: Float) = map == MapType.ISLANDS && Carrier.over(x, z)

    fun isWater(x: Float, z: Float): Boolean = !onCarrier(x, z) && groundHeight(x, z) < SEA_LEVEL

    /** Sklon terénu v bodě: 0 = rovina, 1 = 45°. */
    fun steepness(x: Float, z: Float): Float {
        val dx = groundHeight(x + 15f, z) - groundHeight(x - 15f, z)
        val dz = groundHeight(x, z + 15f) - groundHeight(x, z - 15f)
        return sqrt(dx * dx + dz * dz) / 30f
    }

    fun onRunway(x: Float, z: Float): Boolean =
        abs(x) <= RUNWAY_HALF_WIDTH + 6f && abs(z) <= RUNWAY_HALF_LENGTH + 20f

    fun distToCity(x: Float, z: Float): Float {
        val dx = x - CITY_X
        val dz = z - CITY_Z
        return sqrt(dx * dx + dz * dz)
    }

    // ------------------------------------------------------------------ vzhled

    fun forestMask(x: Float, z: Float): Float {
        if (abs(x) < 240f && abs(z) < CORRIDOR_Z) return 0f // volný koridor pro vzlet
        if (map == MapType.ISLANDS) return Islands.forest(x, z)
        // v poušti rostou stromy jen v pásu kolem řeky
        if (map == MapType.CANYONS) return 0.7f * Canyon.riverside(x, z)
        if (hasCity && distToCity(x, z) < CITY_ROAD_RADIUS + 300f) return 0f
        val f = Noise.fbm(x / 1400f, z / 1400f, 3, 91)
        val wild = when (map) {
            MapType.COUNTRYSIDE -> smoothstep(0.12f, 0.22f, f)
            MapType.CITY -> smoothstep(0.10f, 0.20f, f)
            else -> smoothstep(-0.08f, 0.08f, f)
        }
        // Lesy lemují i letištní údolí. Kolem osy dráhy je stále volný pás 480 m.
        val apron = airportWeight(x, z)
        if (apron <= 0f) return wild
        val grove = smoothstep(240f, 360f, abs(x)) * smoothstep(-0.18f, 0.12f, f + 0.18f * Noise.noise(x / 180f, z / 180f, 22))
        return lerp(wild, grove, smoothstep(0f, 0.3f, apron))
    }

    internal fun groundColor(x: Float, z: Float, h: Float, ny: Float, out: FloatArray, o: Int) {
        if (hasCity && abs(h - CITY_HEIGHT) < 1f && distToCity(x, z) < CITY_ROAD_RADIUS + 60f) {
            out[o] = 0.55f; out[o + 1] = 0.55f; out[o + 2] = 0.54f; out[o + 3] = 1f
            return
        }
        if (map == MapType.ISLANDS) return Islands.ground(x, z, h, ny, out, o)
        val v = Noise.fbm(x / 350f, z / 350f, 2, 5) * 0.5f + 0.5f
        if (map == MapType.CANYONS) {
            Canyon.ground(x, z, h, ny, v, out, o)
            return
        }
        val forest = forestMask(x, z)
        var r = lerp(0.36f, 0.29f, v)
        var g = lerp(0.53f, 0.45f, v)
        var b = lerp(0.22f, 0.17f, v)
        // les = tmavší podklad
        r = lerp(r, 0.17f, forest * 0.8f)
        g = lerp(g, 0.31f, forest * 0.8f)
        b = lerp(b, 0.12f, forest * 0.8f)
        var a = 1f

        when (map) {
            MapType.MOUNTAINS -> {
                val alpine = smoothstep(800f, 1150f, h)
                r = lerp(r, 0.47f, alpine * 0.6f)
                g = lerp(g, 0.50f, alpine * 0.6f)
                b = lerp(b, 0.30f, alpine * 0.6f)
                val rock = max(smoothstep(0.86f, 0.66f, ny), smoothstep(1100f, 1450f, h))
                r = lerp(r, 0.47f + v * 0.05f, rock)
                g = lerp(g, 0.44f + v * 0.04f, rock)
                b = lerp(b, 0.41f, rock)
                val snow = smoothstep(1250f, 1500f, h + v * 180f) * smoothstep(0.45f, 0.7f, ny)
                r = lerp(r, 0.95f, snow)
                g = lerp(g, 0.96f, snow)
                b = lerp(b, 0.99f, snow)
            }
            MapType.COUNTRYSIDE -> {
                val fields = Noise.fbm(x / 2200f, z / 2200f, 2, 77)
                if (forest < 0.25f && ny > 0.94f && h > SEA_LEVEL + 4f && fields > -0.3f &&
                    airportWeight(x, z) <= 0f
                ) a = 0f
            }
            MapType.CITY, MapType.CANYONS, MapType.ISLANDS -> Unit
        }

        // písek u vody, dno pod vodou
        val sand = smoothstep(4f, 0.5f, h - SEA_LEVEL)
        r = lerp(r, 0.68f, sand)
        g = lerp(g, 0.62f, sand)
        b = lerp(b, 0.46f, sand)
        if (sand > 0.5f) a = 1f

        out[o] = r
        out[o + 1] = g
        out[o + 2] = b
        out[o + 3] = a
    }

    // ------------------------------------------------------------------ chunky

    // Long.hashCode kombinuje obě poloviny přes XOR. Bez promíchání by celé
    // úhlopříčky mapy skončily v jediném koši. Liché násobky zachovají jedinečnost
    // obou souřadnic i při přetečení. Ostatní uživatelé key dál čtou původní x a z.
    private fun cacheKey(cx: Int, cz: Int) = key(cx * 73856093, cz * 19349663)

    fun content(cx: Int, cz: Int): ChunkContent {
        val k = cacheKey(cx, cz)
        cache[k]?.let { return it }
        val c = generate(cx, cz)
        return cache.putIfAbsent(k, c) ?: c
    }

    fun hasContent(cx: Int, cz: Int): Boolean = cachedContent(cx, cz) != null

    /** Obsah chunku jen pokud už je spočítaný (nic negeneruje). */
    fun cachedContent(cx: Int, cz: Int): ChunkContent? = cache[cacheKey(cx, cz)]

    private val archCache = ConcurrentHashMap<Long, List<Arch>>()

    /** Skalní oblouky se středem v chunku. Nečekají na jeho krajinu, takže jsou známé i za dohledem. */
    fun arches(cx: Int, cz: Int): List<Arch> {
        if (map != MapType.CANYONS) return emptyList()
        val k = key(cx, cz)
        archCache[k]?.let { return it }
        val a = Canyon.arches(cx, cz)
        return archCache.putIfAbsent(k, a) ?: a
    }

    /** Uvolní data chunků, které jsou dál než [radius] od středu. */
    fun evictFar(centerCx: Int, centerCz: Int, radius: Int) {
        val it = cache.entries.iterator()
        while (it.hasNext()) {
            val c = it.next().value
            if (abs(c.cx - centerCx) > radius || abs(c.cz - centerCz) > radius) it.remove()
        }
        // oblouky zabírají málo a úkoly se na ně ptají dál, než je vidět
        if (archCache.size > 1500) archCache.keys.removeIf { k ->
            abs((k shr 32).toInt() - centerCx) > radius + 12 || abs(k.toInt() - centerCz) > radius + 12
        }
    }

    private fun generate(cx: Int, cz: Int): ChunkContent {
        val b = VERTS + 2 // mřížka s okrajem pro výpočet normál
        val hb = TerrainBuffers.heights(b)
        for (j in 0 until b) {
            val z = (cz * CELLS + j - 1) * CELL
            val axis = valleyAxis(z)
            for (i in 0 until b) {
                val gx = cx * CELLS + i - 1
                hb[j * b + i] = rawHeight(gx * CELL, z, axis)
            }
        }
        val heights = FloatArray(VERTS * VERTS)
        // Je-li celá mřížka pod vodou, stačí hloubky pro lodě a minimapu.
        // Ani hrubý LOD neodkryje dno, protože vybírá podmnožinu vrcholů.
        if (map == MapType.ISLANDS) {
            var sea = true
            for (j in 0 until VERTS) {
                val start = (j + 1) * b + 1
                for (i in 0 until VERTS) if (hb[start + i] >= SEA_LEVEL) {
                    sea = false
                    break
                }
                if (!sea) break
            }
            if (sea) {
                for (j in 0 until VERTS) {
                    val start = (j + 1) * b + 1
                    hb.copyInto(heights, j * VERTS, start, start + VERTS)
                }
                return ChunkContent(cx, cz, heights, FloatArray(0), FloatArray(0),
                    emptyList(), emptyList(), emptyList(), cloudsOf(cx, cz), emptyList())
            }
        }
        val normals = FloatArray(VERTS * VERTS * 3)
        val colors = FloatArray(VERTS * VERTS * 4)
        for (j in 0 until VERTS) {
            for (i in 0 until VERTS) {
                val hc = hb[(j + 1) * b + i + 1]
                val hl = hb[(j + 1) * b + i]
                val hr = hb[(j + 1) * b + i + 2]
                val hd = hb[j * b + i + 1]
                val hu = hb[(j + 2) * b + i + 1]
                var nx = hl - hr
                var ny = 2f * CELL
                var nz = hd - hu
                val len = sqrt(nx * nx + ny * ny + nz * nz)
                nx /= len; ny /= len; nz /= len
                val idx = j * VERTS + i
                heights[idx] = hc
                normals[idx * 3] = nx
                normals[idx * 3 + 1] = ny
                normals[idx * 3 + 2] = nz
                val gx = cx * CELLS + i
                val gz = cz * CELLS + j
                groundColor(gx * CELL, gz * CELL, hc, ny, colors, idx * 4)
            }
        }

        val trees = ArrayList<Tree>()
        val buildings = ArrayList<Box>()
        val houses = ArrayList<House>()
        val clouds = ArrayList<Cloud>()
        if (hasCity) placeCity(cx, cz, heights, buildings, trees, houses)
        if (map != MapType.ISLANDS) placeVillages(cx, cz, hb, houses)
        placeTrees(cx, cz, heights, normals, trees)
        placeClouds(cx, cz, clouds)
        val turbines = ArrayList<Turbine>()
        placeHerdsAndRocks(cx, cz, heights, normals, trees)
        placeTurbines(cx, cz, heights, normals, turbines)
        for (i in buildings.indices) if (destroyedIds.contains(objId(cx, cz, 0, i))) buildings[i].destroyed = true
        for (i in houses.indices) if (destroyedIds.contains(objId(cx, cz, 1, i))) houses[i].destroyed = true
        for (i in trees.indices) if (destroyedIds.contains(objId(cx, cz, 2, i))) trees[i].burnt = true
        return ChunkContent(cx, cz, heights, normals, colors, buildings, trees, houses, clouds, turbines, arches(cx, cz))
    }

    private fun localHeight(heights: FloatArray, cx: Int, cz: Int, x: Float, z: Float): Float {
        val lx = (x - cx * CHUNK) / CELL
        val lz = (z - cz * CHUNK) / CELL
        val i = floor(lx).toInt().coerceIn(0, CELLS - 1)
        val j = floor(lz).toInt().coerceIn(0, CELLS - 1)
        val fx = (lx - i).coerceIn(0f, 1f)
        val fz = (lz - j).coerceIn(0f, 1f)
        return triInterp(
            heights[j * VERTS + i], heights[j * VERTS + i + 1],
            heights[(j + 1) * VERTS + i], heights[(j + 1) * VERTS + i + 1], fx, fz,
        )
    }

    private fun placeTrees(cx: Int, cz: Int, heights: FloatArray, normals: FloatArray, out: MutableList<Tree>) {
        for (j in 0 until TREES_PER_SIDE) {
            for (i in 0 until TREES_PER_SIDE) {
                val gx = cx * TREES_PER_SIDE + i
                val gz = cz * TREES_PER_SIDE + j
                val x = (gx + 0.15f + 0.7f * Noise.hash01(gx, gz, 1)) * TREE_GRID
                val z = (gz + 0.15f + 0.7f * Noise.hash01(gx, gz, 2)) * TREE_GRID
                val chance = Noise.hash01(gx, gz, 3)
                var f = forestMask(x, z) * 0.85f
                if (map == MapType.COUNTRYSIDE && f < 0.05f && airportWeight(x, z) <= 0f &&
                    !(abs(x) < 240f && abs(z) < CORRIDOR_Z)
                ) f = 0.025f
                val desert = map == MapType.CANYONS && f < 0.16f && airportWeight(x, z) <= 0f &&
                    !(abs(x) < 240f && abs(z) < CORRIDOR_Z)
                if (desert) f = 0.16f
                if (chance >= f) continue
                if (map == MapType.MOUNTAINS && abs(z - AlpineRail.Z) < 11f &&
                    x > AlpineRail.WEST - 45f && x < AlpineRail.EAST + 45f) continue
                if (map != MapType.ISLANDS && inVillage(x, z, 18f)) continue
                val h = localHeight(heights, cx, cz, x, z)
                if (h < SEA_LEVEL + 1.5f) continue
                val vi = ((x - cx * CHUNK) / CELL).toInt().coerceIn(0, CELLS)
                val vj = ((z - cz * CHUNK) / CELL).toInt().coerceIn(0, CELLS)
                val ny = normals[(vj * VERTS + vi) * 3 + 1]
                if (ny < 0.72f) continue
                val r2 = Noise.hash01(gx, gz, 4)
                if (map == MapType.MOUNTAINS && h > 1080f + r2 * 120f) continue
                if (map == MapType.ISLANDS && h < 38f + r2 * 18f) {
                    val n = (vj * VERTS + vi) * 3
                    val yaw = atan2(normals[n + 2], normals[n]) + (r2 - 0.5f) * 2.8f
                    val height = 10f + 8f * Noise.hash01(gx, gz, 5)
                    out.add(Tree(x, h - 0.35f, z, height, height * 0.34f, PropKind.PALM,
                        0.86f + 0.26f * Noise.hash01(gx, gz, 6), yaw))
                    continue
                }
                val forestEdge = f in 0.03f..0.3f
                val kind = when {
                    desert -> Canyon.plant(h, r2)
                    map == MapType.ISLANDS -> if (r2 < 0.22f) PropKind.BUSH else PropKind.DECIDUOUS
                    forestEdge && Noise.hash01(gx, gz, 7) < 0.35f -> PropKind.BUSH
                    map == MapType.MOUNTAINS -> if (h < 700f && r2 < 0.12f) PropKind.BIRCH else PropKind.CONIFER
                    map == MapType.COUNTRYSIDE -> when {
                        r2 < 0.28f -> PropKind.CONIFER
                        r2 < 0.48f -> PropKind.BIRCH
                        else -> PropKind.DECIDUOUS
                    }
                    else -> when {
                        r2 < 0.35f -> PropKind.CONIFER
                        r2 < 0.5f -> PropKind.BIRCH
                        else -> PropKind.DECIDUOUS
                    }
                }
                val hr = Noise.hash01(gx, gz, 5)
                val height = when (kind) {
                    // na suché plošině rostou jen nízké jalovce
                    PropKind.CONIFER -> if (desert) 5f + 3f * hr else 12f + 10f * hr
                    PropKind.CACTUS -> 4.5f + 4f * hr
                    PropKind.SAGE -> 1.1f + 1.2f * hr
                    PropKind.SANDSTONE -> 1.5f + 7f * hr * hr
                    PropKind.BIRCH -> 11f + 7f * hr
                    PropKind.BUSH -> 2f + 2f * hr
                    else -> 9f + 7f * hr
                }
                val radius = when (kind) {
                    PropKind.CONIFER -> height * 0.27f
                    PropKind.BIRCH -> height * 0.22f
                    PropKind.BUSH, PropKind.SAGE -> height * 0.8f
                    PropKind.CACTUS -> 0.8f + height * 0.11f
                    PropKind.SANDSTONE -> height * 1.1f
                    else -> height * 0.36f
                }
                out.add(Tree(x, h - 0.5f, z, height, radius, kind, 0.8f + 0.4f * Noise.hash01(gx, gz, 6)))
            }
        }
    }

    /** Projde městské bloky chunku (patří mu ty, jejichž roh leží uvnitř něj). */
    private inline fun forBlocks(cx: Int, cz: Int, action: (Int, Int) -> Unit) {
        val x0 = cx * CHUNK
        val z0 = cz * CHUNK
        val bxStart = ceil((x0 - CITY_X) / BLOCK).toInt()
        var bz = ceil((z0 - CITY_Z) / BLOCK).toInt()
        while (CITY_Z + bz * BLOCK < z0 + CHUNK) {
            var bx = bxStart
            while (CITY_X + bx * BLOCK < x0 + CHUNK) {
                action(bx, bz)
                bx++
            }
            bz++
        }
    }

    /** Stojící budovy chunku vyšší než [minHeight] – pro vzdálený výhled, kde se obsah chunku nepočítá. */
    internal fun towersOf(cx: Int, cz: Int, minHeight: Float): List<Box> {
        if (!hasCity) return emptyList()
        val all = ArrayList<Box>()
        forBlocks(cx, cz) { bx, bz -> placeBlock(bx, bz, all) }
        // pořadí budov je stejné jako v obsahu chunku, takže sedí i čísla těch zničených
        return all.filterIndexed { i, b -> b.maxY - CITY_HEIGHT >= minHeight && !destroyedIds.contains(objId(cx, cz, 0, i)) }
    }

    /** Mraky, které patří chunku. */
    internal fun cloudsOf(cx: Int, cz: Int): List<Cloud> = ArrayList<Cloud>().also { placeClouds(cx, cz, it) }

    private fun placeCity(
        cx: Int, cz: Int, heights: FloatArray,
        buildings: MutableList<Box>, trees: MutableList<Tree>, houses: MutableList<House>,
    ) {
        forBlocks(cx, cz) { bx, bz -> placeBlock(bx, bz, buildings, trees, houses) }
    }

    private val facadePalette = arrayOf(
        floatArrayOf(0.78f, 0.77f, 0.73f),
        floatArrayOf(0.84f, 0.78f, 0.64f),
        floatArrayOf(0.64f, 0.38f, 0.30f),
        floatArrayOf(0.90f, 0.90f, 0.88f),
        floatArrayOf(0.62f, 0.64f, 0.66f),
        floatArrayOf(0.86f, 0.70f, 0.52f),
    )
    private val glassPalette = arrayOf(
        floatArrayOf(0.42f, 0.58f, 0.70f),
        floatArrayOf(0.30f, 0.38f, 0.46f),
        floatArrayOf(0.55f, 0.66f, 0.72f),
        floatArrayOf(0.36f, 0.50f, 0.52f),
    )

    /** Vzdálené panorama potřebuje jen budovy. Při stavbě chunku doplníme i parky a předměstí. */
    internal fun placeBlock(
        bx: Int, bz: Int, buildings: MutableList<Box>,
        trees: MutableList<Tree>? = null, houses: MutableList<House>? = null,
    ) {
        val minX = CITY_X + bx * BLOCK + ROAD + 4f
        val minZ = CITY_Z + bz * BLOCK + ROAD + 4f
        val inner = BLOCK - ROAD - 8f
        val centerX = minX + inner / 2f
        val centerZ = minZ + inner / 2f
        val dc = distToCity(centerX, centerZ)
        if (dc > CITY_ROAD_RADIUS - 90f) return
        if (abs(centerX - riverX(centerZ)) < 210f) return
        if (airportWeight(centerX, centerZ) > 0f) return
        if (dc > CITY_RADIUS - 120f) {
            // předměstí: rodinné domky na menších parcelách
            if (houses == null) return
            for (j in 0 until 3) for (i in 0 until 3) {
                if (i == 1 && j == 1) continue
                val hx = bx * 3 + i
                val hz = bz * 3 + j
                if (Noise.hash01(hx, hz, 40) < 0.18f) continue
                val px = minX + 20f + i * 40f + (Noise.hash01(hx, hz, 41) - 0.5f) * 6f
                val pz = minZ + 20f + j * 40f + (Noise.hash01(hx, hz, 42) - 0.5f) * 6f
                houses.add(makeHouse(px, CITY_HEIGHT, pz, Noise.hash01(hx, hz, 43), Noise.hash01(hx, hz, 44), Noise.hash01(hx, hz, 45) < 0.5f))
            }
            return
        }

        // park
        if (Noise.hash01(bx, bz, 7) < 0.07f) {
            if (trees == null) return
            for (j in 0 until 4) for (i in 0 until 4) {
                val tx = minX + 15f + i * 30f + (Noise.hash01(bx * 4 + i, bz * 4 + j, 8) - 0.5f) * 10f
                val tz = minZ + 15f + j * 30f + (Noise.hash01(bx * 4 + i, bz * 4 + j, 9) - 0.5f) * 10f
                val th = 8f + 6f * Noise.hash01(bx * 4 + i, bz * 4 + j, 10)
                trees.add(Tree(tx, CITY_HEIGHT - 0.5f, tz, th, th * 0.38f, PropKind.DECIDUOUS, 0.9f))
            }
            return
        }

        placeTowers(bx, bz, minX, minZ, inner, 1f - dc / CITY_RADIUS, buildings)
    }

    private fun placeTowers(
        bx: Int, bz: Int, minX: Float, minZ: Float, inner: Float, t: Float, buildings: MutableList<Box>,
    ) {
        val ground = CITY_HEIGHT
        val scale = t.pow(2.2f) * 240f
        val single = t > 0.55f && Noise.hash01(bx, bz, 11) < 0.4f
        val n = if (single) 1 else 2
        val lot = inner / n
        for (j in 0 until n) for (i in 0 until n) {
            val sx = bx * 2 + i
            val sz = bz * 2 + j
            val r1 = Noise.hash01(sx, sz, 12)
            val r2 = Noise.hash01(sx, sz, 13)
            val r3 = Noise.hash01(sx, sz, 14)
            val r4 = Noise.hash01(sx, sz, 15)
            val mx = 3f + 8f * r1
            val mz = 3f + 8f * r2
            val lx0 = minX + i * lot + mx
            val lz0 = minZ + j * lot + mz
            val lx1 = minX + (i + 1) * lot - mx
            val lz1 = minZ + (j + 1) * lot - mz
            val tall = scale * (0.3f + 0.7f * r3)
            val height = 8f + 16f * r4 + tall
            val color = if (height > 70f) glassPalette[(r1 * glassPalette.size).toInt().coerceAtMost(glassPalette.size - 1)]
            else facadePalette[(r2 * facadePalette.size).toInt().coerceAtMost(facadePalette.size - 1)]
            // Jen velké rovné střechy bez nástavby. Podklad má stejnou výšku jako kolize.
            val pad = single && height >= 115f && r3 >= .55f && (bx and 1) != 0 && (bz and 1) == 0
            buildings.add(Box(lx0, ground - 2f, lz0, lx1, ground + height, lz1,
                color[0], color[1], color[2], true, helipad = pad))
            if (height > 60f && r3 < 0.55f) {
                val insetX = (lx1 - lx0) * (0.15f + 0.1f * r1)
                val insetZ = (lz1 - lz0) * (0.15f + 0.1f * r2)
                val topH = height * (0.18f + 0.15f * r4)
                buildings.add(
                    Box(
                        lx0 + insetX, ground + height, lz0 + insetZ,
                        lx1 - insetX, ground + height + topH, lz1 - insetZ,
                        color[0] * 0.95f, color[1] * 0.95f, color[2] * 0.95f, true,
                    )
                )
            }
        }
    }

    // ------------------------------------------------------------------ vesnice

    internal class Village(val x: Float, val z: Float, val radius: Float, val vx: Int, val vz: Int, val alongX: Boolean) {
        fun contains(px: Float, pz: Float, margin: Float): Boolean {
            val dx = px - x
            val dz = pz - z
            val r = radius + margin
            return dx * dx + dz * dz < r * r
        }
    }

    private val noVillage = Any()
    private val villageCache = ConcurrentHashMap<Long, Any>()

    internal fun villageInCell(vx: Int, vz: Int): Village? {
        val k = key(vx, vz)
        val cached = villageCache[k]
        if (cached != null) return cached as? Village
        val v = computeVillage(vx, vz)
        villageCache[k] = v ?: noVillage
        return v
    }

    private fun computeVillage(vx: Int, vz: Int): Village? {
        val chance = when (map) {
            MapType.COUNTRYSIDE -> 0.6f
            MapType.CITY -> 0.4f
            MapType.MOUNTAINS -> 0.4f
            MapType.CANYONS -> 0.35f
            MapType.ISLANDS -> return null
        }
        if (Noise.hash01(vx, vz, 201) >= chance) return null
        val x = (vx + 0.25f + 0.5f * Noise.hash01(vx, vz, 202)) * VILLAGE_CELL
        val z = (vz + 0.25f + 0.5f * Noise.hash01(vx, vz, 203)) * VILLAGE_CELL
        val radius = 150f + 130f * Noise.hash01(vx, vz, 204)
        if (airportWeight(x, z) > 0f) return null
        if (abs(x) < 400f + radius && abs(z) < CORRIDOR_Z) return null
        if (map == MapType.CITY && distToCity(x, z) < CITY_ROAD_RADIUS + 600f + radius) return null
        if (map == MapType.CITY && abs(x - riverX(z)) < 250f + radius) return null
        val h = rawHeight(x, z)
        if (h < SEA_LEVEL + 4f) return null
        if (map == MapType.MOUNTAINS && h > 750f) return null
        // v poušti stojí osady jen na plošině a dál od jejího okraje
        if (map == MapType.CANYONS) {
            if (h < 300f) return null
            for (k in 0 until 8) {
                val a = k * 0.7854f
                if (abs(rawHeight(x + cos(a) * (radius + 60f), z + sin(a) * (radius + 60f)) - h) > 30f) return null
            }
        }
        val slope = abs(rawHeight(x + 80f, z) - rawHeight(x - 80f, z)) + abs(rawHeight(x, z + 80f) - rawHeight(x, z - 80f))
        if (slope > 45f) return null
        return Village(x, z, radius, vx, vz, Noise.hash01(vx, vz, 205) < 0.5f)
    }

    /** Leží bod uvnitř některé vesnice (plus okraj)? */
    fun inVillage(x: Float, z: Float, margin: Float): Boolean {
        val v = villageInCell(floor(x / VILLAGE_CELL).toInt(), floor(z / VILLAGE_CELL).toInt()) ?: return false
        return v.contains(x, z, margin)
    }

    private val wallPalette = arrayOf(
        floatArrayOf(0.95f, 0.94f, 0.90f),
        floatArrayOf(0.93f, 0.86f, 0.68f),
        floatArrayOf(0.94f, 0.80f, 0.70f),
        floatArrayOf(0.86f, 0.88f, 0.84f),
        floatArrayOf(0.97f, 0.91f, 0.78f),
    )
    /** Hliněné omítky osad v kaňonech. */
    private val adobePalette = arrayOf(
        floatArrayOf(0.84f, 0.62f, 0.44f),
        floatArrayOf(0.90f, 0.74f, 0.56f),
        floatArrayOf(0.77f, 0.53f, 0.38f),
        floatArrayOf(0.93f, 0.85f, 0.72f),
    )
    private val roofPalette = arrayOf(
        floatArrayOf(0.66f, 0.24f, 0.16f),
        floatArrayOf(0.58f, 0.20f, 0.14f),
        floatArrayOf(0.42f, 0.27f, 0.20f),
        floatArrayOf(0.30f, 0.31f, 0.34f),
    )

    private fun makeHouse(x: Float, y: Float, z: Float, r1: Float, r2: Float, ridgeAlongX: Boolean): House {
        val walls = if (map == MapType.CANYONS) adobePalette else wallPalette
        val wall = walls[(r1 * walls.size).toInt().coerceAtMost(walls.size - 1)]
        val roof = roofPalette[(r2 * roofPalette.size).toInt().coerceAtMost(roofPalette.size - 1)]
        val long = 5f + 2.5f * r2
        val short = 3.8f + 1.4f * r1
        return House(
            x, y, z,
            if (ridgeAlongX) long else short, if (ridgeAlongX) short else long,
            4.8f + 2.5f * r1 * r2, 3.2f + 1.5f * r1,
            ridgeAlongX,
            wall[0], wall[1], wall[2], roof[0], roof[1], roof[2],
        )
    }

    private fun placeVillages(cx: Int, cz: Int, hb: FloatArray, out: MutableList<House>) {
        val x0 = cx * CHUNK
        val z0 = cz * CHUNK
        val vx0 = floor((x0 - 400f) / VILLAGE_CELL).toInt()
        val vx1 = floor((x0 + CHUNK + 400f) / VILLAGE_CELL).toInt()
        val vz0 = floor((z0 - 400f) / VILLAGE_CELL).toInt()
        val vz1 = floor((z0 + CHUNK + 400f) / VILLAGE_CELL).toInt()
        for (vz in vz0..vz1) for (vx in vx0..vx1) {
            val v = villageInCell(vx, vz) ?: continue
            if (v.x + v.radius + 30f < x0 || v.x - v.radius - 30f > x0 + CHUNK) continue
            if (v.z + v.radius + 30f < z0 || v.z - v.radius - 30f > z0 + CHUNK) continue
            villageHouses(v, cx, cz, hb, out)
        }
    }

    private fun villageHouses(v: Village, cx: Int, cz: Int, hb: FloatArray, out: MutableList<House>) {
        val x0 = cx * CHUNK
        val z0 = cz * CHUNK
        fun owns(x: Float, z: Float) = x >= x0 && x < x0 + CHUNK && z >= z0 && z < z0 + CHUNK

        // Chunk ještě není v cache. Využijeme mřížku včetně okraje pro normály,
        // zlomky počítáme ve světových souřadnicích stejně jako groundHeight.
        fun sample(x: Float, z: Float): Float {
            val gx = floor(x / CELL)
            val gz = floor(z / CELL)
            val i = gx.toInt() - cx * CELLS
            val j = gz.toInt() - cz * CELLS
            if (i !in -1..CELLS || j !in -1..CELLS) return groundHeight(x, z)
            val stride = VERTS + 2
            val k = (j + 1) * stride + i + 1
            return triInterp(hb[k], hb[k + 1], hb[k + stride], hb[k + stride + 1], x / CELL - gx, z / CELL - gz)
        }
        fun groundBase(x: Float, z: Float, r: Float): Float =
            min(min(sample(x - r, z - r), sample(x + r, z - r)), min(sample(x - r, z + r), sample(x + r, z + r)))

        val spacing = 24f
        val n = (v.radius / spacing).toInt()
        var idx = 0
        for (street in 0..1) {
            val len = if (street == 0) n else n / 2 + 1
            val streetAlongX = v.alongX != (street == 1)
            for (k in -len..len) {
                if (k == 0) continue
                for (side in -1..1 step 2) {
                    idx++
                    val sx = v.vx * 1009 + idx
                    val sz = v.vz * 917 + street
                    if (Noise.hash01(sx, sz, 210) < 0.2f) continue
                    val along = k * spacing + (Noise.hash01(sx, sz, 211) - 0.5f) * 6f
                    val off = side * (13f + Noise.hash01(sx, sz, 212) * 6f)
                    val hx = if (streetAlongX) v.x + along else v.x + off
                    val hz = if (streetAlongX) v.z + off else v.z + along
                    if (!owns(hx, hz)) continue
                    val base = groundBase(hx, hz, 6f)
                    if (base < SEA_LEVEL + 1f) continue
                    val ridgeAlongX = if (Noise.hash01(sx, sz, 213) < 0.65f) streetAlongX else !streetAlongX
                    out.add(makeHouse(hx, base, hz, Noise.hash01(sx, sz, 214), Noise.hash01(sx, sz, 215), ridgeAlongX))
                }
            }
        }
        // Věž může být v sousedním chunku, ale má společný základ s kostelem.
        val chx = v.x + 24f
        val chz = v.z + 26f
        val church = owns(chx, chz)
        val tower = owns(chx, chz + 15f)
        if (!church && !tower) return
        val cb = groundBase(chx, chz, 12f)
        if (cb > SEA_LEVEL + 1f) {
            if (church) out.add(House(chx, cb, chz, 6.5f, 12f, 10f, 6.5f, false, 0.96f, 0.95f, 0.9f, 0.32f, 0.33f, 0.36f))
            if (tower) out.add(House(chx, cb, chz + 15f, 3.2f, 3.2f, 22f, 10f, true, 0.96f, 0.95f, 0.9f, 0.20f, 0.42f, 0.36f))
        }
    }

    // ------------------------------------------------------------------ zvířata, balvany, elektrárny

    private fun placeHerdsAndRocks(cx: Int, cz: Int, heights: FloatArray, normals: FloatArray, out: MutableList<Tree>) {
        val x0 = cx * CHUNK
        val z0 = cz * CHUNK
        // balvany v horách
        if (map == MapType.MOUNTAINS) {
            for (k in 0 until 24) {
                val x = x0 + Noise.hash01(cx * 64 + k, cz, 401) * CHUNK
                val z = z0 + Noise.hash01(cx, cz * 64 + k, 402) * CHUNK
                val h = localHeight(heights, cx, cz, x, z)
                if (h < 500f || airportWeight(x, z) > 0f) continue
                val s = 2.5f + 6f * Noise.hash01(cx * 64 + k, cz * 64 + k, 403)
                out.add(Tree(x, h - s * 0.3f, z, s, s * 1.2f, PropKind.ROCK, 0.85f + 0.3f * Noise.hash01(k, cx + cz, 404)))
            }
        }
        // stádo krav nebo ovcí na louce
        if (map == MapType.CITY && distToCity(x0, z0) < CITY_ROAD_RADIUS + 1500f) return
        val herdChance = when (map) {
            MapType.COUNTRYSIDE -> 0.4f
            MapType.MOUNTAINS -> 0.25f
            MapType.CITY -> 0.2f
            MapType.CANYONS -> 0.12f
            MapType.ISLANDS -> return
        }
        if (Noise.hash01(cx, cz, 410) >= herdChance) return
        val hx = x0 + (0.2f + 0.6f * Noise.hash01(cx, cz, 411)) * CHUNK
        val hz = z0 + (0.2f + 0.6f * Noise.hash01(cx, cz, 412)) * CHUNK
        val hh = localHeight(heights, cx, cz, hx, hz)
        if (hh < SEA_LEVEL + 3f || forestMask(hx, hz) > 0.1f || inVillage(hx, hz, 40f) || airportWeight(hx, hz) > 0f) return
        if (map == MapType.MOUNTAINS && hh > 1100f) return
        val sheep = map == MapType.MOUNTAINS || Noise.hash01(cx, cz, 413) < 0.35f
        val n = if (sheep) 8 + (Noise.hash01(cx, cz, 414) * 8f).toInt() else 5 + (Noise.hash01(cx, cz, 414) * 6f).toInt()
        for (k in 0 until n) {
            val ax = hx + (Noise.hash01(cx * 31 + k, cz, 415) - 0.5f) * 70f
            val az = hz + (Noise.hash01(cx, cz * 31 + k, 416) - 0.5f) * 70f
            val ah = localHeight(heights, cx, cz, ax.coerceIn(x0, x0 + CHUNK - 0.1f), az.coerceIn(z0, z0 + CHUNK - 0.1f))
            if (ah < SEA_LEVEL + 1f) continue
            val shade = Noise.hash01(cx * 31 + k, cz * 31 + k, 417)
            out.add(
                Tree(
                    ax, ah, az, if (sheep) 1.1f else 1.6f, 1f,
                    if (sheep) PropKind.SHEEP else PropKind.COW, shade,
                    yaw = Noise.hash01(k, cx * 7 + cz, 418) * 6.283f,
                )
            )
        }
    }

    private val windy = map == MapType.COUNTRYSIDE || map == MapType.CITY

    /** Větrné elektrárny mají na mapě mřížku po půl chunku, v každém políčku smí stát nejvýš jedna. */
    private fun turbineX(gx: Int, gz: Int): Float = (gx + 0.3f + 0.4f * Noise.hash01(gx, gz, 420)) * (CHUNK / 2f)
    private fun turbineZ(gx: Int, gz: Int): Float = (gz + 0.3f + 0.4f * Noise.hash01(gx, gz, 421)) * (CHUNK / 2f)

    /** Leží místo ve větrném parku? Jestli tam věž opravdu stojí, rozhodne ještě les, vesnice a sklon. */
    private fun windFarm(x: Float, z: Float): Boolean =
        !(abs(x) < 2500f && abs(z) < 4500f) &&
            !(map == MapType.CITY && distToCity(x, z) < CITY_ROAD_RADIUS + 1200f) &&
            Noise.fbm(x / 4000f, z / 4000f, 2, 422) >= 0.28f

    private fun placeTurbines(cx: Int, cz: Int, heights: FloatArray, normals: FloatArray, out: MutableList<Turbine>) {
        if (!windy) return
        val x0 = cx * CHUNK
        val z0 = cz * CHUNK
        for (j in 0 until 2) for (i in 0 until 2) {
            val gx = cx * 2 + i
            val gz = cz * 2 + j
            val x = turbineX(gx, gz)
            val z = turbineZ(gx, gz)
            if (!windFarm(x, z)) continue
            if (forestMask(x, z) > 0.05f || inVillage(x, z, 150f)) continue
            val h = localHeight(heights, cx, cz, x, z)
            if (h < SEA_LEVEL + 5f) continue
            val vi = ((x - x0) / CELL).toInt().coerceIn(0, CELLS)
            val vj = ((z - z0) / CELL).toInt().coerceIn(0, CELLS)
            if (normals[(vj * VERTS + vi) * 3 + 1] < 0.9f) continue
            out.add(Turbine(x, h - 1f, z, 72f, 34f, Noise.hash01(gx, gz, 423) * 6.283f))
        }
    }

    // ------------------------------------------------------------------ mraky

    private fun placeClouds(cx: Int, cz: Int, out: MutableList<Cloud>) {
        for (k in 0 until 2) {
            if (Noise.hash01(cx, cz, 301 + k) > (if (k == 0) 0.4f else 0.12f)) continue
            val ccx = (cx + 0.15f + 0.7f * Noise.hash01(cx, cz, 311 + k)) * CHUNK
            val ccz = (cz + 0.15f + 0.7f * Noise.hash01(cx, cz, 313 + k)) * CHUNK
            val hb = Noise.hash01(cx, cz, 315 + k)
            val base = when (map) {
                MapType.MOUNTAINS -> 2300f + 500f * hb
                MapType.CANYONS -> 1500f + 450f * hb
                else -> 1050f + 450f * hb
            }
            val puffs = 4 + (Noise.hash01(cx, cz, 317 + k) * 5f).toInt()
            // Jedna vysoká kupa s nižšími laloky po obvodu. Počet částí je pro oba LOD stejný.
            val start = Noise.hash01(cx, cz, 327 + k) * 6.283185f
            val spread = 6.283185f / (puffs - 1)
            for (p in 0 until puffs) {
                val hx = cx * 31 + p
                val hz = cz * 17 + k
                val angle = start + (p + 0.42f * Noise.hash01(hx, hz, 321)) * spread
                val d = if (p == 0) 0f else 48f + 39f * Noise.hash01(hx, hz, 322)
                val size = Noise.hash01(hx, hz, 323)
                val r = if (p == 0) 62f + 23f * size else 35f + 29f * size
                val ratio = when {
                    p == 0 -> 0.73f
                    p % 3 == 1 -> 0.72f
                    else -> 0.48f
                } + 0.25f * Noise.hash01(hx, hz, 324)
                val ry = r * ratio
                val floorY = base - 6f + 17f * Noise.hash01(hx, hz, 326)
                out.add(Cloud(ccx + cos(angle) * d, floorY + 0.37f * ry, ccz + sin(angle) * d,
                    r, ry, 0.92f + 0.08f * Noise.hash01(hx, hz, 325)))
            }
        }
    }

    // ------------------------------------------------------------------ kolize

    /** Letištní budovy vedle dráhy (hangáry, věž, terminál). */
    val airportBoxes: List<Box> = run {
        val g = airportHeight
        listOf(
            Box(-135f, g - 1f, 380f, -80f, g + 11f, 430f, 0.62f, 0.64f, 0.66f, false),
            Box(-135f, g - 1f, 445f, -80f, g + 11f, 495f, 0.62f, 0.64f, 0.66f, false),
            Box(-150f, g - 1f, 90f, -95f, g + 9f, 190f, 0.86f, 0.84f, 0.80f, true),
            Box(-112f, g - 1f, 230f, -102f, g + 24f, 240f, 0.88f, 0.88f, 0.86f, false),
            Box(-114f, g + 24f, 228f, -100f, g + 29f, 242f, 0.30f, 0.42f, 0.52f, false),
            Box(-116f, g + 29f, 226f, -98f, g + 30f, 244f, 0.75f, 0.2f, 0.18f, false),
        )
    }

    /** Letadla odstavená vedle hangárů (přídí k dráze). */
    val parkedAircraft: List<ParkedAircraft> = listOf(
        ParkedAircraft(AircraftType.AIRLINER, -125f, 720f, -1.5708f),
        ParkedAircraft(AircraftType.FIGHTER, -95f, 575f, -1.5708f),
        ParkedAircraft(AircraftType.BOMBER, -150f, 860f, -1.5708f),
        ParkedAircraft(AircraftType.HELICOPTER, -75f, 135f, -1.5708f),
    )

    /** Obrysy odstavených letadel: trup s křídly (nebo rotorem) a zvlášť ocas. */
    private val parkedBoxes: List<List<Box>> = parkedAircraft.map { p ->
        // příď míří do +X, délka leží podél X; dopředu a dozadu od středu, půl šířky, výška (m)
        fun part(front: Float, back: Float, half: Float, h: Float) =
            Box(p.x - back, airportHeight, p.z - half, p.x + front, airportHeight + h, p.z + half, 0f, 0f, 0f, false)
        when (p.type) {
            AircraftType.AIRLINER -> listOf(part(19.6f, 20.2f, 17.9f, 6f), part(-12.9f, 20.7f, 0.4f, 12.8f))
            AircraftType.BOMBER -> listOf(part(11.6f, 12.5f, 16.3f, 5.7f), part(-7.7f, 12.5f, 0.4f, 8.9f))
            AircraftType.FIGHTER -> listOf(part(8f, 7.9f, 5.1f, 4f), part(-4.4f, 6.8f, 1.9f, 5.8f))
            else -> listOf(part(5.5f, 5.5f, 5.5f, 4f), part(-5.5f, 9.4f, 1.6f, 3.4f), part(-5.5f, 9.4f, 0.4f, 4.9f))
        }
    }

    /**
     * Smí pomocné dotazy (hledání místa pro cíle, střely, výbuchy) dopočítat chybějící
     * chunk? Hra to vypíná – generování na GL vlákně by zasekávalo obraz. Testy mají
     * k dispozici celý svět.
     */
    @Volatile var generateForQueries = true

    /** Vrátí druh překážky, do které koule (x,y,z,r) narazila, jinak null. */
    fun hitObstacle(x: Float, y: Float, z: Float, r: Float): ObstacleKind? = obstacle(x, y, z, r, true, null)

    internal fun hitAircraft(x: Float, y: Float, z: Float, r: Float, sweep: TurbineRotor.Sweep?) =
        obstacle(x, y, z, r, true, null, sweep, wheels = true)

    /**
     * Jako [hitObstacle] pro pomocné dotazy: když nesmí generovat ([generateForQueries])
     * a okolí ještě není spočítané, vrátí [ifUnknown] (např. BUILDING = místo zamítnout).
     */
    fun hitObstacleCached(x: Float, y: Float, z: Float, r: Float, ifUnknown: ObstacleKind?): ObstacleKind? =
        obstacle(x, y, z, r, generateForQueries, ifUnknown)

    /** Rezerva nad terénem tam, kde krajina ještě není spočítaná: stromy a domky, ve vesnici věž kostela. */
    fun reserveBeyond(x: Float, z: Float): Float = when {
        inVillage(x, z, 40f) -> 38f
        // v kaňonech rostou stromy jen podél řeky, jinde jsou nejvýš kaktusy a balvany
        map == MapType.CANYONS && (forestMask(x, z) < 0.15f || isWater(x, z)) -> 12f
        else -> 25f
    }

    /**
     * Zasahuje koule do něčeho vysokého, i když krajina v tom místě ještě není spočítaná? Skalní oblouky
     * a městské budovy se znají přesně, větrníku se vyhne obloukem. Nižší věci hlídá [reserveBeyond].
     */
    fun towerBeyond(x: Float, y: Float, z: Float, r: Float): Boolean {
        if (obstacle(x, y, z, r, false, null) != null) return true
        if (hasCity && distToCity(x, z) < CITY_RADIUS + r) {
            for (cz in chunkOf(z - BLOCK - r)..chunkOf(z + r)) for (cx in chunkOf(x - BLOCK - r)..chunkOf(x + r)) {
                if (hasContent(cx, cz)) continue
                for (b in towersOf(cx, cz, 0f)) {
                    if (x + r > b.minX && x - r < b.maxX && z + r > b.minZ && z - r < b.maxZ && y - r < b.top) return true
                }
            }
        }
        if (windy) {
            val reach = r + 45f
            val cell = CHUNK / 2f
            for (gz in floor((z - reach) / cell).toInt()..floor((z + reach) / cell).toInt()) {
                for (gx in floor((x - reach) / cell).toInt()..floor((x + reach) / cell).toInt()) {
                    val tx = turbineX(gx, gz)
                    val tz = turbineZ(gx, gz)
                    if (abs(tx - x) < reach && abs(tz - z) < reach && windFarm(tx, tz) && y - r < groundHeight(tx, tz) + 115f) return true
                }
            }
        }
        return false
    }

    private fun obstacle(
        x: Float, y: Float, z: Float, r: Float, generate: Boolean, ifUnknown: ObstacleKind?,
        sweep: TurbineRotor.Sweep? = null, wheels: Boolean = false,
    ): ObstacleKind? {
        if (map == MapType.ISLANDS && Carrier.hit(x, y, z, r, wheels)) return ObstacleKind.CARRIER
        if (light?.hit(x, y, z, r) == true) return ObstacleKind.BUILDING
        if (map == MapType.MOUNTAINS && AlpineRail.hit(x, y, z, r)) return ObstacleKind.BRIDGE
        if (map == MapType.MOUNTAINS && Cableway.hit(x, y, z, r)) return ObstacleKind.CABLE
        if (hasCity && y - r <= RiverBridge.TOWER_TOP) {
            for (i in RiverBridge.all.indices) {
                if (RiverBridge.all[i].hit(x, y, z, r)) return ObstacleKind.BRIDGE
            }
        }
        // Nad nejvyššími možnými překážkami nemá smysl hledat.
        if (y - r > groundHeight(x, z) + 400f) return null
        if (abs(x) < 400f && abs(z) < 1300f) {
            for (bld in airportBoxes) {
                if (x + r > bld.minX && x - r < bld.maxX && y + r > bld.minY && y - r < bld.top &&
                    z + r > bld.minZ && z - r < bld.maxZ
                ) return ObstacleKind.BUILDING
            }
            for (i in parkedBoxes.indices) {
                if (parkedDestroyed[i]) continue
                for (bld in parkedBoxes[i]) {
                    if (x + r > bld.minX && x - r < bld.maxX && y + r > bld.minY && y - r < bld.top &&
                        z + r > bld.minZ && z - r < bld.maxZ
                    ) return ObstacleKind.BUILDING
                }
            }
        }
        val cxa = chunkOf(x - BLOCK - 10f)
        val cxb = chunkOf(x + 25f)
        val cza = chunkOf(z - BLOCK - 10f)
        val czb = chunkOf(z + 25f)
        for (cz in cza..czb) for (cx in cxa..cxb) {
            val c = if (generate) content(cx, cz) else cachedContent(cx, cz)
            if (c == null) {
                if (ifUnknown != null) return ifUnknown
                continue
            }
            // Při výletu nad špičky musí dron ještě dokončit průlet rotorem.
            if (y - r >= c.obstacleTop && (sweep == null || c.turbines.isEmpty())) continue
            for (bld in c.buildings) {
                if (x + r > bld.minX && x - r < bld.maxX && y + r > bld.minY && y - r < bld.top &&
                    z + r > bld.minZ && z - r < bld.maxZ
                ) return ObstacleKind.BUILDING
            }
            for (h in c.houses) {
                if (abs(x - h.x) < h.halfW + r && abs(z - h.z) < h.halfD + r &&
                    y - r < h.top && y + r > h.y - 1f
                ) return ObstacleKind.BUILDING
            }
            for (tb in c.turbines) {
                if (sweep != null) {
                    if (sweep.hit(tb)) return ObstacleKind.TURBINE
                    continue
                }
                if (abs(x - tb.x) < 3f + r && abs(z - tb.z) < 3f + r && y - r < tb.y + tb.hubHeight) return ObstacleKind.TURBINE
                val dy = y - (tb.y + tb.hubHeight)
                val dx = x - tb.x
                val dz = z - tb.z
                val rr = tb.rotorRadius * 0.85f + r
                // rotor stojí kolmo na vítr (osa podél TURBINE_DIR)
                val along = dx * TURBINE_DIR_X + dz * TURBINE_DIR_Z
                val side = -dx * TURBINE_DIR_Z + dz * TURBINE_DIR_X
                if (abs(along) < 4f + r && side * side + dy * dy < rr * rr) return ObstacleKind.TURBINE
            }
            for (t in c.trees) {
                if (!t.kind.collides) continue
                if (t.kind == PropKind.PALM) {
                    if (IslandPalms.hit(t, x, y, z, r)) return ObstacleKind.TREE
                    continue
                }
                val tr = t.radius * 0.7f + r
                if (abs(x - t.x) < tr && abs(z - t.z) < tr && y - r < t.y + t.height && y + r > t.y) {
                    return if (t.kind.stone) ObstacleKind.ROCK else if (t.kind == PropKind.CACTUS) ObstacleKind.CACTUS else ObstacleKind.TREE
                }
            }
        }
        if (map == MapType.CANYONS) {
            // oblouk sahá daleko za chunk, ve kterém má střed
            for (cz in chunkOf(z - 150f)..chunkOf(z + 150f)) for (cx in chunkOf(x - 150f)..chunkOf(x + 150f)) {
                for (a in arches(cx, cz)) if (a.hit(x, y, z, r)) return ObstacleKind.ROCK
            }
        }
        return null
    }

    // ------------------------------------------------------------------ ničení

    private val destroyedIds: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    /** Zničená odstavená letadla (stejné pořadí jako [parkedAircraft]). */
    val parkedDestroyed = BooleanArray(4)

    private fun objId(cx: Int, cz: Int, kind: Int, idx: Int): Long =
        ((cx.toLong() and 0xFFFFFL) shl 44) or ((cz.toLong() and 0xFFFFFL) shl 24) or
            (kind.toLong() shl 20) or (idx.toLong() and 0xFFFFFL)

    private fun distToBox(x: Float, y: Float, z: Float, b: Box): Float {
        val dx = max(max(b.minX - x, 0f), x - b.maxX)
        val dy = max(max(b.minY - y, 0f), y - b.top)
        val dz = max(max(b.minZ - z, 0f), z - b.maxZ)
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    /**
     * Výbuch v bodě (x,y,z): budovy a domky v dosahu se zřítí, stromy ohoří,
     * odstavená letadla shoří. Zničení si svět pamatuje i po odletu.
     */
    fun damage(x: Float, y: Float, z: Float, radius: Float): DamageReport {
        val chunks = ArrayList<Long>()
        val fires = ArrayList<FloatArray>()
        val cxa = chunkOf(x - radius - BLOCK - 10f)
        val cxb = chunkOf(x + radius + 25f)
        val cza = chunkOf(z - radius - BLOCK - 10f)
        val czb = chunkOf(z + radius + 25f)
        for (cz in cza..czb) for (cx in cxa..cxb) {
            // ve hře se nespočítané (a tedy ani nevykreslené) okolí nedopočítává
            val c = (if (generateForQueries) content(cx, cz) else cachedContent(cx, cz)) ?: continue
            var changed = false
            c.buildings.forEachIndexed { i, b ->
                if (!b.destroyed && distToBox(x, y, z, b) < radius) {
                    b.destroyed = true
                    destroyedIds.add(objId(cx, cz, 0, i))
                    fires.add(floatArrayOf((b.minX + b.maxX) / 2f, b.top, (b.minZ + b.maxZ) / 2f, (b.maxX - b.minX) * 0.25f))
                    changed = true
                }
            }
            c.houses.forEachIndexed { i, h ->
                val dx = max(abs(x - h.x) - h.halfW, 0f)
                val dz = max(abs(z - h.z) - h.halfD, 0f)
                val dy = max(max(h.y - y, 0f), y - h.top)
                if (!h.destroyed && sqrt(dx * dx + dy * dy + dz * dz) < radius) {
                    h.destroyed = true
                    destroyedIds.add(objId(cx, cz, 1, i))
                    fires.add(floatArrayOf(h.x, h.top, h.z, 3f))
                    changed = true
                }
            }
            val treeR = radius * 1.4f
            c.trees.forEachIndexed { i, t ->
                if (t.burnt || t.kind.stone) return@forEachIndexed
                val dx = t.x - x
                val dz = t.z - z
                val dy = max(t.y - y, y - (t.y + t.height)).coerceAtLeast(0f)
                if (dx * dx + dz * dz + dy * dy < treeR * treeR) {
                    t.burnt = true
                    destroyedIds.add(objId(cx, cz, 2, i))
                    changed = true
                }
            }
            if (changed) chunks.add(key(cx, cz))
        }
        var anything = chunks.isNotEmpty()
        parkedAircraft.forEachIndexed { i, p ->
            val dx = p.x - x
            val dz = p.z - z
            val dy = airportHeight - y
            if (!parkedDestroyed[i] && dx * dx + dz * dz + dy * dy < (radius + 15f) * (radius + 15f)) {
                parkedDestroyed[i] = true
                fires.add(floatArrayOf(p.x, airportHeight, p.z, 6f))
                anything = true
            }
        }
        return DamageReport(chunks, fires, anything)
    }

    /** Výška rovné střechy budovy (nebo hangáru) pod bodem, jinak null. */
    fun roofTop(x: Float, z: Float): Float? {
        if (onCarrier(x, z)) return Carrier.DECK
        var best: Float? = null
        if (abs(x) < 400f && abs(z) < 1300f) {
            for (b in airportBoxes) if (x > b.minX && x < b.maxX && z > b.minZ && z < b.maxZ) best = max(best ?: b.top, b.top)
        }
        if (!hasCity) return best
        for (cz in chunkOf(z - BLOCK - 10f)..chunkOf(z)) for (cx in chunkOf(x - BLOCK - 10f)..chunkOf(x)) {
            val c = cachedContent(cx, cz) ?: continue
            for (b in c.buildings) {
                if (x > b.minX && x < b.maxX && z > b.minZ && z < b.maxZ) best = max(best ?: b.top, b.top)
            }
        }
        return best
    }

    /** Nejvyšší bod terénu i staveb pod (x,z) – pro kameru a stín. */
    fun surfaceHeight(x: Float, z: Float): Float =
        if (onCarrier(x, z)) Carrier.DECK else max(groundHeight(x, z), SEA_LEVEL)

    fun minHeightAround(x: Float, z: Float, r: Float): Float =
        min(min(groundHeight(x - r, z), groundHeight(x + r, z)), min(groundHeight(x, z - r), groundHeight(x, z + r)))
}
