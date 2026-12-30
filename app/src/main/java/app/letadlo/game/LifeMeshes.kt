package app.letadlo.game

import kotlin.math.PI

/** Šablony pohyblivých věcí. Příď/obličej míří do -Z, střed spodku v počátku. */
object LifeMeshes {

    val carColors = arrayOf(
        floatArrayOf(0.78f, 0.1f, 0.1f),
        floatArrayOf(0.12f, 0.25f, 0.65f),
        floatArrayOf(0.92f, 0.92f, 0.92f),
        floatArrayOf(0.1f, 0.1f, 0.11f),
        floatArrayOf(0.95f, 0.75f, 0.1f),
        floatArrayOf(0.6f, 0.62f, 0.66f),
    )

    // U stovek instancí se každý vrchol každý snímek transformuje na CPU.
    // Osm sdílených rohů místo šesti samostatných stěn. Nakloněné normály zaoblí hrany.
    private fun MeshBuilder.taper(
        x: Float, y0: Float, z0: Float, w0: Float, l0: Float,
        y1: Float, z1: Float, w1: Float, l1: Float, c: FloatArray,
        roof: FloatArray? = null,
    ) {
        if (c === glass) {
            // Skla mají vlastní rovinné normály kvůli odlesku obzoru.
            for (s in -1..1 step 2) {
                quad(x - w0 * s, y0, z0 + l0 * s, x + w0 * s, y0, z0 + l0 * s,
                    x + w1 * s, y1, z1 + l1 * s, x - w1 * s, y1, z1 + l1 * s, c[0], c[1], c[2], c[3])
                quad(x + w0 * s, y0, z0 + l0 * s, x + w0 * s, y0, z0 - l0 * s,
                    x + w1 * s, y1, z1 - l1 * s, x + w1 * s, y1, z1 + l1 * s, c[0], c[1], c[2], c[3])
            }
        } else {
            val base = vertexCount
            for (row in 0..1) {
                val top = row == 1
                for (k in 0..3) {
                    val sx = if (k == 1 || k == 2) 1f else -1f
                    val sz = if (k < 2) -1f else 1f
                    vertex(
                        x + sx * (if (top) w1 else w0), if (top) y1 else y0,
                        if (top) z1 + sz * l1 else z0 + sz * l0,
                        0.68f * sx, if (top) 0.48f else -0.15f, 0.56f * sz,
                        c[0], c[1], c[2],
                    )
                }
            }
            for (k in 0..3) {
                val a = base + k
                val b = base + (k + 1) % 4
                tri(a, a + 4, b + 4)
                tri(a, b + 4, b)
            }
            if (roof == null) {
                tri(base + 4, base + 7, base + 6)
                tri(base + 4, base + 6, base + 5)
            }
        }
        if (roof != null) {
            quad(x - w1, y1, z1 + l1, x + w1, y1, z1 + l1, x + w1, y1, z1 - l1, x - w1, y1, z1 - l1,
                roof[0], roof[1], roof[2])
        }
    }

    private val glass = floatArrayOf(0.06f, 0.17f, 0.26f, 0.94f)
    private val cream = floatArrayOf(0.95f, 0.94f, 0.87f)
    private val charcoal = floatArrayOf(0.09f, 0.11f, 0.14f)

    /** Varianty: kupé, hatchback, kombi, sedan, taxi, SUV a městský autobus. */
    fun car(variant: Int): MeshData {
        val mb = MeshBuilder(128)
        if (variant >= carColors.size) {
            val paint = floatArrayOf(0.91f, 0.18f, 0.11f)
            mb.taper(0f, 0.39f, 0f, 1.16f, 5.42f, 1.48f, 0f, 1.25f, 5.5f, paint)
            mb.taper(0f, 1.48f, 0f, 1.25f, 5.5f, 2.85f, 0.12f, 1.2f, 5.34f, glass, cream)
            mb.taper(0f, 2.85f, 0.9f, 0.89f, 1.52f, 3.04f, 0.9f, 0.8f, 1.39f, charcoal, cream)
            for (s in -1..1 step 2) {
                val x = 1.265f * s
                mb.quad(x, 1.25f, 5.45f, x, 1.25f, -5.45f, x, 1.48f, -5.45f, x, 1.48f, 5.45f,
                    1f, 0.76f, 0.22f)
                for (j in -1..1) {
                    val z = j * 2.64f
                    mb.quad(x, 1.48f, z + 0.10f, x, 1.48f, z - 0.10f, x * 0.96f, 2.85f, z - 0.10f, x * 0.96f, 2.85f, z + 0.10f,
                        0.08f, 0.11f, 0.16f)
                }
            }
            wheels(mb, 1.25f, 3.6f, 0.5f)
            lights(mb, 0.85f, 5.51f, 0.85f)
            return mb.build()
        }

        val c = carColors[variant]
        val estate = variant == 1 || variant == 2 || variant == 5
        val h = when (variant) { 0 -> 1.33f; 5 -> 1.78f; else -> 1.55f }
        val rear = if (estate) 1.75f else 0.89f
        val nose = if (variant == 0) -0.25f else -0.53f
        val sill = if (variant == 5) 1.09f else 0.94f
        mb.taper(0f, 0.31f, 0f, 0.78f, 2.03f, sill, 0f, 0.86f, 2.1f, c, c)
        mb.taper(0f, sill, if (estate) 0.37f else 0.16f, 0.8f, if (estate) 1.59f else 1.29f,
            h, (rear + nose) / 2f, 0.68f, (rear - nose) / 2f, glass, if (variant == 1) cream else c)
        for (s in -1..1 step 2) {
            val x = s * 0.816f
            val tx = s * 0.696f
            mb.quad(x, sill, 0.37f, x, sill, 0.22f, tx, h, 0.23f, tx, h, 0.38f, 0.09f, 0.12f, 0.16f)
        }
        if (variant == 0) {
            mb.quad(-0.15f, h + 0.012f, rear, 0.15f, h + 0.012f, rear, 0.15f, h + 0.012f, nose, -0.15f, h + 0.012f, nose,
                0.96f, 0.94f, 0.87f)
            mb.quad(-0.15f, sill + 0.012f, -1.13f, 0.15f, sill + 0.012f, -1.13f,
                0.15f, sill + 0.012f, -2.1f, -0.15f, sill + 0.012f, -2.1f, 0.96f, 0.94f, 0.87f)
        }
        if (variant == 4) mb.taper(0f, h, 0f, 0.34f, 0.19f, h + 0.17f, 0f, 0.28f, 0.13f, charcoal, cream)
        mb.quad(-0.4f, 0.41f, -2.09f, -0.38f, 0.72f, -2.11f, 0.38f, 0.72f, -2.11f, 0.4f, 0.41f, -2.09f,
            0.08f, 0.11f, 0.15f)
        wheels(mb, 0.85f, 1.35f, 0.34f)
        lights(mb, 0.61f, 2.11f, 0.73f)
        return mb.build()
    }

    private fun wheels(mb: MeshBuilder, halfW: Float, axle: Float, r: Float) {
        for (side in -1..1 step 2) for (end in -1..1 step 2) {
            val z = end * axle
            val x = side * (halfW + 0.031f)
            val hub = mb.vertex(x, r, z, side.toFloat(), 0f, 0f, 0.68f, 0.72f, 0.79f)
            for (i in 0..7) {
                val a = i * PI.toFloat() / 4f
                val j = mb.vertex(x, r * (1f - kotlin.math.cos(a)), z + r * kotlin.math.sin(a),
                    side.toFloat(), 0f, 0f, 0.035f, 0.042f, 0.053f)
                mb.tri(hub, j, if (i == 7) hub + 1 else j + 1)
            }
            // Z čela i zezadu je pod lemem karoserie vidět běhoun.
            val i = mb.vertex(x - 0.21f * side, 0f, z, 0f, -1f, 0f, 0.04f, 0.05f, 0.06f)
            for (k in -1..1 step 2) {
                val j = mb.vertex(x - 0.21f * side, r, z + k * r, 0f, 0f, k.toFloat(), 0.04f, 0.05f, 0.06f)
                val edge = if (k < 0) hub + 7 else hub + 3
                mb.tri(i, j, edge)
                mb.tri(i, edge, hub + 1)
            }
        }
    }

    /** Přední bílá a zadní červená světla (svítí). */
    private fun lights(mb: MeshBuilder, x: Float, z: Float, y: Float) {
        for (s in -1..1 step 2) {
            val cx = s * x
            mb.quad(cx - 0.18f, y - 0.1f, -z, cx + 0.18f, y - 0.1f, -z, cx + 0.18f, y + 0.1f, -z, cx - 0.18f, y + 0.1f, -z,
                1f, 0.97f, 0.85f, 0.7f)
            mb.quad(cx + 0.18f, y - 0.1f, z, cx - 0.18f, y - 0.1f, z, cx - 0.18f, y + 0.1f, z, cx + 0.18f, y + 0.1f, z,
                0.95f, 0.06f, 0.05f, 0.7f)
        }
    }

    private val shirts = arrayOf(
        floatArrayOf(0.85f, 0.2f, 0.18f),
        floatArrayOf(0.2f, 0.45f, 0.8f),
        floatArrayOf(0.95f, 0.85f, 0.25f),
        floatArrayOf(0.25f, 0.6f, 0.3f),
        floatArrayOf(0.92f, 0.92f, 0.9f),
        floatArrayOf(0.6f, 0.3f, 0.7f),
    )
    private val skins = arrayOf(
        floatArrayOf(0.93f, 0.76f, 0.62f),
        floatArrayOf(0.78f, 0.58f, 0.42f),
        floatArrayOf(0.45f, 0.3f, 0.22f),
    )

    fun person(variant: Int): MeshData {
        val mb = MeshBuilder(64)
        val shirt = shirts[variant % shirts.size]
        val skin = skins[variant % skins.size]
        val pants = if (variant % 2 == 0) floatArrayOf(0.14f, 0.19f, 0.31f) else floatArrayOf(0.25f, 0.22f, 0.2f)
        val stride = if (variant % 2 == 0) 0.15f else -0.13f
        for (s in -1..1 step 2) {
            mb.taper(s * 0.102f, 0f, s * stride, 0.078f, 0.107f, 0.88f, 0f, 0.093f, 0.105f, pants)
            mb.taper(s * 0.255f, 0.84f, -s * stride, 0.048f, 0.065f, 1.415f, 0f, 0.069f, 0.09f, skin)
        }
        mb.taper(0f, 0.81f, 0f, 0.181f, 0.126f, 1.465f, 0f, 0.25f, 0.14f, shirt)
        mb.taper(0f, 1.465f, -0.024f, 0.107f, 0.11f, 1.715f, -0.013f, 0.141f, 0.14f, skin)
        val cap = variant == 1 || variant == 3
        val hair = if (cap) shirt else if (variant == 4) floatArrayOf(0.84f, 0.55f, 0.21f) else charcoal
        mb.taper(0f, 1.685f, 0f, 0.149f, 0.151f, 1.817f, 0f, 0.115f, 0.12f, hair)
        if (cap) mb.quad(-0.135f, 1.69f, -0.14f, 0.135f, 1.69f, -0.14f, 0.118f, 1.67f, -0.25f, -0.118f, 1.67f, -0.25f,
            shirt[0], shirt[1], shirt[2])
        return mb.build()
    }

    fun boat(sail: Boolean): MeshData {
        val mb = MeshBuilder(144)
        // Klínová příď, modrý trup a paluba se světlým lemem.
        mb.hexa8(
            -0.08f, -0.22f, -2.6f, 0.08f, -0.22f, -2.6f, 0.68f, -0.22f, 2.3f, -0.68f, -0.22f, 2.3f,
            -0.16f, 0.56f, -3.2f, 0.16f, 0.56f, -3.2f, 1.08f, 0.56f, 2.56f, -1.08f, 0.56f, 2.56f,
            0.055f, 0.27f, 0.47f,
        )
        mb.hexa8(
            -0.16f, 0.56f, -3.2f, 0.16f, 0.56f, -3.2f, 1.08f, 0.56f, 2.56f, -1.08f, 0.56f, 2.56f,
            -0.18f, 0.83f, -3.35f, 0.18f, 0.83f, -3.35f, 1.14f, 0.83f, 2.63f, -1.14f, 0.83f, 2.63f,
            cream[0], cream[1], cream[2],
        )
        mb.quad(-0.92f, 0.84f, 2.43f, 0.92f, 0.84f, 2.43f, 0.22f, 0.84f, -2.34f, -0.22f, 0.84f, -2.34f,
            0.69f, 0.42f, 0.23f)
        if (sail) {
            mb.taper(0f, 0.84f, -0.3f, 0.065f, 0.065f, 9.5f, -0.3f, 0.048f, 0.048f, cream)
            // Vypouklá plachta zachytává světlo pod dvěma úhly. Barevný lem je čitelný i z výšky.
            mb.quad(0f, 1.6f, -0.23f, 1.04f, 1.6f, 1.15f, 0.92f, 2.7f, 0.98f, 0f, 2.7f, -0.23f,
                0.06f, 0.67f, 0.77f)
            mb.quad(1.04f, 1.6f, 1.15f, 1.24f, 1.6f, 2.86f, 1.05f, 2.7f, 2.45f, 0.92f, 2.7f, 0.98f,
                0.03f, 0.52f, 0.71f)
            mb.quad(0f, 2.7f, -0.23f, 0.92f, 2.7f, 0.98f, 0.42f, 6.32f, 0.31f, 0f, 6.32f, -0.23f,
                0.99f, 0.99f, 0.94f)
            mb.quad(0.92f, 2.7f, 0.98f, 1.05f, 2.7f, 2.45f, 0.48f, 6.32f, 0.95f, 0.42f, 6.32f, 0.31f,
                0.86f, 0.92f, 0.94f)
            mb.triangle(0f, 6.32f, -0.23f, 0.42f, 6.32f, 0.31f, 0f, 9.23f, -0.23f, 1f, 0.4f, 0.1f)
            mb.triangle(0.42f, 6.32f, 0.31f, 0.48f, 6.32f, 0.95f, 0f, 9.23f, -0.23f, 0.95f, 0.32f, 0.07f)
            mb.triangle(0f, 1.5f, -0.38f, 0f, 7.5f, -0.38f, 0.87f, 1.43f, -1.6f, 0.97f, 0.93f, 0.81f)
            mb.triangle(0.87f, 1.43f, -1.6f, 0f, 7.5f, -0.38f, 0.81f, 1.4f, -3.0f, 0.86f, 0.84f, 0.72f)
            mb.triangle(0f, 9.05f, -0.3f, 0f, 9.52f, -0.3f, -0.22f, 9.28f, 0.75f, 0.96f, 0.16f, 0.11f)
            mb.taper(0f, 0.84f, 0.46f, 0.49f, 0.71f, 1.16f, 0.46f, 0.42f, 0.56f, cream)
            mb.taper(0f, 1.16f, 0.47f, 0.26f, 0.37f, 1.2f, 0.47f, 0.26f, 0.37f, charcoal)
        } else {
            mb.taper(0f, 0.84f, 0.57f, 0.54f, 1.10f, 1.18f, 0.57f, 0.54f, 1.10f, cream)
            mb.taper(0f, 1.18f, 0.57f, 0.54f, 1.10f, 1.78f, 0.69f, 0.51f, 0.72f, glass, cream)
            mb.taper(0f, 1.78f, 0.69f, 0.58f, 0.78f, 1.89f, 0.69f, 0.58f, 0.78f, cream)
            mb.taper(0f, 1.89f, 1.15f, 0.04f, 0.04f, 2.67f, 1.15f, 0.03f, 0.03f, charcoal)
            mb.triangle(0f, 2.66f, 1.15f, 0f, 2.38f, 1.15f, -0.26f, 2.52f, 1.94f, 1f, 0.27f, 0.04f)
            mb.taper(0f, 0.36f, 2.74f, 0.25f, 0.23f, 1.03f, 2.74f, 0.22f, 0.24f, charcoal)
        }
        return mb.build()
    }

    /** Raketa: bílé tělo, červená špička, stabilizátory a svítící plamen vzadu (příď v -Z). */
    fun rocket(): MeshData {
        val mb = MeshBuilder(160)
        val st = arrayOf(
            floatArrayOf(-1.3f, 0.02f, 0.02f, 0f),
            floatArrayOf(-0.9f, 0.13f, 0.13f, 0f),
            floatArrayOf(1.1f, 0.13f, 0.13f, 0f),
        )
        mb.loftZ(st, 8) { seg, _ -> if (seg <= 0) floatArrayOf(0.85f, 0.15f, 0.12f) else floatArrayOf(0.92f, 0.92f, 0.9f) }
        mb.box(-0.38f, -0.02f, 0.7f, 0.38f, 0.02f, 1.1f, 0.3f, 0.3f, 0.32f)
        mb.box(-0.02f, -0.38f, 0.7f, 0.02f, 0.38f, 1.1f, 0.3f, 0.3f, 0.32f)
        val flame = arrayOf(
            floatArrayOf(1.12f, 0.16f, 0.16f, 0f),
            floatArrayOf(1.9f, 0.1f, 0.1f, 0f),
            floatArrayOf(2.6f, 0.02f, 0.02f, 0f),
        )
        mb.loftZ(flame, 6, capBack = false) { _, _ -> floatArrayOf(1f, 0.7f, 0.25f, 0.7f) }
        return mb.build()
    }

    /** Letecká puma: tmavé tělo, zakulacená špička a křížové stabilizátory (příď v -Z). */
    fun bomb(): MeshData {
        val mb = MeshBuilder(160)
        val st = arrayOf(
            floatArrayOf(-1.15f, 0.08f, 0.08f, 0f),
            floatArrayOf(-0.9f, 0.3f, 0.3f, 0f),
            floatArrayOf(0.3f, 0.36f, 0.36f, 0f),
            floatArrayOf(1.0f, 0.12f, 0.12f, 0f),
        )
        mb.loftZ(st, 10) { _, _ -> floatArrayOf(0.24f, 0.27f, 0.19f) }
        mb.box(-0.55f, -0.03f, 0.75f, 0.55f, 0.03f, 1.3f, 0.2f, 0.22f, 0.16f)
        mb.box(-0.03f, -0.55f, 0.75f, 0.03f, 0.55f, 1.3f, 0.2f, 0.22f, 0.16f)
        mb.box(-0.37f, -0.05f, -0.3f, 0.37f, 0.05f, -0.2f, 0.75f, 0.65f, 0.15f)
        return mb.build()
    }

    /**
     * Zaměřovač v rovině XY: kruh, tečka uprostřed, čtyři čárky a „křidélka". Bílý – barví se
     * v shaderu. S [grow] jsou čáry o tolik širší: tmavý obrys, díky kterému je vidět i na sněhu.
     */
    fun reticle(grow: Float = 0f): MeshData {
        val mb = MeshBuilder(256)
        val inner = 0.91f - grow
        val outer = 1f + grow
        val seg = 40
        for (k in 0 until seg) {
            val a0 = (2 * PI * k / seg).toFloat()
            val a1 = (2 * PI * (k + 1) / seg).toFloat()
            val c0 = kotlin.math.cos(a0); val s0 = kotlin.math.sin(a0)
            val c1 = kotlin.math.cos(a1); val s1 = kotlin.math.sin(a1)
            mb.quad(c0 * inner, s0 * inner, 0f, c0 * outer, s0 * outer, 0f,
                c1 * outer, s1 * outer, 0f, c1 * inner, s1 * inner, 0f, 1f, 1f, 1f)
        }
        fun bar(x0: Float, y0: Float, x1: Float, y1: Float) = mb.quad(
            x0 - grow, y0 - grow, 0f, x1 + grow, y0 - grow, 0f, x1 + grow, y1 + grow, 0f, x0 - grow, y1 + grow, 0f, 1f, 1f, 1f,
        )
        bar(-0.06f, -0.06f, 0.06f, 0.06f)
        bar(-0.045f, 1.14f, 0.045f, 1.5f)
        bar(-0.045f, -1.5f, 0.045f, -1.14f)
        bar(1.14f, -0.045f, 1.5f, 0.045f)
        bar(-1.5f, -0.045f, -1.14f, 0.045f)
        bar(-2.4f, -0.045f, -1.8f, 0.045f)
        bar(1.8f, -0.045f, 2.4f, 0.045f)
        bar(-1.89f, -0.3f, -1.8f, 0.045f)
        bar(1.8f, -0.3f, 1.89f, 0.045f)
        return mb.build()
    }

    /** Zlaté ozubené kolo v rovině XY (svítí), poloměr ~6 m. */
    fun gear(): MeshData {
        val mb = MeshBuilder(512)
        val teeth = 12
        val r0 = 4.6f
        val r1 = 6f
        val t = 0.7f
        val gold = floatArrayOf(1f, 0.78f, 0.25f)
        val seg = teeth * 2
        for (k in 0 until seg) {
            val a0 = (2 * PI * k / seg).toFloat()
            val a1 = (2 * PI * (k + 1) / seg).toFloat()
            val c0 = kotlin.math.cos(a0); val s0 = kotlin.math.sin(a0)
            val c1 = kotlin.math.cos(a1); val s1 = kotlin.math.sin(a1)
            // věnec kola s otvorem uprostřed
            for (z in floatArrayOf(-t, t)) {
                mb.quad(c0 * 1.6f, s0 * 1.6f, z, c0 * r0, s0 * r0, z, c1 * r0, s1 * r0, z, c1 * 1.6f, s1 * 1.6f, z, gold[0], gold[1], gold[2], 0.75f)
            }
            mb.quad(c0 * r0, s0 * r0, -t, c0 * r0, s0 * r0, t, c1 * r0, s1 * r0, t, c1 * r0, s1 * r0, -t, gold[0] * 0.8f, gold[1] * 0.8f, gold[2] * 0.8f, 0.75f)
            mb.quad(c0 * 1.6f, s0 * 1.6f, -t, c1 * 1.6f, s1 * 1.6f, -t, c1 * 1.6f, s1 * 1.6f, t, c0 * 1.6f, s0 * 1.6f, t, 0.6f, 0.45f, 0.15f, 0.75f)
            if (k % 2 == 0) {
                // zub
                val m0 = a0 + (a1 - a0) * 0.12f
                val m1 = a1 - (a1 - a0) * 0.12f
                val q0c = kotlin.math.cos(m0); val q0s = kotlin.math.sin(m0)
                val q1c = kotlin.math.cos(m1); val q1s = kotlin.math.sin(m1)
                mb.hexa8(
                    q0c * r0, q0s * r0, -t, q0c * r1, q0s * r1, -t, q0c * r1, q0s * r1, t, q0c * r0, q0s * r0, t,
                    q1c * r0, q1s * r0, -t, q1c * r1, q1s * r1, -t, q1c * r1, q1s * r1, t, q1c * r0, q1s * r0, t,
                    gold[0], gold[1], gold[2], 0.75f,
                )
            }
        }
        // paprsky
        for (k in 0 until 4) {
            val a = (PI / 4 + k * PI / 2).toFloat()
            mb.bladeZ(a, 0.8f, r0, 0.9f, 1.2f, gold[0] * 0.9f, gold[1] * 0.9f, gold[2] * 0.9f)
        }
        return mb.build()
    }

    /** Železná dělová koule. */
    fun shell(): MeshData {
        val mb = MeshBuilder(64)
        mb.puff(0f, -0.35f, 0f, 0.55f, 0.55f, 0.18f)
        mb.blob(0f, -0.35f, 0f, 0.5f, 0.42f, 6, 0.16f, 0.16f, 0.17f)
        return mb.build()
    }

    fun brackets(): MeshData {
        val mb = MeshBuilder(64)
        for (edge in 0..1) {
            val width = if (edge == 0) 0.16f else 0.082f
            val v = if (edge == 0) 0.065f else 1f
            for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) {
                val x0 = sx * (1f - width)
                val x1 = sx * (1f + width)
                val y0 = sy * (1f - width)
                val y1 = sy * (1f + width)
                val corner = 0.54f - width
                mb.quad(sx * corner, y0, 0f, x1, y0, 0f, x1, y1, 0f, sx * corner, y1, 0f, v, v, v)
                mb.quad(x0, sy * corner, 0f, x1, sy * corner, 0f, x1, y0, 0f, x0, y0, 0f, v, v, v)
            }
        }
        return mb.build()
    }

    /** Kosočtverečná značka cíle (billboard). */
    fun diamond(): MeshData {
        val mb = MeshBuilder(32)
        mb.quad(0f, -1f, 0f, 0.7f, 0f, 0f, 0f, 1f, 0f, -0.7f, 0f, 0f, 1f, 1f, 1f)
        mb.quad(0f, -0.55f, 0.01f, 0.38f, 0f, 0.01f, 0f, 0.55f, 0.01f, -0.38f, 0f, 0.01f, 0.15f, 0.15f, 0.15f)
        mb.quad(0f, -0.38f, 0.02f, 0.26f, 0f, 0.02f, 0f, 0.38f, 0.02f, -0.26f, 0f, 0.02f, 1f, 1f, 1f)
        return mb.build()
    }

    /** Pozemní a vzdušné terče (viz [TargetStyle]). Střed spodku v počátku. */
    fun target(style: Int): MeshData {
        val mb = MeshBuilder(256)
        when (style) {
            TargetStyle.RADAR -> {
                mb.box(-4f, 0f, -4f, 4f, 3f, 4f, 0.35f, 0.4f, 0.3f, bottom = false)
                mb.box(-0.4f, 3f, -0.4f, 0.4f, 9f, 0.4f, 0.5f, 0.5f, 0.52f, bottom = false)
                mb.hexa8(
                    -5f, 8f, -0.5f, 5f, 8f, -0.5f, 5f, 8f, 0.4f, -5f, 8f, 0.4f,
                    -5f, 13f, -1.6f, 5f, 13f, -1.6f, 5f, 13f, -0.7f, -5f, 13f, -0.7f,
                    0.85f, 0.85f, 0.88f,
                )
                mb.box(-0.6f, 13f, -1.4f, 0.6f, 14f, -0.6f, 0.9f, 0.15f, 0.12f, 0.7f, 0.9f, 0.15f, 0.12f)
            }
            TargetStyle.FUEL -> {
                for ((i, x) in floatArrayOf(-8f, 0f, 8f).withIndex()) {
                    mb.cylinderY(x, 0f, 0f, 3.6f, 9f, 3.6f, 10, 0.88f, 0.88f, 0.86f)
                    mb.cylinderY(x, 9f, 0f, 3.6f, 10.2f, 1.5f, 10, if (i == 1) 0.85f else 0.7f, 0.18f, 0.12f)
                }
                mb.box(-11f, 0f, -0.5f, 11f, 1f, 0.5f, 0.35f, 0.35f, 0.37f, bottom = false)
            }
            TargetStyle.TANK -> {
                val o = floatArrayOf(0.33f, 0.37f, 0.22f)
                mb.box(-1.8f, 0f, -3.4f, 1.8f, 1.5f, 3.4f, o[0], o[1], o[2], bottom = false)
                mb.box(-2.1f, 0f, -3.2f, -1.6f, 1.1f, 3.2f, 0.12f, 0.12f, 0.12f, bottom = false)
                mb.box(1.6f, 0f, -3.2f, 2.1f, 1.1f, 3.2f, 0.12f, 0.12f, 0.12f, bottom = false)
                mb.box(-1.2f, 1.5f, -1.4f, 1.2f, 2.5f, 1.4f, o[0] * 0.9f, o[1] * 0.9f, o[2] * 0.9f, bottom = false)
                mb.box(-0.15f, 1.85f, -5.6f, 0.15f, 2.15f, -1.2f, 0.2f, 0.2f, 0.18f)
            }
            TargetStyle.FACTORY -> {
                val brick = floatArrayOf(0.62f, 0.32f, 0.24f)
                mb.box(-22f, 0f, -14f, 22f, 12f, 14f, brick[0], brick[1], brick[2], 1f, 0.3f, 0.3f, 0.32f, bottom = false)
                mb.box(-22f, 12f, -14f, -8f, 17f, 14f, brick[0] * 0.9f, brick[1] * 0.9f, brick[2] * 0.9f, 1f, 0.3f, 0.3f, 0.32f, bottom = false)
                for (x in floatArrayOf(4f, 14f)) {
                    mb.cylinderY(x, 12f, 6f, 2.2f, 42f, 1.6f, 8, 0.55f, 0.3f, 0.24f)
                    mb.cylinderY(x, 42f, 6f, 1.7f, 43.5f, 1.7f, 8, 0.15f, 0.15f, 0.15f)
                }
                for (z in floatArrayOf(-17f, 17f)) {
                    mb.cylinderY(-14f, 0f, z, 3f, 8f, 3f, 8, 0.75f, 0.75f, 0.72f)
                }
            }
            else -> {
                // Střed balonu je po posunutí modelu přesně v g.y, stejně jako kolize.
                val red = floatArrayOf(0.99f, 0.095f, 0.045f)
                val ivory = floatArrayOf(1f, 0.96f, 0.82f)
                val gold = floatArrayOf(1f, 0.6f, 0.06f)
                val dark = floatArrayOf(0.09f, 0.14f, 0.23f)
                // Svislé díly s bílým pruhem po obvodu, tmavá obroučka a vázání.
                val bands = floatArrayOf(-89.5f, -69f, -45f, -18f, -12f, 12f, 18f, 45f, 69f, 89.5f)
                for (i in 0 until 16) {
                    val a0 = i * (PI / 8).toFloat()
                    val a1 = (i + 1) * (PI / 8).toFloat()
                    val x0 = kotlin.math.cos(a0); val x1 = kotlin.math.cos(a1)
                    val z0 = kotlin.math.sin(a0); val z1 = kotlin.math.sin(a1)
                    for (j in 0 until bands.lastIndex) {
                        val rgb = when (j) {
                            0 -> dark
                            3, 5 -> gold
                            4 -> ivory
                            8 -> red
                            else -> if (i % 4 < 2) red else ivory
                        }
                        val h0 = FlightModel.rad(bands[j])
                        val h1 = FlightModel.rad(bands[j + 1])
                        val r0 = 7.55f * kotlin.math.cos(h0)
                        val r1 = 7.55f * kotlin.math.cos(h1)
                        val y0 = 2f + 7.85f * kotlin.math.sin(h0)
                        val y1 = 2f + 7.85f * kotlin.math.sin(h1)
                        mb.quad(x0 * r0, y0, z0 * r0, x0 * r1, y1, z0 * r1, x1 * r1, y1, z1 * r1,
                            x1 * r0, y0, z1 * r0, rgb[0], rgb[1], rgb[2])
                    }
                }
                mb.cylinderY(0f, -6.9f, 0f, 0.4f, -5.3f, 0.96f, 8, dark[0], dark[1], dark[2])
                mb.box(-0.09f, -14f, -0.09f, 0.09f, -6f, 0.09f, 0.28f, 0.26f, 0.25f)
                mb.box(-0.55f, -14f, -0.55f, 0.55f, -12.8f, 0.55f, 1f, 0.52f, 0.03f)
            }
        }
        return mb.build()
    }

    /** Heliport nemocnice: bílý kruh s červeným křížem (y = 0). */
    fun helipad(): MeshData {
        val mb = MeshBuilder(128)
        val seg = 24
        for (k in 0 until seg) {
            val a0 = (2 * PI * k / seg).toFloat()
            val a1 = (2 * PI * (k + 1) / seg).toFloat()
            mb.triangle(0f, 0f, 0f, kotlin.math.cos(a1) * 12f, 0f, kotlin.math.sin(a1) * 12f,
                kotlin.math.cos(a0) * 12f, 0f, kotlin.math.sin(a0) * 12f, 0.92f, 0.92f, 0.9f)
        }
        mb.box(-1.6f, 0.02f, -6f, 1.6f, 0.06f, 6f, 0.85f, 0.1f, 0.1f)
        mb.box(-6f, 0.02f, -1.6f, 6f, 0.06f, 1.6f, 0.85f, 0.1f, 0.1f)
        return mb.build()
    }

    /** Tři lopatky elektrárny v rovině XY (osa otáčení Z) a náboj. */
    fun turbineBlades(radius: Float): MeshData {
        val mb = MeshBuilder(128)
        for (i in 0 until 3) {
            val a = (2 * PI * i / 3).toFloat()
            mb.bladeZ(a, 1f, radius * 0.35f, 2.6f, 0.5f, 0.93f, 0.93f, 0.93f)
            mb.bladeZ(a, radius * 0.35f, radius * .86f, 1.5f, .35f, .93f, .93f, .93f)
            mb.bladeZ(a, radius * .86f, radius * .94f, 1.5f, .35f, .96f, .19f, .055f)
            mb.bladeZ(a, radius * .94f, radius, 1.5f, .35f, .93f, .93f, .93f)
        }
        mb.box(-1.4f, -1.4f, -1.6f, 1.4f, 1.4f, 1.2f, 0.9f, 0.9f, 0.9f)
        return mb.build()
    }
}
