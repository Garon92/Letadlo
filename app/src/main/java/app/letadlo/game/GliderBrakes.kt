package app.letadlo.game

import kotlin.math.sqrt

/** Dvoupatrové brzdy větroně. Obě křídla sdílejí jeden pohyblivý díl pro obraz i stín. */
internal class GliderBrakes {
    private val folded: MeshData
    private val travel: FloatArray
    val batch: DynamicBatch
    private var last = 0f

    init {
        val m = MeshBuilder(832)
        blades(m, upper = true)
        val lower = m.vertexCount
        blades(m, upper = false)
        val rods = m.vertexCount
        for (x in floatArrayOf(-3.28f, -2.12f, 2.12f, 3.28f)) {
            m.box(x - .031f, -.024f, .014f, x + .031f, -.016f, .036f, .52f, .61f, .73f, .98f)
        }
        folded = m.build()
        batch = DynamicBatch(folded.vertexCount)
        travel = FloatArray(folded.vertexCount)
        val v = folded.vertices
        for (i in 0 until folded.vertexCount) {
            val k = i * MeshBuilder.STRIDE
            // Horní konec vodítka jede s víkem, spodní zůstává pod povrchem.
            travel[i] = when {
                i < lower -> .275f
                i < rods -> .165f
                v[k + 1] > -.020f -> .275f
                else -> 0f
            }
            // Stejné vzepětí jako drážka GliderMesh. Normály transformuje inverzní transpozice.
            val slope = if (v[k] > 0f) .030f else -.030f
            v[k + 1] += .195f + slope * v[k]
            val nx = v[k + 3] - slope * v[k + 4]
            val ny = v[k + 4]
            val nz = v[k + 5]
            val scale = 1f / sqrt(nx*nx + ny*ny + nz*nz)
            v[k + 3] = nx * scale
            v[k + 4] = ny * scale
            v[k + 5] = nz * scale
        }
    }

    private fun blades(m: MeshBuilder, upper: Boolean) {
        val top = if (upper) -.009f else -.021f
        val z = if (upper) .035f else 0f
        val red = if (upper) 1f else .89f
        for (x in floatArrayOf(-3.86f, 1.54f)) {
            val end = x + 2.32f
            // Světlá krycí lišta se zdvihá s horním štítem. Oba štíty se zasunou vedle sebe.
            if (upper) m.box(x, top, -.012f, end, 0f, .062f, .90f, .94f, .99f)
            m.box(x, top - .022f, z, end, top, z + .015f, red, .065f, .026f)
            m.box(x, top - .079f, z, end, top - .059f, z + .015f, red * .86f, .034f, .019f)
            // Skutečné průřezy v plechu. Dvě vnitřní příčky dosedají na stříbrná vodítka.
            for (j in 0..4) {
                val center = x + .58f * j
                m.box(maxOf(x, center - .14f), top - .059f, z,
                    minOf(end, center + .14f), top - .022f, z + .015f, red, .049f, .023f)
            }
        }
    }

    /** Vrací true jen při změně polohy. Indexy, barvy a normály se během vysouvání nemění. */
    fun update(extension: Float): Boolean {
        val open = extension.coerceIn(0f, 1f)
        if (last == open) return false
        last = open
        if (open == 0f) {
            batch.clear()
            return true
        }
        if (batch.indexCount == 0) batch.add(folded, 0f, 0f, 0f, 0f)
        val v = batch.vertices
        val base = folded.vertices
        for (i in travel.indices) {
            val y = i * MeshBuilder.STRIDE + 1
            v[y] = base[y] + travel[i] * open
        }
        return true
    }
}
