package app.letadlo.game

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Hřbetní brzda hráče. Všechny díly zůstávají v souřadnicích trupu, včetně stínu. */
internal class FighterBrake {
    private val shield = shieldMesh()
    private val barrel = MeshBuilder(48).apply {
        cylinderY(0f, 0f, 0f, .076f, .92f, .076f, 6, .20f, .28f, .36f)
        cylinderY(0f, .92f, 0f, .076f, .97f, .041f, 6, .75f, .84f, .90f)
    }.build()
    private val piston = MeshBuilder(24).apply {
        cylinderY(0f, -.91f, 0f, .04f, 0f, .04f, 6, .85f, .92f, 1f)
    }.build()
    val batch = DynamicBatch(shield.vertexCount + barrel.vertexCount + piston.vertexCount)
    private var last = 0f

    /** Stejné vysunutí při druhém průchodu už nevyžaduje další nahrání na GPU. */
    fun update(extension: Float): Boolean {
        val open = extension.coerceIn(0f, 1f)
        if (open == last) return false
        last = open
        batch.clear()
        if (open == 0f) return true

        // Přední závěs těsně za krytem kabiny. Zavřený štít kopíruje sklon hřbetu.
        val y = .859f
        val z = 2.08f
        val angle = .042f - 1.02f * open
        batch.add(shield, 0f, y, z, 0f, angle)

        // Čep pod štítem cestuje po kružnici. Obě části pístu míří po spojnici čepů.
        val c = cos(angle)
        val s = sin(angle)
        val pinY = y - .12f * c - 1.11f * s
        val pinZ = z - .12f * s + 1.11f * c
        val pivotY = .694f
        val pivotZ = 4.22f
        val tilt = atan2(pinZ - pivotZ, pinY - pivotY)
        batch.add(barrel, 0f, pivotY, pivotZ, 0f, tilt)
        batch.add(piston, 0f, pinY, pinZ, 0f, tilt)
        return true
    }

    private fun shieldMesh(): MeshData {
        val m = MeshBuilder(224)
        val navy = floatArrayOf(.056f, .105f, .20f)
        val skin = floatArrayOf(.36f, .46f, .59f)
        val inner = floatArrayOf(.13f, .19f, .27f)
        val rim = floatArrayOf(.62f, .70f, .78f, .98f)
        val gold = floatArrayOf(1f, .69f, .09f)

        // Průřez dvanáctibokého trupu mezi stanicemi z=2 a z=5,5 má plochý vrchol.
        // První čtyři body vedou po vršku zleva doprava, zbývající po rubu zpět.
        fun section(z: Float, w: Float, sweep: Float): Array<FloatArray> {
            val edge = -.45f * (w - .25f)
            return Array(8) { i ->
                val j = if (i < 4) i else 7 - i
                val outer = j == 0 || j == 3
                val x = if (outer) w else .25f
                val h = if (outer) edge else 0f
                floatArrayOf(if (j < 2) -x else x, if (i < 4) h else h - .069f, if (outer) z - sweep else z)
            }
        }
        fun face(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, color: FloatArray) {
            m.quad(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2],
                color[0], color[1], color[2], color.getOrNull(3) ?: 1f)
        }
        val cuts = arrayOf(section(0f, .39f, 0f), section(.44f, .70f, 0f),
            section(1.86f, .69f, .16f), section(2.07f, .62f, .16f), section(2.18f, .51f, .09f))
        for (k in 0 until cuts.lastIndex) {
            val a = cuts[k]
            val b = cuts[k + 1]
            for (i in 0 until 8) {
                val j = (i + 1) % 8
                val material = when {
                    i == 3 || i == 7 -> rim
                    k == 2 -> gold
                    k == 3 -> navy
                    i >= 4 -> inner
                    i == 1 -> navy
                    else -> skin
                }
                face(a[i], b[i], b[j], a[j], material)
            }
        }
        val front = cuts.first()
        val back = cuts.last()
        for (i in 0..2) {
            face(front[i], front[i+1], front[6-i], front[7-i], rim)
            face(back[i], back[7-i], back[6-i], back[i+1], rim)
        }
        // Vystouplá podélná žebra a lůžko čepu jsou otočená k zadní kameře.
        for (x in floatArrayOf(-.192f, .192f)) {
            m.box(x-.034f, -.122f, .28f, x+.034f, -.045f, 1.78f, .56f, .68f, .79f, .98f)
        }
        m.box(-.103f, -.173f, 1.01f, .103f, -.036f, 1.21f, .38f, .45f, .54f, .98f)
        return m.build()
    }
}
