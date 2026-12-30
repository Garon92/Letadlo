package app.letadlo.game

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Záchranářský vrtulník. Průřezy od čelního skla po patu ocasní plochy.
 * Pásy laku a skla mají ostré hrany, normály plynule sledují prohnutí pláště. */
internal object HeliCabin {
    const val HOIST_X = 1.64f
    const val HOIST_Y = .78f
    const val HOIST_Z = -.12f
    const val LIGHT_Y = -1.02f
    const val LIGHT_Z = -2.37f

    private const val RED = 0xed1826
    private const val IVORY = 0xf3f6f7
    private const val GOLD = 0xffb52b
    private const val SEAL = 0x18202d
    private const val NAVY = 0x182a43
    private const val GLASS = 0x0d334b
    private const val ALLOY = 0x8293a2

    private class Frame(val z: Float, val rx: Float, val ry: Float, val y: Float)
    private val sections = arrayOf(
        Frame(-3.26f, .14f, .18f, .08f),
        Frame(-3.12f, .49f, .50f, .14f),
        Frame(-2.87f, .73f, .76f, .19f),
        Frame(-2.36f, .96f, 1.01f, .22f),
        Frame(-2.27f, .976f, 1.026f, .22f),
        Frame(-1f, 1.09f, 1.15f, .25f),
        Frame(-.84f, 1.1f, 1.16f, .25f),
        Frame(.54f, 1.1f, 1.16f, .26f),
        Frame(.65f, 1.09f, 1.15f, .26f),
        Frame(1.34f, 1.01f, 1.1f, .3f),
        Frame(2.56f, .55f, .65f, .5f),
        Frame(3.3f, .3f, .35f, .65f),
        Frame(6.27f, .24f, .26f, .8f),
        Frame(6.63f, .23f, .24f, .82f),
        Frame(7f, .21f, .22f, .84f),
        Frame(7.36f, .2f, .21f, .86f),
        Frame(8.92f, .14f, .16f, .97f),
    )
    private val angles = floatArrayOf(-90f, -58f, -41f, -32f, -16f, -10f, -6f, 12f, 30f, 39f, 44f, 61f, 74f, 87f, 90f)

    private fun colour(i: Int, band: Int): Int {
        if (i in 12..14) return if (i == 13) NAVY else GOLD
        if (i <= 2 && band >= 3) return when {
            band == 13 -> SEAL
            band == 3 && i > 0 -> NAVY
            else -> GLASS
        }
        if (i in 3..7 && band in 5..10) return when {
            band == 5 || band == 9 -> SEAL
            band > 9 -> RED
            i == 4 || i == 6 -> GLASS
            i == 5 -> RED
            else -> NAVY
        }
        if (band == 0 && i < 10) return NAVY
        if (band == 3 || band == 4) return IVORY
        if (band == 2 && i < 10) return GOLD
        if (i in 8..9 && band >= 7) return IVORY
        return RED
    }

    private fun point(m: MeshBuilder, i: Int, x: Float, y: Float, rgb: Int): Int {
        val f = sections[i]
        val a = sections[maxOf(0, i - 1)]
        val b = sections[minOf(i + 1, sections.lastIndex)]
        val nx = f.ry * x
        val ny = f.rx * y
        val nz = -(nx * (b.rx - a.rx) * x + ny * (b.y - a.y + (b.ry - a.ry) * y)) / (b.z - a.z)
        val k = 1f / sqrt(nx * nx + ny * ny + nz * nz)
        return m.vertex(f.rx * x, f.y + f.ry * y, f.z, nx*k, ny*k, nz*k,
            (rgb shr 16) / 255f, ((rgb shr 8) and 255) / 255f, (rgb and 255) / 255f,
            if (rgb == GLASS) .94f else 1f)
    }

    fun hull(m: MeshBuilder) {
        for (sign in -1..1 step 2) {
            for (j in 0 until angles.lastIndex) {
                val a = FlightModel.rad(angles[if (sign > 0) j else j+1])
                val b = FlightModel.rad(angles[if (sign > 0) j+1 else j])
                val x0 = cos(a).coerceAtLeast(0f)*sign
                val y0 = sin(a)
                val x1 = cos(b).coerceAtLeast(0f)*sign
                val y1 = sin(b)
                for (i in 0 until sections.lastIndex) {
                    val rgb = colour(i, j)
                    val v = point(m, i, x0, y0, rgb)
                    point(m, i, x1, y1, rgb)
                    point(m, i + 1, x1, y1, rgb)
                    point(m, i + 1, x0, y0, rgb)
                    m.tri(v, v+1, v+2)
                    m.tri(v, v+2, v+3)
                }
                for (i in intArrayOf(0, sections.lastIndex)) {
                    val f = sections[i]
                    val v = m.vertex(0f, f.y, f.z, 0f, 0f, if (i == 0) -1f else 1f, .09f, .12f, .17f)
                    point(m, i, x0, y0, NAVY)
                    point(m, i, x1, y1, NAVY)
                    if (i == 0) m.tri(v, v+2, v+1) else m.tri(v, v+1, v+2)
                }
            }
        }
        equipment(m)
    }

    private fun equipment(m: MeshBuilder) {
        fun box(x: Float, y: Float, z: Float, w: Float, h: Float, d: Float, rgb: Int) {
            m.box(x-w, y-h, z-d, x+w, y+h, z+d, (rgb shr 16) / 255f,
                ((rgb shr 8) and 255) / 255f, (rgb and 255) / 255f, if (rgb == ALLOY) .98f else 1f)
        }
        for (s in -1..1 step 2) {
            // Kolejnice posuvných dveří, madla, schůdek k lyžinám a žluté stupačky.
            box(s*1.092f, .06f, -.16f, .032f, .03f, .8f, NAVY)
            box(s*1.015f, .014f, -1.28f, .061f, .05f, .15f, SEAL)
            box(s*1.08f, .025f, -1.28f, .018f, .025f, .106f, ALLOY)
            box(s*1.098f, .14f, -.69f, .028f, .1f, .037f, GOLD)
            box(s*.928f, -1.08f, 0f, .091f, .045f, 1.27f, SEAL)
            for (z in floatArrayOf(-.96f, .21f)) box(s*.94f, -1.028f, z, .093f, .011f, .22f, GOLD)
        }
        // Boční konzola a buben navijáku, vedení lana vně lyžiny.
        box(1.29f, .99f, HOIST_Z, .44f, .078f, .112f, ALLOY)
        box(1.16f, .955f, HOIST_Z, .11f, .121f, .145f, SEAL)
        m.loftZ(arrayOf(
            floatArrayOf(-.42f, .13f, .13f, .96f),
            floatArrayOf(-.35f, .19f, .19f, .96f),
            floatArrayOf(.11f, .19f, .19f, .96f),
            floatArrayOf(.17f, .13f, .13f, .96f),
        ), 8, HOIST_X) { i, _ -> if (i == 1) floatArrayOf(1f, .6f, .04f) else floatArrayOf(.1f, .13f, .18f) }
        box(HOIST_X, HOIST_Y, HOIST_Z, .065f, .054f, .075f, NAVY)
        // Optika se vejde pod příď i při dosednutí na lyžiny.
        m.cylinderY(0f, LIGHT_Y, LIGHT_Z, .145f, -.58f, .17f, 8, .25f, .28f, .32f)
        m.loftZ(arrayOf(
            floatArrayOf(-2.64f, .16f, .15f, -1.10f),
            floatArrayOf(-2.59f, .2f, .196f, -1.075f),
            floatArrayOf(-2.30f, .24f, .226f, -.96f),
            floatArrayOf(-2.16f, .15f, .15f, -.93f),
        ), 10) { i, _ -> when (i) {
            -1 -> floatArrayOf(.93f, .96f, 1f, .78f)
            0 -> floatArrayOf(.65f, .68f, .73f, .98f)
            else -> floatArrayOf(.085f, .102f, .13f)
        } }
    }
}
