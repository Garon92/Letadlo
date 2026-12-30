package app.letadlo.game

/** Kabina visí svisle pod počátkem. Kladky sledují lano stoupající k +X. */
internal object CableCar {
    private val ivory = floatArrayOf(1f, .955f, .81f, 1f)
    private val scarlet = floatArrayOf(.98f, .045f, .048f, 1f)
    private val saffron = floatArrayOf(1f, .64f, .024f, 1f)
    private val ink = floatArrayOf(.028f, .052f, .091f, 1f)
    private val slate = floatArrayOf(.12f, .18f, .245f, 1f)
    private val steel = floatArrayOf(.50f, .60f, .67f, .98f)
    private val ice = floatArrayOf(.54f, .71f, .82f, 1f)
    private val glass = floatArrayOf(.027f, .116f, .185f, .94f)
    private val sky = floatArrayOf(.18f, .43f, .56f, .94f)
    private val lamp = floatArrayOf(1f, .91f, .64f, .7f)
    private val amber = floatArrayOf(1f, .33f, .045f, .7f)
    private val doors = floatArrayOf(0f, .025f, .275f, .308f, .488f, .512f, .692f, .725f, .975f, 1f)
    private val windscreen = floatArrayOf(0f, .046f, .479f, .521f, .954f, 1f)
    private const val SLOPE = .364f // tan 20°

    fun mesh(red: Boolean): MeshData {
        val m = MeshBuilder(1236, 1740)
        val paint = if (red) scarlet else saffron
        val base = Rim(-6.78f, 2.39f, 1.34f, .31f)
        val bumper = Rim(-6.64f, 2.57f, 1.53f, .39f)
        val skirt = Rim(-6.53f, 2.74f, 1.69f, .50f)
        val waist = Rim(-5.78f, 2.74f, 1.69f, .50f)
        val sill = Rim(-5.62f, 2.79f, 1.74f, .53f)
        val lower = Rim(-5.54f, 2.74f, 1.69f, .50f)
        val upper = Rim(-3.92f, 2.62f, 1.57f, .38f)
        val brow = Rim(-3.82f, 2.68f, 1.63f, .41f)
        val band = Rim(-3.67f, 2.77f, 1.72f, .45f)
        val lip = Rim(-3.52f, 2.80f, 1.75f, .48f)
        val roof = Rim(-3.42f, 2.55f, 1.49f, .42f)
        base.cap(m, false, slate)
        m.belt(base, bumper, ink)
        m.belt(bumper, skirt, if (red) floatArrayOf(.55f, .023f, .053f, 1f) else floatArrayOf(.85f, .28f, .014f, 1f))
        m.belt(skirt, waist, paint)
        m.belt(waist, sill, ivory)
        m.belt(sill, lower, ink)
        m.windows(lower, upper)
        m.belt(upper, brow, ink)
        m.belt(brow, band, paint)
        m.belt(band, lip, ivory)
        m.belt(lip, roof, ivory)
        roof.cap(m, true, ivory)

        for (s in -1..1 step 2) {
            val side = s.toFloat()
            Panel(m, side, false).doors()
            Panel(m, side, true).front()
            // Při pohledu shora vynikne lakovaný lem střechy a dva kryty větrání.
            val x = 1.81f * side
            m.flat(x, -3.407f, 0f, .37f, .57f, slate)
            for (i in -1..1) m.flat(x + i * .19f, -3.40f, 0f, .042f, .47f, steel)
            m.flat(0f, -3.406f, side * 1.18f, 2.19f, .086f, paint)
            m.flat(0f, -6.80f, side * .91f, 2.11f, .12f, ink, bottom = true)
        }
        m.hanger(paint)
        return m.build()
    }

    /** Osmiúhelníky mají při pohledu shora kladné vinutí. První hrana je bok k +Z. */
    private class Rim(val y: Float, w: Float, d: Float, c: Float) {
        val x = floatArrayOf(c-w, w-c, w, w, w-c, c-w, -w, -w)
        val z = floatArrayOf(d, d, d-c, c-d, -d, -d, c-d, d-c)

        fun cap(m: MeshBuilder, top: Boolean, color: FloatArray) {
            val start = m.vertexCount
            for (i in 0..7) m.vertex(x[i], y, z[i], 0f, if (top) 1f else -1f, 0f,
                color[0], color[1], color[2], color[3])
            for (i in 1..6) {
                if (top) m.tri(start, start + i, start + i + 1)
                else m.tri(start, start + i + 1, start + i)
            }
        }
    }

    private fun MeshBuilder.belt(a: Rim, b: Rim, c: FloatArray) {
        for (i in 0..7) {
            val j = (i + 1) % 8
            quad(a.x[i], a.y, a.z[i], a.x[j], a.y, a.z[j], b.x[j], b.y, b.z[j], b.x[i], b.y, b.z[i],
                c[0], c[1], c[2], c[3])
        }
    }

    private fun MeshBuilder.windows(a: Rim, b: Rim) {
        for (i in 0..7) {
            val j = (i + 1) % 8
            // Rohová skla zůstávají celá. Čelní i boční tabule se směrem vzhůru lehce sklánějí dovnitř.
            if (i % 2 == 1) {
                quad(a.x[i], a.y, a.z[i], a.x[j], a.y, a.z[j], b.x[j], b.y, b.z[j], b.x[i], b.y, b.z[i],
                    glass[0], glass[1], glass[2], glass[3])
                continue
            }
            val side = i % 4 == 0
            val cuts = if (side) doors else windscreen
            fun x(u: Float, v: Float) = a.x[i] + (a.x[j] - a.x[i]) * u + (b.x[i] - a.x[i]) * v
            fun z(u: Float, v: Float) = a.z[i] + (a.z[j] - a.z[i]) * u + (b.z[i] - a.z[i]) * v
            fun y(v: Float) = a.y + (b.y - a.y) * v
            for (k in 0 until cuts.lastIndex) {
                val l = cuts[k]
                val r = cuts[k + 1]
                fun pane(loL: Float, loR: Float, hiL: Float, hiR: Float, c: FloatArray) {
                    quad(x(l, loL), y(loL), z(l, loL), x(r, loR), y(loR), z(r, loR),
                        x(r, hiR), y(hiR), z(r, hiR), x(l, hiL), y(hiL), z(l, hiL), c[0], c[1], c[2], c[3])
                }
                if (k % 2 == 0) {
                    pane(0f, 0f, 1f, 1f, if (side && (k == 2 || k == 6)) ivory else ink)
                } else {
                    val left = .71f + .32f * (l - .5f)
                    val right = .71f + .32f * (r - .5f)
                    pane(0f, 0f, left, right, glass)
                    pane(left, right, 1f, 1f, sky)
                }
            }
        }
    }

    /** Souřadnice na laku se s protější stranou otočí o půl otáčky včetně normál. */
    private class Panel(val m: MeshBuilder, val sign: Float, val end: Boolean) {
        private fun x(u: Float, h: Float) = sign * if (end) 2.74f + h else u
        private fun z(u: Float, h: Float) = sign * if (end) -u else 1.69f + h

        private fun rect(l: Float, b: Float, r: Float, t: Float, c: FloatArray, h: Float = .016f) =
            m.quad(x(l, h), b, z(l, h), x(r, h), b, z(r, h), x(r, h), t, z(r, h), x(l, h), t, z(l, h),
                c[0], c[1], c[2], c[3])

        private fun peak(u: Float, w: Float, top: Float) {
            val h = .023f
            val v = u + .26f * w
            m.triangle(x(u-w, h), -6.36f, z(u-w, h), x(v, h), -6.36f, z(v, h),
                x(u, h), top, z(u, h), ivory[0], ivory[1], ivory[2])
            m.triangle(x(v, h), -6.36f, z(v, h), x(u+w, h), -6.36f, z(u+w, h),
                x(u, h), top, z(u, h), ice[0], ice[1], ice[2])
        }

        fun front() {
            peak(-.55f, .25f, -6.1f)
            peak(.08f, .38f, -5.87f)
            peak(.64f, .18f, -6.16f)
            for (i in -1..1 step 2) {
                val u = i * 1.01f
                rect(u-.115f, -6.37f, u+.115f, -5.96f, ink)
                rect(u-.074f, -6.14f, u+.074f, -6.01f, lamp, .035f)
                rect(u-.074f, -6.32f, u+.074f, -6.23f, amber, .035f)
            }
        }

        fun doors() {
            for (i in -1..1) rect(i*.934f-.025f, -6.53f, i*.934f+.025f, -5.78f, ink)
            for (s in -1..1 step 2) rect(s*.15f-.04f, -6.14f, s*.15f+.04f, -5.89f, steel)
            rect(-.89f, -6.51f, .89f, -6.43f, slate)
            peak(-1.81f, .35f, -5.91f)
            peak(-1.28f, .18f, -6.12f)
            rect(1.22f, -6.33f, 2.04f, -5.98f, slate)
            for (i in 0..2) rect(1.29f, -6.28f + i*.10f, 1.97f, -6.24f + i*.10f, steel, .031f)
        }
    }

    private fun MeshBuilder.flat(x: Float, y: Float, z: Float, w: Float, d: Float, c: FloatArray, bottom: Boolean = false) {
        val t = if (bottom) -d else d
        quad(x-w, y, z+t, x+w, y, z+t, x+w, y, z-t, x-w, y, z-t, c[0], c[1], c[2], c[3])
    }

    private fun MeshBuilder.hanger(paint: FloatArray) {
        // Pevné sedlo a vidlice, mezi jejíž rameny je průhled až k protějšímu svahu.
        box(-1.33f, -3.43f, -.4f, 1.33f, -3.25f, .4f, slate[0], slate[1], slate[2])
        for (s in -1..1 step 2) {
            val x = s * 1.06f
            hexa8(x-.14f, -3.31f, -.15f, x+.14f, -3.31f, -.15f, x+.14f, -3.31f, .15f, x-.14f, -3.31f, .15f,
                -.11f, -1.18f, -.12f, .11f, -1.18f, -.12f, .11f, -1.18f, .12f, -.11f, -1.18f, .12f,
                steel[0], steel[1], steel[2], steel[3])
        }
        box(-.16f, -1.36f, -.15f, .16f, -.07f, .15f, .19f, .26f, .31f)
        box(-.23f, -1.46f, -.19f, .23f, -1.15f, .19f, paint[0], paint[1], paint[2])

        // Bočnice vozíku podpírají osy kol po obou stranách lana.
        for (s in -1..1 step 2) {
            val z = s * .18f
            val l = z - .048f
            val r = z + .048f
            val w = 1.32f
            val a = -w * SLOPE
            val b = w * SLOPE
            hexa8(-w, a-.19f, l, w, b-.19f, l, w, b-.19f, r, -w, a-.19f, r,
                -w, a+.28f, l, w, b+.28f, l, w, b+.28f, r, -w, a+.28f, r,
                slate[0], slate[1], slate[2])
        }
        for (i in 0..3) {
            val x = (i - 1.5f) * .63f
            val y = x * SLOPE + .22f
            loftZ(arrayOf(floatArrayOf(-.132f, .264f, .264f, y), floatArrayOf(.132f, .264f, .264f, y)),
                8, x) { seg, _ -> if (seg == 0) ink else steel }
            for (s in -1..1 step 2) {
                val z = s * .239f
                val dx = s * .09f
                quad(x-dx, y-.06f, z, x+dx, y-.06f, z, x+dx, y+.06f, z, x-dx, y+.06f, z,
                    paint[0], paint[1], paint[2])
            }
        }
    }
}
