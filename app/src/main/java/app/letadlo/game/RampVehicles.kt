package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Odbavení zavazadel. Čelo směřuje k −Z, střed podvozku leží nad počátkem. */
internal object RampVehicles {
    private const val LIGHT = .68f
    private const val METAL = .975f

    /** Měkký kontaktní stín pod podvozkem, společná průhledná dávka s lany. */
    fun contactShadow(width: Float, length: Float): MeshData {
        val m = MeshBuilder(25, 108)
        fun dot(x: Float, z: Float, alpha: Float) = m.vertex(
            x * width, 0f, z * length, 0f, 1f, 0f, .013f, .029f, .049f, alpha,
        )
        dot(0f, 0f, .59f)
        for (i in 0 until 12) {
            val a = (2 * PI * i / 12).toFloat()
            val x = (1.42f * cos(a)).coerceIn(-1f, 1f)
            val z = (1.42f * sin(a)).coerceIn(-1f, 1f)
            dot(x * .79f, z * .86f, .39f)
            dot(x * 1.24f, z * 1.16f, 0f)
        }
        for (i in 0 until 12) {
            val a = 1 + 2 * i
            val b = 1 + 2 * ((i + 1) % 12)
            m.tri(0, b, a)
            m.tri(a, b, b + 1)
            m.tri(a, b + 1, a + 1)
        }
        return m.build()
    }

    fun tug(): MeshData = MeshBuilder(720, 1140).apply {
        wheels(.90f, 1.12f, .29f, .23f, 8)
        // Černý rám, široké žluté blatníky a čep závěsu ve výšce oje.
        box(-.655f, .22f, -1.8f, .655f, .47f, 1.69f, .085f, .115f, .16f)
        box(-.925f, .47f, -1.765f, .925f, .68f, 1.765f, 1f, .65f, .03f)
        box(-.13f, .33f, 1.65f, .13f, .47f, 1.8f, .21f, .24f, .29f, METAL)
        // Nízká svažitá kapota a vyšší protizávaží za sedadlem.
        hexa8(-.86f,.68f,-1.73f, .86f,.68f,-1.73f, .86f,.68f,-.64f, -.86f,.68f,-.64f,
            -.81f,.94f,-1.73f, .81f,.94f,-1.73f, .81f,1.05f,-.64f, -.81f,1.05f,-.64f,
            1f,.72f,.035f)
        box(-.875f, .68f, .57f, .875f, 1.045f, 1.725f, .99f, .66f, .018f,
            roofR = 1f, roofG = .78f, roofB = .07f, bottom = false)
        for (s in floatArrayOf(-1f, 1f)) {
            endPlate(.628f * s, .817f, -1.749f, .135f, .08f, 1f, .96f, .73f, LIGHT)
            endPlate(.688f * s, .82f, 1.744f, .122f, .064f, 1f, .05f, .018f, LIGHT)
            // Přední a zadní sloupek otevřené kabiny.
            val x = .724f * s
            for (z in floatArrayOf(-.59f, .52f)) {
                box(x - .041f, .68f, z - .04f, x + .041f, 1.89f, z + .04f,
                    .105f, .15f, .19f, bottom = false)
            }
        }
        endPlate(0f, .815f, -1.75f, .39f, .102f, .06f, .083f, .107f)
        for (i in -1..1) {
            endPlate(0f, .815f + .05f * i, -1.764f, .34f, .009f, .37f, .39f, .4f, METAL)
        }
        // Šikmé bezpečnostní pruhy a větrání na vrchu motorového krytu.
        for (i in -2..2) {
            val x = .18f * i
            quad(x - .095f, .725f, 1.739f, x, .725f, 1.739f,
                x + .10f, .99f, 1.739f, x + .005f, .99f, 1.739f, .062f, .079f, .091f)
            val z = 1.16f + .11f * i
            quad(-.50f, 1.055f, z, .50f, 1.055f, z, .50f, 1.055f, z - .05f, -.50f, 1.055f, z - .05f,
                .155f, .16f, .162f)
        }
        // Sluneční stříška s bílou střechou a oranžovým majáčkem.
        box(-.837f, 1.89f, -.755f, .837f, 1.99f, .71f, 1f, .68f, .02f,
            roofR = .96f, roofG = .94f, roofB = .86f)
        box(.45f, 1.99f, .26f, .66f, 2.185f, .47f, 1f, .37f, .015f, LIGHT,
            roofR = 1f, roofG = .65f, roofB = .07f, bottom = false)
        driver()
    }.build()

    private fun MeshBuilder.driver() {
        // Sedadlo, pokrčené nohy a volant.
        box(-.27f, .68f, .11f, .27f, 1.27f, .255f, .075f, .103f, .15f, bottom = false)
        box(-.195f, .72f, -.443f, .195f, .93f, .12f, .09f, .16f, .26f)
        box(-.246f, 1.084f, -.507f, .246f, 1.139f, -.406f, .055f, .08f, .11f)
        box(-.045f, .68f, -.496f, .045f, 1.085f, -.419f, .12f, .14f, .17f, bottom = false)
        // Vesta s reflexním pásem, ruce míří z ramen na volant.
        box(-.207f, .93f, -.158f, .207f, 1.393f, .119f, .79f, 1f, .027f, bottom = false)
        box(-.213f, 1.154f, -.165f, .213f, 1.222f, .125f, .86f, .96f, .89f, .83f, bottom = false)
        for (s in floatArrayOf(-1f, 1f)) {
            val x = s * .223f
            hexa8(x-.053f,1.113f,-.481f, x+.053f,1.113f,-.481f, x+.053f,1.113f,-.373f, x-.053f,1.113f,-.373f,
                x-.064f,1.344f,-.138f, x+.064f,1.344f,-.138f, x+.064f,1.344f,.012f, x-.064f,1.344f,.012f,
                .86f,.596f,.39f)
        }
        box(-.123f, 1.393f, -.166f, .123f, 1.627f, .08f, .9f, .64f, .46f, bottom = false)
        box(-.141f, 1.613f, -.178f, .141f, 1.707f, .102f, .07f, .18f, .30f, bottom = false)
        quad(-.138f, 1.626f, -.174f, .138f, 1.626f, -.174f,
            .115f, 1.615f, -.259f, -.115f, 1.615f, -.259f, .065f, .14f, .25f)
    }

    fun cart(variant: Int): MeshData = MeshBuilder(416, 630).apply {
        // Ložná plocha má 1,8 × 3 m. Konec oje je 1 m před jejím předním čelem.
        wheels(.861f, 1.02f, .212f, .151f, 6)
        box(-.9f, .31f, -1.5f, .9f, .525f, 1.5f, .16f, .235f, .318f, METAL,
            .36f, .42f, .47f)
        box(-.072f, .348f, -2.50f, .072f, .452f, -1.47f, .31f, .375f, .442f, METAL)
        for (s in floatArrayOf(-1f, 1f)) {
            endPlate(.712f * s, .417f, 1.5f, .098f, .041f, .98f, .095f, .03f, LIGHT)
        }
        if (variant == 0) baggage() else container()
    }.build()

    private fun MeshBuilder.baggage() {
        // Dvě řady kufrů s různou výškou i barvou madel.
        val colors = arrayOf(
            floatArrayOf(.93f, .155f, .07f), floatArrayOf(.05f, .24f, .56f),
            floatArrayOf(.1f, .62f, .58f), floatArrayOf(.98f, .53f, .045f),
            floatArrayOf(.42f, .19f, .49f), floatArrayOf(.205f, .34f, .42f),
        )
        val heights = floatArrayOf(1.13f, 1.32f, 1.27f, 1.07f, 1.17f, 1.36f)
        for (i in colors.indices) {
            val x = if (i % 2 == 0) -.388f else .388f
            val z = (i / 2 - 1) * .918f
            val h = heights[i]
            val c = colors[i]
            box(x - .356f, .525f, z - .421f, x + .356f, h, z + .421f, c[0], c[1], c[2], bottom = false)
            val y = h + .013f
            quad(x - .139f, y, z + .047f, x + .139f, y, z + .047f,
                x + .139f, y, z - .047f, x - .139f, y, z - .047f, .05f, .065f, .096f)
        }
        for (s in floatArrayOf(-1f, 1f)) {
            val x = .818f * s
            box(x - .038f, .834f, -1.434f, x + .038f, .945f, 1.434f, .98f, .68f, .07f)
            for (z in floatArrayOf(-1.345f, 1.345f)) {
                val edge = x + s * .039f
                quad(edge, .525f, z + s * .053f, edge, .525f, z - s * .053f,
                    edge, .934f, z - s * .053f, edge, .934f, z + s * .053f, .57f, .64f, .698f, METAL)
            }
        }
    }

    private fun MeshBuilder.container() {
        // Lomené horní hrany hliníkové skříně a zpevněné boky.
        box(-.842f, .525f, -1.402f, .842f, 1.65f, 1.402f, .64f, .705f, .77f, METAL, bottom = false)
        hexa8(-.842f,1.65f,-1.402f, .842f,1.65f,-1.402f, .842f,1.65f,1.402f, -.842f,1.65f,1.402f,
            -.615f,1.93f,-1.402f, .615f,1.93f,-1.402f, .615f,1.93f,1.402f, -.615f,1.93f,1.402f,
            .78f,.825f,.88f,METAL)
        for (s in floatArrayOf(-1f, 1f)) {
            val x = .86f * s
            for (i in -2..2) {
                val z = i * .65f
                quad(x, .54f, z + s * .038f, x, .54f, z - s * .038f, x, 1.65f, z - s * .038f,
                    x, 1.65f, z + s * .038f, .36f, .455f, .54f, METAL)
            }
            endPlate(0f, 1.107f, s * 1.424f, .723f, .488f, .215f, .31f, .39f, METAL)
            endPlate(0f, 1.103f, s * 1.444f, .645f, .404f, .55f, .616f, .69f, METAL)
            endPlate(.415f, 1.28f, s * 1.462f, .175f, .097f, .99f, .59f, .02f)
        }
        for (i in -2..2) {
            val z = i * .625f
            quad(-.595f, 1.946f, z + .038f, .595f, 1.946f, z + .038f,
                .595f, 1.946f, z - .038f, -.595f, 1.946f, z - .038f, .47f, .55f, .623f, METAL)
        }
    }

    private fun MeshBuilder.endPlate(x: Float, y: Float, z: Float, w: Float, h: Float,
                                     r: Float, g: Float, b: Float, alpha: Float = 1f) {
        val a = if (z > 0f) w else -w
        quad(x - a, y - h, z, x + a, y - h, z, x + a, y + h, z, x - a, y + h, z, r, g, b, alpha)
    }

    /** Vnější disk přechází do tmavé pneumatiky. Horní dvě plošky běhounu kryje blatník. */
    private fun MeshBuilder.wheels(outer: Float, axle: Float, radius: Float, width: Float, n: Int) {
        for (s in intArrayOf(-1, 1)) for (end in intArrayOf(-1, 1)) {
            val x = outer * s
            val z = axle * end
            val hub = vertex(x, radius, z, s.toFloat(), 0f, 0f, .78f, .81f, .835f, METAL)
            val rim = vertexCount
            for (i in 0 until n) {
                val angle = 2.0 * PI * i / n
                val ny = -cos(angle).toFloat()
                val nz = sin(angle).toFloat()
                val y = radius * (1f + ny)
                val pz = z + radius * nz
                vertex(x, y, pz, .8f * s, .6f * ny, .6f * nz, .029f, .035f, .047f)
                vertex(x - s * width, y, pz, -.8f * s, .6f * ny, .6f * nz, .026f, .034f, .04f)
            }
            for (i in 0 until n) {
                val a = rim + i * 2
                val b = rim + ((i + 1) % n) * 2
                val lo = if (s > 0) b else a
                val hi = if (s > 0) a else b
                tri(hub, lo, hi)
                if (i in 1 until n - 1) tri(rim + 1, hi + 1, lo + 1)
                if (i == n / 2 - 1 || i == n / 2) continue
                tri(hi, lo, lo + 1)
                tri(hi, lo + 1, hi + 1)
            }
        }
    }
}
