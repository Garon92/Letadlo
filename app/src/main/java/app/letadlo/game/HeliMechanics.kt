package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Pevné díly záchranářského vrtulníku. Otáčejí se jen původní náboje a listy. */
internal object HeliMechanics {
    private const val STEEL = 0x94A7B9
    private const val RIM = 0xE2E9ED
    private const val GUNMETAL = 0x394659
    private const val DARK = 0x151E2B
    private const val GOLD = 0xFFB722

    fun add(mb: MeshBuilder) {
        for (s in -1..1 step 2) {
            mb.exhaust(s.toFloat())
            mb.intake(s.toFloat())
            mb.stripes(s.toFloat())
        }
        mb.mast()
        mb.tail()
    }

    /** Výstupy se mírně rozbíhají ven. Dno dutiny je až za víčkem původní gondoly. */
    private fun MeshBuilder.exhaust(s: Float) {
        ring('z', s*.48f, 1.24f, 1.99f, .212f, 0f, GUNMETAL, first = true)
        ring('z', s*.48f, 1.24f, 2.065f, .234f, -.18f, STEEL)
        ring('z', s*.50f, 1.25f, 2.148f, .222f, .12f, GUNMETAL)
        ring('z', s*.58f, 1.29f, 2.38f, .199f, .12f, 0x7B7069)
        ring('z', s*.59f, 1.30f, 2.402f, .216f, -.32f, STEEL)
        ring('z', s*.59f, 1.30f, 2.45f, .216f, .65f, RIM)
        ring('z', s*.59f, 1.30f, 2.45f, .171f, .82f, STEEL, inside = true)
        ring('z', s*.58f, 1.29f, 2.396f, .167f, .08f, 0x271E1D, 1f, inside = true)
        ring('z', s*.51f, 1.26f, 2.17f, .153f, 1f, 0x080A0F, 1f, cap = true)
    }

    /** Šest šikmých lamel na tmavé ploše skloněné přes horní bok motoru. */
    private fun MeshBuilder.intake(s: Float) {
        fun panel(y: Float, h: Float, z: Float, depth: Float, skew: Float, vane: Boolean) {
            val x = .936f - (y - 1.29f) * .60f + if (vane) .034f else 0f
            val w = if (vane) .05f else .145f
            val left = s*x - if (s > 0) w else 0f
            val right = left + w
            val a = left - s*h*.60f
            val b = right - s*h*.60f
            val t = z + skew
            hexa8(
                left,y,z, right,y,z, right,y,z+depth, left,y,z+depth,
                a,y+h,t, b,y+h,t, b,y+h,t+depth, a,y+h,t+depth,
                if (vane) .69f else .045f, if (vane) .77f else .074f,
                if (vane) .83f else .11f, if (vane) .98f else 1f,
            )
        }
        panel(1.29f, .31f, -.27f, .91f, .078f, false)
        for (i in 0..5) panel(1.315f, .263f, -.19f + i*.14f, .044f, .078f, true)
    }

    private fun MeshBuilder.mast() {
        // Pevná deska pod nábojem (spodní hrana náboje y=1,741 m, listy od 1,964 m).
        ring('y', 0f, 1.495f, .1f, .215f, 0f, DARK, first = true)
        ring('y', 0f, 1.598f, .1f, .206f, .1f, GUNMETAL)
        ring('y', 0f, 1.635f, .1f, .345f, -.67f, STEEL)
        ring('y', 0f, 1.66f, .1f, .345f, 0f, DARK)
        ring('y', 0f, 1.682f, .1f, .345f, 0f, GOLD, 1f)
        ring('y', 0f, 1.708f, .1f, .345f, .57f, STEEL)
        ring('y', 0f, 1.73f, .1f, .165f, .94f, RIM)
        ring('y', 0f, 1.765f, .1f, .123f, .6f, DARK)
        // Čtyři páry táhel. Horní konce ústí v ose souměrného náboje.
        fun link(dx: Float, dz: Float, y: Float, r: Float, h: Float, end: Float, half: Float) {
            val x = dx*r
            val z = .1f + dz*r
            val a = dx*end
            val b = .1f + dz*end
            hexa8(
                x-half,y,z-half, x+half,y,z-half, x+half,y,z+half, x-half,y,z+half,
                a-half,h,b-half, a+half,h,b-half, a+half,h,b+half, a-half,h,b+half,
                .68f, .74f, .81f, .98f,
            )
        }
        for (i in 0..3) {
            val angle = (PI * (.25 + i*.5)).toFloat()
            val dx = cos(angle)
            val dz = sin(angle)
            link(dx, dz, 1.44f, .395f, 1.662f, .29f, .034f)
            link(dx, dz, 1.688f, .287f, 1.894f, .157f, .024f)
        }
    }

    private fun MeshBuilder.tail() {
        // Kryt převodu a objímka končí před rovinou listů ocasního rotoru x=0,264 m.
        ring('x', 0f, 1.15f, 8.75f, .118f, -.2f, DARK, first = true)
        ring('x', .086f, 1.15f, 8.75f, .16f, .06f, STEEL)
        ring('x', .128f, 1.15f, 8.75f, .158f, .5f, GUNMETAL)
        ring('x', .16f, 1.15f, 8.75f, .113f, .6f, RIM)
        ring('x', .20f, 1.15f, 8.75f, .113f, .16f, GOLD, 1f)
        ring('x', .22f, 1.15f, 8.75f, .084f, .84f, DARK)
        // Samostatná čočka bez přechodu mezi kovem a svítícím materiálem.
        ring('y', 0f, 2.509f, 8.88f, .042f, -.5f, DARK, first = true)
        ring('y', 0f, 2.55f, 8.88f, .10f, -.65f, GUNMETAL)
        ring('y', 0f, 2.586f, 8.88f, .10f, .55f, STEEL)
        ring('y', 0f, 2.595f, 8.88f, .074f, .94f, DARK, cap = true)
        ring('y', 0f, 2.588f, 8.88f, .08f, 0f, 0xD40814, .7f, first = true)
        ring('y', 0f, 2.671f, 8.88f, .073f, .3f, 0xFF2316, .7f)
        ring('y', 0f, 2.704f, 8.88f, .046f, .84f, 0xFF8059, .7f, cap = true)
    }

    /** Kopíruje lomy 16bokého profilu ocasu s odstupem 9 mm od laku. */
    private fun MeshBuilder.stripes(s: Float) {
        fun strip(z: Float, length: Float, x0: Float, x1: Float, y0: Float, y1: Float,
                  h0: Float, h1: Float, warning: Boolean) {
            fun corner(k: Int, end: Boolean, dark: Boolean) {
                val angle = ((k + .5) * PI / 8).toFloat()
                val c = cos(angle)
                val d = sin(angle)
                val t = if (warning) {
                    .36f + .29f*d + if (end) .28f else 0f
                } else if (end) {
                    .97f - .17f * kotlin.math.abs(k - 1)
                } else .045f + .04f * k
                val x = s * c * (x0 + t*(x1 - x0) + .009f)
                val y = y0 + t*(y1 - y0) + d*(h0 + t*(h1 - h0) + .009f)
                vertex(x, y, z + t*length, s*c, d, 0f,
                    if (dark) .056f else .96f, if (dark) .105f else .97f, if (dark) .20f else 1f)
            }
            // Pravá polovina obtáčí i horní a spodní plošku žlutého pásu.
            val faces = if (!warning) -1..1 else if (s > 0) -5..3 else -4..2
            for (i in faces) {
                val a = vertexCount
                val dark = warning || i < 0
                corner(i, false, dark)
                corner(i+1, false, dark)
                corner(i+1, true, dark)
                corner(i, true, dark)
                if (s > 0f) {
                    tri(a, a+1, a+2)
                    tri(a, a+2, a+3)
                } else {
                    tri(a, a+2, a+1)
                    tri(a, a+3, a+2)
                }
            }
        }
        strip(3.30f, 2.97f, .30f, .24f, .65f, .80f, .35f, .26f, false)
        strip(6.27f, .36f, .24f, .23f, .80f, .82f, .26f, .24f, true)
        strip(7.00f, .36f, .21f, .20f, .84f, .86f, .22f, .21f, true)
    }

    /** Sdílené prstence v pravotočivých rovinách XY, ZX nebo YZ. */
    private fun MeshBuilder.ring(axis: Char, x: Float, y: Float, z: Float, r: Float,
                                 axial: Float, rgb: Int, alpha: Float = .98f,
                                 first: Boolean = false, inside: Boolean = false, cap: Boolean = false) {
        val n = 10
        val base = vertexCount
        val radial = sqrt(1f - axial*axial) * if (inside) -1f else 1f
        for (i in 0 until n) {
            val a = (2.0 * PI * (i + .5) / n).toFloat()
            val c = cos(a)
            val d = sin(a)
            val dx = if (axis == 'x') 0f else if (axis == 'y') d else c
            val dy = if (axis == 'y') 0f else if (axis == 'x') c else d
            val dz = if (axis == 'z') 0f else if (axis == 'y') c else d
            vertex(x + r*dx, y + r*dy, z + r*dz,
                if (axis == 'x') axial else radial*dx,
                if (axis == 'y') axial else radial*dy,
                if (axis == 'z') axial else radial*dz,
                (rgb shr 16)/255f, ((rgb shr 8) and 255)/255f, (rgb and 255)/255f, alpha)
        }
        if (!first) for (i in 0 until n) {
            val a = base + i
            val b = base + (i + 1) % n
            tri(a-n, b-n, b)
            tri(a-n, b, a)
        }
        if (cap) for (i in 1 until n - 1) tri(base, base+i, base+i+1)
    }
}
