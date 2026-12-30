package app.letadlo.game

import kotlin.math.cos
import kotlin.math.sin

/** Osmnáctimetrový větroň. Oko pilota je pod překrytem v (0, .60, -1.05). */
internal object GliderMesh {
    private val pearl = floatArrayOf(.955f, .98f, 1f)
    private val ivory = floatArrayOf(1f, .985f, .925f)
    private val underside = floatArrayOf(.74f, .807f, .89f)
    private val control = floatArrayOf(.857f, .911f, .972f)
    private val seal = floatArrayOf(.24f, .335f, .426f)
    private val orange = floatArrayOf(1f, .237f, .018f)
    private val marine = floatArrayOf(.019f, .102f, .244f)
    private val graphite = floatArrayOf(.038f, .048f, .068f)
    private val steel = floatArrayOf(.59f, .674f, .77f, .98f)
    private val glass = floatArrayOf(.018f, .081f, .206f, .94f)
    private val crown = floatArrayOf(.059f, .178f, .313f, .94f)

    fun body(): MeshData {
        val m = MeshBuilder(5200, 8000)
        m.fuselage()
        for (s in -1..1 step 2) m.sail(s.toFloat())
        m.tail()
        m.gear()
        return m.build()
    }

    /** Polovina obvodu od kýlu přes lakované pásy po hřbet. Sklo sdílí obrys s trupem. */
    private class Hull(
        val z: Float, private val width: Float, private val floor: Float,
        val waist: Float, private val roof: Float,
    ) {
        private fun p(x: Float, t: Float) = floatArrayOf(width * x,
            waist + t * (if (t < 0f) waist - floor else roof - waist), z)

        val rim = arrayOf(
            p(0f, -1f), p(.46f, -.897f), p(.79f, -.61f), p(.95f, -.31f),
            p(.993f, -.084f), p(1f, 0f), p(.998f, .055f), p(.988f, .137f),
            p(.977f, .176f), p(.920f, .39f), p(.763f, .666f), p(.546f, .86f),
            p(.285f, .967f), p(0f, 1f),
        )
    }

    private fun MeshBuilder.fuselage() {
        val nose = Hull(-2.61f, .107f, -.086f, .012f, .113f)
        val bow = Hull(-2.27f, .324f, -.346f, .019f, .325f)
        val bowTrim = Hull(-2.225f, .336f, -.36f, .02f, .345f)
        val rear = Hull(-.27f, .445f, -.465f, .038f, .629f)
        val rearTrim = Hull(-.205f, .438f, -.45f, .041f, .607f)
        val tail = Hull(4.44f, .059f, .086f, .162f, .244f)
        val rings = arrayOf(
            nose, Hull(-2.488f, .222f, -.232f, .014f, .219f), bow, bowTrim,
            Hull(-2.045f, .378f, -.409f, .022f, .475f),
            Hull(-1.68f, .431f, -.47f, .024f, .664f),
            Hull(-1.29f, .46f, -.492f, .026f, .752f),
            Hull(-1.05f, .469f, -.501f, .028f, .77f),
            Hull(-.667f, .47f, -.498f, .032f, .738f), rear, rearTrim,
            Hull(.22f, .383f, -.397f, .061f, .478f),
            Hull(.64f, .314f, -.316f, .083f, .379f),
            Hull(1.11f, .242f, -.212f, .099f, .306f),
            Hull(1.72f, .172f, -.107f, .118f, .254f),
            Hull(2.62f, .119f, -.009f, .14f, .244f),
            Hull(3.54f, .098f, .032f, .153f, .255f),
            Hull(4.14f, .085f, .056f, .158f, .262f), tail,
        )
        for (s in -1..1 step 2) {
            fun tip(section: Hull, end: Float) {
                val r = section.rim
                val flip = (s < 0) != (end < section.z)
                for (j in 0 until r.lastIndex) {
                    val a = r[if (flip) j + 1 else j]
                    val b = r[if (flip) j else j + 1]
                    triangle(0f, section.waist, end, s*a[0], a[1], a[2], s*b[0], b[1], b[2],
                        pearl[0], pearl[1], pearl[2])
                }
            }
            tip(nose, -2.65f)
            tip(tail, 4.58f)
            for (i in 0 until rings.lastIndex) {
                val a = rings[i]
                val b = rings[i + 1]
                val cabin = a.z >= bowTrim.z && b.z <= rear.z
                for (j in 0 until a.rim.lastIndex) {
                    val c = when {
                        j == 0 -> underside
                        j == 3 && a !== nose -> marine
                        j == 5 && a !== nose -> orange
                        j >= 7 && (a === bow || b === rearTrim) -> marine
                        cabin && j == 7 -> graphite
                        cabin && j >= 11 -> crown
                        cabin && j >= 8 -> glass
                        else -> pearl
                    }
                    val v = a.rim[j]
                    val w = b.rim[j + 1]
                    val u = if (s > 0) a.rim[j + 1] else b.rim[j]
                    val t = if (s > 0) b.rim[j] else a.rim[j + 1]
                    quad(s*v[0], v[1], v[2], s*u[0], u[1], u[2], s*w[0], w[1], w[2],
                        s*t[0], t[1], t[2], c[0], c[1], c[2], c.getOrNull(3) ?: 1f)
                }
            }
        }
    }

    /** Vnější řezy se stáčejí vzhůru, až poslední leží v rovině wingletu. */
    private class Foil(
        val x: Float, val y: Float, val front: Float, val rear: Float, val thickness: Float,
        val paint: FloatArray, val bend: Float = 0f,
    ) {
        fun point(side: Float, t: Float, h: Float, z: Float = front + (rear - front) * t): FloatArray {
            val d = thickness * h
            return floatArrayOf(side * (x - sin(bend) * d), y + cos(bend) * d, z)
        }

        fun outline(side: Float, brake: Boolean) = arrayOf(
            point(side, 0f, 0f), point(side, .031f, .59f), point(side, .157f, .93f),
            point(side, .294f, 1f),
            if (brake) point(side, 0f, 1f, -.025f) else point(side, .412f, 1f),
            if (brake) point(side, 0f, 1f, .075f) else point(side, .527f, 1f),
            point(side, .723f, .54f), point(side, .744f, .49f),
            point(side, 1f, .10f), point(side, 1f, -.12f),
            point(side, .39f, -.59f), point(side, .137f, -.62f), point(side, .027f, -.39f),
        )
    }

    private fun MeshBuilder.sail(side: Float) {
        val inner = Foil(1.5f, .160f, -.46f, .60f, .080f, pearl)
        val outer = Foil(3.9f, .244f, -.403f, .53f, .068f, pearl)
        val logo = Foil(4.44f, .263f, -.382f, .51f, .063f, pearl)
        val stripe = Foil(7.10f, .431f, -.220f, .402f, .043f, marine)
        val ribs = arrayOf(
            Foil(.22f, .096f, -.578f, .705f, .104f, pearl),
            Foil(.76f, .134f, -.516f, .646f, .09f, pearl),
            inner, outer, logo, stripe,
            Foil(7.47f, .46f, -.179f, .387f, .039f, ivory),
            Foil(7.63f, .474f, -.158f, .381f, .037f, orange),
            Foil(8.13f, .519f, -.091f, .36f, .030f, orange),
            Foil(8.47f, .564f, -.018f, .34f, .026f, orange, .19f),
            Foil(8.72f, .644f, .055f, .35f, .024f, orange, .53f),
            Foil(8.84f, .79f, .13f, .373f, .021f, orange, .98f),
            Foil(8.92f, .999f, .226f, .416f, .017f, orange, 1.31f),
            Foil(8.9938f, 1.186f, .371f, .5f, .010f, orange, 1.5707964f),
        )
        val sections = Array(ribs.size) {
            val rib = ribs[it]
            rib.outline(side, rib === inner || rib === outer)
        }
        fun face(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, paint: FloatArray) {
            val u = if (side > 0f) b else d
            val v = if (side > 0f) d else b
            quad(a[0], a[1], a[2], u[0], u[1], u[2], c[0], c[1], c[2], v[0], v[1], v[2],
                paint[0], paint[1], paint[2])
        }
        for (i in 0 until ribs.lastIndex) {
            val rib = ribs[i]
            val a = sections[i]
            val b = sections[i + 1]
            for (k in a.indices) {
                val j = (k + 1) % a.size
                if (rib === inner && k == 4) {
                    // Kryt brzdy lícuje s křídlem. V celé drážce platí y = .195 + .030 * |x|.
                    val edges = floatArrayOf(-.025f, -.013f, .063f, .075f)
                    for (e in 0..2) {
                        val z0 = edges[e]
                        val z1 = edges[e + 1]
                        face(inner.point(side, 0f, 1f, z0), inner.point(side, 0f, 1f, z1),
                            outer.point(side, 0f, 1f, z1), outer.point(side, 0f, 1f, z0),
                            if (e == 1) control else seal)
                    }
                    continue
                }
                if (rib === logo && k == 7) {
                    // Spára mezi klapkou a křidélkem je součástí plochy.
                    fun cut(t: Int) = FloatArray(3) { a[t][it] + .010f * (b[t][it] - a[t][it]) }
                    val lip = cut(k)
                    val edge = cut(j)
                    face(a[k], a[j], edge, lip, seal)
                    face(lip, edge, b[j], b[k], control)
                    continue
                }
                val paint = when {
                    k == 6 && rib.x < 8.13f -> seal
                    rib.paint !== pearl -> rib.paint
                    k == 7 -> control
                    k == 8 -> seal
                    k >= 9 -> underside
                    k == 0 -> ivory
                    else -> pearl
                }
                face(a[k], a[j], b[j], b[k], paint)
            }
        }

        for (i in intArrayOf(0, ribs.lastIndex)) {
            val shell = sections[i]
            val mid = ribs[i].point(side, .5f, 0f)
            val color = ribs[i].paint
            val flip = (side > 0f) == (i == 0)
            for (k in shell.indices) {
                val j = (k + 1) % shell.size
                val a = shell[if (flip) j else k]
                val b = shell[if (flip) k else j]
                triangle(mid[0], mid[1], mid[2], a[0], a[1], a[2], b[0], b[1], b[2],
                    color[0], color[1], color[2])
            }
        }
        emblem(side, logo, stripe)
    }

    /** Silueta plachtícího ptáka s oranžovým odleskem na rovném temeni křídla. */
    private fun MeshBuilder.emblem(side: Float, a: Foil, b: Foil) {
        fun point(x: Float, t: Float): FloatArray {
            val k = (x - a.x) / (b.x - a.x)
            val y = (a.y + a.thickness) * (1f - k) + (b.y + b.thickness) * k
            val front = a.front * (1f - k) + b.front * k
            val rear = a.rear * (1f - k) + b.rear * k
            return floatArrayOf(side * x, y + .004f, front + (rear - front) * t)
        }
        fun mark(p: FloatArray, q: FloatArray, t: FloatArray, color: FloatArray) {
            val up = (q[2] - p[2]) * (t[0] - p[0]) - (q[0] - p[0]) * (t[2] - p[2])
            val m = if (up > 0f) q else t
            val n = if (up > 0f) t else q
            triangle(p[0], p[1], p[2], m[0], m[1], m[2], n[0], n[1], n[2], color[0], color[1], color[2])
        }
        val beak = point(5.77f, .307f)
        val tail = point(5.77f, .405f)
        mark(beak, point(4.94f, .518f), tail, marine)
        mark(beak, tail, point(6.60f, .518f), marine)
        mark(point(5.12f, .33f), point(5.46f, .34f), point(4.72f, .473f), orange)
        mark(point(6.08f, .34f), point(6.42f, .33f), point(6.82f, .473f), orange)
    }

    private fun MeshBuilder.tail() {
        wing(1f,
            Rib(0f, .044f, 3.24f, 4.48f, .102f, pearl),
            Rib(0f, .31f, 3.57f, 4.621f, .086f, pearl),
            Rib(0f, .79f, 3.779f, 4.692f, .064f, pearl),
            Rib(0f, 1.004f, 3.857f, 4.716f, .058f, marine),
            Rib(0f, 1.126f, 3.90f, 4.733f, .054f, ivory),
            Rib(0f, 1.175f, 3.92f, 4.737f, .053f, orange),
            Rib(0f, 1.46f, 4.017f, 4.725f, .044f, orange))
        for (s in -1..1 step 2) {
            wing(s.toFloat(),
                Rib(0f, 1.423f, 3.848f, 4.75f, .059f, pearl),
                Rib(.81f, 1.427f, 3.948f, 4.715f, .041f, pearl),
                Rib(1.072f, 1.432f, 3.99f, 4.69f, .038f, marine),
                Rib(1.174f, 1.435f, 4.01f, 4.67f, .035f, ivory),
                Rib(1.227f, 1.437f, 4.023f, 4.66f, .034f, orange),
                Rib(1.46f, 1.451f, 4.13f, 4.58f, .029f, orange),
                Rib(1.555f, 1.479f, 4.25f, 4.50f, .021f, orange))
        }
    }

    private fun MeshBuilder.gear() {
        // Vystouplá část podvozkové šachty a vidlice po stranách hlavního kola.
        loftZ(arrayOf(
            floatArrayOf(-.414f, .095f, .054f, -.42f),
            floatArrayOf(-.206f, .143f, .093f, -.459f),
            floatArrayOf(.203f, .14f, .101f, -.43f),
            floatArrayOf(.412f, .082f, .048f, -.35f)
        ), 8) { _, _ -> graphite }
        wheel(0f, -.016f, -.78f, -.322f, .215f, .078f)
        for (s in -1..1 step 2) {
            val x = s * .092f
            box(x-.012f, -.583f, -.054f, x+.012f, -.397f, .042f, steel[0], steel[1], steel[2], steel[3])
        }
        wheel(0f, 4.186f, -.213f, .13f, .108f, .045f)
    }
}
