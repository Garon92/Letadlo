package app.letadlo.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Dvě plátěné stuhy na koncích vodorovných ocasních ploch. */
internal class AirshipPennants {
    companion object {
        private const val X = 12.45f
        private const val Z = 28.74f
        private const val STEPS = 9
        private const val COLUMNS = 5

        /** Vzpěry dosáhnou přes odtokovou hranu (z ≈ 28,34 m) k mosazné tyči. */
        fun mount(m: MeshBuilder, side: Float) {
            val x = side * X
            for (end in -1..1 step 2) {
                val p = x + end * .64f
                m.box(p - .09f, -.16f, 27.93f, p + .09f, .16f, Z + .04f, .65f, .31f, .14f, .98f)
            }
            m.box(x - .72f, -.11f, Z - .11f, x + .72f, .11f, Z + .11f, .98f, .68f, .22f, .98f)
        }
    }

    private val across = floatArrayOf(-1f, -.73f, 0f, .73f, 1f)
    // Jediná šablona. DynamicBatch.add zkopíruje vrcholy před přípravou druhé strany.
    private val cloth = MeshBuilder((STEPS + 1) * COLUMNS, STEPS * (COLUMNS - 1) * 6).apply {
        for (row in 0..STEPS) for (col in 0 until COLUMNS) {
            val i = when {
                col == 0 || col == COLUMNS - 1 -> vertex(0f, 0f, 0f, 0f, 1f, 0f, .99f, .66f, .18f)
                row == 6 -> vertex(0f, 0f, 0f, 0f, 1f, 0f, 1f, .88f, .55f)
                else -> vertex(0f, 0f, 0f, 0f, 1f, 0f, .025f, .51f, .53f)
            }
            if (row > 0 && col > 0) {
                tri(i - COLUMNS - 1, i - 1, i)
                tri(i - COLUMNS - 1, i, i - COLUMNS)
            }
        }
    }.build()

    fun append(out: DynamicBatch, f: FlightModel) {
        // Proud vzduchu a tíha látky v souřadnicích stroje. Při stoupání vlaje níž.
        val speed = f.speed
        val down = 11f + f.verticalSpeed * .55f
        val cp = cos(f.pitch)
        val sp = sin(f.pitch)
        val aft = (speed * cp + down * sp).coerceAtLeast(.2f)
        val sag = down * cp - speed * sp
        val sink = sag * cos(f.bank)
        // V zatáčce záď uhýbá stranou. Zpoždění látky roste se vzdáleností od závěsu.
        val lateral = sin(f.bank) * sag + 51f * f.bank
        // Uletěná vzdálenost drží fázi spojitou i při otevření ventilu páry a v pauze.
        val phase = f.totalTime * 2.3f + f.distance * .22f
        val breeze = f.totalTime * 1.4f + f.distance * .047f
        val drag = speed / (speed + 12f)
        val v = cloth.vertices
        for (side in -1..1 step 2) {
            var x = side * X
            var y = 0f
            var z = Z
            val sway = sin(breeze + side * .84f)
            for (i in 0..STEPS) {
                val t = i.toFloat() / STEPS
                val angle = phase + side * 1.17f - 7.6f * t
                val wave = sin(angle)
                val fold = cos(angle)
                val flutter = t * speed
                val dx = if (i == 0) 0f else lateral * (.67f + .5f * t) + side * speed * .085f +
                    t * .18f * sway + flutter * (.085f * sway + .16f * wave)
                val dy = -sink * (.77f + .43f * t) + flutter * .17f * fold
                // Pevná délka každého dílu, při stání visí stuha dolů, při letu se napne.
                val inv = 1f / sqrt(dx * dx + dy * dy + aft * aft)
                val tx = dx * inv
                val ty = dy * inv
                val tz = aft * inv
                if (i > 0) {
                    x += .84f * tx
                    y += .84f * ty
                    z += .84f * tz
                }
                // Napříč stuhou kolmo na tečnu, s mírným kroucením ve větru.
                val twist = t * (.055f * sway + .43f * drag * wave)
                val bx = 1f - tx * tx
                val by = -tx * ty + tz * twist
                val bz = -tx * tz - ty * twist
                val scale = 1f / sqrt(bx * bx + by * by + bz * bz)
                val wx = bx * scale
                val wy = by * scale
                val wz = bz * scale
                val nx = ty * wz - tz * wy
                val ny = tz * wx - tx * wz
                val nz = tx * wy - ty * wx
                val half = .58f + .36f * t * (1f - t)
                for (j in 0 until COLUMNS) {
                    val o = (i * COLUMNS + j) * MeshBuilder.STRIDE
                    val width = across[j] * half
                    val notch = (i - 7).coerceAtLeast(0) * .58f * (1f - abs(across[j]))
                    v[o] = x + width * wx - notch * tx
                    v[o + 1] = y + width * wy - notch * ty
                    v[o + 2] = z + width * wz - notch * tz
                    v[o + 3] = nx
                    v[o + 4] = ny
                    v[o + 5] = nz
                }
            }
            out.add(cloth, f.x, f.y, f.z, -f.heading, f.pitch, -(f.bank + f.flipRoll))
        }
    }
}
