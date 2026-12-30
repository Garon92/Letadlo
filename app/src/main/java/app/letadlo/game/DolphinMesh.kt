package app.letadlo.game

import kotlin.math.sqrt

/** Delfín skákavý, 3,86 m od špičky zobáku po konce ocasní ploutve. Hlava míří do −Z. */
internal object DolphinMesh {
    private val back = floatArrayOf(.105f, .185f, .265f)
    private val blue = floatArrayOf(.185f, .31f, .40f)
    private val flank = floatArrayOf(.40f, .535f, .60f)
    private val pearl = floatArrayOf(.775f, .85f, .86f)
    private val belly = floatArrayOf(.94f, .955f, .91f)
    private val eye = floatArrayOf(.01f, .018f, .027f)
    private val dx = floatArrayOf(1f, .7071f, 0f, -.7071f, -1f, -.7071f, 0f, .7071f)
    private val dy = floatArrayOf(0f, .7071f, 1f, .7071f, 0f, -.7071f, -1f, -.7071f)

    /** Připravit před letem pro ohyby −1 (ocas dole), 0 a +1 (nahoře). */
    fun build(bend: Float = 0f): MeshData {
        val mb = MeshBuilder(137, 708)
        val flex = bend.coerceIn(-1f, 1f)
        fun point(x: Float, y: Float, z: Float, paint: FloatArray): Int {
            // Pružný ohyb od hřbetní ploutve. Při záběru se vodorovný průmět ocasu zkrátí.
            val t = ((z - .32f) / 1.62f).coerceAtLeast(0f)
            val k = flex * t
            return mb.vertex(x, y + .39f * k * t, z - .061f * k * k * t,
                0f, 0f, 0f, paint[0], paint[1], paint[2])
        }

        // Spoj dvou řezů nebo vějíř k jedinému koncovému bodu.
        fun join(a: Int, b: Int, n: Int, tip: Boolean = false, flip: Boolean = false) {
            for (i in 0 until n) {
                val j = (i + 1) % n
                val u = if (flip) j else i
                val v = if (flip) i else j
                mb.tri(a + u, a + v, if (tip) b else b + u)
                if (!tip) mb.tri(a + v, b + v, b + u)
            }
        }

        // Zobák, kulaté čelo, široká hruď a svisle zploštělý přechod do ocasu.
        var last = -1
        fun ring(z: Float, y: Float, rx: Float, ry: Float) {
            val first = mb.vertexCount
            for (i in dx.indices) {
                val paint = when (i) {
                    2 -> back
                    1, 3 -> blue
                    5, 7 -> if (z > 1f) flank else pearl
                    6 -> if (z > 1f) pearl else belly
                    else -> if (z < -1.5f || z > .8f) blue else flank
                }
                point(dx[i] * rx, y + dy[i] * ry, z, paint)
            }
            if (last >= 0) join(last, first, 8)
            last = first
        }
        ring(-1.86f, -.112f, .066f, .049f)
        join(last, point(0f, -.114f, -1.92f, flank), 8, tip = true, flip = true)
        ring(-1.53f, -.111f, .127f, .081f)
        ring(-1.466f, -.049f, .177f, .165f)
        ring(-1.266f, .019f, .263f, .268f)
        ring(-.942f, .033f, .313f, .344f)
        ring(-.33f, .045f, .35f, .382f)
        ring(.24f, .036f, .32f, .348f)
        ring(.835f, -.015f, .20f, .243f)
        ring(1.285f, -.070f, .099f, .161f)
        ring(1.573f, -.123f, .054f, .082f)
        join(last, point(0f, -.14f, 1.69f, blue), 8, tip = true)

        // Ploutve mají čočkovitý profil. Kořeny jsou zanořené do těla.
        fun rib(x: Float, y: Float, front: Float, rear: Float, thickness: Float, upright: Boolean = false): Int {
            val z = front + (rear - front) * .38f
            val u = if (upright) -thickness else 0f
            val v = if (upright) 0f else thickness
            val first = point(x, y, front, back)
            point(x + u, y + v, z, blue)
            point(x, y, rear, back)
            point(x - u, y - v, z, if (upright) blue else flank)
            return first
        }
        val root = rib(0f, .20f, -.31f, .56f, .075f, upright = true)
        val fin = rib(0f, .49f, -.096f, .345f, .052f, upright = true)
        val hook = rib(0f, .65f, .071f, .257f, .023f, upright = true)
        join(root, fin, 4)
        join(fin, hook, 4)
        join(hook, point(0f, .754f, .348f, back), 4, tip = true)

        val tail = rib(0f, -.123f, 1.38f, 1.729f, .058f)
        for (side in -1..1 step 2) {
            val left = side < 0
            val base = rib(side * .174f, -.153f, -1.03f, -.535f, .063f)
            val arm = rib(side * .435f, -.294f, -.776f, -.485f, .04f)
            join(base, arm, 4, flip = left)
            join(arm, point(side * .637f, -.411f, -.185f, back), 4, tip = true, flip = left)
            val fluke = rib(side * .266f, -.128f, 1.516f, 1.795f, .047f)
            join(tail, fluke, 4, flip = left)
            join(fluke, point(side * .55f, -.168f, 1.94f, back), 4, tip = true, flip = left)

            val rim = point(side * .254f, -.022f, -1.173f, eye)
            point(side * .272f, .005f, -1.125f, eye)
            point(side * .271f, -.025f, -1.07f, eye)
            point(side * .25f, -.048f, -1.125f, eye)
            join(rim, point(side * .281f, -.022f, -1.124f, eye), 4, tip = true, flip = left)
        }
        return mb.build().also { smooth(it) }
    }

    /** Vyhlazení podle ploch trojúhelníků až po ohnutí. Boky se na slunci lesknou souvisle. */
    private fun smooth(mesh: MeshData) {
        val p = mesh.vertices
        val stride = MeshBuilder.STRIDE
        val idx = mesh.indices
        for (i in 0 until mesh.indexCount step 3) {
            val a = idx[i] * stride
            val b = idx[i + 1] * stride
            val c = idx[i + 2] * stride
            val ux = p[b] - p[a]; val uy = p[b + 1] - p[a + 1]; val uz = p[b + 2] - p[a + 2]
            val vx = p[c] - p[a]; val vy = p[c + 1] - p[a + 1]; val vz = p[c + 2] - p[a + 2]
            for (j in i..i + 2) {
                val n = idx[j] * stride + 3
                p[n] += uy * vz - uz * vy
                p[n + 1] += uz * vx - ux * vz
                p[n + 2] += ux * vy - uy * vx
            }
        }
        for (i in 0 until mesh.vertexCount) {
            val n = i * stride + 3
            val x = p[n]; val y = p[n + 1]; val z = p[n + 2]
            val k = 1f / sqrt(x * x + y * y + z * z)
            p[n] = x * k; p[n + 1] = y * k; p[n + 2] = z * k
        }
    }
}
