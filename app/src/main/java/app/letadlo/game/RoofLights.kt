package app.letadlo.game

/** Dvojice zkosených světelných říms na protilehlých rozích výškové budovy. */
internal object RoofLights {
    private const val LIGHT = .05f // stejný svítící materiál jako u obvodu heliportu
    private val ice = floatArrayOf(.06f, .43f, .66f)
    private val amber = floatArrayOf(.68f, .33f, .075f)
    private val violet = floatArrayOf(.34f, .19f, .64f)

    fun append(mb: MeshBuilder, b: Box, style: Int) {
        val height = b.maxY - World.CITY_HEIGHT
        if (height < 108f || b.minY >= World.CITY_HEIGHT || b.helipad || b.destroyed || !b.windows) return
        val dx = b.maxX - b.minX
        val dz = b.maxZ - b.minZ
        val span = minOf(dx, dz)
        if (span < 36f) return
        val seed = Noise.hash(b.centerX.toInt(), b.centerZ.toInt(), 946)
        if (height < 165f && (seed and 1) == 0) return

        // Modré pásy navazují na modrou fasádu, zlaté na světlou mezipatrovou římsu.
        val tint = when (style) {
            0 -> ice
            2 -> amber
            else -> if ((seed and 2) == 0) violet else ice
        }
        val w = minOf(4.5f, span * .069f)
        val long = .36f + ((seed ushr 4) and 3) * .047f
        val lx = dx * (if ((seed and 4) == 0) long else .235f)
        val lz = dz * (if ((seed and 4) == 0) .235f else long)
        val flip = (seed and 8) != 0
        for (side in -1..1 step 2) {
            val sx = side.toFloat()
            val sz = if (flip) -sx else sx
            val x = if (sx > 0) b.minX + .35f else b.maxX - .35f
            val z = if (sz > 0) b.minZ + .35f else b.maxZ - .35f

            // Střídat vnější a vnitřní hranu. Ke koncům se lišta zužuje a pohasíná.
            fun point(u: Float, v: Float, h: Float, gain: Float, white: Float = 0f) {
                mb.vertex(x + sx * u, b.maxY + h, z + sz * v, 0f, 1f, 0f,
                    tint[0] * gain + white, tint[1] * gain + white, tint[2] * gain + white, LIGHT)
            }
            val start = mb.vertexCount
            point(0f, lz, .12f, .36f)
            point(.45f * w, lz, .19f, .18f)
            point(0f, 1.4f * w, .15f, 1f)
            point(w, 1.81f * w, .46f, .67f, .36f)
            point(1.4f * w, 0f, .15f, 1f)
            point(1.81f * w, w, .46f, .67f, .36f)
            point(lx, 0f, .12f, .36f)
            point(lx, .45f * w, .19f, .18f)
            for (i in start until start + 6 step 2) {
                val a = if (flip) i + 1 else i
                val c = if (flip) i else i + 1
                mb.tri(a, c, a + 2)
                mb.tri(c, c + 2, a + 2)
            }
        }
    }
}
