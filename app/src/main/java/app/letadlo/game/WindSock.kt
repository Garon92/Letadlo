package app.letadlo.game

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Otevřený rukáv na pevné tyči v AirportMesh. Obě strany letiště sdílejí jednu šablonu. */
internal class WindSock {
    companion object {
        const val X = 64f
        const val Z = 1335f
        const val HEIGHT = 10.8f
        private const val BANDS = 5
        private const val SIDES = 8
    }

    private val circle = floatArrayOf(0f, .70710677f, 1f, .70710677f, 0f, -.70710677f, -1f, -.70710677f)
    // Sousední pruhy mají společnou polohu i normálu, ale vlastní barvu na obou okrajích.
    private val cloth = MeshBuilder(BANDS * SIDES * 2, BANDS * SIDES * 6).apply {
        for (i in 0 until BANDS) {
            val red = i % 2 == 0
            val start = vertexCount
            repeat(SIDES * 2) {
                vertex(0f, 0f, 0f, 0f, 1f, 0f, 1f, if (red) .22f else .96f, if (red) .04f else .88f)
            }
            for (s in 0 until SIDES) {
                val a = start + s
                val b = start + (s + 1) % SIDES
                tri(a, b, b + SIDES)
                tri(a, b + SIDES, a + SIDES)
            }
        }
    }.build()

    /** [side] je −1 nebo 1. Před dalším použitím šablony DynamicBatch zkopíruje vrcholy. */
    fun append(out: DynamicBatch, ground: Float, side: Int, time: Float) {
        val v = cloth.vertices
        val t = if (side > 0) time else time + 3.63f
        var x = 0f
        var y = 0f
        var z = 0f
        for (i in 0..BANDS) {
            // Pomalý poryv mění sklon hned od prvního dílu, kratší vlny zesilují ke konci.
            val u = i.toFloat() / BANDS
            val gust = t - .16f * i
            val wave = t * 8.3f - i * 1.36f
            val pitch = if (i == 0) 0f else .146f * sin(gust * 1.58f) + .067f * sin(gust * .78f) +
                .18f * u * u * sin(wave)
            val yaw = if (i == 0) 0f else .11f * sin(gust * .93f) + .055f * sin(gust * 1.87f) +
                .155f * u * u * cos(wave)
            val cp = cos(pitch)
            val sp = sin(pitch)
            val cy = cos(yaw)
            val sy = sin(yaw)
            val fx = World.TURBINE_DIR_X * cy - World.TURBINE_DIR_Z * sy
            val fz = World.TURBINE_DIR_Z * cy + World.TURBINE_DIR_X * sy
            if (i > 0) {
                // Pouhá rotace původního kroku (1,3 m a rozdíl prověšení sousedních prstenců).
                val drop = (2 * i - 1) * .052f
                val along = 1.3f * cp + drop * sp
                x += along * fx
                y += 1.3f * sp - drop * cp
                z += along * fz
            }
            val radius = .93f - i * .11f
            val first = maxOf(0, i * 2 - 1)
            val last = minOf(BANDS * 2 - 1, i * 2)
            for (s in 0 until SIDES) {
                val up = circle[(s + 2) % SIDES]
                val across = circle[s]
                val px = x - radius * (up * sp * fx + across * fz)
                val py = y + radius * up * cp
                val pz = z + radius * (across * fx - up * sp * fz)
                // Normála pláště zahrnuje zúžení i sklon prověšené osy ve výchozím tvaru.
                val slope = (.11f + .104f * i * up) / 1.3f
                val inv = 1f / sqrt(1f + slope * slope)
                val forward = slope * cp - up * sp
                val nx = (fx * forward - fz * across) * inv
                val ny = (slope * sp + up * cp) * inv
                val nz = (fz * forward + fx * across) * inv
                for (ring in first..last) {
                    val k = (ring * SIDES + s) * MeshBuilder.STRIDE
                    v[k] = px
                    v[k + 1] = py
                    v[k + 2] = pz
                    v[k + 3] = nx
                    v[k + 4] = ny
                    v[k + 5] = nz
                }
            }
        }
        out.add(cloth, side * X, ground + HEIGHT, side * Z, 0f)
    }
}
