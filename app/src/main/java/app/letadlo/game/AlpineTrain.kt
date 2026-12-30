package app.letadlo.game

/** Čtyřvozová horská jednotka. Příď +X, styky kol s kolejnicemi y=0, z=±0,775 m. */
internal object AlpineTrain {
    private val red = floatArrayOf(0.99f, 0.045f, 0.065f, 1f)
    private val white = floatArrayOf(0.98f, 0.98f, 0.93f, 1f)
    private val dark = floatArrayOf(0.055f, 0.074f, 0.098f, 1f)
    private val glass = floatArrayOf(0.025f, 0.095f, 0.155f, 0.94f)
    // V materiálu pohyblivých objektů značí alfa pod 0,9 vlastní světlo.
    private val window = floatArrayOf(0.83f, 0.63f, 0.36f, 0.7f)
    private val shade = floatArrayOf(0.63f, 0.44f, 0.24f, 0.7f)
    private val head = floatArrayOf(1f, 0.97f, 0.86f, 0.7f)
    private val tail = floatArrayOf(1f, 0.025f, 0.02f, 0.7f)

    val mesh: MeshData by lazy {
        val m = MeshBuilder(960)
        for (dir in -1..1 step 2) {
            val d = dir.toFloat()
            m.coach(d, false)
            m.coach(d, true)
            m.cab(d)
        }
        // Zapuštěné měchy ve třech spárách mezi vozy.
        for (i in -1..1) m.block(22f * i, 0.34f, 1.16f, 0.91f, 3.42f, dark)
        m.build()
    }

    /** Podélné plochy jsou na obou stranách zrcadlené včetně normál. */
    private fun MeshBuilder.sides(
        x0: Float, x1: Float, y0: Float, y1: Float, z0: Float, z1: Float, c: FloatArray,
    ) {
        for (s in -1..1 step 2) {
            val a = if (s > 0) minOf(x0, x1) else maxOf(x0, x1)
            val b = if (s > 0) maxOf(x0, x1) else minOf(x0, x1)
            quad(a, y0, s * z0, b, y0, s * z0, b, y1, s * z1, a, y1, s * z1,
                c[0], c[1], c[2], c[3])
        }
    }

    private fun MeshBuilder.coach(d: Float, driving: Boolean) {
        val start = if (driving) 22.32f else 0.32f
        val end = if (driving) 41.2f else 21.68f
        val a = start * d
        val b = end * d
        sides(a, b, 0.68f, 1.52f, 1.41f, 1.48f, red)
        sides(a, b, 1.52f, 1.86f, 1.48f, 1.48f, white)
        sides(a, b, 1.86f, 3.17f, 1.48f, 1.42f, dark)
        sides(a, b, 3.17f, 3.72f, 1.42f, 1.09f, red)
        quad(a, 3.72f, d * 1.09f, b, 3.72f, d * 1.09f, b, 3.72f, -d * 1.09f, a, 3.72f, -d * 1.09f,
            red[0], red[1], red[2])
        quad(a, 0.68f, -d * 1.41f, b, 0.68f, -d * 1.41f, b, 0.68f, d * 1.41f, a, 0.68f, d * 1.41f,
            0.14f, 0.08f, 0.095f)

        // Hrany v mezeře zakrývají měchy, vidět je jen obvod čela.
        fun endWall(x: Float, sign: Float) {
            fun row(y: Float, width: Float, r: Float) {
                val i = vertex(x, y, width * sign, sign, 0f, 0f, r, 0.03f, 0.05f)
                vertex(x, y, -width * sign, sign, 0f, 0f, r, 0.03f, 0.05f)
                if (y > 0.68f) {
                    tri(i - 2, i - 1, i + 1)
                    tri(i - 2, i + 1, i)
                }
            }
            row(0.68f, 1.41f, 0.34f)
            row(1.52f, 1.48f, 0.41f)
            row(1.86f, 1.48f, 0.41f)
            row(3.17f, 1.42f, 0.5f)
            row(3.72f, 1.09f, 0.65f)
        }
        endWall(a, -d)
        if (!driving) endWall(b, d)

        val door = start + 1.9f
        sides(d * (door - 0.84f), d * (door + 0.84f), 0.76f, 3.17f, 1.54f, 1.49f, white)
        sides(d * (door - 0.62f), d * (door + 0.62f), 1.83f, 2.98f, 1.56f, 1.54f, glass)
        val count = if (driving) 5 else 6
        val step = (end - start - 3.65f) / count
        for (k in 0 until count) {
            val x = start + 3.25f + k * step
            val pane = if (k % 3 == 1) shade else window
            sides(d * x, d * (x + step - 0.34f), 1.98f, 3.05f, 1.52f, 1.47f, pane)
        }

        bogie(d * (start + 3.35f))
        bogie(d * (end - if (driving) 1.25f else 3.35f))
        // Klimatizace se třemi mřížkami. Ze vzduchu přeruší dlouhou červenou plochu.
        val ac = d * (start + 8.6f)
        block(ac, 2.45f, 0.72f, 3.71f, 3.985f, white)
        for (k in -1..1) {
            val x = ac + k * 0.88f
            quad(x - 0.25f, 4.01f, 0.53f, x + 0.25f, 4.01f, 0.53f,
                x + 0.25f, 4.01f, -0.53f, x - 0.25f, 4.01f, -0.53f, 0.21f, 0.27f, 0.34f)
        }
        if (driving) {
            // Bílý šíp přes střechu obou řídicích vozů.
            for (s in -1..1 step 2) {
                val z = d * s * 1.08f
                val x0 = if (s > 0) 37.25f else 38.35f
                val x1 = if (s > 0) 38.35f else 37.25f
                quad(d * x0, 3.76f, z, d * x1, 3.76f, z,
                    d * (x1 + 1.57f), 3.76f, 0f, d * (x0 + 1.57f), 3.76f, 0f, 1f, 1f, 0.96f)
            }
        } else {
            // Nízký polopantograf na vnitřních vozech.
            for (s in -1..1 step 2) {
                val base = d * s * 0.56f
                val knee = d * s * 0.29f
                val tip = d * s * 0.17f
                val w = d * 0.095f
                quad(d * 14.2f, 3.72f, base + w, d * 16.8f, 3.94f, knee + w,
                    d * 16.8f, 3.94f, knee - w, d * 14.2f, 3.72f, base - w, 0.09f, 0.12f, 0.16f)
                quad(d * 15.5f, 4.08f, tip + w, d * 16.8f, 3.94f, knee + w,
                    d * 16.8f, 3.94f, knee - w, d * 15.5f, 4.08f, tip - w, 0.17f, 0.21f, 0.26f)
            }
            block(d * 15.5f, 0.14f, 0.96f, 4.04f, 4.15f, dark)
        }
    }

    /** Zkosený nos. Nejširší část čela pod panoramatickým sklem nese dvojici světel. */
    private fun MeshBuilder.cab(d: Float) {
        val a = 41.2f * d
        fun belt(y0: Float, w0: Float, x0: Float, nose0: Float,
                 y1: Float, w1: Float, x1: Float, nose1: Float, side: FloatArray, front: FloatArray) {
            val u = d * x0
            val v = d * x1
            val p = d * w0
            val q = d * w1
            val r = d * nose0
            val s = d * nose1
            quad(a, y0, p, u, y0, r, v, y1, s, a, y1, q, side[0], side[1], side[2], side[3])
            quad(u, y0, -r, a, y0, -p, a, y1, -q, v, y1, -s, side[0], side[1], side[2], side[3])
            quad(u, y0, r, u, y0, -r, v, y1, -s, v, y1, s, front[0], front[1], front[2], front[3])
        }
        belt(0.68f, 1.41f, 43.53f, 1.03f, 1.52f, 1.48f, 43.94f, 1.21f, red, red)
        belt(1.52f, 1.48f, 43.94f, 1.21f, 1.86f, 1.48f, 43.94f, 1.21f, white, dark)
        belt(1.86f, 1.48f, 43.94f, 1.21f, 3.17f, 1.42f, 42.64f, 1.03f, glass, glass)
        belt(3.17f, 1.42f, 42.64f, 1.03f, 3.72f, 1.09f, 42.02f, 0.92f, red, red)
        quad(a, 3.72f, d * 1.09f, d * 42.02f, 3.72f, d * 0.92f,
            d * 42.02f, 3.72f, -d * 0.92f, a, 3.72f, -d * 1.09f, red[0], red[1], red[2])
        quad(a, 0.68f, -d * 1.41f, d * 43.53f, 0.68f, -d * 1.03f,
            d * 43.53f, 0.68f, d * 1.03f, a, 0.68f, d * 1.41f, 0.09f, 0.11f, 0.14f)
        val lamp = if (d > 0f) head else tail
        for (s in -1..1 step 2) {
            val x = d * 44f
            val z = s * 0.83f
            quad(x, 1.55f, z + d * 0.30f, x, 1.55f, z - d * 0.30f,
                x, 1.83f, z - d * 0.27f, x, 1.83f, z + d * 0.27f, lamp[0], lamp[1], lamp[2], lamp[3])
        }
        if (d > 0f) quad(42.69f, 3.19f, 0.28f, 42.69f, 3.19f, -0.28f,
            42.46f, 3.39f, -0.22f, 42.46f, 3.39f, 0.22f, head[0], head[1], head[2], head[3])
    }

    private fun MeshBuilder.bogie(x: Float) {
        block(x, 1.63f, 1.04f, 0.39f, 0.72f, dark)
        // Horní část kol skrývá rám. Modelujeme jen viditelnou spodní část běhounů.
        for (s in -1..1 step 2) for (k in -1..1 step 2) {
            val axle = x + k * 1.02f
            quad(axle - s * 0.19f, 0f, s * 0.775f, axle + s * 0.19f, 0f, s * 0.775f,
                axle + s * 0.46f, 0.43f, s * 0.88f, axle - s * 0.46f, 0.43f, s * 0.88f,
                0.095f, 0.11f, 0.14f)
        }
    }

    /** Osm sdílených rohů na skříň namísto samostatných ploch v DynamicBatch. */
    private fun MeshBuilder.block(x: Float, r: Float, w: Float, low: Float, high: Float, c: FloatArray) {
        val base = vertexCount
        for (i in 0..7) {
            val sx = if ((i and 3) in 1..2) 1f else -1f
            val sz = if ((i and 2) == 0) -1f else 1f
            vertex(x + r * sx, if (i < 4) low else high, w * sz,
                sx * 0.44f, if (i < 4) -0.35f else 0.81f, sz * 0.44f, c[0], c[1], c[2])
        }
        for (k in 0..3) {
            val i = base + k
            val j = base + (k + 1) % 4
            tri(i, i + 4, j + 4)
            tri(i, j + 4, j)
        }
        tri(base + 4, base + 7, base + 6)
        tri(base + 4, base + 6, base + 5)
        tri(base, base + 1, base + 2)
        tri(base, base + 2, base + 3)
    }
}
