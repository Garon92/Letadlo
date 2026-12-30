package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Patří hráči, nikoli sdílenému modelu letadel na stojánce. */
internal class AirlinerPose {
    var flaps = 0f
        private set
    var spoilers = 0f
        private set

    private fun flapTarget(f: FlightModel, corridor: Boolean): Float = when {
        f.phase == FlightPhase.ROLLING && f.brake && f.speed > 5f -> flaps
        f.phase == FlightPhase.AIRBORNE && (f.landingFlaps || corridor) ->
            1f - .46f * World.smoothstep(42f, 95f, f.altitudeAgl)
        else -> 0f
    }

    fun reset(f: FlightModel) {
        flaps = flapTarget(f, false)
        spoilers = 0f
    }

    /** Jednou za simulační snímek, až po aktualizaci brzd. */
    fun update(f: FlightModel, dt: Float, corridor: Boolean = false) {
        val brake = f.phase == FlightPhase.ROLLING && f.brake && f.speed > 9f
        val target = if (brake) 1f else 0f
        flaps += (flapTarget(f, corridor) - flaps).coerceIn(-dt * .48f, dt * .64f)
        spoilers += (target - spoilers).coerceIn(-dt * 1.65f, dt * 2.85f)
    }
}

private typealias PanelPoint = FloatArray

private fun mix(a: PanelPoint, b: PanelPoint, t: Float): PanelPoint = when (t) {
    0f -> a
    1f -> b
    else -> FloatArray(3) { a[it] + (b[it] - a[it]) * t }
}

private fun PanelPoint.below(d: Float) = floatArrayOf(this[0], this[1] - d, this[2])

/** Řez mezi dvěma skutečnými profily z AircraftParts.wing. Zachová i sklon tloušťky. */
private class Section(a: Array<PanelPoint>, b: Array<PanelPoint>, t: Float) {
    val crown = mix(a[2], b[2], t)
    val lip = mix(a[3], b[3], t)
    val hinge = mix(a[4], b[4], t)
    val tail = mix(a[5], b[5], t)
    val base = mix(a[6], b[6], t)
    val belly = mix(a[7], b[7], t)
    // Bod 4 je na 74,3 % hloubky, spodní plocha vede od 25 do 100 %.
    val under = mix(belly, base, (.743f - .25f) / .75f)
    val recess = mix(crown, lip, .35f)
    val spoilerFront = mix(crown, lip, .405f)
    val spoilerRear = mix(crown, lip, .965f)
}

/** Profil pohyblivého dílu mezi pevným závěsem a odtokovou hranou. */
private class BladeEnd(cut: Section, flap: Boolean) {
    val front = if (flap) mix(cut.hinge, cut.tail, .035f) else cut.spoilerFront
    val rear = if (flap) cut.tail else cut.spoilerRear
    val frontLow = if (flap) mix(cut.under, cut.base, .035f) else front.below(.048f)
    val rearLow = if (flap) cut.base else rear.below(.048f)
    val line = mix(front, rear, .88f)
}

/** Pevná část křídla je v těle. Čtyři klapky a osm spoilerů tvoří společný konec sítě. */
internal class AirlinerPanels {
    private val parts = ArrayList<Hinge>(12)
    private val steel = floatArrayOf(.54f, .63f, .72f, .98f)
    private val seal = floatArrayOf(.25f, .32f, .42f)
    private val bay = floatArrayOf(.12f, .17f, .24f)
    private val skin = floatArrayOf(.76f, .81f, .88f)
    private val underside = floatArrayOf(.41f, .51f, .63f)
    private val rim = floatArrayOf(.91f, .94f, .98f)

    private fun MeshBuilder.face(side: Float, a: PanelPoint, b: PanelPoint, c: PanelPoint, d: PanelPoint, paint: FloatArray) {
        val p = if (side > 0) b else d
        val q = if (side > 0) d else b
        quad(a[0], a[1], a[2], p[0], p[1], p[2], c[0], c[1], c[2], q[0], q[1], q[2],
            paint[0], paint[1], paint[2], paint.getOrNull(3) ?: 1f)
    }

    /** První dva úseky končí před tyrkysovým pruhem. Náběžná hrana i winglety zůstávají původní. */
    fun span(m: MeshBuilder, s: Float, i: Int, left: Array<FloatArray>, right: Array<FloatArray>, wing: FloatArray): Boolean {
        if (i > 1) return false
        fun section(t: Float) = Section(left, right, t)
        val start = if (i == 0) .195f else 0f
        val end = if (i == 0) 1f else .93f
        val a = section(start)
        val b = section(end)
        val d = .096f

        // Zbylé pevné proužky u trupu a vnějšího křidélka, včetně čel výřezů.
        fun fixed(p: Section, q: Section, endCap: Section, outward: Float) {
            m.face(s, p.crown, p.lip, q.lip, q.crown, wing)
            m.face(s, p.lip, p.hinge, q.hinge, q.lip, seal)
            m.face(s, p.hinge, p.tail, q.tail, q.hinge, skin)
            m.face(s, p.tail, p.base, q.base, q.tail, steel)
            m.face(s, p.base, p.belly, q.belly, q.base, skin)
            with(endCap) {
                m.face(outward, hinge, tail, base, under, seal)
                m.face(outward, recess, lip, lip.below(d), recess.below(d), seal)
            }
        }
        if (start > 0f) fixed(section(0f), a, a, s)
        if (end < 1f) fixed(b, section(1f), b, -s)

        // Skutečná prohlubeň pod spoilery. Horní plocha se tu podruhé nekreslí.
        m.face(s, a.crown, a.recess, b.recess, b.crown, wing)
        m.face(s, a.recess, a.recess.below(d), b.recess.below(d), b.recess, seal)
        m.face(s, a.recess.below(d), a.lip.below(d), b.lip.below(d), b.recess.below(d), bay)
        m.face(s, a.lip.below(d), a.lip, b.lip, b.lip.below(d), seal)
        m.face(s, a.lip, a.hinge, b.hinge, b.lip, seal)
        m.face(s, a.hinge, a.under, b.under, b.hinge, underside)
        m.face(s, a.under, a.belly, b.belly, b.under, skin)

        val mid = (start + end) * .5f
        blade(s, section(start + .009f), section(end - if (i == 0) .012f else .026f), flap = true)
        blade(s, section(start + .01f), section(mid - .007f), flap = false)
        blade(s, section(mid + .007f), section(end - .018f), flap = false)
        // Dvě vodicí kolejnice na každé klapce zůstanou v odkryté štěrbině.
        for (u in floatArrayOf(.19f, .82f)) {
            val p = mix(a.under, b.under, u)
            val x = p[0]
            val y = p[1]
            val z = p[2]
            m.hexa8(
                x-.10f, y-.21f, z-.55f, x+.10f, y-.21f, z-.55f,
                x+.06f, y-.14f, z+.47f, x-.06f, y-.14f, z+.47f,
                x-.12f, y+.04f, z-.59f, x+.12f, y+.04f, z-.59f,
                x+.08f, y-.06f, z+.49f, x-.08f, y-.06f, z+.49f,
                .46f, .55f, .67f, .98f)
        }
        return true
    }

    /** Uzavřený profil, světlá odtoková lišta a členěný vnitřek viditelný po vyklopení. */
    private fun blade(s: Float, inner: Section, outer: Section, flap: Boolean) {
        val m = MeshBuilder(48)
        val a = BladeEnd(inner, flap)
        val b = BladeEnd(outer, flap)
        m.face(s, a.front, a.line, b.line, b.front, if (flap) skin else rim)
        m.face(s, a.line, a.rear, b.rear, b.line, if (flap) rim else steel)
        m.face(s, a.frontLow, a.front, b.front, b.frontLow, steel)
        m.face(s, a.rear, a.rearLow, b.rearLow, b.rear, steel)
        m.face(s, a.front, a.frontLow, a.rearLow, a.rear, seal)
        m.face(s, b.front, b.rear, b.rearLow, b.frontLow, seal)
        if (flap) {
            m.face(s, a.rearLow, a.frontLow, b.frontLow, b.rearLow, underside)
        } else {
            // Žebra jsou samostatné pruhy téhož povrchu, žádné překrývající se polygony.
            val cuts = floatArrayOf(0f, .16f, .22f, .78f, .84f, 1f)
            for (j in 0 until cuts.lastIndex) {
                val x0 = cuts[j]
                val x1 = cuts[j + 1]
                m.face(s, mix(a.rearLow, b.rearLow, x0), mix(a.frontLow, b.frontLow, x0),
                    mix(a.frontLow, b.frontLow, x1), mix(a.rearLow, b.rearLow, x1),
                    if (j % 2 == 1) rim else underside)
            }
        }
        parts.add(Hinge(m.build(), a.front, b.front, s, flap))
    }

    var fixedCount = 0
        private set

    /** Zavřený stroj používá jediné vykreslení trupu, včetně provozu a stojánek. */
    fun finish(m: MeshBuilder): MeshData {
        fixedCount = m.indexCount
        for (part in parts) {
            val mesh = part.mesh
            val base = m.vertexCount
            val v = mesh.vertices
            for (j in 0 until mesh.vertexCount) {
                val k = j * MeshBuilder.STRIDE
                m.vertex(v[k], v[k+1], v[k+2], v[k+3], v[k+4], v[k+5], v[k+6], v[k+7], v[k+8], v[k+9])
            }
            val idx = mesh.indices
            for (k in 0 until mesh.indexCount step 3) m.tri(base+idx[k], base+idx[k+1], base+idx[k+2])
        }
        return m.build()
    }

    /** Rodriguesova rotace kolem skutečné šikmé hrany. Zrcadlová strana má opačnou osu. */
    private class Hinge(val mesh: MeshData, val p: PanelPoint, q: PanelPoint, s: Float, val flap: Boolean) {
        private val dx = q[0] - p[0]
        private val dy = q[1] - p[1]
        private val dz = q[2] - p[2]
        private val scale = s / sqrt(dx*dx + dy*dy + dz*dz)
        private val x = dx * scale
        private val y = dy * scale
        private val z = dz * scale

        fun add(batch: DynamicBatch, m: FloatArray, c: Float, sn: Float, slide: Float) {
            val k = 1f - c
            m[0] = c+x*x*k; m[1] = x*y*k-z*sn; m[2] = x*z*k+y*sn
            m[3] = y*x*k+z*sn; m[4] = c+y*y*k; m[5] = y*z*k-x*sn
            m[6] = z*x*k-y*sn; m[7] = z*y*k+x*sn; m[8] = c+z*z*k
            val a = p[0]
            val b = p[1]
            val d = p[2]
            batch.addMatrix(mesh, m,
                a - (m[0]*a + m[1]*b + m[2]*d),
                b - (m[3]*a + m[4]*b + m[5]*d) - .085f * slide,
                d - (m[6]*a + m[7]*b + m[8]*d) + .38f * slide)
        }
    }

    val batch by lazy(LazyThreadSafetyMode.NONE) { DynamicBatch(parts.sumOf { it.mesh.vertexCount }) }
    private val matrix = FloatArray(9)
    private var lastFlaps = -1f
    private var lastSpoilers = -1f

    /** Pro stín i obraz stejná data, bez přepočtu při konstantním vysunutí. */
    fun update(flaps: Float, spoilers: Float): Boolean {
        if (flaps == lastFlaps && spoilers == lastSpoilers) return false
        lastFlaps = flaps
        lastSpoilers = spoilers
        val f = flaps * (31f * PI / 180).toFloat()
        val g = spoilers * (-55f * PI / 180).toFloat()
        val fc = cos(f)
        val fs = sin(f)
        val gc = cos(g)
        val gs = sin(g)
        val out = batch
        out.clear()
        for (i in parts.indices) {
            val part = parts[i]
            if (part.flap) part.add(out, matrix, fc, fs, flaps)
            else part.add(out, matrix, gc, gs, 0f)
        }
        return true
    }
}
