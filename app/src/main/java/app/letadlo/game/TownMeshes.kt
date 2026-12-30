package app.letadlo.game

import kotlin.math.floor

/** Fasády, střechy a veřejná prostranství. Rozměry vycházejí z objektů ve World. */
internal object TownMeshes {
    private const val GLASS = 0.30f
    private const val WINDOWS = 0.50f
    private const val HOUSE_WINDOWS = 0.75f

    fun building(mb: MeshBuilder, b: Box) = with(mb) {
        val x0 = b.minX
        val x1 = b.maxX
        val z0 = b.minZ
        val z1 = b.maxZ
        val y = b.maxY
        val height = y - b.minY
        val style = Noise.hash(x0.toInt(), z0.toInt(), 84) and 3
        val tower = y - World.CITY_HEIGHT > 66f
        val glass = (tower && style != 3) || (style == 0 && height > 20f)
        val alpha = when {
            !b.windows -> 1f
            glass -> GLASS
            else -> WINDOWS
        }
        // Přízemí s výlohami, jádro a výraznější římsa. Horní plocha zůstává přesně
        // ve výšce b.maxY, aby bylo možné s vrtulníkem sednout na libovolnou střechu.
        val bottom = if (b.minY < World.CITY_HEIGHT) minOf(World.CITY_HEIGHT + 3.8f, b.minY + 0.6f * height) else b.minY
        val cap = y - minOf(if (glass) 2.8f else 0.92f, height * 0.25f)
        if (b.minY < bottom) {
            walls(x0, b.minY, z0, x1, bottom, z1, 0.26f, 0.33f, 0.40f, GLASS)
        }
        if (glass && style == 2 && height > 65f) {
            val belt = (bottom + cap) * 0.5f
            walls(x0, bottom, z0, x1, belt, z1, b.r, b.g, b.b, alpha)
            walls(x0, belt, z0, x1, belt + 3f, z1, 0.89f, 0.85f, 0.72f)
            walls(x0, belt + 3f, z0, x1, cap, z1, b.r, b.g, b.b, alpha)
        } else {
            walls(x0, bottom, z0, x1, cap, z1, b.r, b.g, b.b, alpha)
        }
        if (tower && style == 0) {
            val stripe = cap + (y - cap) * 0.45f
            walls(x0, cap, z0, x1, stripe, z1, 0.26f, 0.88f, 1f, 0.14f)
            walls(x0, stripe, z0, x1, y, z1, 0.21f, 0.32f, 0.37f)
        } else {
            val rim = if (style < 2) 0.82f else 0.33f
            walls(x0, cap, z0, x1, y, z1, rim, rim + 0.02f, rim + 0.06f)
        }
        if (glass && style == 1) {
            // Světlé svislé pásy kolem rohových sloupů.
            val w = 1.8f
            for (i in 0..1) {
                val x = if (i == 0) x0 else x1 - w
                val z = if (i == 0) z0 else z1 - w
                val near = z1 + 0.16f
                val far = z0 - 0.16f
                val left = x0 - 0.16f
                val right = x1 + 0.16f
                quad(x, bottom, near, x + w, bottom, near, x + w, y, near, x, y, near, 0.80f, 0.82f, 0.83f)
                quad(x + w, bottom, far, x, bottom, far, x, y, far, x + w, y, far, 0.80f, 0.82f, 0.83f)
                quad(left, bottom, z, left, bottom, z + w, left, y, z + w, left, y, z, 0.80f, 0.82f, 0.83f)
                quad(right, bottom, z + w, right, bottom, z, right, y, z, right, y, z + w, 0.80f, 0.82f, 0.83f)
            }
        }

        val roof = when (style) {
            0 -> 0.31f
            1 -> 0.56f
            2 -> 0.38f
            else -> 0.44f
        }
        quad(x0, y, z1, x1, y, z1, x1, y, z0, x0, y, z0, roof * 0.87f, roof * 0.94f, roof)
        if (b.helipad) RoofMark.append(mb, b.centerX, y, b.centerZ)
        else RoofLights.append(mb, b, style)
        // Ploché světlíky mimo střed, který může být přistávací plochou záchranářů.
        if (style != 3) {
            val w = x1 - x0
            val h = z1 - z0
            for (i in 0..1) {
                val x = x0 + (0.12f + i * 0.25f) * w
                val z = z0 + h * 0.14f
                val top = y + 0.095f
                quad(x, top, z + h * 0.12f, x + w * 0.2f, top, z + h * 0.12f,
                    x + w * 0.2f, top, z, x, top, z, 0.18f, 0.27f, 0.34f)
            }
        }
    }

    private fun MeshBuilder.walls(
        x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, r: Float, g: Float, b: Float, a: Float = 1f,
    ) {
        quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, a)
        quad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b, a)
        quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r, g, b, a)
        quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b, a)
    }

    fun house(mb: MeshBuilder, h: House) = with(mb) {
        val x0 = h.x - h.halfW
        val x1 = h.x + h.halfW
        val z0 = h.z - h.halfD
        val z1 = h.z + h.halfD
        val y0 = h.y - 1f
        val y1 = h.y + h.wallH
        val y2 = y1 + h.roofH
        val o = 0.6f
        val tower = h.wallH > 18f
        walls(x0, y0, z0, x1, y1, z1, h.wr, h.wg, h.wb, if (tower) 1f else HOUSE_WINDOWS)
        if (tower) {
            // Stanová střecha a zvonice vesnického kostela.
            walls(x0 - 0.16f, y1 - 4.5f, z0 - 0.16f, x1 + 0.16f, y1 - 1f, z1 + 0.16f, 0.18f, 0.24f, 0.26f, HOUSE_WINDOWS)
            triangle(x0 - o, y1, z1 + o, x1 + o, y1, z1 + o, h.x, y2, h.z, h.rr, h.rg, h.rb)
            triangle(x1 + o, y1, z1 + o, x1 + o, y1, z0 - o, h.x, y2, h.z, h.rr, h.rg, h.rb)
            triangle(x1 + o, y1, z0 - o, x0 - o, y1, z0 - o, h.x, y2, h.z, h.rr, h.rg, h.rb)
            triangle(x0 - o, y1, z0 - o, x0 - o, y1, z1 + o, h.x, y2, h.z, h.rr, h.rg, h.rb)
            return
        }
        if (h.ridgeAlongX) {
            quad(x0 - o, y1, z1 + o, x1 + o, y1, z1 + o, x1 + o, y2, h.z, x0 - o, y2, h.z, h.rr, h.rg, h.rb)
            quad(x1 + o, y1, z0 - o, x0 - o, y1, z0 - o, x0 - o, y2, h.z, x1 + o, y2, h.z, h.rr * 0.9f, h.rg * 0.9f, h.rb * 0.9f)
            triangle(x0, y1, z0, x0, y1, z1, x0, y2, h.z, h.wr, h.wg, h.wb)
            triangle(x1, y1, z1, x1, y1, z0, x1, y2, h.z, h.wr, h.wg, h.wb)
            val z = z1 + 0.08f
            quad(h.x - 0.8f, y0, z, h.x + 0.8f, y0, z, h.x + 0.8f, h.y + 2.7f, z, h.x - 0.8f, h.y + 2.7f, z, 0.27f, 0.17f, 0.13f)
        } else {
            quad(x1 + o, y1, z1 + o, x1 + o, y1, z0 - o, h.x, y2, z0 - o, h.x, y2, z1 + o, h.rr, h.rg, h.rb)
            quad(x0 - o, y1, z0 - o, x0 - o, y1, z1 + o, h.x, y2, z1 + o, h.x, y2, z0 - o, h.rr * 0.9f, h.rg * 0.9f, h.rb * 0.9f)
            triangle(x1, y1, z0, x0, y1, z0, h.x, y2, z0, h.wr, h.wg, h.wb)
            triangle(x0, y1, z1, x1, y1, z1, h.x, y2, z1, h.wr, h.wg, h.wb)
            val x = x1 + 0.08f
            quad(x, y0, h.z + 0.8f, x, y0, h.z - 0.8f, x, h.y + 2.7f, h.z - 0.8f, x, h.y + 2.7f, h.z + 0.8f, 0.27f, 0.17f, 0.13f)
        }
        if (h.wallH < 9f && Noise.hash01(h.x.toInt(), h.z.toInt(), 93) < 0.72f) {
            val x = h.x - h.halfW * 0.42f
            val z = h.z + h.halfD * 0.42f
            box(x - 0.55f, y1, z - 0.52f, x + 0.55f, y2, z + 0.52f, 0.57f, 0.32f, 0.22f,
                roofR = 0.23f, roofG = 0.22f, roofB = 0.21f, bottom = false)
        }
    }

    /** Nízké živé ploty a chodníky patří jen na rovné předměstí. */
    fun garden(mb: MeshBuilder, h: House) = with(mb) {
        val x = h.x
        val z = h.z
        val y = h.y + 0.095f
        val shade = Noise.hash01(x.toInt(), z.toInt(), 124)
        if (h.ridgeAlongX) {
            quad(x - 1f, y, z + 16f, x + 1f, y, z + 16f, x + 1f, y, z, x - 1f, y, z, 0.68f, 0.65f, 0.59f)
            box(x + 12f, h.y, z - 7f, x + 13.4f, y + 1.1f, z + 15f, 0.18f, 0.33f + shade * 0.12f, 0.16f, bottom = false)
        } else {
            quad(x, y, z + 1f, x + 16f, y, z + 1f, x + 16f, y, z - 1f, x, y, z - 1f, 0.68f, 0.65f, 0.59f)
            box(x - 7f, h.y, z - 13.4f, x + 15f, y + 1.1f, z - 12f, 0.18f, 0.33f + shade * 0.12f, 0.16f, bottom = false)
        }
    }

    /** Pod stromy městských bloků jsou čtyři trávníky oddělené pěšinami. */
    fun parks(mb: MeshBuilder, trees: List<Tree>) {
        if (trees.isEmpty()) return
        val seen = HashSet<Long>()
        val r = World.CITY_RADIUS
        for (t in trees) {
            val dx = t.x - World.CITY_X
            val dz = t.z - World.CITY_Z
            if (dx * dx + dz * dz > r * r) continue
            val bx = floor(dx / World.BLOCK).toInt()
            val bz = floor(dz / World.BLOCK).toInt()
            if (!seen.add(World.key(bx, bz))) continue
            val left = World.CITY_X + bx * World.BLOCK + World.ROAD + 6f
            val front = World.CITY_Z + bz * World.BLOCK + World.ROAD + 6f
            val size = (World.BLOCK - World.ROAD - 16f) * 0.5f
            val y = World.CITY_HEIGHT + 0.10f
            for (i in 0..1) for (j in 0..1) {
                val x = left + i * (size + 4f)
                val z = front + j * (size + 4f)
                mb.quad(x, y, z + size, x + size, y, z + size, x + size, y, z, x, y, z, 0.32f, 0.52f, 0.23f)
            }
        }
    }
}
