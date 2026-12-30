package app.letadlo.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Skalní oblouk nad dnem kaňonu. Klene se napříč (směr [ux], [uz]) a dá se pod ním proletět. */
class Arch(
    val x: Float, val z: Float,
    /** Výška dna pod vrcholem. */
    val ground: Float,
    val ux: Float, val uz: Float,
    /** Polovina šířky a výška otvoru. */
    val halfSpan: Float, val rise: Float,
    /** Šířka nohy, síla kamene nad otvorem a polovina tloušťky ve směru průletu. */
    val leg: Float, val crown: Float, val depth: Float,
) {
    val top: Float get() = ground + rise + crown

    /** Vzdálenost od osy kaňonu. */
    fun across(px: Float, pz: Float): Float = (px - x) * ux + (pz - z) * uz

    /** Vzdálenost od roviny oblouku ve směru průletu. */
    fun along(px: Float, pz: Float): Float = (pz - z) * ux - (px - x) * uz

    /**
     * Hrbolatý povrch. Oblouk tvoří [SEGMENTS] + 1 průřezů od jedné paty k druhé, každý má čtyři hrany
     * (vnitřní vpředu a vzadu, vnější vpředu a vzadu) a u každé je zvětšení proti hladké elipse
     * a vzdálenost od roviny oblouku. Kreslí se i naráží podle stejných čísel.
     */
    private val surface = FloatArray((SEGMENTS + 1) * 8).also { s ->
        val key = Noise.hash(x.toInt(), z.toInt(), 203)
        for (i in 0..SEGMENTS) for (corner in 0..3) {
            val j = Noise.hash01(i, corner, key)
            s[i * 8 + corner * 2] = if (corner >= 2) 0.97f + 0.15f * j else 1f + 0.06f * j
            s[i * 8 + corner * 2 + 1] = depth * (0.88f + 0.3f * Noise.hash01(i, corner + 4, key)) *
                (1.35f - 0.35f * sin((PI * i / SEGMENTS).toFloat()))
        }
    }

    fun grow(i: Int, corner: Int): Float = surface[i * 8 + corner * 2]
    fun halfDepth(i: Int, corner: Int): Float = surface[i * 8 + corner * 2 + 1]

    /** Dotýká se koule kamene? */
    fun hit(px: Float, py: Float, pz: Float, r: Float): Boolean {
        val v = along(px, pz)
        if (abs(v) > depth * 1.6f + r) return false
        val u = across(px, pz)
        val h = max(0f, py - ground)
        if (!within(u, h, (halfSpan + leg) * 1.12f + r, (rise + crown) * 1.12f + r)) return false
        // mezi kterými dvěma průřezy koule leží; vnitřní a vnější elipsa mají jiný poměr os, a tak i jiný úhel
        val ti = atan2(h / rise, u / halfSpan) / PI.toFloat() * SEGMENTS
        val to = atan2(h / (rise + crown), u / (halfSpan + leg)) / PI.toFloat() * SEGMENTS
        fun mix(corner: Int, o: Int): Float {
            val t = if (corner >= 2) to else ti
            val i = min(t.toInt(), SEGMENTS - 1)
            return World.lerp(surface[i * 8 + corner * 2 + o], surface[(i + 1) * 8 + corner * 2 + o], t - i)
        }
        // kde mezi zadním a předním čelem
        val front = (mix(0, 1) + mix(2, 1)) * 0.5f
        val back = (mix(1, 1) + mix(3, 1)) * 0.5f
        val s = ((v + back) / (front + back)).coerceIn(0f, 1f)
        val inner = World.lerp(mix(1, 0), mix(0, 0), s)
        val outer = World.lerp(mix(3, 0), mix(2, 0), s)
        if (!within(u, h, (halfSpan + leg) * outer + r, (rise + crown) * outer + r)) return false
        val a = halfSpan * inner - r
        val b = rise * inner - r
        if (a > 0f && b > 0f && within(u, h, a, b)) return false
        // jak silný je kámen v tomhle místě mezi vnitřní a vnější hranou
        val below = sqrt((u / halfSpan) * (u / halfSpan) + (h / rise) * (h / rise)) / inner - 1f
        val above = 1f - sqrt((u / (halfSpan + leg)) * (u / (halfSpan + leg)) + (h / (rise + crown)) * (h / (rise + crown))) / outer
        val q = if (below <= 0f) 0f else if (above <= 0f) 1f else below / (below + above)
        return abs(v) <= r + if (v >= 0f) World.lerp(mix(0, 1), mix(2, 1), q) else World.lerp(mix(1, 1), mix(3, 1), q)
    }

    /** Leží bod v otvoru (nezáleží na tom, jak daleko před obloukem)? */
    fun inOpening(px: Float, py: Float, pz: Float): Boolean =
        within(abs(across(px, pz)), max(0f, py - ground), halfSpan, rise)

    private fun within(u: Float, h: Float, a: Float, b: Float): Boolean = (u / a) * (u / a) + (h / b) * (h / b) < 1f

    companion object {
        const val SEGMENTS = 18
    }
}

/** Mapa Kaňony: náhorní plošina se stolovými horami, kterou rozřezala řeka a síť bočních kaňonů. */
internal object Canyon {
    /** Letiště leží na dně nejširšího místa hlavního kaňonu. */
    const val AIRPORT = 44f
    /** Nad touto hladinou je plošina volná až na nejvyšší stolové hory. */
    const val PLATEAU = 620f
    /** Nad touto hladinou už nepřekáží nic. */
    const val CLEAR = 840f

    private const val SIDE = 3300f
    private const val ARCH_SPACING = 2100f

    /** Osa hlavního kaňonu. U letiště a pod přiblížením je rovná, jinak zatáčí s poloměrem přes 1,3 km. */
    fun axis(z: Float): Float {
        val k = if (z < 0f) World.smoothstep(2600f, 6600f, -z) else World.smoothstep(8800f, 13400f, z)
        return if (k == 0f) 0f else k * (620f * sin(z / 1330f + 0.7f) + 95f * sin(z / 640f + 2.4f))
    }

    /** 1 = široká kotlina s letištěm a přiblížením, 0 = běžně široký kaňon. */
    private fun basin(z: Float): Float =
        1f - if (z < 0f) World.smoothstep(1900f, 4300f, -z) else World.smoothstep(7600f, 10800f, z)

    fun river(z: Float): Float = river(z, axis(z), basin(z))

    private fun river(z: Float, centre: Float, basin: Float): Float =
        centre + World.lerp(95f * sin(z / 410f + 1f), 690f, basin)

    private val stepX = floatArrayOf(0f, 0.17f, 0.30f, 0.47f, 0.60f, 0.77f, 0.86f, 1f)
    private val stepY = floatArrayOf(0f, 0.10f, 0.36f, 0.43f, 0.69f, 0.75f, 0.96f, 1f)

    /** Profil stěny (0 = dno, 1 = horní hrana): suťový svah, tři srázy a mezi nimi lavice. */
    private fun terrace(t: Float): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        var i = 1
        while (t > stepX[i]) i++
        return World.lerp(stepY[i - 1], stepY[i], (t - stepX[i - 1]) / (stepX[i] - stepX[i - 1]))
    }

    /** Boční kaňony vedou tam, kde je tahle funkce nulová. */
    private fun crack(x: Float, z: Float): Float =
        Noise.noise(x / SIDE + 3.7f, z / SIDE + 1.9f, 179) + 0.16f * Noise.noise(x / 900f, z / 900f, 181)

    fun height(x: Float, z: Float): Float = height(x, z, axis(z))

    internal fun height(x: Float, z: Float, centre: Float): Float {
        val fromAxis = abs(x - centre)
        val wideness = basin(z)
        val rough = Noise.fbm(x / 420f, z / 420f, 2, 151)
        val wide = Noise.fbm(x / 1500f, z / 1500f, 2, 157)
        val bed = World.lerp(17f + 8f * Noise.fbm(x / 700f, z / 700f, 2, 173), AIRPORT - 3f, wideness)
        val wall = (fromAxis - World.lerp(255f + 75f * wide, 900f, wideness) + rough * 75f) / 300f
        var h = bed
        if (wall > 0f) {
            val mesa = terrace((Noise.fbm(x / 2300f, z / 2300f, 2, 167) - 0.15f) / 0.17f)
            val rim = 505f + 95f * Noise.fbm(x / 3800f, z / 3800f, 3, 163) + mesa * (165f + 70f * wide)
            h = World.lerp(bed, rim, terrace(wall))
            val side = (abs(crack(x, z)) * SIDE / 1.45f - (92f + 85f * wide) + rough * 42f) / 270f
            if (side < 1f) {
                // dno bočních kaňonů stoupá směrem od řeky
                val dry = 30f + 130f * World.smoothstep(400f, 4200f, fromAxis) + 14f * Noise.fbm(x / 600f, z / 600f, 2, 191)
                h = min(h, World.lerp(dry, rim, terrace(side)))
            }
        }
        val r = abs(x - river(z, centre, wideness))
        return if (r < 74f) World.lerp(-7f, h, World.smoothstep(26f, 74f, r))
        else CanyonPillars.height(x, z, fromAxis, r, rough, h)
    }

    /** Pás zeleně podél řeky. */
    fun riverside(x: Float, z: Float): Float = World.smoothstep(170f, 85f, abs(x - river(z)))

    fun ground(x: Float, z: Float, h: Float, ny: Float, v: Float, out: FloatArray, o: Int) {
        // prach a písek, na plošině s nádechem suché trávy
        val dry = 0.45f * World.smoothstep(300f, 430f, h) * (0.5f + v * 0.5f)
        var r = World.lerp(World.lerp(0.74f, 0.86f, v), 0.62f, dry)
        var g = World.lerp(World.lerp(0.49f, 0.63f, v), 0.53f, dry)
        var b = World.lerp(World.lerp(0.31f, 0.42f, v), 0.31f, dry)
        val cliff = World.smoothstep(0.86f, 0.66f, ny)
        r = World.lerp(r, 0.68f, cliff)
        g = World.lerp(g, 0.37f, cliff)
        b = World.lerp(b, 0.23f, cliff)
        val green = if (h < 70f) riverside(x, z) * (0.55f + 0.35f * v) * (1f - cliff) else 0f
        out[o] = World.lerp(r, 0.38f, green)
        out[o + 1] = World.lerp(g, 0.50f, green)
        out[o + 2] = World.lerp(b, 0.24f, green)
        out[o + 3] = 1f
    }

    /** Co roste a leží mimo zelený pás: dole kaktusy, na plošině jalovce, všude keříky a balvany. */
    fun plant(h: Float, r: Float): PropKind = when {
        h < 300f -> if (r < 0.26f) PropKind.CACTUS else if (r < 0.78f) PropKind.SAGE else PropKind.SANDSTONE
        else -> if (r < 0.08f) PropKind.CACTUS else if (r < 0.62f) PropKind.SAGE else if (r < 0.86f) PropKind.CONIFER else PropKind.SANDSTONE
    }

    // ------------------------------------------------------------------ skalní oblouky

    private fun archZ(k: Int) = (k + 0.2f + 0.6f * Noise.hash01(k, 0, 197)) * ARCH_SPACING

    fun riverArch(k: Int): Arch {
        val z = archZ(k)
        val slope = (axis(z + 20f) - axis(z - 20f)) / 40f
        val l = sqrt(1f + slope * slope)
        return Arch(
            river(z), z, 0f, 1f / l, -slope / l,
            72f + 26f * Noise.hash01(k, 1, 197), 92f + 34f * Noise.hash01(k, 2, 197),
            leg = 30f, crown = 22f + 8f * Noise.hash01(k, 3, 197), depth = 14f + 5f * Noise.hash01(k, 4, 197),
        )
    }

    /** Oblouky, jejichž střed leží v chunku. */
    fun arches(cx: Int, cz: Int): List<Arch> {
        val x0 = cx * World.CHUNK
        val z0 = cz * World.CHUNK
        val out = ArrayList<Arch>(0)
        // velké nad řekou, zhruba každé dva kilometry; kotlina s letištěm zůstává volná
        for (k in floor(z0 / ARCH_SPACING).toInt() - 1..floor((z0 + World.CHUNK) / ARCH_SPACING).toInt()) {
            val z = archZ(k)
            if (z < z0 || z >= z0 + World.CHUNK || z > -4900f && z < 12200f) continue
            val x = river(z)
            if (x >= x0 && x < x0 + World.CHUNK) out.add(riverArch(k))
        }
        if (Noise.hash01(cx, cz, 198) < 0.3f) sideArch(cx, cz)?.let { out.add(it) }
        return out
    }

    /** Menší oblouk v bočním kaňonu: od středu chunku se po spádu dojde na jeho dno. */
    private fun sideArch(cx: Int, cz: Int): Arch? {
        var x = (cx + 0.5f) * World.CHUNK
        var z = (cz + 0.5f) * World.CHUNK
        var ux = 1f
        var uz = 0f
        for (i in 0 until 5) {
            val gx = (crack(x + 12f, z) - crack(x - 12f, z)) / 24f
            val gz = (crack(x, z + 12f) - crack(x, z - 12f)) / 24f
            val g2 = gx * gx + gz * gz
            if (g2 < 1.5e-8f) return null
            val n = crack(x, z)
            x -= n * gx / g2
            z -= n * gz / g2
            val g = sqrt(g2)
            ux = gx / g
            uz = gz / g
        }
        if (World.chunkOf(x) != cx || World.chunkOf(z) != cz || abs(crack(x, z)) > 0.01f) return null
        if (abs(x - axis(z)) < 1000f || basin(z) > 0f && abs(x) < 1500f) return null
        val y = height(x, z)
        val a = Arch(
            x, z, y, ux, uz, 40f + 14f * Noise.hash01(cx, cz, 199), 54f + 20f * Noise.hash01(cx, cz, 200),
            leg = 17f, crown = 13f + 5f * Noise.hash01(cx, cz, 201), depth = 9f + 3f * Noise.hash01(cx, cz, 202),
        )
        // otvor musí být volný a oblouk opravdu mezi stěnami
        for (s in -1..1 step 2) {
            val w = a.halfSpan * 0.85f * s
            if (abs(height(x + ux * w, z + uz * w) - y) > a.rise * 0.3f) return null
            if (height(x + ux * 480f * s, z + uz * 480f * s) < a.top + 40f) return null
        }
        return a
    }

    /** Kámen oblouku. Průhlednost [ROCK] říká shaderu, aby na něm nechal vrstvy jako na stěnách kaňonu. */
    fun addArch(mb: MeshBuilder, a: Arch) {
        val n = Arch.SEGMENTS
        // prstence po obvodu: vnitřní a vnější hrana vpředu a vzadu, nohy sahají pod zem
        val ring = Array(n + 3) { k ->
            val i = (k - 1).coerceIn(0, n)
            val t = (PI * i / n).toFloat()
            val c = cos(t)
            val s = sin(t)
            val sink = if (k == 0 || k == n + 2) 28f else 0f
            FloatArray(12).also { p ->
                for (corner in 0..3) {
                    val outer = corner >= 2
                    val front = corner % 2 == 0
                    val grow = a.grow(i, corner)
                    val u = c * grow * if (outer) a.halfSpan + a.leg else a.halfSpan
                    val y = a.ground - sink + s * grow * if (outer) a.rise + a.crown else a.rise
                    val w = if (front) a.halfDepth(i, corner) else -a.halfDepth(i, corner)
                    p[corner * 3] = a.x + u * a.ux - w * a.uz
                    p[corner * 3 + 1] = y
                    p[corner * 3 + 2] = a.z + u * a.uz + w * a.ux
                }
            }
        }
        for (k in 0 until ring.size - 1) {
            val p = ring[k]
            val q = ring[k + 1]
            face(mb, p, q, 0, 1) // spodek
            face(mb, p, q, 3, 2) // hřbet
            face(mb, p, q, 2, 0) // čela
            face(mb, p, q, 1, 3)
        }
    }

    private fun face(mb: MeshBuilder, p: FloatArray, q: FloatArray, a: Int, b: Int) {
        val i = a * 3
        val j = b * 3
        mb.triangle(p[i], p[i + 1], p[i + 2], q[i], q[i + 1], q[i + 2], q[j], q[j + 1], q[j + 2], 0.70f, 0.40f, 0.26f, ROCK)
        mb.triangle(p[i], p[i + 1], p[i + 2], q[j], q[j + 1], q[j + 2], p[j], p[j + 1], p[j + 2], 0.70f, 0.40f, 0.26f, ROCK)
    }

    const val ROCK = 0.94f
}
