package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Stálé letiště. Všechny části včetně návěstidel tvoří jedinou síť. */
internal class AirportMesh(private val world: World) {
    private val mesh = MeshBuilder(6400)
    private val ground = world.airportHeight

    fun build(): MeshData {
        apron()
        for (box in world.airportBoxes) {
            // Rozměry i výšky střech přebíráme z kolizního modelu každé mapy.
            when {
                box.windows -> terminal(box)
                box.maxX - box.minX > 20f -> hangar(box)
                else -> tower(box)
            }
        }
        edgeLights()
        for (side in -1..1 step 2) {
            windSock(side * 64f, side * 1335f)
        }
        turnSign(-34f, 1386f)
        turnSign(-34f, 324f)
        return mesh.build()
    }

    private fun flat(x0: Float, z0: Float, x1: Float, z1: Float, y: Float, r: Float, g: Float, b: Float) {
        mesh.quad(x0, y, z1, x1, y, z1, x1, y, z0, x0, y, z0, r, g, b)
    }

    private fun apron() {
        val edge = -World.RUNWAY_HALF_WIDTH
        val y = ground + 0.045f
        val paint = y + 0.055f
        // Stání, souběžná pojezdová dráha a dvě odbočky na hlavní dráhu.
        flat(-160f, 16f, -65f, 956f, y, 0.45f, 0.48f, 0.50f)
        flat(-65f, 16f, -43f, 1301f, y, 0.28f, 0.31f, 0.35f)
        for (z in floatArrayOf(270f, 1290f)) {
            flat(-43f, z - 11f, edge, z + 11f, y, 0.28f, 0.31f, 0.35f)
            flat(-54f, z - 0.27f, edge, z + 0.27f, paint, 1f, 0.71f, 0.12f)
            for (i in 0..1) {
                val x = -39f + i
                flat(x, z - 10f, x + 0.48f, z + 10f, paint, 0.94f, 0.69f, 0.12f)
            }
        }
        flat(-54.25f, 35f, -53.75f, 1290f, paint, 1f, 0.71f, 0.12f)
        for (p in world.parkedAircraft) {
            flat(p.x - 5f, p.z - 0.24f, -54f, p.z + 0.24f, paint, 1f, 0.71f, 0.12f)
            flat(p.x - 0.24f, p.z - 4f, p.x + 0.24f, p.z + 4f, paint, 1f, 0.71f, 0.12f)
        }
        // Modré okraje pojezdové dráhy.
        for (i in 0..30) {
            val z = 29f + 40f * i
            if (i == 6) continue
            mesh.box(-43.3f, y, z - 0.3f, -42.7f, y + 0.34f, z + 0.3f, 0.12f, 0.53f, 1f, 0f, bottom = false)
        }
    }

    private fun hangar(h: Box) = with(mesh) {
        val x = h.maxX
        val y = h.maxY
        val z = (h.minZ + h.maxZ) * 0.5f
        box(h.minX, h.minY, h.minZ, x, y - 1f, h.maxZ, 0.58f, 0.67f, 0.72f, bottom = false)
        box(h.minX, y - 1f, h.minZ, x, y, h.maxZ, 0.11f, 0.21f, 0.31f, bottom = false)
        // Čtyři lamelová vrata s průzory a barevným překladem.
        for (i in -2..1) {
            val a = z + 10f * i
            val b = a + 9.7f
            quad(x + 0.08f, ground, b, x + 0.08f, ground, a, x + 0.08f, y - 2f, a, x + 0.08f, y - 2f, b,
                0.19f, 0.32f, 0.43f)
            quad(x + 0.16f, y - 5f, b, x + 0.16f, y - 5f, a, x + 0.16f, y - 3.5f, a, x + 0.16f, y - 3.5f, b,
                0.47f, 0.76f, 0.85f)
        }
        box(x, y - 2f, z - 21f, x + 0.65f, y - 1f, z + 21f, 0.99f, 0.52f, 0.09f, bottom = false)
        for (i in 1..4) {
            val a = h.minX + i * 10f
            flat(a, z - 21f, a + 4f, z + 21f, y + 0.05f, 0.44f, 0.61f, 0.70f)
        }
    }

    private fun terminal(b: Box) = with(mesh) {
        val x = b.maxX
        val y = b.maxY
        box(b.minX, b.minY, b.minZ, x, y - 1.5f, b.maxZ, 0.24f, 0.48f, 0.63f, 0.3f, bottom = false)
        box(b.minX, y - 1.5f, b.minZ, x, y, b.maxZ, 0.94f, 0.95f, 0.9f, bottom = false)
        for (i in 0..10) {
            val z = b.minZ + i * 10f
            box(x, ground, z - 0.45f, x + 0.9f, y - 1f, z + 0.45f, 0.89f, 0.89f, 0.86f, bottom = false)
        }
        for (i in 0..4) {
            val z = b.minZ + 10f + i * 20f
            flat(b.minX + 6f, z - 4f, x - 6f, z + 4f, y + 0.05f, 0.32f, 0.48f, 0.58f)
        }
    }

    private fun tower(b: Box) = with(mesh) {
        val x = (b.minX + b.maxX) * 0.5f
        val z = (b.minZ + b.maxZ) * 0.5f
        val y = b.maxY
        val width = b.maxX - b.minX
        when {
            b.minY < ground -> {
                box(b.minX, b.minY, b.minZ, b.maxX, y, b.maxZ, 0.86f, 0.85f, 0.79f, bottom = false)
                box(b.maxX, ground, z - 1.5f, b.maxX + 0.15f, y, z + 1.5f, 0.13f, 0.25f, 0.34f, bottom = false)
                cylinderY(x, y - 3f, z, width * 0.5f, y, width * 0.78f, 8, 0.16f, 0.22f, 0.29f)
            }
            y - b.minY > 2f -> {
                val pane = width * 0.45f
                val ledge = width * 0.56f
                for (i in 0..7) {
                    val a = i * (PI / 4).toFloat()
                    val b1 = (i + 1) * (PI / 4).toFloat()
                    val dx = cos(a)
                    val dz = sin(a)
                    val ex = cos(b1)
                    val ez = sin(b1)
                    triangle(x, b.minY, z, x + ledge * ex, b.minY, z + ledge * ez,
                        x + ledge * dx, b.minY, z + ledge * dz, 0.16f, 0.22f, 0.29f)
                    quad(x + pane * ex, b.minY, z + pane * ez, x + pane * dx, b.minY, z + pane * dz,
                        x + pane * dx, y, z + pane * dz, x + pane * ex, y, z + pane * ez,
                        0.18f, 0.39f, 0.53f, 0.3f)
                    cylinderY(x + dx * pane, b.minY, z + dz * pane, 0.29f, y, 0.29f, 4, 0.93f, 0.91f, 0.82f)
                }
            }
            else -> {
                box(b.minX, b.minY, b.minZ, b.maxX, y, b.maxZ, 0.94f, 0.20f, 0.11f)
                for (i in -1..1 step 2) {
                    val px = x + i * (width * 0.5f - 1f)
                    box(px - 0.4f, y, z - 0.4f, px + 0.4f, y + 0.65f, z + 0.4f, 1f, 0.05f, 0.03f, 0f, bottom = false)
                }
            }
        }
    }

    private fun edgeLights() = with(mesh) {
        val y = ground + 0.43f
        val count = (World.RUNWAY_HALF_LENGTH / 60f).toInt()
        for (side in -1..1 step 2) {
            val x = side * (World.RUNWAY_HALF_WIDTH + 1.4f)
            for (i in -count..count) {
                val z = i * 60f
                // Patka a světlo jsou vidět při přiblížení z obou stran.
                quad(x - 0.5f, ground, z, x + 0.5f, ground, z, x + 0.35f, y, z, x - 0.35f, y, z,
                    0.96f, 0.58f, 0.10f)
                val caution = i <= 10 - count || i >= count - 10
                quad(x - 0.32f, y, z, x + 0.32f, y, z, x + 0.32f, y + 0.26f, z, x - 0.32f, y + 0.26f, z,
                    1f, if (caution) 0.74f else 0.98f, if (caution) 0.23f else 0.88f, 0f)
            }
        }
    }

    private fun turnSign(x: Float, z: Float) = with(mesh) {
        val y = ground + 1.15f
        box(x - 2.45f, ground, z - 0.24f, x + 2.45f, y + 0.94f, z + 0.24f, 0.08f, 0.13f, 0.17f)
        for (face in -1..1 step 2) {
            val fz = z + face * 0.27f
            val w = 2.28f * face
            quad(x - w, y - 0.80f, fz, x + w, y - 0.80f, fz, x + w, y + 0.80f, fz, x - w, y + 0.80f, fz,
                1f, 0.73f, 0.09f, 0.14f)
            // Odbočky k odbavovací ploše jsou na západní straně letiště.
            for (i in -1..1) {
                val cx = x + 1.35f * i
                for (s in -1..1 step 2) {
                    val p = fz + face * 0.035f
                    val edgeY = y + s * 0.8f
                    quad(cx - 0.66f, y, p, cx, y, p, cx + 0.7f, edgeY, p, cx + 0.04f, edgeY, p,
                        0.04f, 0.08f, 0.10f)
                }
            }
        }
    }

    private fun windSock(x: Float, z: Float) = with(mesh) {
        val y = ground + 10.8f
        for (i in 0..5) {
            val red = i % 2 == 0
            cylinderY(x, ground + i * 1.8f, z, 0.17f, ground + (i + 1) * 1.8f, 0.17f, 5,
                0.94f, if (red) 0.25f else 0.91f, if (red) 0.10f else 0.83f)
        }
        // Otevřený rukáv se ve směru větru postupně zužuje a prověšuje.
        fun px(d: Float, w: Float) = x + d * World.TURBINE_DIR_X - w * World.TURBINE_DIR_Z
        fun pz(d: Float, w: Float) = z + d * World.TURBINE_DIR_Z + w * World.TURBINE_DIR_X
        for (i in 0..4) {
            val red = i % 2 == 0
            val d0 = i * 1.3f
            val d1 = d0 + 1.3f
            val y0 = y - i * i * 0.052f
            val y1 = y - (i + 1) * (i + 1) * 0.052f
            val r0 = 0.93f - i * 0.11f
            val r1 = r0 - 0.11f
            for (s in 0..7) {
                val a = s * (PI / 4).toFloat()
                val b = (s + 1) * (PI / 4).toFloat()
                quad(px(d0, sin(a) * r0), y0 + cos(a) * r0, pz(d0, sin(a) * r0),
                    px(d0, sin(b) * r0), y0 + cos(b) * r0, pz(d0, sin(b) * r0),
                    px(d1, sin(b) * r1), y1 + cos(b) * r1, pz(d1, sin(b) * r1),
                    px(d1, sin(a) * r1), y1 + cos(a) * r1, pz(d1, sin(a) * r1),
                    1f, if (red) 0.22f else 0.96f, if (red) 0.04f else 0.88f)
            }
        }
    }
}
