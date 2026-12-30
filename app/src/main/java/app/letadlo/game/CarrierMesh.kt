package app.letadlo.game

import kotlin.math.sqrt

/** Letadlová loď. Místní počátek na hladině, příď v −Z, osa přistání X = 0. */
internal object CarrierMesh {
    private const val DECK = Carrier.DECK
    private val sea = floatArrayOf(.23f, .32f, .39f)
    private val hull = floatArrayOf(.35f, .45f, .51f)
    private val steel = floatArrayOf(.51f, .61f, .66f)
    private val pale = floatArrayOf(.72f, .79f, .81f)
    private val white = floatArrayOf(.90f, .93f, .91f)
    private val navy = floatArrayOf(.083f, .14f, .19f)
    private val black = floatArrayOf(.033f, .048f, .065f)
    private val oxide = floatArrayOf(.61f, .135f, .075f)
    private val tangerine = floatArrayOf(.99f, .265f, .045f)
    private val deck = floatArrayOf(.275f, .335f, .36f)
    private val runway = floatArrayOf(.16f, .19f, .21f)
    private val rubber = floatArrayOf(.107f, .128f, .145f)
    // MODE_OBJECTS: reflexní značení a svítidla používají stejné materiály jako letiště.
    private val chalk = floatArrayOf(.99f, 1f, .98f, .14f)
    private val yellow = floatArrayOf(1f, .68f, .09f, .14f)
    private val pane = floatArrayOf(.064f, .215f, .29f, .14f)
    private val ice = floatArrayOf(.38f, .78f, 1f, .05f)
    private val green = floatArrayOf(.12f, .95f, .47f, .05f)
    private val red = floatArrayOf(.99f, .065f, .039f, .05f)
    private val amber = floatArrayOf(1f, .53f, .08f, .05f)

    fun build(): MeshData = MeshBuilder(6400, 9800).apply {
        shell()
        galleries()
        flightDeck()
        island()
    }.build().also { mesh ->
        // Síť i její následně spočtená obálka jsou ve světových souřadnicích.
        val v = mesh.vertices
        for (i in v.indices step MeshBuilder.STRIDE) {
            v[i] += Carrier.X
            v[i + 2] += Carrier.Z
        }
    }

    private val FloatArray.alpha get() = getOrNull(3) ?: 1f

    private fun MeshBuilder.block(
        x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, c: FloatArray, roof: FloatArray = c,
    ) = box(x0, y0, z0, x1, y1, z1, c[0], c[1], c[2], c.alpha, roof[0], roof[1], roof[2])

    private fun MeshBuilder.flat(x0: Float, z0: Float, x1: Float, z1: Float, c: FloatArray, y: Float = DECK + .08f) =
        quad(x0, y, z1, x1, y, z1, x1, y, z0, x0, y, z0, c[0], c[1], c[2], c.alpha)

    private fun MeshBuilder.line(x: Float, z: Float, u: Float, v: Float, width: Float, c: FloatArray) {
        val dx = u - x
        val dz = v - z
        val k = width * .5f / sqrt(dx * dx + dz * dz)
        val a = -dz * k
        val b = dx * k
        val y = DECK + .09f
        quad(x - a, y, z - b, x + a, y, z + b, u + a, y, v + b, u - a, y, v - b,
            c[0], c[1], c[2], c.alpha)
    }

    /** Čelní pásy, pro příď obrátit pořadí levého a pravého konce. */
    private fun MeshBuilder.end(x0: Float, x1: Float, y0: Float, y1: Float, z: Float, c: FloatArray) =
        quad(x0, y0, z, x1, y0, z, x1, y1, z, x0, y1, z, c[0], c[1], c[2], c.alpha)

    /** Boční pásy, pro levobok obrátit pořadí předního a zadního konce. */
    private fun MeshBuilder.side(x: Float, z0: Float, z1: Float, y0: Float, y1: Float, c: FloatArray) =
        quad(x, y0, z1, x, y0, z0, x, y1, z0, x, y1, z1, c[0], c[1], c[2], c.alpha)

    /** Šestistěn se skloněnými stěnami. Rozměry průřezů jsou poloviční. */
    private fun MeshBuilder.taper(
        x: Float, z: Float, y: Float, w: Float, d: Float, top: Float, tw: Float, td: Float, c: FloatArray,
    ) = hexa8(
        x - w, y, z - d, x + w, y, z - d, x + w, y, z + d, x - w, y, z + d,
        x - tw, top, z - td, x + tw, top, z - td, x + tw, top, z + td, x - tw, top, z + td,
        c[0], c[1], c[2], c.alpha,
    )

    /** Dole se příď výrazně zužuje a ustupuje do vody. Záď má kolmé zrcadlo. */
    private class Cut(val z: Float, val shoulder: Float, val beam: Float, val rake: Float = 0f) {
        fun x(s: Float, k: Int): Float = when (k) {
            0, 1, 2 -> 4f + s * 38f
            3 -> 4f + s * 37.6f
            4, 5 -> 2f + s * shoulder
            9 -> 2f + s * beam * .79f
            else -> 2f + s * beam
        }

        fun z(k: Int) = when {
            k == 0 -> z
            z == 165f -> 164.82f // pod hranou paluby je prostor pro záďová vrata
            z == -165f && k <= 3 -> -164.82f
            k <= 3 -> z
            k <= 5 -> z + rake * .33f
            k == 9 -> z + rake * 1.3f
            else -> z + rake
        }
    }

    private fun MeshBuilder.shell() {
        val stations = arrayOf(
            Cut(-165f, 1.5f, .55f, 12f), Cut(-151f, 9.5f, 6f, 8f),
            Cut(-122f, 19.5f, 15.5f, 2f), Cut(-95f, 23f, 20f),
            Cut(106f, 23f, 20f), Cut(145f, 21f, 17.5f), Cut(165f, 19f, 15.75f),
        )
        val h = floatArrayOf(DECK, 17.55f, 17.05f, 14.85f, 13.75f, 8.15f, 3f, 1.35f, -.75f, -6f)
        val paint = arrayOf(navy, pale, hull, navy, sea, hull, sea, navy, oxide)
        for (k in paint.indices) {
            val l = k + 1
            val c = paint[k]
            for (s in floatArrayOf(-1f, 1f)) {
                for (i in 0 until stations.lastIndex) {
                    val a = stations[if (s > 0) i else i + 1]
                    val b = stations[if (s > 0) i + 1 else i]
                    quad(a.x(s, k), h[k], a.z(k), b.x(s, k), h[k], b.z(k), b.x(s, l), h[l], b.z(l),
                        a.x(s, l), h[l], a.z(l), c[0], c[1], c[2])
                }
                val t = if (s > 0) stations.last() else stations.first()
                quad(t.x(-s, l), h[l], t.z(l), t.x(s, l), h[l], t.z(l), t.x(s, k), h[k], t.z(k),
                    t.x(-s, k), h[k], t.z(k), c[0], c[1], c[2])
            }
        }
        // Zapuštěná záďová vrata s roletou a naváděcími světly pod hranou paluby.
        end(-11f, 11f, 4.7f, 13.50f, 164.86f, black)
        end(-9.8f, 9.8f, 5.25f, 12.7f, 164.92f, sea)
        for (i in 0..4) end(-9.8f, 9.8f, 5.9f + i * 1.38f, 6.17f + i * 1.38f, 164.97f, navy)
        for (i in -4..4) end(i * 3.75f - .95f, i * 3.75f + .95f, 15.56f, 16.58f, 164.91f, green)
        for (s in floatArrayOf(-1f, 1f)) {
            val x = 4f + s * 33f
            end(x - 1.6f, x + 1.6f, 15.56f, 16.58f, 164.91f, red)
            end(x + 1.6f, x - 1.6f, 15.56f, 16.58f, -164.91f, if (s < 0f) red else green)
            val u = s * 14f
            end(u - 1.7f, u + 1.7f, 9.4f, 11.8f, 164.86f, navy)
            end(u - 1.25f, u + 1.25f, 10f, 10.8f, 164.91f, amber)
        }
    }

    private fun MeshBuilder.galleries() {
        for (s in floatArrayOf(-1f, 1f)) {
            // Výztuhy přesahu letové paluby, za nimi otvory hangáru.
            val wall = 2f + s * 23f
            val edge = 4f + s * 37f
            for (i in 0..8) {
                val z = -94f + 24f * i
                hexa8(wall - 1f, 8.5f, z - .55f, wall + 1f, 8.5f, z - .55f, wall + 1f, 8.5f, z + .55f, wall - 1f, 8.5f, z + .55f,
                    minOf(wall, edge), 14.9f, z - .8f, maxOf(wall, edge), 14.9f, z - .8f,
                    maxOf(wall, edge), 14.9f, z + .8f, minOf(wall, edge), 14.9f, z + .8f,
                    steel[0], steel[1], steel[2])
                if (i == 8) break
                val m = z + 12f
                side(wall + .07f * s, m - 9f * s, m + 9f * s, 8.42f, 13.3f, black)
                side(wall + .13f * s, m - 8f * s, m + 8f * s, 9.15f, 12.45f, navy)
                side(wall + .2f * s, m - 6f * s, m + 6f * s, 12.72f, 13.1f, if (i % 3 == 0) amber else steel)
            }
            // Záchranné čluny v kolébkách pod galerií.
            for (z in floatArrayOf(-58f, 62f)) {
                val x = 4f + s * 30f
                for (u in floatArrayOf(z - 3.8f, z + 3.8f)) {
                    block(x - 2.2f, 7.1f, u - .28f, x + 2.2f, 7.7f, u + .28f, steel)
                    block(x - .27f, 7.55f, u - .28f, x + .27f, 14.4f, u + .28f, pale)
                }
                loftZ(arrayOf(
                    floatArrayOf(z - 6.7f, .25f, .28f, 9.55f),
                    floatArrayOf(z - 4.1f, 1.88f, 1.24f, 8.85f),
                    floatArrayOf(z + 4.7f, 1.78f, 1.13f, 8.85f),
                    floatArrayOf(z + 6f, 1.12f, .72f, 9.10f),
                ), 6, x) { _, a -> if (kotlin.math.sin(a) < -.45f) navy else tangerine }
                taper(x, z, 9.62f, 1.52f, 4.6f, 11.05f, 1.18f, 3.8f, tangerine)
                side(x + 1.53f * s, z - 3f * s, z + 3f * s, 10f, 10.68f, pane)
            }
            for (i in -7..7) {
                val z = i * 20f
                val x = 4f + s * 37.97f
                side(x, z - 1.6f * s, z + 1.6f * s, 15.74f, 16.5f, if (i % 4 == 0) amber else ice)
            }
        }
    }

    private fun MeshBuilder.flightDeck() {
        // Vlastní povrch je souvislý a vodorovný. Postranní ochozy jsou světlejší.
        flat(-34f, -165f, -18f, 165f, deck, DECK)
        flat(-18f, -165f, 18f, 165f, runway, DECK)
        flat(18f, -165f, 42f, 165f, deck, DECK)
        for (s in floatArrayOf(-1f, 1f)) {
            val edge = 4f + 36.9f * s
            val rim = s * 17.12f
            val lane = s * 15.96f
            flat(edge - .23f, -164f, edge + .23f, 164f, pale)
            flat(rim - .23f, -164f, rim + .23f, 164f, yellow)
            flat(lane - .55f, -164f, lane + .55f, 164f, chalk)
            for (i in -10..10) {
                val z = i * 16f
                val x = s * 18.94f
                val color = when {
                    i <= -9 -> red
                    i >= 9 -> green
                    else -> ice
                }
                flat(x - .73f, z - 1.42f, x + .73f, z + 1.42f, color)
                flat(edge - .45f, z - 1.22f, edge + .45f, z + 1.22f, if (i % 3 == 0) amber else steel, DECK + .13f)
            }
            // Stopy pneumatik před lany a výrazné dvojice dosedacích značek.
            val tire = s * 2.64f
            flat(tire - .94f, 35f, tire + .94f, 133f, rubber, DECK + .024f)
            flat(tire - .44f, 49f, tire + .44f, 124f, black, DECK + .05f)
            val aim = s * 10.83f
            flat(aim - 1.94f, 114f, aim + 1.94f, 132f, chalk)
            for (i in 0..4) {
                val x = s * (2.12f + i * 2.72f)
                flat(x - .86f, 146f, x + .86f, 160f, chalk)
            }
            for (i in 0..3) {
                val z = 59f + 16f * i
                flat(aim - 2.85f, z - 1.42f, aim + 2.85f, z + 1.42f, yellow)
                flat(aim - 2.85f, z - .67f, aim + 2.85f, z + .67f, black, DECK + .11f)
            }
        }
        flat(-15.35f, 162.1f, 15.35f, 164f, chalk)

        // Čtyři lana s černým žlabem a úzkou kovovou hranou.
        for (z in floatArrayOf(107f, 91f, 75f, 59f)) {
            flat(-14.86f, z - .65f, 14.86f, z + .65f, black, DECK + .09f)
            block(-14.86f, DECK + .055f, z - .18f, 14.86f, DECK + .16f, z + .18f, navy, pale)
        }

        // Vodicí lišta parního katapultu a stupnice podél rozjezdu.
        flat(-1.66f, -143f, 1.66f, 15f, black, DECK + .026f)
        for (s in floatArrayOf(-1f, 1f)) {
            val rail = s * 1.24f
            flat(rail - .21f, -143f, rail + .21f, 15f, steel)
            for (i in 0..5) {
                val z = 4f - i * 27f
                line(s * 7.7f, z, s * 3.36f, z - 6.5f, 1.14f, yellow)
                line(s * 7.7f, z + 3.1f, s * 3.36f, z - 3.4f, .48f, pale)
            }
            val x = s * 7.2f
            flat(x - 4.9f, 14.35f, x + 4.9f, 15.65f, yellow)
            flat(x - .55f, 10f, x + .55f, 14.34f, yellow)
            for (i in 0..8) {
                val z = -139f + 17f * i
                val a = s * 12.63f
                flat(a - 1.16f, z - .32f, a + 1.16f, z + .32f, steel)
            }
        }
        // Přerušená osa vede od zádi přes všechna lana až ke špičce šipky na přídi.
        for (z in -140..132 step 16) flat(-.84f, z - 4.6f, .84f, z + 4.6f, chalk, DECK + .12f)
        flat(-1.45f, -153f, 1.45f, -145f, chalk)
        triangle(-7f, DECK + .08f, -153f, 7f, DECK + .08f, -153f, 0f, DECK + .08f, -163f, chalk[0], chalk[1], chalk[2], chalk.alpha)

        // Stání pro stíhačky. Příčná ryska pod příďovým kolem, volný průjezd k dráze.
        for (z in floatArrayOf(78f, 110f)) {
            flat(22f, z - 12f, 40f, z + 12f, sea, DECK + .025f)
            for (x in floatArrayOf(22.55f, 39.45f)) flat(x - .22f, z - 11.35f, x + .22f, z + 11.35f, chalk)
            for (v in floatArrayOf(z - 11.56f, z + 11.56f)) flat(22.31f, v - .21f, 39.69f, v + .21f, chalk)
            flat(30.79f, z - 5f, 31.21f, z + 10.9f, yellow)
            flat(28.3f, z - 5.45f, 33.7f, z - 5f, yellow)
            for (k in 0..3) line(23.18f + k * 1.14f, z - 10.84f, 24.71f + k * 1.14f, z - 8.5f, .54f, yellow)
        }
        // Výtahy a zábrany mimo přistávací pás.
        elevator(-26.1f, 93f)
        elevator(-26.1f, -31f)
        elevator(30.65f, -64f)
        for (z in -137..130 step 22) {
            if (z !in -52..-10 && z !in 72..114) flat(-32.2f, z - .13f, -20.3f, z + .13f, sea)
            if (z < -85 || z in -43..-14 || z > 123) flat(20.3f, z - .13f, 40.1f, z + .13f, sea)
        }
        for (i in 0..7) {
            val z = -134f + i * 12f
            flat(-25.05f, z, -24.29f, z + 7f, yellow)
        }
        line(-24.68f, -134f, -21.18f, -145f, .75f, yellow)
        line(29f, -88f, 29f, -133f, .75f, yellow)
        line(29f, -133f, 21.3f, -145f, .75f, yellow)
        flat(21.3f, 49f, 40f, 56f, navy, DECK + .03f)
        for (i in 0..6) line(21.8f + i * 2.15f, 49.5f, 26.24f + i * 2.15f, 55.5f, 1f, yellow)
    }

    private fun MeshBuilder.elevator(x: Float, z: Float) {
        flat(x - 6f, z - 17f, x + 6f, z + 17f, navy, DECK + .022f)
        flat(x - 5.45f, z - 16.5f, x + 5.45f, z + 16.5f, hull, DECK + .064f)
        for (s in floatArrayOf(-1f, 1f)) {
            val a = z + 15.12f * s
            flat(x - 5.4f, a - 1.33f, x + 5.4f, a + 1.33f, navy, DECK + .095f)
            for (i in 0..4) {
                val u = x - 4.7f + 2f * i
                flat(u, a - 1.33f, u + 1f, a + 1.33f, yellow, DECK + .14f)
            }
            val b = x + s * 3.6f
            flat(b - .28f, z - 10f, b + .28f, z + 10f, steel, DECK + .123f)
        }
    }

    private fun MeshBuilder.island() {
        // Patka s průběžnou galerií po obvodu, příčná žebra a větrání strojovny.
        taper(31.5f, 17f, DECK, 8.5f, 27f, 26.8f, 7.56f, 25.9f, hull)
        block(22.5f, 26.65f, -10.9f, 40.5f, 27.34f, 44.9f, navy)
        block(22.5f, 27.34f, -10.9f, 40.5f, 27.72f, 44.9f, pale)
        block(23.5f, 27.72f, -9.6f, 39.5f, 31.22f, 43.6f, steel)
        block(22.4f, 31.22f, -11f, 40.6f, 32f, 45f, sea, hull)
        for (s in floatArrayOf(-1f, 1f)) {
            val x = 31.5f + 8.04f * s
            for (i in 0..7) {
                val z = -6.5f + i * 6.66f
                side(x, z - 2.33f * s, z + 2.33f * s, 28.76f, 30.23f, pane)
                if (i % 3 == 0) side(x + .035f * s, z - 1.6f * s, z + 1.6f * s, 29.88f, 30.08f, ice)
            }
            val a = 31.5f + s * 8.43f
            for (z in floatArrayOf(-4f, 14.4f, 36f)) {
                block(a - .39f, DECK, z - 2.2f, a + .39f, 25.8f, z + 2.2f, sea)
                for (i in 0..3) {
                    val y = 19.55f + i * 1.41f
                    side(a + .415f * s, z - 1.94f * s, z + 1.94f * s, y, y + .72f, navy)
                }
            }
        }
        // Na zádi je lávka sledující dosednutí a nad ní bílý kryt navigačního radaru.
        block(25f, 32f, 29.7f, 39f, 34.3f, 43.6f, hull)
        block(22.9f, 34.3f, 29f, 40.1f, 34.82f, 46f, white)
        block(23.4f, 34.82f, 29.5f, 39.6f, 37.18f, 45.55f, pane)
        block(22.9f, 37.18f, 29f, 40.1f, 37.86f, 46f, pale, steel)
        for (i in 0..5) {
            val x = 23.45f + 3.14f * i
            end(x, x + .39f, 34.82f, 37.18f, 45.61f, pale)
            if (i != 5) end(x + .5f, x + 2.99f, 36.73f, 37.01f, 45.66f, if (i == 2) amber else ice)
        }
        radome(31.5f, 37.6f, 37.86f, 3.8f)
        // Dvojice odkloněných výduchů mezi můstky.
        for (x in floatArrayOf(28.1f, 34.9f)) {
            taper(x, 24.3f, 32f, 3.24f, 4.55f, 40.5f, 2.52f, 3.32f, hull)
            block(x - 2.65f, 40.5f, 20.86f, x + 2.65f, 41.08f, 27.74f, pale)
            block(x - 2.31f, 41.08f, 21.28f, x + 2.31f, 42.57f, 27.32f, navy, black)
        }

        // Hlavní můstek s vykloněnými okny v souvislém pásu a světlými sloupky.
        taper(31.5f, 4f, 32f, 7.68f, 14.89f, 36.5f, 6.6f, 13.2f, pale)
        block(22.09f, 36.5f, -12f, 40.91f, 37.4f, 20f, sea, steel)
        taper(31.5f, 4f, 37.4f, 8.24f, 14.82f, 41.44f, 9.12f, 15.65f, pane)
        block(22f, 41.44f, -12f, 41f, 42.13f, 20f, white)
        block(22.68f, 42.13f, -11.32f, 40.32f, 43f, 19.32f, steel, hull)
        for (s in floatArrayOf(-1f, 1f)) {
            val za = 4f + 14.89f * s
            val zb = 4f + 15.72f * s
            for (i in -3..3) {
                val x = 31.5f + 2.64f * i
                quad(x - .15f * s, 37.4f, za, x + .15f * s, 37.4f, za, x + .15f * s, 41.44f, zb, x - .15f * s, 41.44f, zb,
                    pale[0], pale[1], pale[2])
            }
            val a = 31.5f + 8.32f * s
            val b = 31.5f + 9.2f * s
            for (i in -4..4) {
                val z = 4f + 3.48f * i
                quad(a, 37.4f, z + .17f * s, a, 37.4f, z - .17f * s, b, 41.44f, z - .17f * s, b, 41.44f, z + .17f * s,
                    pale[0], pale[1], pale[2])
            }
            side(31.5f + 9.47f * s, 4f - 14.86f * s, 4f + 14.86f * s, 36.79f, 37.11f, ice)
            radome(31.5f + s * 5.45f, -6f, 43f, 2.65f)
        }
        mast()
        // Vzduch proudí od přídě k zádi. Široké hrdlo směřuje proti větru.
        block(23.9f, 37.86f, 30.8f, 24.24f, 46.6f, 31.14f, steel)
        loftZ(arrayOf(
            floatArrayOf(31f, 1.04f, 1.04f, 46.4f),
            floatArrayOf(32.75f, .91f, .91f, 46.38f),
            floatArrayOf(34.5f, .8f, .8f, 46.28f),
            floatArrayOf(36.25f, .68f, .68f, 46.19f),
            floatArrayOf(38f, .57f, .57f, 46f),
            floatArrayOf(39.75f, .46f, .46f, 45.72f),
        ), 7, 24.07f, capFront = false) { k, _ ->
            when {
                k > 4 -> navy
                k % 2 == 0 -> tangerine
                else -> white
            }
        }
        block(37.8f, 37.86f, 37.3f, 38.52f, 50.9f, 38.02f, steel)
        block(36.22f, 46.56f, 37.1f, 40.1f, 47.02f, 38.22f, pale)
        block(37.6f, 50.9f, 37.1f, 38.72f, 52f, 38.22f, red)
    }

    private fun MeshBuilder.radome(x: Float, z: Float, y: Float, r: Float) {
        cylinderY(x, y, z, .61f * r, y + .55f * r, .51f * r, 8, sea[0], sea[1], sea[2])
        cylinderY(x, y + .35f * r, z, .54f * r, y + .94f * r, r, 8, pale[0], pale[1], pale[2])
        cylinderY(x, y + .94f * r, z, r, y + 1.46f * r, r, 8, white[0], white[1], white[2])
        cylinderY(x, y + 1.46f * r, z, r, y + 1.94f * r, .67f * r, 8, white[0], white[1], white[2])
        cone(x, y + 1.94f * r, z, .67f * r, .26f * r, 8, white[0], white[1], white[2])
    }

    private fun MeshBuilder.mast() {
        // Hranolový stožár, boční přijímače a samostatné stožárky na ráhně.
        taper(31.5f, 5f, 43f, 4.7f, 6.5f, 53f, 2.75f, 3.03f, steel)
        block(28.15f, 53f, 1.2f, 34.85f, 53.79f, 8.8f, navy)
        block(23.16f, 51f, 4.21f, 39.84f, 51.82f, 5.79f, hull, pale)
        for (s in floatArrayOf(-1f, 1f)) {
            val x = 31.5f + 7.61f * s
            block(x - .24f, 51.82f, 4.77f, x + .24f, 56.68f, 5.23f, pale)
            block(x - .45f, 56.68f, 4.55f, x + .45f, 57.56f, 5.45f, if (s < 0f) red else green)
            val a = 31.5f + s * 4.53f
            val b = 31.5f + s * 3.48f
            quad(a, 44.26f, 5f + 4.41f * s, a, 44.26f, 5f - 4.41f * s, b, 49.62f, 5f - 3.54f * s, b, 49.62f, 5f + 3.54f * s,
                navy[0], navy[1], navy[2])
        }
        // Hlavní obdélníkový radar s hřebenem žeber a světly na koncích.
        block(30.36f, 53.79f, 3.82f, 32.64f, 61.05f, 6.18f, steel)
        block(25.34f, 55.44f, 4.03f, 37.66f, 59.94f, 6.53f, sea, pale)
        for (s in floatArrayOf(-1f, 1f)) {
            val z = 5.28f + s * 1.29f
            end(31.5f - 5.8f * s, 31.5f + 5.8f * s, 55.86f, 59.5f, z, navy)
            for (i in -4..4) {
                val x = 31.5f + i * 1.24f
                end(x - .09f * s, x + .09f * s, 55.86f, 59.5f, z + .035f * s, steel)
            }
        }
        block(28.31f, 61.05f, 4.61f, 34.69f, 61.47f, 5.39f, white)
        block(31.1f, 61.47f, 4.6f, 31.9f, 65.2f, 5.4f, navy)
        block(31.28f, 65.2f, 4.78f, 31.72f, 67.1f, 5.22f, pale)
        block(30.96f, 67.1f, 4.46f, 32.04f, 68f, 5.54f, red)
    }
}
