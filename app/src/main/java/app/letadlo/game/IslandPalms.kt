package app.letadlo.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Kokosové palmy na pobřeží. Yaw udává směr ohybu od +X k +Z, radius dosah listů. */
internal object IslandPalms {
    const val VERTICES = 53
    const val INDICES = 192
    private const val STEM = .82f
    private const val CROWN = .845f
    private const val LEAN = .19f

    // Tři úseky kmene. U země roste šikmo za světlem, pod korunou se narovnává.
    private fun bend(i: Int) = i * (6 - i) / 9f
    private fun width(i: Int) = when (i) {
        0 -> 1f
        1 -> .70f
        2 -> .55f
        else -> .76f
    }

    private fun base(t: Tree) = .15f + .015f * t.height
    private fun lean(t: Tree) = t.height * (.045f + (LEAN - .045f) * Noise.hash01(t.x.toInt(), t.z.toInt(), 712))

    fun add(mb: MeshBuilder, t: Tree) {
        val h = t.height
        val shade = t.shade
        val burnt = t.burnt
        val ax = cos(t.yaw)
        val az = sin(t.yaw)
        val reach = lean(t)
        val stride = h * STEM / 3f
        val foot = base(t)
        val start = mb.vertexCount
        for (i in 0..3) {
            val x = t.x + ax * reach * bend(i)
            val z = t.z + az * reach * bend(i)
            val radius = width(i) * foot
            val slope = (1f - i / 3f) * 2f * reach / (h * STEM)
            val normal = 1f / sqrt(1f + slope * slope)
            val light = if (burnt) .135f else shade * when (i) {
                0 -> .66f
                1 -> 1f
                2 -> 1.13f
                else -> .59f
            }
            var dx = ax
            var dz = az
            for (j in 0..3) {
                val k = if (j % 2 == 0) normal else 1f
                mb.vertex(x + dx * radius, t.y + i * stride, z + dz * radius,
                    dx * k, -slope * (dx * ax + dz * az) * k, dz * k, .62f * light, .43f * light, .26f * light)
                val old = dx
                dx = -dz
                dz = old
                if (i > 0) {
                    val a = start + (i - 1) * 4 + j
                    val b = start + (i - 1) * 4 + (j + 1) % 4
                    mb.tri(a, a + 4, b)
                    mb.tri(b, a + 4, b + 4)
                }
            }
        }
        val cx = t.x + ax * reach
        val cy = t.y + h * CROWN
        val cz = t.z + az * reach
        val core = if (burnt) .21f else shade
        val root = mb.vertex(cx, cy, cz, 0f, 1f, 0f, .22f * core, .31f * core, .08f * core)
        for (j in 0..3) mb.tri(start + 12 + j, root, start + 12 + (j + 1) % 4)
        if (burnt) return

        // Šest starších převislých listů a tři kratší vzpřímené. Každý list má
        // vypouklé žebro, různě dlouhé okraje a špičku uhýbající do strany.
        val seed = Noise.hash(t.x.toInt(), t.z.toInt(), 713)
        val phase = t.yaw + (seed and 255) * .02454f
        for (i in 0..8) {
            val young = i >= 6
            val bits = Noise.hash(seed, i, 714)
            val u = (bits and 255) / 255f
            val v = ((bits ushr 8) and 255) / 255f
            val w = ((bits ushr 16) and 255) / 255f
            val turn = (bits ushr 24) / 255f - .5f
            val a = phase + (if (young) .52f + (i - 6) * 2.0944f else i * 1.0472f) + .36f * turn
            val dx = cos(a)
            val dz = sin(a)
            val len = t.radius * (if (young) .54f + .22f * v else .81f + .19f * v)
            // Širší spodní vějíř drží siluetu i v dálce bez druhé sítě pro LOD.
            val wide = len * (if (young) .15f + .07f * u else .18f + .08f * u)
            val curl = len * (w - .5f) * .24f
            val high = when {
                i == 6 -> t.y + h
                young -> cy + h * (.10f + .054f * u)
                else -> cy + h * (.022f + .046f * u)
            }
            val tipY = cy + h * (if (young) .088f * u else -.062f - .128f * w)
            val mx = cx + dx * len * .47f
            val mz = cz + dz * len * .47f
            val light = shade * (.83f + .22f * w)
            val r = light * (if (young) .32f else .10f + .09f * u)
            val g = light * (if (young) .66f else .46f + .09f * u)
            val b = light * (if (young) .15f else .22f - .09f * u)
            val mid = mb.vertex(mx, high, mz, 0f, 1f, 0f, r * 1.27f, g * 1.13f, b)
            val tip = mb.vertex(cx + dx * len - dz * curl, tipY, cz + dz * len + dx * curl,
                dx * .8f, .6f, dz * .8f, r * 1.13f, g * .92f, b * .73f)
            for (side in -1..1 step 2) {
                val span = side * wide
                val skew = span * turn
                val k = if (side > 0) .93f else .69f
                val edge = mb.vertex(mx + dx * skew - dz * span, high - wide * (.44f + side * .11f),
                    mz + dz * skew + dx * span, -dz * side * .6f, .8f, dx * side * .6f,
                    r * k, g * k, b * k)
                if (side > 0) {
                    mb.tri(root, edge, mid)
                    mb.tri(mid, edge, tip)
                } else {
                    mb.tri(root, mid, edge)
                    mb.tri(edge, mid, tip)
                }
            }
        }
    }

    /** Pod listy zůstává volný prostor kolem ohnutého kmene. Špičky jsou měkké. */
    fun hit(t: Tree, x: Float, y: Float, z: Float, r: Float): Boolean {
        val dy = y - t.y
        if (dy < -r || dy > t.height + r) return false
        val dx = x - t.x
        val dz = z - t.z
        val range = LEAN * t.height + t.radius + r
        if (abs(dx) > range || abs(dz) > range) return false
        val reach = lean(t)
        val ax = cos(t.yaw)
        val az = sin(t.yaw)
        val along = dx * ax + dz * az
        val side = dz * ax - dx * az
        val side2 = side * side
        if (!t.burnt) {
            val cr = .55f * t.radius + r
            val up = (dy - .862f * t.height) / (.112f * t.height + r)
            val offset = along - reach
            if (offset * offset + side2 <= cr * cr * (1f - up * up)) return true
        }
        val stride = t.height * STEM / 3f
        val foot = base(t)
        for (i in 0..2) {
            val a = along - reach * bend(i)
            val b = dy - i * stride
            val d = reach * (bend(i + 1) - bend(i))
            val k = ((a * d + b * stride) / (d * d + stride * stride)).coerceIn(0f, 1f)
            val radius = r + foot * World.lerp(width(i), width(i + 1), k)
            val radial = a - k * d
            val vertical = b - k * stride
            if (radial * radial + vertical * vertical + side2 <= radius * radius) return true
        }
        return false
    }
}
