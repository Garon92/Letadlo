package app.letadlo.game

import kotlin.math.ceil

/**
 * Vzdálená silueta města bez načítání terénu a obsahu chunků na GL vlákně.
 * Z každého bloku centra stačí nejvyšší dům nad 60 m. Rozmístění odpovídá
 * World.placeBlock, shodu polohy a výšky s detailním městem hlídá CitySkylineTest.
 */
object CitySkyline {
    fun build(): MeshData {
        val city = World(MapType.CITY)
        val block = ArrayList<Box>(8)
        val mesh = MeshBuilder(9000)
        // Za 60 % poloměru města ani maximum 24 + 240 × 0,4^2,2 nepřesáhne 60 m.
        val radius = ceil(0.6f * World.CITY_RADIUS / World.BLOCK).toInt()
        // Od letiště jsou nejvzdálenější bloky v záporném směru Z.
        for (bz in -radius..radius) for (bx in -radius..radius) {
            block.clear()
            city.placeBlock(bx, bz, block)
            val peak = block.maxByOrNull { it.maxY } ?: continue
            if (peak.maxY <= World.CITY_HEIGHT + 60f) continue
            if (peak.minY > World.CITY_HEIGHT) {
                // Nástavba je samostatný kvádr. Zachováme pod ní i plnou šířku domu.
                val base = block.first { it.maxY == peak.minY && it.minX <= peak.minX && it.maxX >= peak.maxX &&
                    it.minZ <= peak.minZ && it.maxZ >= peak.maxZ }
                mesh.tower(base)
            }
            mesh.tower(peak)
        }
        return mesh.build()
    }

    private fun MeshBuilder.tower(box: Box) {
        val x0 = box.minX
        val z0 = box.minZ
        val y0 = maxOf(box.minY, World.CITY_HEIGHT)
        val x1 = box.maxX
        val z1 = box.maxZ
        val y1 = box.maxY
        val shade = 0.66f + 0.40f * box.g
        fun wall(ax: Float, az: Float, bx: Float, bz: Float, nx: Float, nz: Float) {
            val lo = if (y0 == World.CITY_HEIGHT) shade * 0.66f else shade
            val a = vertex(ax, y0, az, nx, 0f, nz, 0.25f * lo, 0.39f * lo, 0.50f * lo)
            val b = vertex(bx, y0, bz, nx, 0f, nz, 0.25f * lo, 0.39f * lo, 0.50f * lo)
            val c = vertex(bx, y1, bz, nx, 0f, nz, 0.25f * shade, 0.39f * shade, 0.50f * shade)
            val d = vertex(ax, y1, az, nx, 0f, nz, 0.25f * shade, 0.39f * shade, 0.50f * shade)
            tri(a, b, c)
            tri(a, c, d)
        }
        wall(x0, z1, x1, z1, 0f, 1f)
        wall(x1, z0, x0, z0, 0f, -1f)
        wall(x1, z1, x1, z0, 1f, 0f)
        wall(x0, z0, x0, z1, -1f, 0f)
        quad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, 0.34f, 0.45f, 0.51f)
    }
}
