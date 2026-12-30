package app.letadlo.game

/** Pevná obojživelná sada Sportu. Souřadnice jsou vůči středu letadla, příď míří do −Z. */
internal object SportFloats {
    const val GEAR_HEIGHT = 2.15f
    const val WATER_HEIGHT = 1.8f
    const val OFFSET = 1.42f

    private val white = floatArrayOf(.96f, .97f, 1f)
    private val red = floatArrayOf(.96f, .09f, .12f)
    private val navy = floatArrayOf(.056f, .105f, .20f)
    private val keel = floatArrayOf(.04f, .073f, .118f)
    private val alloy = floatArrayOf(.62f, .70f, .78f, .98f)

    // Řez od kýlu přes hranu dna, červený pás, zkosená ramena a rovnou palubu zpět.
    private val width = floatArrayOf(0f, .84f, 1f, 1f, .99f, .94f, .69f, -.69f, -.94f, -.99f, -1f, -1f, -.84f)
    private val depth = floatArrayOf(1f, .79f, .67f, .54f, .34f, .14f, 0f, 0f, .14f, .34f, .54f, .67f, .79f)

    private class Section(val z: Float, val half: Float, val top: Float, val bottom: Float) {
        fun x(i: Int) = half * width[i]
        fun y(i: Int) = top + (bottom - top) * depth[i]
    }

    private val hull = arrayOf(
        Section(-3.54f, .034f, -1.16f, -1.32f),
        Section(-3.23f, .195f, -1.20f, -1.59f),
        Section(-2.66f, .326f, -1.27f, -1.83f),
        Section(-1.85f, .397f, -1.31f, -1.94f),
        Section(-.72f, .42f, -1.31f, -1.98f),
        Section(.08f, .42f, -1.31f, -1.99f),
        Section(.16f, .415f, -1.31f, -1.865f), // schod dna za těžištěm
        Section(1.40f, .36f, -1.31f, -1.78f),
        Section(1.68f, .34f, -1.31f, -1.75f),
        Section(1.88f, .32f, -1.31f, -1.72f),
        Section(2.68f, .22f, -1.31f, -1.63f),
    )

    private fun boat(mb: MeshBuilder, x: Float) {
        for (k in 0 until hull.lastIndex) {
            val a = hull[k]
            val b = hull[k + 1]
            for (i in width.indices) {
                val j = (i + 1) % width.size
                val edge = minOf(i, width.lastIndex - i)
                // Pruhy jsou součástí pláště. Při oddálení se vrstvy nepřetahují o hloubku.
                val c = when {
                    edge == 0 -> keel
                    edge == 1 -> navy
                    k == 0 || edge == 3 -> red
                    edge >= 5 && k == 7 -> navy
                    edge >= 5 && k == 9 -> red
                    else -> white
                }
                mb.quad(x + a.x(i), a.y(i), a.z, x + a.x(j), a.y(j), a.z,
                    x + b.x(j), b.y(j), b.z, x + b.x(i), b.y(i), b.z, c[0], c[1], c[2])
            }
        }
        fun cap(s: Section, bow: Boolean) {
            for (i in width.indices) {
                val j = (i + 1) % width.size
                val a = if (bow) j else i
                val b = if (bow) i else j
                val c = if (minOf(i, width.lastIndex - i) < 2) navy else red
                mb.triangle(x, (s.top + s.bottom) * .5f, s.z, x + s.x(a), s.y(a), s.z,
                    x + s.x(b), s.y(b), s.z, c[0], c[1], c[2])
            }
        }
        cap(hull.first(), true)
        cap(hull.last(), false)
    }

    /** Šikmá profilovaná vzpěra, oba konce jsou zapuštěné do kotev. */
    private fun brace(mb: MeshBuilder, x: Float, z: Float, ux: Float, uz: Float, w: Float, c: FloatArray) {
        val d = w * 1.55f
        val y = -1.33f
        val top = -.22f
        mb.hexa8(
            x - w, y, z - d, x + w, y, z - d, x + w, y, z + d, x - w, y, z + d,
            ux - w, top, uz - d, ux + w, top, uz - d, ux + w, top, uz + d, ux - w, top, uz + d,
            c[0], c[1], c[2], c.getOrNull(3) ?: 1f,
        )
    }

    fun addTo(mb: MeshBuilder) {
        // Příčníky končí ve světlých patkách vzpěr.
        for (z in floatArrayOf(-1.28f, .94f)) {
            mb.box(-OFFSET, -1.28f, z - .048f, OFFSET, -1.20f, z + .048f, .23f, .29f, .36f, .98f)
        }
        for (side in -1..1 step 2) {
            val x = side * OFFSET
            val root = side * .34f
            boat(mb, x)
            brace(mb, x, -1.28f, root, -1.36f, .067f, white)
            brace(mb, x, .94f, root, .74f, .067f, white)
            brace(mb, x, .94f, root, -1.36f, .036f, alloy)
            brace(mb, x, .94f, -root, .74f, .016f, alloy)

            // Stupátko se třemi protiskluzovými žebry mezi nosníky.
            mb.box(x - .225f, -1.33f, -.48f, x + .225f, -1.28f, .4f, .13f, .19f, .26f, bottom = false)
            for (i in -1..1) {
                val z = -.04f + i * .235f
                mb.box(x - .18f, -1.285f, z - .027f, x + .18f, -1.258f, z + .027f,
                    .59f, .67f, .74f, bottom = false)
            }
            // Částečně zapuštěná kola. Hlavní je na vnějším boku, přední pod kýlem.
            mb.wheel(x + side * .322f, -.14f, -GEAR_HEIGHT, -1.59f, .22f, .087f)
            mb.wheel(x, -2.04f, -GEAR_HEIGHT, -1.65f, .161f, .064f)

            // Kování na zrcadle, žlutá hlava závěsu a vodní kormidlo se šikmou hranou.
            mb.box(x - .109f, -1.56f, 2.61f, x + .109f, -1.28f, 2.72f, .23f, .30f, .38f, .98f)
            mb.cylinderY(x, -1.88f, 2.735f, .038f, -1.23f, .046f, 6, .62f, .70f, .78f)
            mb.box(x - .07f, -1.275f, 2.65f, x + .07f, -1.19f, 2.79f, 1f, .66f, .055f)
            mb.hexa8(
                x - .03f, -1.99f, 2.76f, x + .03f, -1.99f, 2.76f,
                x + .03f, -1.99f, 2.97f, x - .03f, -1.99f, 2.97f,
                x - .03f, -1.54f, 2.71f, x + .03f, -1.54f, 2.71f,
                x + .03f, -1.54f, 2.84f, x - .03f, -1.54f, 2.84f,
                navy[0], navy[1], navy[2],
            )
        }
    }

    fun addShadow(mb: MeshBuilder) {
        for (side in -1..1 step 2) {
            val x = side * OFFSET
            for (k in 0 until hull.lastIndex) {
                val a = hull[k]
                val b = hull[k + 1]
                mb.quad(x - a.half, 0f, a.z, x - b.half, 0f, b.z,
                    x + b.half, 0f, b.z, x + a.half, 0f, a.z, 0f, 0f, 0f)
            }
        }
    }
}
