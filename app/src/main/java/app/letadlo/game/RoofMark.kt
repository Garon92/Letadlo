package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Střešní plocha pro vrtulník. Malba i světla používají materiály budov. */
internal object RoofMark {
    private const val N = 24
    private const val INNER = 9.95f
    private const val RADIUS = 11f
    private const val INK = 0.14f
    private const val LIGHT = 0.05f
    private val sx = FloatArray(N) { sin(2.0 * PI * it / N).toFloat() }
    private val sz = FloatArray(N) { cos(2.0 * PI * it / N).toFloat() }

    fun append(m: MeshBuilder, x: Float, y: Float, z: Float) {
        // Jeden malý odstup od střechy. Uvnitř značky se plochy nikde nepřekrývají.
        val h = y + 0.075f
        val left = x - 4.35f
        val right = x + 4.35f
        val front = z + 5.85f
        val back = z - 5.85f
        val a = x - 2.12f
        val b = x + 2.12f
        val top = z - 1.08f
        val bottom = z + 1.08f

        // Střed tvoří tři tahy písmene a dvě mezery v barvě podkladu.
        fun rect(x0: Float, z0: Float, x1: Float, z1: Float, white: Boolean) {
            m.quad(x0, h, z1, x1, h, z1, x1, h, z0, x0, h, z0,
                if (white) 0.99f else 0.09f, if (white) 1f else 0.25f,
                if (white) 0.96f else 0.27f, if (white) INK else 1f)
        }
        rect(left, back, a, front, true)
        rect(b, back, right, front, true)
        rect(a, top, b, bottom, true)
        rect(a, back, b, top, false)
        rect(a, bottom, b, front, false)

        // Čtyři vějíře od rohů písmene až k prstenci. Sdílené vrcholy,
        // k obvodu podklad lehce tmavne a lépe oddělí žlutou od šedé střechy.
        val corners = m.vertexCount
        for (i in 0..3) {
            m.vertex(if (i < 2) right else left, h, if (i == 0 || i == 3) front else back,
                0f, 1f, 0f, 0.09f, 0.25f, 0.27f)
        }
        val rim = m.vertexCount
        for (i in 0 until N) {
            val u = x + sx[i] * INNER
            val v = z + sz[i] * INNER
            m.vertex(u, h, v, 0f, 1f, 0f, 0.04f, 0.12f, 0.16f)
            m.vertex(u, h, v, 0f, 1f, 0f, 1f, 0.74f, 0.16f, INK)
            m.vertex(x + sx[i] * RADIUS, h, z + sz[i] * RADIUS, 0f, 1f, 0f, 1f, 0.74f, 0.16f, INK)
        }
        for (i in 0 until N) {
            val q = i / (N / 4)
            val j = rim + 3 * i
            val k = rim + 3 * ((i + 1) % N)
            if (i % (N / 4) == 0) m.tri(corners + (q + 3) % 4, j, corners + q)
            m.tri(corners + q, j, k)
            m.tri(j + 1, j + 2, k + 2)
            m.tri(j + 1, k + 2, k + 1)
        }

        // Dvanáct zapuštěných světel. Čtyři širší zvýrazňují osy přiblížení.
        for (i in 0 until N step 2) {
            val u = sx[i]
            val v = sz[i]
            val width = if (i % (N / 4) == 0) 1.14f else 0.61f
            val dx = v * width
            val dz = -u * width
            val x0 = x + u * 11.63f
            val z0 = z + v * 11.63f
            val x1 = x + u * 12.36f
            val z1 = z + v * 12.36f
            m.quad(x0 - dx, h, z0 - dz, x1 - dx * 0.80f, h, z1 - dz * 0.80f,
                x1 + dx * 0.80f, h, z1 + dz * 0.80f, x0 + dx, h, z0 + dz,
                0.16f, 0.79f, 0.52f, LIGHT)
        }
    }
}
