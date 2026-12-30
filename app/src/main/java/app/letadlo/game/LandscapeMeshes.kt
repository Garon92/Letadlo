package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Malé opakované objekty. Sdílené vrcholy drží spotřebu paměti nízko i v hustém lese. */
internal object LandscapeMeshes {
    private const val SIDES = 6
    private const val DIRECTIONS = SIDES * 4
    private val dx = FloatArray(DIRECTIONS) { cos(2 * PI * it / DIRECTIONS).toFloat() }
    private val dz = FloatArray(DIRECTIONS) { sin(2 * PI * it / DIRECTIONS).toFloat() }

    private fun key(t: Tree) = Noise.hash(t.x.toInt(), t.z.toInt(), 392)
    private fun arms(key: Int) = 1 + ((key and 255) / 255f * 2.9f).toInt()
    fun cactusArms(t: Tree) = arms(key(t))

    fun add(mb: MeshBuilder, t: Tree) {
        val key = key(t)
        val start = (key ushr 1) % DIRECTIONS
        val warmth = (key and 255) / 255f
        val s = t.shade
        when (t.kind) {
            PropKind.CONIFER -> {
                trunk(mb, t, false)
                // Tři patra s pootočenými cípy. Na slunci se barva mění od modrozelené ke smrkové.
                val r = (0.075f + 0.075f * warmth) * s
                val g = (0.34f + 0.06f * warmth) * s
                val b = (0.26f - 0.09f * warmth) * s
                branches(mb, t, start, 0.20f, 0.66f, 1f, r, g, b)
                branches(mb, t, start + 2, 0.41f, 0.82f, 0.79f, r * 1.16f, g * 1.12f, b)
                branches(mb, t, start, 0.61f, 1f, 0.57f, r * 1.53f, g * 1.28f, b)
            }
            PropKind.DECIDUOUS -> {
                trunk(mb, t, false)
                crown(mb, t, start, 0.23f, (0.16f + 0.19f * warmth) * s, (0.47f + 0.10f * warmth) * s, 0.16f * s)
            }
            PropKind.BIRCH -> {
                trunk(mb, t, true)
                crown(mb, t, start, 0.34f, (0.45f + 0.17f * warmth) * s, 0.66f * s, 0.20f * s)
            }
            PropKind.BUSH -> crown(mb, t, start, 0f, 0.29f * s, 0.49f * s, 0.16f * s)
            PropKind.ROCK -> crown(mb, t, start, -0.22f, 0.48f * s, 0.49f * s, 0.50f * s)
            PropKind.SANDSTONE -> crown(mb, t, start, -0.22f, 0.70f * s, 0.41f * s, 0.27f * s)
            PropKind.SAGE -> crown(mb, t, start, 0f, 0.48f * s, 0.52f * s, 0.33f * s)
            PropKind.CACTUS -> cactus(mb, t, start, arms(key))
            else -> Unit
        }
    }

    private fun trunk(mb: MeshBuilder, t: Tree, birch: Boolean) {
        val radius = 0.16f + t.height * 0.018f
        val r = if (birch) 0.87f else 0.34f
        val g = if (birch) 0.85f else 0.22f
        val b = if (birch) 0.78f else 0.15f
        val first = mb.vertexCount
        for (i in 0..3) {
            val x = dx[i * 6]
            val z = dz[i * 6]
            mb.vertex(t.x + x * radius, t.y, t.z + z * radius, x, 0f, z, r, g, b)
            mb.vertex(t.x + x * radius * 0.5f, t.y + t.height * 0.51f, t.z + z * radius * 0.5f, x, 0f, z, r, g, b)
        }
        for (i in 0..3) {
            val a = first + i * 2
            val b0 = first + (i + 1) % 4 * 2
            mb.tri(a, a + 1, b0)
            mb.tri(a + 1, b0 + 1, b0)
        }
    }

    /** Saguaro: žebrovaný sloup a jedna až tři ramena, každé jinak vysoko. */
    private fun cactus(mb: MeshBuilder, t: Tree, start: Int, arms: Int) {
        val r = 0.22f + t.height * 0.035f
        val shade = t.shade * 0.92f
        column(mb, t.x, t.y, t.z, r, t.height, shade)
        for (i in 0 until arms) {
            val k = (start + i * 9) % DIRECTIONS
            val reach = r * 2.2f + t.height * 0.07f
            val low = t.height * (0.36f + 0.09f * i)
            val x = t.x + dx[k] * reach
            val z = t.z + dz[k] * reach
            // vodorovná spojka ke kmeni
            val first = mb.vertexCount
            for (end in 0..1) for (side in 0..3) {
                val up = if (side == 0) 1f else if (side == 2) -1f else 0f
                val out = if (side == 1) 1f else if (side == 3) -1f else 0f
                val c = if (end == 0) reach * 0.12f else reach
                mb.vertex(
                    t.x + dx[k] * c - dz[k] * out * r * 0.62f, t.y + low + up * r * 0.62f, t.z + dz[k] * c + dx[k] * out * r * 0.62f,
                    -dz[k] * out, up, dx[k] * out, 0.27f * shade, 0.43f * shade, 0.22f * shade,
                )
            }
            for (side in 0..3) {
                val a = first + side
                val b = first + (side + 1) % 4
                mb.tri(a, a + 4, b)
                mb.tri(b, a + 4, b + 4)
            }
            column(mb, x, t.y + low - r * 0.5f, z, r * 0.72f, t.height * (0.30f + 0.12f * (i % 2)), shade)
        }
    }

    /** Sloup se zaobleným vrškem. */
    private fun column(mb: MeshBuilder, x: Float, y: Float, z: Float, r: Float, h: Float, s: Float) {
        val top = mb.vertex(x, y + h, z, 0f, 1f, 0f, 0.42f * s, 0.56f * s, 0.30f * s)
        val first = mb.vertexCount
        for (i in 0 until SIDES) {
            val k = i * 4
            // střídání světlých a tmavých hran naznačí žebra
            val c = s * if (i % 2 == 0) 1.12f else 0.80f
            mb.vertex(x + dx[k] * r, y, z + dz[k] * r, dx[k], 0f, dz[k], 0.25f * c, 0.40f * c, 0.20f * c)
            mb.vertex(x + dx[k] * r, y + h - r * 0.9f, z + dz[k] * r, dx[k] * 0.9f, 0.43f, dz[k] * 0.9f, 0.29f * c, 0.46f * c, 0.23f * c)
        }
        for (i in 0 until SIDES) {
            val a = first + i * 2
            val b = first + (i + 1) % SIDES * 2
            mb.tri(a, a + 1, b)
            mb.tri(a + 1, b + 1, b)
            mb.tri(b + 1, a + 1, top)
        }
    }

    private fun branches(
        mb: MeshBuilder, t: Tree, start: Int, bottom: Float, top: Float, width: Float,
        r: Float, g: Float, b: Float,
    ) {
        val apex = mb.vertex(t.x, t.y + t.height * top, t.z, 0f, 1f, 0f, r * 1.2f, g, b)
        val base = mb.vertex(t.x, t.y + t.height * bottom, t.z, 0f, -1f, 0f, r * 0.5f, g * 0.5f, b * 0.5f)
        val first = mb.vertexCount
        for (i in 0 until SIDES) {
            val k = (start + i * 4) % DIRECTIONS
            val cr = t.radius * width
            val y = t.y + t.height * (bottom + if (i % 2 == 0) 0.035f else 0f)
            val s = if (i % 2 == 0) 0.95f else 0.77f
            mb.vertex(t.x + dx[k] * cr, y, t.z + dz[k] * cr,
                dx[k] * 0.89f, 0.456f, dz[k] * 0.89f, r * s, g * s, b * s)
            val next = first + (i + 1) % SIDES
            mb.tri(next, first + i, apex)
            mb.tri(first + i, next, base)
        }
    }

    /** Nepravidelná koruna i obroušený balvan. Dva prstence, každý má jiný obrys a posun. */
    private fun crown(mb: MeshBuilder, t: Tree, start: Int, bottom: Float, r: Float, g: Float, b: Float) {
        val stone = t.kind.stone
        val h = t.height * (1f - bottom)
        val y = t.y + bottom * t.height
        val xOff = dx[start] * t.radius * 0.24f
        val zOff = dz[start] * t.radius * 0.24f
        val apex = mb.vertex(t.x + xOff, t.y + t.height, t.z + zOff, 0f, 1f, 0f, r * 1.18f, g * 1.03f, b)
        val base = mb.vertex(t.x, y, t.z, 0f, -1f, 0f, r * 0.62f, g * 0.68f, b * 0.74f)
        val first = mb.vertexCount
        for (i in 0 until SIDES) {
            val k = (start + i * 4) % DIRECTIONS
            val n = (k + 1) % DIRECTIONS
            val low = if (stone) 0.25f else 0.32f
            val rr = t.radius * if (i % 2 == 0) 1f else 0.89f
            val shade = 0.74f + 0.10f * dz[k]
            mb.vertex(t.x + dx[k] * rr, y + h * (low + 0.08f * dx[n]), t.z + dz[k] * rr,
                dx[k] * 0.98f, -0.20f, dz[k] * 0.98f, r * shade, g * shade, b * shade)
            val cr = t.radius * (0.70f + 0.08f * dx[k])
            mb.vertex(t.x + xOff + dx[n] * cr, y + h * (0.77f + 0.10f * dz[n]), t.z + zOff + dz[n] * cr,
                dx[n] * 0.79f, 0.61f, dz[n] * 0.79f, r, g, b)
            val a = first + i * 2
            val next = first + (i + 1) % SIDES * 2
            mb.tri(a, next, base)
            mb.tri(a, a + 1, next)
            mb.tri(a + 1, next + 1, next)
            mb.tri(next + 1, a + 1, apex)
        }
    }

    /** Uzavřená kupa s mírně odkloněnou špičkou. Spodek opisuje objem [Cloud.mistAt]. */
    fun cloud(mb: MeshBuilder, c: Cloud, lod: CloudLod = CloudLod.NEAR) {
        val sides = lod.sides
        val step = DIRECTIONS / sides
        val phase = (Noise.hash(c.x.toInt(), c.z.toInt(), 391) ushr 1) % DIRECTIONS
        val leanX = dx[phase] * c.rx * 0.10f
        val leanZ = dz[phase] * c.rx * 0.10f
        val top = mb.vertex(c.x + leanX, c.y + c.ry, c.z + leanZ, 0f, 1f, 0f, c.shade, c.shade, c.shade)
        val y = c.y - 0.37f * c.ry
        val base = mb.vertex(c.x, y, c.z, 0f, -1f, 0f, c.shade * 0.75f, c.shade * 0.80f, c.shade * 0.88f)
        for (i in lod.levels.indices) {
            val h = lod.levels[i]
            val foot = i == lod.levels.lastIndex
            val r = lod.radii[i]
            val ny = lod.slopes[i] * c.rx / c.ry
            val inv = 1f / sqrt(r * r + ny * ny)
            val light = c.shade * (0.86f + 0.15f * h)
            val cx = c.x + leanX * h * h
            val cz = c.z + leanZ * h * h
            val first = mb.vertexCount
            for (s in 0 until sides) {
                val k = step * s
                val radius = r * c.rx * (0.96f + 0.04f * dx[(3 * k + phase) % DIRECTIONS])
                mb.vertex(cx + radius * dx[k], c.y + c.ry * h, cz + radius * dz[k],
                    r * dx[k] * inv, ny * inv, r * dz[k] * inv, light, light * 1.02f, light * 1.04f)
                val a = first + s
                val b = first + (s + 1) % sides
                if (i == 0) {
                    mb.tri(top, b, a)
                } else {
                    mb.tri(a - sides, b - sides, b)
                    mb.tri(a - sides, b, a)
                }
                if (foot) mb.tri(a, b, base)
            }
        }
    }
}

/** Prstence od vrcholu dolů. Oba profily sdílejí špičku, spodek, náklon i odstín. */
internal enum class CloudLod(val sides: Int, val levels: FloatArray, val radii: FloatArray, val slopes: FloatArray) {
    NEAR(
        12,
        floatArrayOf(0.90f, 0.62f, 0.23f, -0.07f, -0.29f),
        floatArrayOf(0.44f, 0.79f, 0.97f, 0.94f, 0.61f),
        floatArrayOf(0.90f, 0.62f, 0.18f, -0.42f, -0.91f),
    ),
    // Dva nejširší prstence nahrazuje jeden. Poloměr větší o 2 % kompenzuje plošší boky osmiúhelníku.
    FAR(
        8,
        floatArrayOf(0.85f, 0.48f, 0f, -0.29f),
        floatArrayOf(0.55f, 0.89f, 0.99f, 0.645f),
        floatArrayOf(0.85f, 0.46f, -0.28f, -0.91f),
    );

    val vertices = sides * levels.size + 2
    val indices = sides * levels.size * 6
}
