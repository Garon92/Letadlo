package app.letadlo.game

import kotlin.math.abs

/** Visutý most vede po městské ulici podél X, řeka protéká prostředním polem. */
class RiverBridge(val z: Float) {
    val x = World.riverX(z)

    companion object {
        const val HALF_LENGTH = 170f
        const val HALF_WIDTH = 11f
        const val BOTTOM = 26f
        const val TOP = 30.25f
        const val TOWER_TOP = 82f
        const val TOWER_X = 72f
        val all = listOf(RiverBridge(-4239f), RiverBridge(-4989f), RiverBridge(-6639f), RiverBridge(-9039f))

        /** Při obletu prstem držíme pohled na stejné straně mostovky jako letoun. */
        fun cameraY(x: Float, aircraftY: Float, z: Float, target: Float): Float {
            if (aircraftY in BOTTOM..TOP) return target
            for (i in all.indices) {
                val b = all[i]
                val depth = abs(z - b.z)
                if (depth > 125f) continue
                val u = abs(x - b.x)
                if (u > HALF_LENGTH + 40f) continue
                val safe = if (aircraftY < BOTTOM) minOf(target, BOTTOM - 2.5f) else {
                    // Uprostřed pole visí od mostovky svislé závěsy až k hlavnímu lanu.
                    val k = (u / STEP).toInt().coerceAtMost(END - 1)
                    val wire = World.lerp(heights[k], heights[k + 1], (u / STEP - k).coerceAtMost(1f))
                    val top = World.lerp(TOWER_TOP, wire, World.smoothstep(6f, 27f, abs(u - TOWER_X)))
                    maxOf(target, top + 6f)
                }
                // Necháme rezervu i pro šikmý pohled přes kraj mostu k letounu.
                val fade = maxOf(World.smoothstep(HALF_WIDTH + 18f, 125f, depth),
                    World.smoothstep(HALF_LENGTH + 3f, HALF_LENGTH + 40f, u))
                return World.lerp(safe, target, fade)
            }
            return target
        }

        private const val EDGE = 9.35f
        private const val STEP = 8f
        private const val END = 21
        private const val CABLE = 0.62f
        private const val HANGER = 0.20f
        private const val RED = 0xE24324
        private const val SHADE = 0xAB2E1B
        private const val LIGHT = 0.05f // emisní materiál v režimu budov

        // Polovina souměrného lana, vzorky přímo v závěsech. Vrchol je v sedle věže.
        private val heights = FloatArray(END + 1) { i ->
            val u = i * STEP
            if (u <= TOWER_X) {
                val t = u / TOWER_X
                39f + 38f * t * t
            } else {
                val t = (END * STEP - u) / (END * STEP - TOWER_X)
                32f + 45f * t * (0.32f + 0.68f * t)
            }
        }

        /** Stejný popis pro stavbu sítě i přesnou kolizi s tělesy. Všechny mosty jej sdílejí. */
        private class Part(
            val cx: Float, val cz: Float, val hw: Float, val hd: Float, val lo: Float, val hi: Float,
            val rgb: Int, val glow: Boolean = false,
        )

        private val parts = buildList {
            add(Part(0f, 0f, HALF_LENGTH, HALF_WIDTH, BOTTOM, TOP, 0x3B414E))
            for (s in listOf(-1f, 1f)) {
                // Mezi obrubníkem a madlem zůstává vidět provoz i při podletu.
                add(Part(0f, s * 10.6f, HALF_LENGTH, 0.4f, TOP, 30.55f, RED))
                add(Part(0f, s * 10.8f, HALF_LENGTH, 0.2f, 31.26f, 31.42f, RED))
                val u = s * TOWER_X
                add(Part(u, 0f, 7.5f, 11f, -9f, 5f, 0x747881))
                add(Part(u, 0f, 5f, 9.7f, 5f, 23f, 0xC2BDB3))
                add(Part(u, 0f, 6f, 10.7f, 23f, BOTTOM, 0x87858A))
                // Příčníky nechávají nad vozovkou otevřený portál.
                add(Part(u, 0f, 1.8f, EDGE, 50f, 53f, SHADE))
                add(Part(u, 0f, 1.5f, EDGE, 71f, 74f, RED))
                for (v in listOf(-EDGE, EDGE)) {
                    add(Part(s * 168f, v, 2f, 1.6f, TOP, 33f, 0x90949B))
                    add(Part(u, v, 3.2f, 1.65f, TOP, 36f, SHADE))
                    add(Part(u, v, 2.6f, 1.5f, 36f, 53f, RED))
                    add(Part(u, v, 2.2f, 1.35f, 53f, 74f, RED))
                    add(Part(u, v, 2.5f, 1.6f, 74f, 78f, SHADE))
                    add(Part(u, v, 1.6f, 1.3f, 78f, 81f, RED))
                    add(Part(u, v, 0.9f, 0.9f, 81f, TOWER_TOP, 0xFF3519, glow = true))
                }
            }
        }
    }

    fun hit(px: Float, py: Float, pz: Float, r: Float): Boolean {
        val v = pz - z
        if (abs(v) > HALF_WIDTH + r || py > TOWER_TOP + r || py < -9f - r) return false
        val u = px - x
        if (abs(u) > HALF_LENGTH + r) return false
        for (i in parts.indices) {
            val p = parts[i]
            val dx = (abs(u - p.cx) - p.hw).coerceAtLeast(0f)
            if (dx > r) continue
            val dy = py - py.coerceIn(p.lo, p.hi)
            val dz = (abs(v - p.cz) - p.hd).coerceAtLeast(0f)
            if (dx * dx + dy * dy + dz * dz <= r * r) return true
        }
        val lateral = abs(abs(v) - EDGE)
        if (py < TOP - r || lateral > CABLE + r) return false
        // Vzdálenost od úsečky lana, ne od plné stěny. Mezi závěsy lze proletět.
        val along = abs(u)
        val start = ((along - r - CABLE) / STEP).toInt().coerceAtLeast(0)
        val end = ((along + r + CABLE) / STEP).toInt().coerceAtMost(END - 1)
        for (i in start..end) {
            val du = along - i * STEP
            val h = heights[i]
            val dy = py - py.coerceIn(TOP, h)
            if (du * du + dy * dy + lateral * lateral <= (r + HANGER) * (r + HANGER)) return true
            val rise = heights[i + 1] - h
            val t = ((du * STEP + (py - h) * rise) / (STEP * STEP + rise * rise)).coerceIn(0f, 1f)
            val dx = du - t * STEP
            val vertical = py - h - t * rise
            if (dx * dx + vertical * vertical + lateral * lateral <= (r + CABLE) * (r + CABLE)) return true
        }
        return false
    }

    fun addTo(mb: MeshBuilder) {
        for (p in parts) {
            val u = x + p.cx
            val v = z + p.cz
            val road = p.lo == BOTTOM
            val r = (p.rgb shr 16) / 255f
            val g = (p.rgb shr 8 and 255) / 255f
            val b = (p.rgb and 255) / 255f
            mb.box(u - p.hw, p.lo, v - p.hd, u + p.hw, p.hi, v + p.hd,
                r, g, b, if (p.glow) LIGHT else 1f,
                if (road) 0.19f else r, if (road) 0.22f else g, if (road) 0.27f else b)
        }
        // Dělicí čára navazuje na stejný dvanáctimetrový rytmus jako v ulicích.
        var dx = kotlin.math.ceil((x - HALF_LENGTH) / 12f) * 12f
        while (dx + 6f <= x + HALF_LENGTH) {
            mb.quad(dx, TOP + 0.04f, z - 0.22f, dx, TOP + 0.04f, z + 0.22f,
                dx + 6f, TOP + 0.04f, z + 0.22f, dx + 6f, TOP + 0.04f, z - 0.22f, 0.92f, 0.9f, 0.78f)
            dx += 12f
        }
        for (s in listOf(-1f, 1f)) {
            val edge = z + s * (HALF_WIDTH + 0.04f)
            val a = x - HALF_LENGTH * s
            val b = x + HALF_LENGTH * s
            // Příhradové nosníky a světla pro průlet pod mostem.
            mb.quad(a, BOTTOM, edge, b, BOTTOM, edge, b, 26.65f, edge, a, 26.65f, edge, 0.78f, 0.2f, 0.12f)
            for (i in 0 until 40) {
                val u = a + i * 8.5f * s
                val next = u + 8.5f * s
                val low = if (i % 2 == 0) 26.65f else 29.65f
                val high = 56.3f - low
                mb.quad(u, low, edge, next, high, edge, next, high + 0.5f, edge, u, low + 0.5f, edge,
                    0.84f, 0.29f, 0.14f)
                if (i % 2 == 1) {
                    mb.quad(u - 0.47f * s, 30.45f, edge, u + 0.47f * s, 30.45f, edge, u + 0.47f * s, 31.33f, edge, u - 0.47f * s, 31.33f, edge,
                        1f, 0.65f, 0.28f, LIGHT)
                }
            }
            suspension(mb, z + s * EDGE)
        }
    }

    /** Čtyři společné vrcholy na řez lana. Tenké závěsy stačí vykreslit dvěma zkříženými pásky. */
    private fun suspension(mb: MeshBuilder, v: Float) {
        for (i in -END..END) {
            val u = x + i * STEP
            val h = heights[abs(i)]
            val first = mb.vertex(u, h + CABLE, v, 0f, 1f, 0f, 1f, 0.42f, 0.16f)
            mb.vertex(u, h, v + CABLE, 0f, 0f, 1f, 0.88f, 0.22f, 0.10f)
            mb.vertex(u, h - CABLE, v, 0f, -1f, 0f, 0.57f, 0.13f, 0.09f)
            mb.vertex(u, h, v - CABLE, 0f, 0f, -1f, 0.88f, 0.22f, 0.10f)
            if (i > -END) for (j in 0..3) {
                val k = (j + 1) % 4
                mb.tri(first + j - 4, first + k - 4, first + k)
                mb.tri(first + j - 4, first + k, first + j)
            }
        }
        for (i in 1 - END until END) {
            if (abs(i * STEP) == TOWER_X) continue
            val u = x + i * STEP
            val h = heights[abs(i)]
            mb.quad(u - HANGER, TOP, v, u + HANGER, TOP, v, u + HANGER, h, v, u - HANGER, h, v, 0.75f, 0.23f, 0.13f)
            mb.quad(u, TOP, v + HANGER, u, TOP, v - HANGER, u, h, v - HANGER, u, h, v + HANGER, 0.75f, 0.23f, 0.13f)
        }
    }
}
