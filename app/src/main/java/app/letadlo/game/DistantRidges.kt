package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Dvě vrstvy siluet za dohledem terénu. Vrcholy nesou normálu svahu, podíl sněhu a číslo vrstvy. */
object DistantRidges {
    private const val SEGMENTS = 384
    private const val ROWS = 5

    fun build(map: MapType): MeshData {
        val alpine = map == MapType.MOUNTAINS
        val mesas = map == MapType.CANYONS
        val mesh = MeshBuilder(SEGMENTS * ROWS * 12)
        // Vzdálenější hřeben kreslíme první. Oba se promítají na nebeskou sféru.
        for (layer in 0..1) {
            val seed = 391 + layer * 29
            val radius = if (layer == 0) 1000f else 740f
            val scale = if (alpine) 1f else 0.39f
            val grid = Array(SEGMENTS) { i ->
                val angle = (2 * PI * i / SEGMENTS).toFloat()
                val x = sin(angle)
                val z = -cos(angle)
                val broad = Noise.ridged(x * 3f, z * 3f, 4, seed)
                val ridge = Noise.fbm(x * 7f, z * 7f, 4, seed + 17)
                val peak = if (mesas) {
                    // stolové hory: ploché vršky ve dvou výškách se strmými boky
                    val m = Noise.fbm(x * 6f, z * 6f, 2, seed + 5)
                    (0.020f + 0.030f * World.smoothstep(-0.10f, -0.03f, m) + 0.026f * World.smoothstep(0.17f, 0.22f, m) + 0.004f * ridge) *
                        if (layer == 0) 1f else 0.70f
                } else {
                    (0.036f + 0.115f * broad + 0.054f * ridge) * scale * if (layer == 0) 1f else 0.62f
                }
                Array(ROWS + 1) { j ->
                    val t = j.toFloat() / ROWS
                    val f = Noise.hash01(i, j, seed) - 0.5f
                    val a = angle + (1f - t) * (ridge * 0.13f + f * 0.016f)
                    val d = radius * (0.81f + 0.19f * t + f * 0.030f)
                    val y = peak * (1.15f * t - 0.15f + f * (1f - t) * 0.20f)
                    floatArrayOf(d * sin(a), d * y, -d * cos(a))
                }
            }
            fun face(a: FloatArray, b: FloatArray, c: FloatArray) {
                val altitude = (a[1] + b[1] + c[1]) / (3f * radius)
                val snow = if (alpine && layer == 0) World.smoothstep(0.068f, 0.091f, altitude) else 0f
                mesh.triangle(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], snow, layer.toFloat(), 0f)
            }
            for (i in grid.indices) {
                val left = grid[i]
                val right = grid[(i + 1) % SEGMENTS]
                for (j in 0 until ROWS) {
                    face(left[j], right[j], right[j + 1])
                    face(left[j], right[j + 1], left[j + 1])
                }
            }
        }
        return mesh.build()
    }
}
