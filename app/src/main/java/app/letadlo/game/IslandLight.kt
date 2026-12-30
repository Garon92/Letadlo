package app.letadlo.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Střed paty majáku ve světových souřadnicích. Celý areál se vejde do kruhu o poloměru 25 m. */
internal class IslandLight(val x: Float, val y: Float, val z: Float) {
    companion object {
        const val HEIGHT = 45f
        private const val SIDES = 16
        private const val STEP = 2.0 * PI / SIDES
        private const val HOUSE_X = 17f
        private const val HOUSE_Z = -3f
    }

    val lampY: Float get() = y + 39f

    /** Při přejezdu rotujícího paprsku přes kameru se lucerna krátce rozzáří. */
    fun glow(out: SoftBatch, camX: Float, camY: Float, camZ: Float, time: Float, intensity: Float) {
        val dx = camX - x
        val dy = camY - lampY
        val dz = camZ - z
        val d = sqrt(dx * dx + dz * dz)
        if (d < 4f || abs(dy) >= .5f * d) return
        val angle = time * 1.1f
        val facing = (dx * cos(angle) + dz * sin(angle)) / d
        val flash = World.smoothstep(.935f, .999f, facing)
        val horizon = 1f - World.smoothstep(.18f, .5f, abs(dy) / d)
        val strength = horizon * (.12f + .82f * flash) * intensity
        val size = (d * .008f).coerceIn(5.5f, 27f) * (.8f + .2f * flash)
        // Před sklo po spojnici s kamerou, aby hloubkový test neschoval střed záře.
        val k = 3.18f / d
        out.puff(x + dx * k, lampY + dy * k, z + dz * k, size, SoftBatch.GLOW, 0f, 1f, .79f, .45f, strength)
    }

    /** Věž i domek překládáme jen jednou, v rendereru se kreslí s jednotkovou maticí. */
    fun mesh(): MeshData {
        val mesh = MeshBuilder(2000, 3000).apply {
            tower()
            cottage()
        }.build()
        val v = mesh.vertices
        for (i in v.indices step MeshBuilder.STRIDE) {
            v[i] += x
            v[i + 1] += y
            v[i + 2] += z
        }
        return mesh
    }

    private fun bodyRadius(h: Float) = 5.85f - (h - 2f) * (2.5f / 31.5f)

    private fun MeshBuilder.tower() {
        // Průběžný profil od kamenného soklu až po ochoz.
        cylinderY(0f, -.7f, 0f, 7f, 1.25f, 6.9f, SIDES, .32f, .37f, .39f)
        cylinderY(0f, 1.25f, 0f, 6.9f, 2f, 5.85f, SIDES, .74f, .73f, .67f)
        for (i in 0..4) {
            val h = 2f + 6.3f * i
            val top = 2f + 6.3f * (i + 1)
            val red = i % 2 == 1
            cylinderY(0f, h, 0f, bodyRadius(h), top, bodyRadius(top), SIDES,
                .99f, if (red) .075f else .96f, if (red) .045f else .86f)
            if (!red) for (s in 0 until SIDES step 4) window(s, h + 1.65f)
        }
        cylinderY(0f, 33.5f, 0f, 3.35f, 34.8f, 4.9f, SIDES, .18f, .25f, .28f)
        cylinderY(0f, 34.8f, 0f, 4.9f, 35.5f, 4.9f, SIDES, .045f, .11f, .14f)
        cylinderY(0f, 35.5f, 0f, 4.9f, 35.5f, 2.9f, SIDES, .72f, .74f, .70f)
        cylinderY(0f, 35.5f, 0f, 2.9f, 37.3f, 2.9f, SIDES, .94f, .075f, .04f)

        // Otevřené zábradlí a tmavé sloupky lucerny.
        for (s in 0 until SIDES step 2) {
            val dx = cos(s * STEP).toFloat()
            val dz = sin(s * STEP).toFloat()
            cylinderY(4.5f * dx, 35.5f, 4.5f * dz, .10f, 36.83f, .10f, 4, .06f, .13f, .16f)
            cylinderY(2.9f * dx, 37.3f, 2.9f * dz, .15f, 40.74f, .15f, 4, .045f, .10f, .14f)
        }
        cylinderY(0f, 36.72f, 0f, 4.58f, 36.90f, 4.58f, SIDES, .05f, .13f, .16f)
        cylinderY(0f, 36.90f, 0f, 4.58f, 36.90f, 4.40f, SIDES, .15f, .24f, .28f)
        // V MODE_OBJECTS znamená alfa pod 0,1 světelnou plochu, která v noci zesílí.
        for (s in 0 until SIDES) {
            val x0 = cos(s * STEP).toFloat() * 2.9f
            val z0 = sin(s * STEP).toFloat() * 2.9f
            val x1 = cos((s + 1) * STEP).toFloat() * 2.9f
            val z1 = sin((s + 1) * STEP).toFloat() * 2.9f
            quad(x1, 37.3f, z1, x0, 37.3f, z0, x0, 40.7f, z0, x1, 40.7f, z1, 1f, .73f, .39f, .05f)
        }
        cylinderY(0f, 40.7f, 0f, 2.9f, 41f, 3.55f, SIDES, .06f, .11f, .13f)
        cylinderY(0f, 41f, 0f, 3.55f, 41.4f, 3.55f, SIDES, .04f, .10f, .13f)
        cylinderY(0f, 41.4f, 0f, 3.55f, 43.85f, .42f, SIDES, .92f, .065f, .045f)
        cylinderY(0f, 43.85f, 0f, .42f, 44.6f, .42f, SIDES, .91f, .58f, .21f)
        cone(0f, 44.6f, 0f, .42f, HEIGHT - 44.6f, SIDES, .98f, .71f, .31f)
    }

    /** Okno kopíruje sklon stěny a sedí na středu příslušné fazety. */
    private fun MeshBuilder.window(side: Int, h: Float) {
        val a = (side + .5) * STEP
        val dx = cos(a).toFloat()
        val dz = sin(a).toFloat()
        val inset = cos(STEP * .5).toFloat()
        val r0 = bodyRadius(h) * inset + .052f
        val r1 = bodyRadius(h + 2.6f) * inset + .052f
        val wx = dz * .51f
        val wz = -dx * .51f
        quad(dx * r0 - wx, h, dz * r0 - wz, dx * r0 + wx, h, dz * r0 + wz,
            dx * r1 + wx, h + 2.6f, dz * r1 + wz, dx * r1 - wx, h + 2.6f, dz * r1 - wz, .045f, .16f, .22f)
    }

    private fun MeshBuilder.cottage() {
        val l = HOUSE_X - 6f
        val r = HOUSE_X + 6f
        box(l, -.7f, HOUSE_Z - 4f, r, 4.5f, HOUSE_Z + 4f, .98f, .94f, .79f, bottom = false)
        for (s in -1..1 step 2) {
            val end = HOUSE_X + 6f * s
            triangle(end, 4.5f, HOUSE_Z + 4f * s, end, 4.5f, HOUSE_Z - 4f * s,
                end, 7f, HOUSE_Z, .96f, .89f, .73f)
            // Okap přesahuje stěnu. Hřeben se potkává přesně uprostřed.
            val a = HOUSE_Z + minOf(0f, 4.4f * s)
            val b = HOUSE_Z + maxOf(0f, 4.4f * s)
            val ha = if (s > 0) 7f else 4.25f
            val hb = if (s > 0) 4.25f else 7f
            val x0 = l - .45f
            val x1 = r + .45f
            hexa8(x0, ha, a, x1, ha, a, x1, hb, b, x0, hb, b,
                x0, ha + .23f, a, x1, ha + .23f, a, x1, hb + .23f, b, x0, hb + .23f, b,
                .84f, .135f, .064f)
            val face = HOUSE_Z + 4.05f * s
            for (j in -1..1 step 2) {
                val cx = HOUSE_X + 3.5f * j
                quad(cx - 1f * s, 1.5f, face, cx + 1f * s, 1.5f, face,
                    cx + 1f * s, 3.3f, face, cx - 1f * s, 3.3f, face, .045f, .22f, .28f)
            }
        }
        box(HOUSE_X - .95f, 0f, HOUSE_Z + 3.95f, HOUSE_X + .95f, 3.2f, HOUSE_Z + 4.13f,
            .06f, .34f, .39f, bottom = false)
        box(HOUSE_X + 3f, 5.5f, HOUSE_Z - 1.4f, HOUSE_X + 4f, 8.15f, HOUSE_Z - .4f,
            .90f, .79f, .60f, bottom = false)
    }

    /** Dotek koule s rotačním profilem věže a průřezem domku. Zábradlí tvoří obálku ochozu. */
    fun hit(px: Float, py: Float, pz: Float, radius: Float): Boolean {
        val dx = px - x
        val h = py - y
        val dz = pz - z
        if (h > HEIGHT + radius || h < -.7f - radius || abs(dz) > 7.4f + radius ||
            dx < -7f - radius || dx > 23.45f + radius) return false
        val rr = radius * radius
        val d2 = dx * dx + dz * dz
        if (d2 <= (7f + radius) * (7f + radius)) {
            val d = sqrt(d2)
            if (section(d, h, rr, -.7f, 7f, 1.25f, 6.9f) ||
                section(d, h, rr, 1.25f, 6.9f, 2f, 5.85f) ||
                section(d, h, rr, 2f, 5.85f, 33.5f, 3.35f) ||
                section(d, h, rr, 33.5f, 3.35f, 34.8f, 4.9f) ||
                section(d, h, rr, 34.8f, 4.9f, 36.9f, 4.9f) ||
                section(d, h, rr, 36.9f, 2.9f, 40.7f, 2.9f) ||
                section(d, h, rr, 40.7f, 3.55f, 41.4f, 3.55f) ||
                section(d, h, rr, 41.4f, 3.55f, 43.85f, .42f) ||
                section(d, h, rr, 43.85f, .42f, HEIGHT, .42f)) return true
        }
        val ax = abs(dx - HOUSE_X)
        val az = abs(dz - HOUSE_Z)
        val wall = (ax - 6f).coerceAtLeast(0f)
        val eave = (ax - 6.45f).coerceAtLeast(0f)
        val flue = (abs(dx - HOUSE_X - 3.5f) - .5f).coerceAtLeast(0f)
        return section(az, h, rr - wall * wall, -.7f, 4f, 4.5f, 4f) ||
            section(az, h, rr - eave * eave, 4.25f, 4.4f, 4.48f, 4.4f) ||
            section(az, h, rr - eave * eave, 4.48f, 4.4f, 7.23f, 0f) ||
            section(abs(dz - HOUSE_Z + .9f), h, rr - flue * flue, 5.5f, .5f, 8.15f, .5f)
    }

    /** Kolmá projekce na úsečku mezi dvěma poloměry, u podstav a víka na jejich nejbližší bod. */
    private fun section(d: Float, h: Float, rr: Float, y0: Float, r0: Float, y1: Float, r1: Float): Boolean {
        val dy = h - h.coerceIn(y0, y1)
        if (dy * dy > rr) return false
        val dh = y1 - y0
        val dr = r1 - r0
        if (d <= r0 + dr * ((h - dy - y0) / dh)) return true
        val t = (((d - r0) * dr + (h - y0) * dh) / (dr * dr + dh * dh)).coerceIn(0f, 1f)
        val offset = d - r0 - dr * t
        val rise = h - y0 - dh * t
        return offset * offset + rise * rise <= rr
    }
}
