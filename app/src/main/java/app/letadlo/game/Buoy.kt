package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Kotvený cvičný terč. Počátek modelu je na hladině přímo pod středem terče. */
internal object Buoy {
    const val FIRST_Z = -2350f
    const val RADIUS = 22f
    const val DECK = 5.2f
    private const val SIDES = 16

    /** Celý půdorys i s rezervou na lem musí být nad vodou, včetně
     * trojúhelníků mezi body. Hloubky vrcholů lze ověřit i mimo cache. */
    fun fits(world: World, x: Float, z: Float): Boolean {
        if (world.map == MapType.ISLANDS && Carrier.reserved(x, z)) return false
        if (kotlin.math.abs(x - Islands.LANE_X) < 210f && z in -9500f..-3100f) return false
        val reach = RADIUS + 5f
        val left = kotlin.math.floor((x - reach) / World.CELL).toInt()
        val right = kotlin.math.ceil((x + reach) / World.CELL).toInt()
        val near = kotlin.math.floor((z - reach) / World.CELL).toInt()
        val far = kotlin.math.ceil((z + reach) / World.CELL).toInt()
        for (i in left..right) for (j in near..far) {
            if (world.groundHeight(i * World.CELL, j * World.CELL) > World.SEA_LEVEL - 2f) return false
        }
        return true
    }

    fun mesh(): MeshData {
        val mb = MeshBuilder(432, 984)
        val red = floatArrayOf(0.99f, 0.065f, 0.035f)
        val ivory = floatArrayOf(1f, 0.965f, 0.87f)
        val navy = floatArrayOf(0.065f, 0.11f, 0.18f)
        val amber = floatArrayOf(1f, 0.52f, 0.035f)
        val x = FloatArray(SIDES) { cos(it * 2.0 * PI / SIDES).toFloat() }
        val z = FloatArray(SIDES) { sin(it * 2.0 * PI / SIDES).toFloat() }

        // Pásy sdílejí vrcholy po obvodu. Barvy leží vedle sebe bez překryvu
        // i při pohledu z výšky, paluba mírně vystupuje pro nízké nálety.
        fun ring(r: Float, y: Float, nr: Float, ny: Float, rgb: FloatArray, alpha: Float): Int {
            val first = mb.vertexCount
            for (i in 0 until SIDES) {
                mb.vertex(x[i] * r, y, z[i] * r, x[i] * nr, ny, z[i] * nr, rgb[0], rgb[1], rgb[2], alpha)
            }
            return first
        }

        fun band(r0: Float, y0: Float, r1: Float, y1: Float, rgb: FloatArray, alpha: Float = 1f) {
            val dr = r1 - r0
            val dy = y0 - y1
            val len = sqrt(dr * dr + dy * dy)
            val a = ring(r0, y0, dy / len, dr / len, rgb, alpha)
            val b = ring(r1, y1, dy / len, dr / len, rgb, alpha)
            for (i in 0 until SIDES) {
                val j = (i + 1) % SIDES
                mb.tri(a + i, a + j, b + i)
                mb.tri(a + j, b + j, b + i)
            }
        }

        val center = mb.vertex(0f, DECK, 0f, 0f, 1f, 0f, red[0], red[1], red[2])
        val edge = ring(4f, DECK, 0f, 1f, red, 1f)
        for (i in 0 until SIDES) mb.tri(center, edge + (i + 1) % SIDES, edge + i)
        band(4f, DECK, 8f, 4.55f, ivory)
        band(8f, 4.55f, 12f, 3.9f, red)
        band(12f, 3.9f, 16f, 3.25f, ivory)
        band(16f, 3.25f, 20f, 2.6f, red)

        // Světelná lišta, světlý bok a tmavý odrazník zasahující pod hladinu.
        band(20f, 2.6f, 21.4f, 2.1f, amber, 0.5f)
        band(21.4f, 2.1f, RADIUS, 1.1f, ivory)
        band(RADIUS, 1.1f, RADIUS, -1.5f, navy)
        for (i in 0 until SIDES step SIDES / 4) {
            val px = 19.1f * x[i]
            val pz = 19.1f * z[i]
            mb.cylinderY(px, 2.2f, pz, 1.22f, 6f, 0.68f, 5, navy[0], navy[1], navy[2])
            mb.box(px - 0.76f, 6f, pz - 0.76f, px + 0.76f, 7.35f, pz + 0.76f,
                1f, 0.68f, 0.15f, 0.5f, 1f, 0.94f, 0.66f)
        }
        return mb.build()
    }
}
