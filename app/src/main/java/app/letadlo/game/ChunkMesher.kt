package app.letadlo.game

import kotlin.math.min

/** Hotové sítě jednoho chunku (CPU strana). */
class ChunkMeshes(
    val cx: Int,
    val cz: Int,
    val terrainNear: MeshData,
    val terrainFar: MeshData,
    val trees: MeshData,
    val buildings: MeshData,
    val clouds: MeshData,
) {
    // Měřit při výrobě na pracovním vlákně. Na GL vlákně po nahrání stačí
    // šest čísel na síť, bez držení kopií vrcholů nebo dotazů na původní data.
    internal val terrainBounds = MeshBounds.of(terrainNear)
    internal val treeBounds = MeshBounds.of(trees)
    internal val buildingBounds = MeshBounds.of(buildings)
    internal val cloudBounds = MeshBounds.of(clouds)
}

/** Skutečný rozsah statické sítě, včetně objektů přesahujících hranici chunku. */
internal class MeshBounds private constructor(
    val minX: Float, val minY: Float, val minZ: Float,
    val maxX: Float, val maxY: Float, val maxZ: Float,
) {
    /** Nejbližší bod sítě může být přes hranici chunku i vysoko nad kamerou. */
    fun within(x: Float, y: Float, z: Float, range: Float): Boolean {
        val dx = x - x.coerceIn(minX, maxX)
        val dy = y - y.coerceIn(minY, maxY)
        val dz = z - z.coerceIn(minZ, maxZ)
        return dx * dx + dy * dy + dz * dz <= range * range
    }

    companion object {
        fun of(mesh: MeshData): MeshBounds? {
            if (mesh.isEmpty) return null
            val v = mesh.vertices
            var x0 = v[0]; var y0 = v[1]; var z0 = v[2]
            var x1 = x0; var y1 = y0; var z1 = z0
            var k = MeshBuilder.STRIDE
            val end = mesh.vertexCount * MeshBuilder.STRIDE
            while (k < end) {
                val x = v[k]; val y = v[k + 1]; val z = v[k + 2]
                if (x < x0) x0 = x else if (x > x1) x1 = x
                if (y < y0) y0 = y else if (y > y1) y1 = y
                if (z < z0) z0 = z else if (z > z1) z1 = z
                k += MeshBuilder.STRIDE
            }
            // Rezerva na zaokrouhlení daleko od počátku.
            return MeshBounds(x0 - 1f, y0 - 1f, z0 - 1f, x1 + 1f, y1 + 1f, z1 + 1f)
        }
    }
}

/**
 * Všechny čtverce terénu mají stejné rozložení bodů. I řidší LOD používá
 * stejné vrcholy včetně sukní, jen spojuje každý druhý. Indexy se počítají
 * jednou pro celý svět. U vzdálené krajiny má každá část vlastní sukni,
 * aby šla vynechat, jakmile se na jejím místě objeví podrobný terén.
 */
internal class TerrainGrid(private val cells: Int, private val tiles: Int, private val depth: Float) {
    private val n = cells * tiles + 1
    private val border = IntArray(tiles * tiles * 4 * (cells + 1)).also { points ->
        var k = 0
        for (z in 0 until tiles) for (x in 0 until tiles) {
            val a = (z * n + x) * cells
            for (i in 0..cells) points[k++] = a + i
            for (i in 0..cells) points[k++] = a + cells * n + i
            for (i in 0..cells) points[k++] = a + i * n
            for (i in 0..cells) points[k++] = a + cells + i * n
        }
    }

    val vertexCount = n * n + border.size
    val indices = triangles(1)

    fun triangles(spacing: Int): IntArray {
        val size = cells / spacing
        val out = IntArray(tiles * tiles * (size * size + 4 * size) * 6)
        var k = 0
        for (z in 0 until tiles) for (x in 0 until tiles) {
            val start = (z * n + x) * cells
            for (j in 0 until cells step spacing) for (i in 0 until cells step spacing) {
                val a = start + j * n + i
                val b = a + spacing * n
                out[k++] = a; out[k++] = b; out[k++] = a + spacing
                out[k++] = a + spacing; out[k++] = b; out[k++] = b + spacing
            }
        }
        for (side in border.indices step (cells + 1)) {
            for (i in side until side + cells step spacing) {
                val low = n * n + i
                out[k++] = border[i]; out[k++] = border[i + spacing]; out[k++] = low + spacing
                out[k++] = border[i]; out[k++] = low + spacing; out[k++] = low
            }
        }
        return out
    }

    /** Doplní do předem vyhrazeného konce pole tmavší svislý okraj proti spárám. */
    fun finish(v: FloatArray): MeshData {
        val stride = MeshBuilder.STRIDE
        var dst = n * n * stride
        for (i in border) {
            val src = i * stride
            v.copyInto(v, dst, src, src + stride)
            v[dst + 1] -= depth
            v[dst + 6] *= 0.8f
            v[dst + 7] *= 0.8f
            v[dst + 8] *= 0.8f
            v[dst + 9] = 1f
            dst += stride
        }
        return MeshData(v, vertexCount, indices, indices.size)
    }
}

/** Převádí obsah chunku na trojúhelníky. Běží na pracovním vlákně. */
object ChunkMesher {
    private val empty = MeshData(FloatArray(0), 0, IntArray(0), 0)
    private val grid = TerrainGrid(World.CELLS, 1, 45f)
    private val coarse = grid.triangles(2)

    fun airport(world: World): MeshData = AirportMesh(world).build()

    @JvmOverloads
    fun build(world: World, c: ChunkContent, buffers: TerrainBuffers? = null): ChunkMeshes {
        if (c.submerged) return ChunkMeshes(c.cx, c.cz, empty, empty, empty, empty, clouds(c.clouds))
        val floats = grid.vertexCount * MeshBuilder.STRIDE
        val vertices = buffers?.take(floats) ?: FloatArray(floats)
        for (j in 0 until World.VERTS) for (i in 0 until World.VERTS) {
            val idx = j * World.VERTS + i
            val v = idx * MeshBuilder.STRIDE
            vertices[v] = (c.cx * World.CELLS + i) * World.CELL
            vertices[v + 1] = c.heights[idx]
            vertices[v + 2] = (c.cz * World.CELLS + j) * World.CELL
            c.normals.copyInto(vertices, v + 3, idx * 3, idx * 3 + 3)
            c.colors.copyInto(vertices, v + 6, idx * 4, idx * 4 + 4)
        }
        return ChunkMeshes(
            c.cx, c.cz,
            grid.finish(vertices),
            MeshData(vertices, grid.vertexCount, coarse, coarse.size),
            trees(c.trees),
            buildings(c.buildings, c.houses, c.turbines, world, c.trees, c.arches),
            clouds(c.clouds),
        )
    }

    /** Známé velikosti umožní celý les odeslat bez růstu a zkracování polí.
     * Při požáru mezi průchody si MeshBuilder případný rozdíl ošetří sám. */
    internal enum class PropSize(val vertices: Int, val indices: Int) {
        FIR(32, 132), LEAFY(22, 96), CROWN(14, 72), ANIMAL(144, 216),
        PALM(IslandPalms.VERTICES, IslandPalms.INDICES),
        CACTUS_ONE(34, 132), CACTUS_TWO(55, 210), CACTUS_THREE(76, 288),
        CHARRED_FIR(35, 45), CHARRED_TREE(50, 60), CHARRED_PALM(17, 84),
        ASH(30, 30), EMPTY(0, 0)
    }

    internal fun propSize(t: Tree): PropSize = if (t.burnt) when (t.kind) {
        PropKind.ROCK, PropKind.SANDSTONE -> PropSize.EMPTY
        PropKind.SAGE, PropKind.BUSH, PropKind.SHEEP, PropKind.COW -> PropSize.ASH
        PropKind.PALM -> PropSize.CHARRED_PALM
        PropKind.CONIFER -> PropSize.CHARRED_FIR
        else -> PropSize.CHARRED_TREE
    } else when (t.kind) {
        PropKind.CONIFER -> PropSize.FIR
        PropKind.BIRCH, PropKind.DECIDUOUS -> PropSize.LEAFY
        PropKind.ROCK, PropKind.SANDSTONE, PropKind.SAGE, PropKind.BUSH -> PropSize.CROWN
        PropKind.SHEEP, PropKind.COW -> PropSize.ANIMAL
        PropKind.PALM -> PropSize.PALM
        PropKind.CACTUS -> when (LandscapeMeshes.cactusArms(t)) {
            1 -> PropSize.CACTUS_ONE
            2 -> PropSize.CACTUS_TWO
            else -> PropSize.CACTUS_THREE
        }
    }

    fun trees(list: List<Tree>): MeshData {
        if (list.isEmpty()) return empty
        var vertices = 0
        var indices = 0
        for (t in list) {
            val size = propSize(t)
            vertices += size.vertices
            indices += size.indices
        }
        val mb = MeshBuilder(maxOf(1, vertices), indices)
        for (t in list) addTree(mb, t)
        return mb.build()
    }

    fun addTree(mb: MeshBuilder, t: Tree) {
        if (t.kind == PropKind.PALM) {
            IslandPalms.add(mb, t)
            return
        }
        if (t.burnt) {
            addBurntTree(mb, t)
            return
        }
        val s = t.shade
        when (t.kind) {
            PropKind.COW -> {
                val brown = s < 0.5f
                val r = if (brown) 0.45f else 0.92f
                val g = if (brown) 0.3f else 0.9f
                val b = if (brown) 0.2f else 0.86f
                mb.obox(t.x, t.y + 0.7f, t.z, 1.05f, 0.42f, 0.75f, t.yaw, r, g, b)
                mb.obox(t.x, t.y + 1.1f, t.z, 0.32f, 0.24f, 0.42f, t.yaw, r * 0.6f, g * 0.6f, b * 0.6f, offAlong = 1.3f)
                for (fa in -1..1 step 2) for (sd in -1..1 step 2) {
                    mb.obox(t.x, t.y, t.z, 0.09f, 0.09f, 0.72f, t.yaw, 0.2f, 0.17f, 0.15f, offAlong = fa * .75f, offSide = sd * .28f)
                }
                return
            }
            PropKind.SHEEP -> {
                mb.obox(t.x, t.y + 0.35f, t.z, 0.6f, 0.38f, 0.55f, t.yaw, 0.93f, 0.92f, 0.88f)
                mb.obox(t.x, t.y + 0.6f, t.z, 0.2f, 0.16f, 0.3f, t.yaw, 0.15f, 0.14f, 0.14f, offAlong = 0.7f)
                for (fa in -1..1 step 2) for (sd in -1..1 step 2) {
                    mb.obox(t.x, t.y, t.z, 0.06f, 0.06f, 0.38f, t.yaw, 0.15f, 0.14f, 0.14f, offAlong = fa * .4f, offSide = sd * .22f)
                }
                return
            }
            else -> LandscapeMeshes.add(mb, t)
        }
    }

    /** Ohořelý strom: černý kmen a zbytek tmavé koruny (keře a zvířata jen zčernají). */
    private fun addBurntTree(mb: MeshBuilder, t: Tree) {
        val c = 0.07f
        when (t.kind) {
            PropKind.BUSH, PropKind.SAGE, PropKind.COW, PropKind.SHEEP -> {
                mb.blob(t.x, t.y + 0.3f, t.z, t.radius * 0.6f, 0.5f, 5, c, c, c)
                return
            }
            PropKind.ROCK, PropKind.SANDSTONE -> return
            else -> Unit
        }
        val tw = 0.2f + t.height * 0.02f
        mb.box(t.x - tw, t.y, t.z - tw, t.x + tw, t.y + t.height * 0.75f, t.z + tw, 0.08f, 0.07f, 0.06f, bottom = false)
        if (t.conifer) {
            mb.cone(t.x, t.y + t.height * 0.35f, t.z, t.radius * 0.45f, t.height * 0.6f, 5, c, c * 0.9f, c * 0.8f)
        } else {
            mb.blob(t.x, t.y + t.height * 0.7f, t.z, t.radius * 0.5f, t.radius * 0.45f, 5, c, c * 0.9f, c * 0.8f)
        }
    }

    /** Věž a gondola elektrárny (lopatky se kreslí zvlášť, protože se točí). */
    fun addTurbineTower(mb: MeshBuilder, t: Turbine) {
        val y = t.y + t.hubHeight
        mb.cylinderY(t.x, t.y, t.z, 2.2f, y - 10f, 1.48f, 8, 0.86f, 0.89f, 0.93f)
        mb.cylinderY(t.x, y - 10f, t.z, 1.48f, y - 7f, 1.43f, 8, 0.85f, 0.18f, 0.09f)
        mb.cylinderY(t.x, y - 7f, t.z, 1.43f, y, 1.3f, 8, 0.93f, 0.94f, 0.95f)
        val yaw = kotlin.math.atan2(World.TURBINE_DIR_Z, World.TURBINE_DIR_X)
        mb.obox(t.x, t.y + t.hubHeight - 1.6f, t.z, 4.5f, 1.6f, 3.2f, yaw, 0.9f, 0.9f, 0.9f, offAlong = -1.5f)
    }

    fun buildings(
        list: List<Box>, houses: List<House> = emptyList(), turbines: List<Turbine> = emptyList(),
        world: World? = null, trees: List<Tree> = emptyList(), arches: List<Arch> = emptyList(),
    ): MeshData {
        val mb = MeshBuilder(list.size * 72 + houses.size * 74 + turbines.size * 120 + arches.size * 480 + 4)
        for (a in arches) Canyon.addArch(mb, a)
        if (world?.hasCity == true) TownMeshes.parks(mb, trees)
        for (t in turbines) addTurbineTower(mb, t)
        for (b in list) {
            if (b.destroyed) {
                addRubble(mb, b.minX, b.minY, b.minZ, b.maxX, b.top, b.maxZ)
                continue
            }
            TownMeshes.building(mb, b)
        }
        for (h in houses) {
            addHouse(mb, h)
            if (!h.destroyed && world?.hasCity == true && world.distToCity(h.x, h.z) < World.CITY_ROAD_RADIUS) {
                TownMeshes.garden(mb, h)
            }
        }
        return mb.build()
    }

    /** Ohořelé trosky: nízká hromada a pár kusů suti. */
    private fun addRubble(mb: MeshBuilder, minX: Float, minY: Float, minZ: Float, maxX: Float, top: Float, maxZ: Float) {
        val inset = min((maxX - minX), (maxZ - minZ)) * 0.08f
        mb.box(minX + inset, minY, minZ + inset, maxX - inset, top, maxZ - inset,
            0.16f, 0.14f, 0.12f, 1f, 0.09f, 0.08f, 0.07f, bottom = false)
        val cx = (minX + maxX) / 2f
        val cz = (minZ + maxZ) / 2f
        val sx = (maxX - minX) * 0.3f
        val sz = (maxZ - minZ) * 0.3f
        for (k in 0 until 4) {
            val ox = if (k % 2 == 0) -sx else sx
            val oz = if (k < 2) -sz else sz
            val r = min(sx, sz) * 0.55f
            mb.blob(cx + ox, top, cz + oz, r, r * 0.7f, 5, 0.22f, 0.2f, 0.18f)
        }
    }

    fun addHouse(mb: MeshBuilder, h: House) {
        if (h.destroyed) {
            addRubble(mb, h.x - h.halfW, h.y - 1f, h.z - h.halfD, h.x + h.halfW, h.top, h.z + h.halfD)
            return
        }
        TownMeshes.house(mb, h)
    }

    internal fun cloudBuilder(count: Int, lod: CloudLod = CloudLod.NEAR) =
        MeshBuilder((count * lod.vertices).coerceAtLeast(1), count * lod.indices)

    fun clouds(list: List<Cloud>): MeshData {
        val mb = cloudBuilder(list.size)
        for (c in list) LandscapeMeshes.cloud(mb, c)
        return mb.build()
    }
}
