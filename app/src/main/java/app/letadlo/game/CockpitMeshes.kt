package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Kabina v souřadnicích letadla. Rozměry na desce jsou poměry k vzdálenosti od oka,
 * takže přístroje zůstanou stejně čitelné i v malé kabině. Při svislém FOV 62°
 * jsou okraje obrazu v ±0,60. Vrchní hrana desky začíná až pod průhledem na dráhu.
 */
class CockpitMeshes(private val type: AircraftType) {
    private val eye = AircraftMeshes.eye(type)
    private val modern = type == AircraftType.AIRLINER || type == AircraftType.FIGHTER
    private val vintage = type == AircraftType.BOMBER || type.airship
    private val y = when (type) {
        AircraftType.HELICOPTER -> -0.472f
        AircraftType.AIRSHIP -> -0.423f
        else -> -0.450f
    }
    /** Horní hrana desky (poměr k vzdálenosti od oka) – co je pod ní, pilot nevidí. */
    val top = if (type.airship) -0.30f else y + 0.15f
    private val spacing = if (type.airship) 0.365f else 0.246f
    private val speedLimit = if (type.airship) FlightModel.AIRSHIP_BOOST else type.maxSpeed
    private val main = when (type) {
        AircraftType.AIRSHIP -> Ink(0x9E5027)
        AircraftType.BOMBER -> Ink(0x455448)
        AircraftType.AIRLINER -> Ink(0x5E788D)
        AircraftType.HELICOPTER -> Ink(0x364651)
        AircraftType.FIGHTER -> Ink(0x344047)
        else -> Ink(0x46576B)
    }
    private val accent = when (type) {
        AircraftType.GLIDER -> Ink(0xFF8428)
        AircraftType.SPORT -> Ink(0xE43530)
        AircraftType.HELICOPTER -> Ink(0xF9B322)
        AircraftType.FIGHTER -> Ink(0x32C99D)
        AircraftType.AIRLINER -> Ink(0x6CBEE1)
        else -> brass
    }
    private val rim = if (vintage) brass else steel
    private val digits = if (vintage) amber else cyan
    private val moving = DynamicBatch(768)
    private val wheel = if (type.airship) helm() else null

    /** Všechny pevné části v jediném VBO. Při obnovení GL kontextu se dají znovu sestavit. */
    fun panel(): MeshData {
        val b = Face(eye)
        if (type.drone) return b.build()
        if (type.airship) bridge(b) else dashboard(b)
        for (side in -1..1 step 2) {
            val x = side * spacing
            if (modern) display(b, x) else gauge(b, x)
        }
        return b.build()
    }

    private fun dashboard(b: Face) {
        val top = y + 0.13f
        val width = when (type) {
            AircraftType.AIRLINER -> 0.89f
            AircraftType.BOMBER -> 0.73f
            AircraftType.FIGHTER -> 0.47f
            AircraftType.HELICOPTER -> 0.43f
            else -> 0.56f
        }
        // Profilovaná stříška proti odleskům, polstrovaný lem a barevná linka.
        b.rect(0f, top - 0.186f, width, 0.185f, 0.69f, main)
        b.strip(-width, top, width, top, 0.026f, 0.64f, rubber)
        b.strip(-width, top + 0.013f, width, top + 0.013f, 0.014f, 0.69f, main, 0.825f)
        b.strip(-width, top - 0.015f, width, top - 0.015f, 0.004f, 0.635f, accent)
        for (side in -1..1 step 2) {
            val edge = width * side
            val out = (width + 0.32f) * side
            val sill = if (type.helicopter) -0.58f else -0.486f
            // Šikmá bočnice směřuje k pilotovi. Čalounění kopíruje oba zlomy.
            fun slope(x0: Float, y0: Float, x1: Float, y1: Float, h: Float, d: Float, color: Ink) {
                if (side > 0) b.quad(x0, y0 - h, x1, y1 - h, x1, y1, x0, y0, d, d, color)
                else b.quad(x1, y1 - h, x0, y0 - h, x0, y0, x1, y1, d, d, color)
            }
            slope(edge, top + 0.02f, out, sill + 0.02f, 0.04f, 0.645f, rubber)
            slope(edge, top - 0.02f, out, sill - 0.02f, 0.37f, 0.694f, main)
            slope(out, sill + 0.02f, 1.65f * side, -0.5f, 0.04f, 0.64f, rubber)
            slope(out, sill - 0.02f, 1.65f * side, -0.54f, 0.25f, 0.695f, main)
            slope(edge, top - 0.013f, out, sill - 0.013f, 0.006f, 0.635f, accent)
            slope(out, sill - 0.013f, 1.65f * side, -0.533f, 0.006f, 0.635f, accent)
            // Rámeček výdechu vzduchu a zápustné šrouby.
            val grille = (width + 0.11f) * side
            for (i in 0..4) b.rect(grille, y - 0.026f - i * 0.015f, 0.065f, 0.004f, 0.68f, rubber)
            for (i in 0..2) {
                val x = side * (width + 0.02f + 0.115f * i)
                val y = top + (sill - top) * (x * side - width) / 0.32f - 0.038f
                b.disk(x, y, 0.008f, 0.671f, rubber, 8)
                b.disk(x, y, 0.005f, 0.668f, rim, 8)
            }
            // Okraj čelního skla. Zaoblený překryt stíhačky nemá přední sloupky.
            if (type != AircraftType.FIGHTER) {
                val foot = if (type.helicopter) 1.07f else 0.87f
                val peak = if (type == AircraftType.AIRLINER) 0.66f else 1.24f
                b.strip(foot * side, sill, peak * side, 0.65f, 0.065f, 0.75f, rubber)
                b.strip(foot * side, sill, peak * side, 0.65f, 0.042f, 0.733f, main)
                b.strip((foot - 0.021f) * side, sill, (peak - 0.021f) * side, 0.65f, 0.006f, 0.72f, rim)
            }
            if (width > 0.5f) {
                b.rect(side * 0.461f, y - 0.002f, 0.08f, 0.1f, 0.676f, rubber)
                b.rect(side * 0.461f, y - 0.002f, 0.076f, 0.096f, 0.674f, main)
                for (i in 0..2) {
                    val x = side * (0.413f + i * 0.048f)
                    b.rect(x, y + 0.063f, 0.019f, 0.018f, 0.67f, rubber)
                    b.rect(x, y + 0.067f, 0.013f, 0.006f, 0.66f, if (i == 0) green else steel)
                    b.rect(x, y - 0.038f, 0.016f, 0.043f, 0.67f, rubber)
                    b.rect(x, y - 0.035f, 0.009f, 0.027f, 0.66f, rim)
                    val handle = y - if (i == 1) 0.06f else 0.011f
                    b.rect(x, handle, 0.013f, 0.013f, 0.65f, if (i == 2) accent else grey)
                    b.rect(x, handle + 0.009f, 0.013f, 0.003f, 0.646f, rim)
                }
            }
            if (width > 0.68f) {
                val x = side * 0.621f
                b.disk(x, y, 0.06f, 0.655f, rubber, 24)
                b.ring(x, y, 0.04f, 0.05f, 0.625f, 0.65f, rim)
                b.disk(x, y, 0.04f, 0.625f, main, 24)
                b.strip(x, y, x + side * 0.017f, y + 0.031f, 0.006f, 0.62f, white)
            }
            for (i in 0..3) {
                val x = side * (0.155f + i * 0.076f)
                b.rect(x, y - 0.128f, 0.029f, 0.011f, 0.663f, rubber)
                b.rect(x, y - 0.124f, 0.024f, 0.005f, 0.66f, if (i == 1) digits else steel)
            }
        }
        // Umělý horizont. Vnější obruba zakrývá rohy pohyblivého čtverce.
        b.ring(0f, y, 0.084f, 0.123f, 0.614f, 0.624f, rubber)
        b.ring(0f, y, 0.106f, 0.114f, 0.606f, 0.616f, rim)
        b.ring(0f, y, 0.084f, 0.088f, 0.612f, 0.608f, steel)
        for (i in -6..6) {
            val a = i * PI.toFloat() / 12f
            val length = if (i % 2 == 0) 0.014f else 0.007f
            b.strip(sin(a) * 0.089f, y + cos(a) * 0.089f,
                sin(a) * (0.089f + length), y + cos(a) * (0.089f + length), 0.004f, 0.604f, white)
        }
        for (s in -1..1 step 2) {
            b.rect(0.048f * s, y, 0.025f, 0.0035f, 0.605f, amber)
            b.rect(0.024f * s, y - 0.005f, 0.0035f, 0.007f, 0.604f, amber)
        }
        b.rect(0f, y, 0.005f, 0.005f, 0.604f, amber)
    }

    private fun gauge(b: Face, x: Float) {
        b.ring(x, y, 0.098f, 0.11f, 0.622f, 0.68f, rubber)
        b.ring(x, y, 0.092f, 0.099f, 0.628f, 0.62f, rim)
        b.ring(x, y, 0.089f, 0.092f, 0.64f, 0.628f, rubber)
        b.disk(x, y, 0.09f, 0.643f, if (vintage) parchment else screen)
        for (i in 0..32) {
            val a = sweep(i / 32f)
            val major = i % 4 == 0
            val r = if (major) 0.065f else 0.075f
            b.strip(x + cos(a) * r, y + sin(a) * r, x + cos(a) * 0.083f, y + sin(a) * 0.083f,
                if (major) 0.004f else 0.002f, 0.636f, when {
                    x < 0 && i > 28 -> red
                    vintage -> ink
                    else -> white
                })
        }
        b.rect(x, y - 0.044f, 0.041f, 0.019f, 0.629f, screen)
        b.disk(x, y, 0.011f, 0.61f, rim, 12)
        b.disk(x, y, 0.006f, 0.608f, rubber, 12)
        symbol(b, x, if (vintage) ink else digits)
    }

    private fun display(b: Face, x: Float) {
        b.rect(x, y, 0.105f, 0.109f, 0.67f, rubber)
        b.rect(x, y, 0.094f, 0.098f, 0.652f, steel)
        b.rect(x, y, 0.09f, 0.094f, 0.648f, screen)
        for (i in 0..16) {
            val dx = x - 0.071f + 0.142f * i / 16f
            b.rect(dx, y + 0.031f, 0.0014f, if (i % 4 == 0) 0.011f else 0.006f, 0.638f, white)
        }
        b.rect(x, y + 0.063f, 0.072f, 0.011f, 0.638f, muted)
        b.rect(x, y - 0.058f, 0.062f, 0.002f, 0.638f, muted)
        symbol(b, x, digits)
    }

    /** Šipka doprava pro rychloměr, vzhůru pro výškoměr. */
    private fun symbol(b: Face, x: Float, color: Ink) {
        for (s in -1..1 step 2) {
            if (x < 0) b.strip(x - 0.009f, y - 0.074f + 0.009f * s, x + 0.009f, y - 0.074f, 0.004f, 0.632f, color)
            else b.strip(x + s * 0.014f, y - 0.079f, x, y - 0.067f, 0.004f, 0.632f, color)
        }
    }

    private fun bridge(b: Face) {
        // Můstek vzducholodi s dřevěnou konzolou, mosazným madlem a závěsy.
        b.rect(0f, -0.522f, 0.515f, 0.2f, 0.69f, main)
        for (i in 0..6) b.rect(0f, -0.343f - i * 0.044f, 0.515f, 0.003f, 0.68f, wood)
        b.rect(0f, -0.326f, 0.525f, 0.015f, 0.675f, wood)
        b.rect(0f, -0.311f, 0.53f, 0.009f, 0.665f, brass)
        b.rect(0f, -0.346f, 0.136f, 0.016f, 0.656f, brass)
        b.rect(0f, -0.346f, 0.128f, 0.011f, 0.651f, screen)
        for (i in -4..4) b.rect(i * 0.025f, -0.346f, 0.001f, 0.01f, 0.64f, screen)
        for (s in -1..1 step 2) {
            b.strip(0.51f * s, -0.48f, 0.98f * s, 0.65f, 0.009f, 0.86f, wood)
            b.strip(0.68f * s, -0.45f, 1.29f * s, 0.65f, 0.012f, 0.85f, wood)
            b.strip(0.51f * s, -0.48f, 1.62f * s, -0.28f, 0.03f, 0.755f, wood)
            b.strip(0.51f * s, -0.46f, 1.62f * s, -0.26f, 0.018f, 0.74f, brass)
            b.rect(0.501f * s, -0.46f, 0.009f, 0.14f, 0.64f, brass)
            b.rect(0.171f * s, -0.46f, 0.009f, 0.14f, 0.64f, brass)
        }
    }

    private fun helm(): MeshData {
        val b = Face(floatArrayOf(0f, 0f, 1f))
        b.ring(0f, 0f, 0.149f, 0.176f, 1f, 1f, wood)
        b.ring(0f, 0f, 0.165f, 0.173f, 0.996f, 0.988f, brass)
        for (i in 0..7) {
            val a = PI.toFloat() * i / 4f
            val x = cos(a); val y = sin(a)
            b.strip(0f, 0f, 0.206f * x, 0.206f * y, 0.018f, 0.983f, main)
            b.strip(0.177f * x, 0.177f * y, 0.221f * x, 0.221f * y, 0.03f, 0.98f, wood)
            b.disk(0.167f * x, 0.167f * y, 0.014f, 0.975f, brass, 8)
        }
        b.disk(0f, 0f, 0.038f, 0.97f, brass, 16)
        b.disk(0f, 0f, 0.019f, 0.967f, wood, 12)
        return b.build()
    }

    /** Jediná dávka měnících se prvků, bez alokací během letu. Úhly se předávají v radiánech. */
    fun instruments(f: FlightModel, bank: Float, pitch: Float): DynamicBatch {
        moving.clear()
        if (type.drone) return moving
        if (wheel != null) {
            val steam = 0.124f * f.steam
            if (steam > 0f) rect(steam - 0.124f, -0.346f, steam, 0.008f, 0.645f, if (f.steam < 0.15f) red else amber)
            moving.add(wheel, eye[0], eye[1] - 0.58f * 0.5f, eye[2] - 0.5f, 0f, roll = -bank * 6f, scale = 0.5f)
        } else {
            horizon(bank, pitch)
        }
        for (s in -1..1 step 2) {
            val x = s * spacing
            val speed = s < 0
            val fraction = (if (speed) f.speed / speedLimit else f.y / type.ceiling).coerceIn(0f, 1f)
            val value = (if (speed) f.speed * 3.6f else f.y).toInt()
            if (modern) {
                val span = fraction * 0.072f
                if (span > 0f) rect(x - 0.072f + span, y + 0.063f, span, 0.011f, 0.63f, if (speed) green else amber)
                number(value, x, y - 0.014f, 0.052f)
            } else {
                val a = sweep(fraction)
                val u = cos(a); val v = sin(a)
                quad(x + 0.005f * v, y - 0.005f * u, x + 0.073f * u + 0.002f * v, y + 0.073f * v - 0.002f * u,
                    x + 0.073f * u - 0.002f * v, y + 0.073f * v + 0.002f * u, x - 0.005f * v, y + 0.005f * u,
                    0.632f, if (vintage) red else amber)
                number(value, x, y - 0.044f, 0.025f)
            }
        }
        return moving
    }

    private fun horizon(bank: Float, pitch: Float) {
        val u = cos(bank); val v = sin(bank)
        val r = 0.085f
        val level = -pitch / FlightModel.rad(40f) * r
        fun band(a: Float, b: Float, half: Float, d: Float, color: Ink) {
            if (a >= b) return
            quad(-u * half - v * a, y - v * half + u * a, u * half - v * a, y + v * half + u * a,
                u * half - v * b, y + v * half + u * b, -u * half - v * b, y - v * half + u * b, d, color)
        }
        band(-r, minOf(level, r), r, 0.633f, earth)
        band(maxOf(level, -r), r, r, 0.633f, sky)
        for (i in -2..2) {
            val h = level + i * r / 4
            val half = when (i) { 0 -> r; -1, 1 -> 0.016f; else -> 0.031f }
            band(maxOf(-r, h - 0.0018f), minOf(r, h + 0.0018f), half, 0.631f, white)
        }
    }

    private fun number(value: Int, x: Float, y: Float, height: Float) {
        val n = value.coerceIn(0, 9999)
        val count = when { n >= 1000 -> 4; n >= 100 -> 3; n >= 10 -> 2; else -> 1 }
        var rest = n
        for (i in 0 until count) {
            val cx = x + ((count - 1) * 0.5f - i) * 0.748f * height
            val mask = segments[rest % 10]
            rest /= 10
            for (k in 0..6) {
                if (mask and (1 shl k) == 0) continue
                val vertical = k != 0 && k != 3 && k != 6
                val dx = when (k) { 1, 2 -> 0.25f; 4, 5 -> -0.25f; else -> 0f }
                val dy = when (k) { 0 -> 0.5f; 1, 5 -> 0.25f; 2, 4 -> -0.25f; 3 -> -0.5f; else -> 0f }
                val w = if (vertical) 0.067f else 0.245f
                val h = if (vertical) 0.245f else 0.067f
                rect(cx + dx * height, y + dy * height, w * height, h * height, 0.622f, digits)
            }
        }
    }

    private fun rect(x: Float, y: Float, w: Float, h: Float, d: Float, c: Ink) =
        quad(x - w, y - h, x + w, y - h, x + w, y + h, x - w, y + h, d, c)

    private fun quad(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float, d: Float, c: Ink) {
        val x = eye[0]; val y = eye[1]; val z = eye[2] - d
        moving.addQuad(x + x0 * d, y + y0 * d, z, x + x1 * d, y + y1 * d, z,
            x + x2 * d, y + y2 * d, z, x + x3 * d, y + y3 * d, z, c.r, c.g, c.b, c.a, c.a)
    }

    private class Face(val eye: FloatArray) {
        private val mesh = MeshBuilder(1024)
        fun build() = mesh.build()

        fun quad(
            x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float,
            d: Float, e: Float, c: Ink,
        ) {
            val x = eye[0]; val y = eye[1]
            val z = eye[2] - d; val z1 = eye[2] - e
            mesh.quad(x + x0 * d, y + y0 * d, z, x + x1 * d, y + y1 * d, z,
                x + x2 * e, y + y2 * e, z1, x + x3 * e, y + y3 * e, z1, c.r, c.g, c.b, c.a)
        }

        fun rect(x: Float, y: Float, w: Float, h: Float, d: Float, c: Ink) =
            quad(x - w, y - h, x + w, y - h, x + w, y + h, x - w, y + h, d, d, c)

        fun strip(x: Float, y: Float, ex: Float, ey: Float, width: Float, d: Float, c: Ink, far: Float = d) {
            val half = width * 0.5f / kotlin.math.hypot(ex - x, ey - y)
            val dx = (y - ey) * half; val dy = (ex - x) * half
            quad(x - dx, y - dy, ex - dx, ey - dy, ex + dx, ey + dy, x + dx, y + dy, d, far, c)
        }

        fun ring(x: Float, y: Float, inner: Float, outer: Float, d: Float, e: Float, color: Ink) {
            for (i in 0 until 40) {
                val a = i * PI.toFloat() / 20f; val b = (i + 1) * PI.toFloat() / 20f
                quad(x + inner * cos(b), y + inner * sin(b), x + inner * cos(a), y + inner * sin(a),
                    x + outer * cos(a), y + outer * sin(a), x + outer * cos(b), y + outer * sin(b), d, e, color)
            }
        }

        fun disk(x: Float, y: Float, r: Float, d: Float, c: Ink, steps: Int = 40) {
            val cx = eye[0] + x * d; val cy = eye[1] + y * d; val z = eye[2] - d
            val center = mesh.vertex(cx, cy, z, 0f, 0f, 1f, c.r, c.g, c.b, c.a)
            for (i in 0 until steps) {
                val a = i * 2f * PI.toFloat() / steps
                val j = mesh.vertex(cx + cos(a) * r * d, cy + sin(a) * r * d, z, 0f, 0f, 1f, c.r, c.g, c.b, c.a)
                mesh.tri(center, j, if (i == steps - 1) center + 1 else j + 1)
            }
        }
    }

    private class Ink(color: Int, val a: Float = 1f) {
        val r = (color shr 16) / 255f
        val g = (color shr 8 and 255) / 255f
        val b = (color and 255) / 255f
    }

    private companion object {
        val rubber = Ink(0x101822)
        val wood = Ink(0x5B2D18)
        val steel = Ink(0x879FB5, 0.98f)
        val grey = Ink(0xC4CAD1)
        val brass = Ink(0xDAA253, 0.98f)
        val ink = Ink(0x271A12, 0.7f)
        val screen = Ink(0x06121F, 0.7f)
        val muted = Ink(0x274461, 0.7f)
        val parchment = Ink(0xD4BA85, 0.7f)
        val red = Ink(0xD6381B, 0.7f)
        val white = Ink(0xCCE3EB, 0.7f)
        val amber = Ink(0xFFC52A, 0.7f)
        val cyan = Ink(0x65DAF2, 0.7f)
        val green = Ink(0x40DC95, 0.7f)
        val sky = Ink(0x166C9D, 0.7f)
        val earth = Ink(0x794329, 0.7f)
        val segments = intArrayOf(0x3f, 0x06, 0x5b, 0x4f, 0x66, 0x6d, 0x7d, 0x07, 0x7f, 0x6f)
        fun sweep(fraction: Float) = (218f - 256f * fraction) * PI.toFloat() / 180f
    }
}
