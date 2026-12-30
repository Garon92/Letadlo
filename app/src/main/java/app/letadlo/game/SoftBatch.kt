package app.letadlo.game

import kotlin.math.max
import kotlin.math.sqrt

/**
 * Měkké průhledné částice: chuchvalce kouře a ohně natočené ke kameře a pruhy (stopy střel,
 * kondenzace). Indexy se nakonec seřadí odzadu dopředu, aby se průhledné vrstvy správně
 * překrývaly. Vše se pak kreslí jedním voláním.
 *
 * Polohy jsou vůči kameře (malá čísla – daleko od letiště by se kouř jinak třásl). Vrchol má
 * obvyklé rozložení sítě (viz [MeshBuilder]), jen místo normály nese (u, v, druh + náhodné
 * číslo): tvar, okraj i barvu ohně z nich dopočítá shader.
 */
class SoftBatch(private val capacity: Int = 4000) {

    companion object {
        /** Kouř nasvícený sluncem; barva je barva kouře. */
        const val SMOKE = 0
        /** Oheň: r = žár 1..0, g = světlost kouře, který z něj po vychladnutí zbude. */
        const val FIRE = 1
        /** Pruh kouře: u napříč, v podél. */
        const val STREAK = 2
        /** Svítící pruh (jiskry, plamen rakety). */
        const val SPARK = 3
        /** Záře, která se k obrazu jen přičítá. */
        const val GLOW = 4
        /** Pěna na vodě, podélná souřadnice sleduje uraženou dráhu. */
        const val FOAM = 5
        /** Sněhová vločka s měkkým okrajem a rozostřením těsně před kamerou. */
        const val SNOW = 6

        private const val FLOATS = 4 * MeshBuilder.STRIDE
    }

    var vertices = FloatArray(256 * FLOATS); private set
    val indices = IntArray(capacity * 6)
    private val order = LongArray(capacity)
    var count = 0; private set
    val vertexCount: Int get() = count * 4
    val indexCount: Int get() = count * 6

    private var cx = 0f
    private var cy = 0f
    private var cz = 0f
    private var pixel = 0f
    private var frustum: FloatArray? = null
    private var used = 0
    /** Kolik plochy obrazovky smí velké částice dohromady překrýt (šetří slabé telefony). */
    private var budget = 0f

    /**
     * Začne nový snímek; částice se natáčejí k bodu kamery. [pixel] je úhlová velikost bodu
     * obrazovky (tenčí pruhy by blikaly), [budget] povolené překrytí v (velikost / vzdálenost)².
     * [frustum] jsou čtyři normalizované boční roviny perspektivního pohledu.
     */
    fun begin(
        camX: Float, camY: Float, camZ: Float, pixel: Float = 0.001f, budget: Float = 6f,
        frustum: FloatArray? = null,
    ) {
        cx = camX; cy = camY; cz = camZ
        this.pixel = pixel
        this.budget = budget
        this.frustum = frustum
        used = 0
        count = 0
    }

    /** I skrytý úsek spotřebuje původní místo v limitu, aby se nezměnil výběr dalších částic. */
    private fun slot(dist2: Float, hidden: Boolean = false): Int {
        if (used >= capacity) return -1
        used++
        if (hidden) return -1
        val o = count * FLOATS
        if (o + FLOATS > vertices.size) vertices = vertices.copyOf(minOf(vertices.size * 2, capacity * FLOATS))
        // kladná čísla float se řadí stejně jako jejich bity
        order[count] = (dist2.toRawBits().toLong() shl 32) or count.toLong()
        count++
        return o
    }

    private fun vertex(o: Int, x: Float, y: Float, z: Float, u: Float, v: Float, kind: Float, r: Float, g: Float, b: Float, a: Float) {
        val m = vertices
        m[o] = x; m[o + 1] = y; m[o + 2] = z
        m[o + 3] = u; m[o + 4] = v; m[o + 5] = kind
        m[o + 6] = r; m[o + 7] = g; m[o + 8] = b; m[o + 9] = a
    }

    /**
     * Chuchvalec o poloměru [size]. [seed] (0..1) mu dá vlastní tvar. Těsně u kamery
     * zprůhlední – jinak by zakryl celou obrazovku a zbytečně zdržoval kreslení.
     */
    fun puff(x: Float, y: Float, z: Float, size: Float, kind: Int, seed: Float, r: Float, g: Float, b: Float, a: Float) {
        if (size <= 0f) return
        val px = x - cx
        val py = y - cy
        val pz = z - cz
        val h = sqrt(px * px + pz * pz)
        val d = sqrt(h * h + py * py)
        val alpha = a * World.smoothstep(size * 0.35f, size * 1.5f, d)
        if (alpha < 0.004f) return
        val cover = size * size / (d * d)
        if (cover > 0.004f) {
            if (cover > budget) return
            budget -= cover
        }
        val o = slot(d * d)
        if (o < 0) return
        // vodorovná osa kolmo na směr od kamery, svislá míří co nejvíc nahoru (kouř se nenaklání s letadlem)
        val rx = if (h > 1e-3f) -pz / h else 1f
        val rz = if (h > 1e-3f) px / h else 0f
        val ux = -py * rz / d
        val uy = (px * rz - pz * rx) / d
        val uz = py * rx / d
        val k = kind + 0.1f + 0.8f * seed
        for (i in 0 until 4) {
            val u = if (i == 0 || i == 3) -1f else 1f
            val v = if (i < 2) -1f else 1f
            vertex(
                o + i * MeshBuilder.STRIDE,
                px + (rx * u + ux * v) * size, py + uy * v * size, pz + (rz * u + uz * v) * size,
                u, v, k, r, g, b, alpha,
            )
        }
    }

    private val edge = FloatArray(6)

    /** Vyřadit jen úsek, jehož oba konce jsou i s šířkou vně téže boční roviny. */
    private fun outside(
        ax: Float, ay: Float, az: Float, ra: Float,
        bx: Float, by: Float, bz: Float, rb: Float,
    ): Boolean {
        val p = frustum ?: return false
        // Vrcholy jsou vztažené ke kameře, všechny roviny tedy procházejí počátkem.
        for (i in 0 until 16 step 4) {
            val x = p[i]
            val y = p[i + 1]
            val z = p[i + 2]
            if (x * ax + y * ay + z * az < -ra && x * bx + y * by + z * bz < -rb) return true
        }
        return false
    }

    /** Jednotkový vektor kolmý na směr stopy (dx, dy, dz) i na pohled k bodu; false, když se kouká přesně podél ní. */
    private fun across(dx: Float, dy: Float, dz: Float, px: Float, py: Float, pz: Float, o: Int): Boolean {
        val nx = dy * pz - dz * py
        val ny = dz * px - dx * pz
        val nz = dx * py - dy * px
        val l = sqrt(nx * nx + ny * ny + nz * nz)
        if (l < 1e-4f) return false
        edge[o] = nx / l; edge[o + 1] = ny / l; edge[o + 2] = nz / l
        return true
    }

    /**
     * Pruh mezi dvěma body natočený ke kameře. [w0], [w1] = poloviční šířky, [v0], [v1] =
     * poloha podél stopy (kresba kouře v sousedních dílech navazuje). [bend] = směr celé stopy
     * v prvním a druhém bodě: když ho sousední díly mají ve společném bodě stejný, sdílejí i hranu
     * a v zatáčce mezi nimi nevznikne klínová mezera.
     */
    fun streak(
        x0: Float, y0: Float, z0: Float, w0: Float, a0: Float, v0: Float,
        x1: Float, y1: Float, z1: Float, w1: Float, a1: Float, v1: Float,
        r: Float, g: Float, b: Float, kind: Int = STREAK, bend: FloatArray? = null,
    ) {
        if (a0 < 0.004f && a1 < 0.004f) return
        val ax = x0 - cx
        val ay = y0 - cy
        val az = z0 - cz
        val bx = x1 - cx
        val by = y1 - cy
        val bz = z1 - cz
        val mx = (ax + bx) * 0.5f
        val my = (ay + by) * 0.5f
        val mz = (az + bz) * 0.5f
        val sx = bx - ax
        val sy = by - ay
        val sz = bz - az
        val e = edge
        if (kind == FOAM) {
            // Stopa leží na hladině i při pohledu z boku.
            if (!across(sx, 0f, sz, 0f, 1f, 0f, 0)) return
            for (i in 0..2) e[i + 3] = e[i]
        } else {
            val near = if (bend != null) across(bend[0], bend[1], bend[2], ax, ay, az, 0) else across(sx, sy, sz, ax, ay, az, 0)
            val far = if (bend != null) across(bend[3], bend[4], bend[5], bx, by, bz, 3) else across(sx, sy, sz, bx, by, bz, 3)
            if (!near && !far) return
            if (!near) for (i in 0..2) e[i] = e[i + 3]
            if (!far) for (i in 0..2) e[i + 3] = e[i]
        }
        // stopa prochází kolem osy pohledu: druhou hranu otočit, ať se pruh nepřekříží
        if (e[0] * e[3] + e[1] * e[4] + e[2] * e[5] < 0f) for (i in 3..5) e[i] = -e[i]
        val d0 = sqrt(ax * ax + ay * ay + az * az)
        val d1 = sqrt(bx * bx + by * by + bz * bz)
        // v dálce aspoň kolem jednoho bodu obrazovky, o to průhlednější; u kamery se rozplyne
        val wide0 = max(w0, d0 * pixel)
        val wide1 = max(w1, d1 * pixel)
        val alpha0 = a0 * sqrt(w0 / wide0) * if (kind == FOAM) 1f else World.smoothstep(w0 * 0.6f + 0.5f, w0 * 4f + 6f, d0)
        val alpha1 = a1 * sqrt(w1 / wide1) * if (kind == FOAM) 1f else World.smoothstep(w1 * 0.6f + 0.5f, w1 * 4f + 6f, d1)
        if (alpha0 < 0.004f && alpha1 < 0.004f) return
        // Ponechat stejný test šířky a průhlednosti i vně záběru, včetně pěny a vzdálených stop.
        val hidden = outside(
            ax, ay, az, wide0 + .001f + d0 * 1e-6f,
            bx, by, bz, wide1 + .001f + d1 * 1e-6f,
        )
        val o = slot(mx * mx + my * my + mz * mz, hidden)
        if (o < 0) return
        val k = kind + 0.5f
        val s = MeshBuilder.STRIDE
        vertex(o, ax - e[0] * wide0, ay - e[1] * wide0, az - e[2] * wide0, -1f, v0, k, r, g, b, alpha0)
        vertex(o + s, ax + e[0] * wide0, ay + e[1] * wide0, az + e[2] * wide0, 1f, v0, k, r, g, b, alpha0)
        vertex(o + 2 * s, bx + e[3] * wide1, by + e[4] * wide1, bz + e[5] * wide1, 1f, v1, k, r, g, b, alpha1)
        vertex(o + 3 * s, bx - e[3] * wide1, by - e[4] * wide1, bz - e[5] * wide1, -1f, v1, k, r, g, b, alpha1)
    }

    /** Seřadí čtverce od nejvzdálenějšího a sestaví indexy. */
    fun finish() {
        java.util.Arrays.sort(order, 0, count)
        var i = 0
        for (k in count - 1 downTo 0) {
            val v = (order[k] and 0xffffffffL).toInt() * 4
            indices[i++] = v; indices[i++] = v + 1; indices[i++] = v + 2
            indices[i++] = v; indices[i++] = v + 2; indices[i++] = v + 3
        }
    }
}
