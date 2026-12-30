package app.letadlo.game

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Ozdoby chodníků na každé druhé třídě v centru. Sdílejí dávku aut a lidí.
 * Bez kolizí. Kolemjdoucím zůstává volný pás 2 m od obrubníku.
 */
internal object Avenues {
    private const val CENTER = 1900f
    private const val AVENUE = World.BLOCK * 2f
    private const val STEP = 32f // středy světelných skvrn v cityColor
    private val identity = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

    // Tmavá litina, teplé sklo a měděná stříška.
    private val lamp = MeshBuilder(68).apply {
        cylinderY(0f, 0f, 0f, 0.26f, 0.68f, 0.17f, 4, 0.17f, 0.23f, 0.25f)
        cylinderY(0f, 0.68f, 0f, 0.15f, 4.76f, 0.09f, 4, 0.10f, 0.16f, 0.20f)
        box(-0.31f, 4.76f, -0.31f, 0.31f, 5.57f, 0.31f, 1f, 0.81f, 0.49f, 0.10f)
        cone(0f, 5.57f, 0f, 0.72f, 0.50f, 4, 0.20f, 0.38f, 0.36f)
    }.build()

    private fun tree(warm: Boolean) = MeshBuilder(72).apply {
        quad(-0.84f, 0.08f, 0.84f, 0.84f, 0.08f, 0.84f, 0.84f, 0.08f, -0.84f,
            -0.84f, 0.08f, -0.84f, 0.25f, 0.23f, 0.19f)
        cylinderY(0f, 0f, 0f, 0.23f, 4.7f, 0.12f, 3, 0.32f, 0.22f, 0.15f)
        blob(0f, 4.85f, 0f, 1.94f, 2.82f, 5, if (warm) 0.45f else 0.16f, 0.48f, 0.19f)
        blob(-0.42f, 5.85f, 0.20f, 1.42f, 2.64f, 4, if (warm) 0.65f else 0.33f, 0.62f, 0.22f)
    }.build()

    private val lime = tree(false)
    private val maple = tree(true)

    /** [visible] předá test zorného pole z rendereru bez vytváření funkce na každém snímku. */
    internal inline fun append(
        batch: DynamicBatch, camX: Float, camY: Float, camZ: Float, rangeK: Float,
        visible: (Float, Float, Float) -> Boolean,
    ) {
        val altitude = camY - World.CITY_HEIGHT
        val cx = camX - World.CITY_X
        val cz = camZ - World.CITY_Z
        val range = 220f * rangeK.coerceAtMost(1f)
        if (range <= 0f || altitude >= 170f || cx * cx + cz * cz > (CENTER + range) * (CENTER + range)) return
        val detail = 1f - World.smoothstep(80f, 170f, altitude)
        val range2 = range * range
        for (axis in 0..1) {
            val cross = if (axis == 0) camX else camZ
            val along = if (axis == 0) camZ else camX
            val origin = (if (axis == 0) World.CITY_X else World.CITY_Z) + World.ROAD * 0.5f
            val start = if (axis == 0) World.CITY_Z else World.CITY_X
            val extent = range + World.ROAD * 0.5f + 5f
            val first = ceil((cross - origin - extent) / AVENUE).toInt()
            val last = floor((cross - origin + extent) / AVENUE).toInt()
            val from = ceil((along - range) / STEP - 0.5f).toInt()
            val to = floor((along + range) / STEP - 0.5f).toInt()
            for (street in first..last) {
                val center = origin + street * AVENUE
                for (i in from..to) {
                    val u = (i + 0.5f) * STEP
                    val block = u - start - floor((u - start) / World.BLOCK) * World.BLOCK
                    if (block < World.ROAD + 9f || block > World.BLOCK - 9f) continue
                    // Lucerna u obrubníku, naproti strom mezi pěšími a výlohami.
                    val side = if (((i + street) and 1) == 0) 1f else -1f
                    for (kind in 0..1) {
                        val v = center + side * (if (kind == 0) World.ROAD * 0.5f + 0.8f else -World.ROAD * 0.5f - 4.6f)
                        val x = if (axis == 0) v else u
                        val z = if (axis == 0) u else v
                        if (!visible(x, z, range)) continue
                        val dx = x - World.CITY_X
                        val dz = z - World.CITY_Z
                        if (dx * dx + dz * dz > CENTER * CENTER || abs(x - World.riverX(z)) < 190f) continue
                        val d2 = (x - camX) * (x - camX) + (z - camZ) * (z - camZ)
                        val scale = detail * (1f - World.smoothstep(0.58f * range2, range2, d2))
                        if (scale < 0.03f) continue
                        val seed = if (kind == 0) 0 else Noise.hash(i, street, 271 + axis)
                        val mesh = if (kind == 0) lamp else if ((seed and 3) == 0) maple else lime
                        val size = if (kind == 0) 1f else 0.79f + ((seed ushr 3) and 7) * 0.03f
                        batch.addMatrix(mesh, identity, x, World.CITY_HEIGHT, z, size * scale)
                    }
                }
            }
        }
    }
}
