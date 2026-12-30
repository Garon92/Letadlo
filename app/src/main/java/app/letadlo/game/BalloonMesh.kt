package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Festivalové balóny. Obal včetně ústí je v síti první, od y = −14,4 m nahoru. */
internal object BalloonMesh {
    private val height = floatArrayOf(-14.4f, -13.1f, -8.2f, -5.5f, -3.05f, 0f, 3.45f, 5.5f, 7.2f, 8.5f, 9.5f, 10.4f)
    private val radius = floatArrayOf(1.65f, 2.61f, 6.7f, 8.57f, 9.67f, 10.2f, 9.65f, 8.74f, 7.35f, 5.96f, 4.1f, 0f)
    private const val PANELS = 12
    private const val CREAM = 0xfff0cc
    private const val INK = 0x242439
    private val spectrum = intArrayOf(
        0xff294b, 0xff561b, 0xff9f09, 0xffda19, 0x9de51e, 0x0cc671,
        0x03c5ce, 0x1688ff, 0x2948dc, 0x7d35ed, 0xb81bb6, 0xff238b,
    )
    private val models = Array(10) { i -> lazy { build(i % 5, i < 5) } }

    fun model(style: Int, close: Boolean): MeshData {
        require(style in 0..4)
        return models[style + if (close) 0 else 5].value
    }

    /** Pět pásem látky od hrdla ke koruně. Barevné přechody mají vlastní hrany. */
    private fun colour(style: Int, j: Int, band: Int): Int = when (style) {
        0 -> when { // červené a zlaté klíny s řadou světlých kosočtverců
            band == 2 -> if (j % 4 < 2) CREAM else 0xffbc0b
            j % 3 == 0 -> 0xff6a0a
            j % 3 == 1 -> 0xff1934
            else -> 0xbc1033
        }
        1 -> when { // malinová šachovnice
            (j / 2 + band) % 2 == 0 -> if (band == 2) 0x501082 else 0x7024bc
            band == 1 || band == 3 -> 0xff327a
            else -> 0xffad6b
        }
        2 -> when { // bílé vlny na tyrkysu
            band == 2 -> 0xf3ffff
            band == 0 || band == 4 -> 0x162b8f
            (j / 2 + band / 2) % 2 == 0 -> 0x00d3c4
            else -> 0x037bf2
        }
        3 -> when (j / 2) { // vinuté pruhy
            0, 3 -> 0x064c46
            1, 4 -> 0x12d084
            2 -> 0xffdf21
            else -> 0xc3fa28
        }
        else -> if (band == 0 || band == 4) 0x301e65 else spectrum[j]
    }

    private fun build(style: Int, close: Boolean): MeshData {
        val m = if (close) MeshBuilder(774, 2604) else MeshBuilder(174, 612)
        val crown = m.point(0f, 10.4f, 0f, 0f, 1f, 0f, CREAM)
        val mouth = m.point(0f, -13.6f, 0f, 0f, -1f, 0f, 0x261525)
        val first = m.vertexCount
        val rows = if (close) 15 else 11
        for (j in 0 until PANELS) {
            val base = m.vertexCount
            if (close) {
                // Každý nafouklý díl má dvě mírně vpadlé hrany s vlastními normálami.
                for (k in -1..1) m.column(style, j, k, true)
                m.stitch(base, base+rows, rows, mouth, crown)
                m.stitch(base+rows, base+2*rows, rows, mouth, crown)
            } else {
                m.column(style, j, 0, false)
                if (j > 0) m.stitch(base-rows, base, rows, mouth, crown)
            }
        }
        if (!close) m.stitch(m.vertexCount-rows, first, rows, mouth, crown)
        m.basket(close)
        return m.build()
    }

    private fun MeshBuilder.column(style: Int, panel: Int, edge: Int, close: Boolean) {
        val u = (panel + .5f + edge*.5f) % PANELS
        val angle = (2.0 * PI / PANELS * u).toFloat()
        val wave = when (style) {
            0 -> 1.77f * cos(3f * angle)
            2 -> 1.91f * sin(3f * angle)
            else -> 0f
        }
        val seam = edge != 0
        for (band in 0..4) {
            val paint = colour(style, panel, band)
            for (i in (2*band)..(2*band+2)) {
                if (!close && i % 2 == 1 && i != 5) continue
                val shift = when (i) {
                    4 -> wave
                    6 -> if (style == 0) -wave else wave
                    else -> 0f
                }
                val h = height[i] + shift
                val k = if (shift < 0f) i-1 else i+1
                val r = radius[i] + shift * (radius[k]-radius[i]) / (height[k]-height[i])
                val a = if (style == 3) angle + (h + 14.4f)*.044f else angle
                val c = cos(a)
                val s = sin(a)
                val lo = if (i == 0) 0 else i-1
                val ny = (radius[lo]-radius[i+1]) / (height[i+1]-height[lo])
                val tilt = edge * .123f
                val inv = 1f / sqrt(1f + ny*ny + tilt*tilt)
                val width = if (seam && i != 0) r*.982f else r
                val shade = (if (seam) .84f else if (close) 1f else .93f) *
                    when (i) { 0 -> .35f; 1 -> .72f; 2 -> .91f; else -> 1f }
                point(width*c, h, width*s, (c-s*tilt)*inv, ny*inv, (s+c*tilt)*inv, paint, shade)
            }
        }
    }

    private fun MeshBuilder.stitch(a: Int, b: Int, n: Int, mouth: Int, crown: Int) {
        tri(a, b, mouth)
        var k = 0
        for (band in 0..4) {
            val steps = if (n == 15 || band == 2) 2 else 1
            repeat(steps) {
                tri(a+k, a+k+1, b+k+1)
                tri(a+k, b+k+1, b+k)
                k++
            }
            k++ // Nová barva na témže místě.
        }
        tri(a+n-1, crown, b+n-1)
    }

    private fun MeshBuilder.point(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float,
                                  rgb: Int, shade: Float = 1f): Int {
        val f = shade / 255f
        return vertex(x, y, z, nx, ny, nz, (rgb shr 16)*f, ((rgb shr 8) and 255)*f, (rgb and 255)*f)
    }

    // Dva protilehlé čtverce s měkkými rohy. U lana je horní čtverec posunutý.
    private fun MeshBuilder.post(x: Float, z: Float, bottom: Float, top: Float, half: Float, rgb: Int,
                                 tx: Float = x, tz: Float = z, width: Float = half) {
        val start = vertexCount
        for (i in 0..7) {
            val sx = if ((i and 3) in 1..2) 1f else -1f
            val sz = if ((i and 2) == 0) -1f else 1f
            if (i < 4) point(x+sx*half, bottom, z+sz*half, sx*.56f, -.61f, sz*.56f, rgb, .78f)
            else point(tx+sx*width, top, tz+sz*width, sx*.56f, .61f, sz*.56f, rgb)
        }
        join(start, 4)
        tri(start, start+1, start+2)
        tri(start, start+2, start+3)
        tri(start+4, start+7, start+6)
        tri(start+4, start+6, start+5)
    }

    private fun MeshBuilder.join(first: Int, n: Int) {
        for (i in 0 until n) {
            val a = first + i
            val b = first + (i+1) % n
            tri(a, a+n, b+n)
            tri(a, b+n, b)
        }
    }

    private fun MeshBuilder.basket(close: Boolean) {
        if (!close) {
            post(0f, 0f, -19f, -17.9f, .94f, 0xd89038, width = 1.10f)
            // Tenké závěsy mají zdálky jen dvě překřížené dvojice stuh.
            for (i in -1..1 step 2) for (j in -1..1 step 2) {
                val x = i*.94f
                val z = j*.94f
                val a = i*1.14f
                val b = j*1.14f
                val dx = j*.045f
                val dz = -i*.045f
                quad(x-dx, -17.96f, z-dz, x+dx, -17.96f, z+dz,
                    a+dx, -14.43f, b+dz, a-dx, -14.43f, b-dz, .16f, .12f, .095f)
            }
            for (j in -1..1 step 2) quad(-1f, -17.08f, -j*1f, 1f, -17.08f, j*1f,
                1f, -16.96f, j*1f, -1f, -16.96f, -j*1f, .21f, .23f, .25f)
            post(0f, 0f, -17.04f, -16.6f, .46f, INK)
            return
        }
        // Medový výplet, kožený lem, tmavá podlaha a světlé rohy koše.
        val start = vertexCount
        fun rim(h: Float, w: Float, rgb: Int, inward: Boolean = false) {
            for (i in 0..7) {
                val a = i * (PI / 4).toFloat()
                val nx = cos(a)
                val nz = sin(a)
                val scale = if (i % 2 == 0) w else w*1.355f
                val ny = if (inward) .6f else if (h == -19f) -.28f else .28f
                val dir = if (inward) -.80f else .96f
                point(scale*nx, h, scale*nz, nx*dir, ny, nz*dir, rgb, if (i % 2 == 0) .85f else 1f)
            }
        }
        rim(-19f, .94f, 0x5b3325)
        rim(-18.86f, .97f, 0x8e4822)
        rim(-18.73f, .99f, 0xffbc55)
        rim(-18.59f, 1f, 0xab5b20)
        rim(-18.45f, 1.02f, 0xf9b858)
        rim(-18.30f, 1.04f, 0xb26725)
        rim(-18.13f, 1.06f, 0xffc460)
        rim(-18.08f, 1.10f, 0x55302b)
        rim(-17.90f, 1.10f, 0x984f2b)
        rim(-17.90f, .92f, 0x743c26, true)
        rim(-18.52f, .85f, 0x402a28, true)
        for (i in 0 until 10) join(start + i*8, 8)
        val floor = start + 80
        for (i in 1..6) {
            tri(start, start+i, start+i+1)
            tri(floor, floor+i+1, floor+i)
        }
        // Čtyři lana do rohů koše a dva překřížené nosníky pod hořákem.
        for (s in -1..1 step 2) {
            for (j in -1..1 step 2) {
                post(s*.96f, j*.96f, -17.97f, -14.43f, .049f, 0x543a2c, s*1.14f, j*1.14f, .032f)
            }
            obox(0f, -17.07f, 0f, 1.49f, .046f, .10f, s*(PI/4).toFloat(), .21f, .23f, .25f)
            val x = s*.47f
            val z = s*.19f
            post(x, z, -18.51f, -17.57f, .20f, if (s < 0) 0x1183ac else 0xdd3437, width = .245f)
            post(x, z, -17.62f, -17.26f, .15f, if (s < 0) 0xe7a475 else 0xac6548)
            post(x, z, -17.31f, -17.17f, .17f, if (s < 0) 0xffcb37 else 0x33232a, width = .12f)
        }
        post(0f, 0f, -17.1f, -16.72f, .30f, INK, width = .36f)
        post(0f, 0f, -16.76f, -16.6f, .40f, 0x7d8790)
    }
}
