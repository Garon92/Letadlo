package app.letadlo.game

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Hejno u majáku. Pohyb je nezávislý na letadle, před odrazem lze pod vodou změnit směr. */
internal class Dolphins {
    private companion object {
        const val GRAVITY = 9.81f
        const val CLEAR = -2.2f // i při strmém výskoku je celé tělo pod hladinou
        const val OFFSET = 8.5f
        val shapes = Array(3) { DolphinMesh.build(it - 1f) }
    }

    // V každé řadě je vlastní volný pás. Lodě se tu drží alespoň 28 m od osy.
    val pod = arrayOf(
        Swimmer(56f, 4.12f, 1f, 2.45f, 6.15f),
        Swimmer(37f, 4.47f, -1f, 2.95f, 6.45f),
        Swimmer(16f, 4.81f, 1f, 2.68f, 5.85f),
        Swimmer(-14f, 5.24f, -1f, 2.42f, 6.24f),
        Swimmer(-36f, 5.79f, 1f, 3.12f, 6.55f),
    )
    private var time = 0f
    private var active = false

    fun reset(elapsed: Float = 0f) {
        time = elapsed
        active = false
        for (d in pod) d.reset()
    }

    fun update(dt: Float, f: FlightModel) {
        if (dt <= 0f) return
        time += dt
        val dx = f.x - Islands.LANE_X
        val dz = f.z - Islands.LIGHT_Z
        active = dx * dx + dz * dz + f.y * f.y < 600f * 600f
        if (active) for (d in pod) d.update(time, f)
    }

    fun append(batch: DynamicBatch) {
        if (active) for (d in pod) d.append(batch)
    }

    fun draw(out: SoftBatch, quality: Int) {
        if (active) for (d in pod) d.splash(out, quality)
    }

    internal class Swimmer(
        along: Float, val first: Float, private val side: Float,
        private val top: Float, private val interval: Float,
    ) {
        val z = Islands.LIGHT_Z + along
        var x = Islands.LANE_X
            private set
        var y = CLEAR
            private set
        private val rise = sqrt(2f * top / GRAVITY)
        private var jump = -1
        private var direction = side
        private var speed = 0f
        private var centre = 0f
        private var t = 0f
        private var diving = true

        fun reset() {
            jump = -1
            diving = true
            y = CLEAR
        }

        /** Nejmenší rozestup od dráhy hráče během plánovaného skoku. */
        private fun clearance(f: FlightModel, sign: Float, vx: Float, vz: Float): Float {
            val dx = f.x - Islands.LANE_X - sign * (centre + t * speed)
            val dz = f.z - z
            val rx = vx - sign * speed
            val dt = (-(dx * rx + dz * vz) / (rx * rx + vz * vz + 0.001f)).coerceIn(0f, maxOf(0f, 1.08f - t))
            val x = dx + dt * rx
            val z = dz + dt * vz
            return x * x + z * z
        }

        private fun prepare(f: FlightModel) {
            direction = if (jump % 2 == 0) side else -side
            diving = false
            speed = 8.2f
            centre = OFFSET
            if (f.y > 44f) return
            val vx = f.speed * sin(f.heading)
            val vz = -f.speed * cos(f.heading)
            if (clearance(f, direction, vx, vz) >= 38f * 38f) return
            // Při nízkém průletu odrazit rychleji, dál od letadla. Pokud není
            // volná ani druhá strana, tentokrát proplout pod hladinou.
            speed += 1.7f
            centre += 1.7f
            val same = clearance(f, direction, vx, vz)
            val other = clearance(f, -direction, vx, vz)
            if (other > same + 16f) direction = -direction
            diving = maxOf(same, other) < 9f * 9f && f.y + minOf(0f, f.verticalSpeed * 2f) < 7f
        }

        fun update(time: Float, f: FlightModel) {
            // Mezi skoky se otočí pod vodou. Po návratu do zátoky navázat rovnou
            // na aktuální oblouk, bez dohánění vzdálených částí letu.
            val n = ((time - first + 1.08f) / interval).toInt().coerceAtLeast(0)
            t = time - first - n * interval
            if (t < -1.08f || t > 1.54f) {
                y = CLEAR
                return
            }
            if (jump != n) {
                jump = n
                prepare(f)
            }
            if (diving) {
                y = CLEAR
                return
            }
            x = Islands.LANE_X + direction * (centre + t * speed)
            y = top - 0.5f * GRAVITY * t * t
        }

        fun append(batch: DynamicBatch) {
            if (y <= CLEAR) return
            val tail = if (t < -0.32f) 2 else if (t > 0.30f) 0 else 1
            batch.add(shapes[tail], x, y, z, -direction * 1.5707964f,
                atan2(-GRAVITY * t, speed), direction * t * 0.16f)
        }

        fun splash(out: SoftBatch, quality: Int) {
            if (diving) return
            val entry = t >= 0f
            val crossing = if (entry) rise else -rise
            val age = t - crossing
            if (age < 0f || age > 0.70f) return
            // Stopa zůstává na místě průchodu těla hladinou.
            val px = Islands.LANE_X + direction * (centre + crossing * speed)
            val a = (if (entry) 1f else 0.76f) * (1f - World.smoothstep(0.10f, 0.70f, age))
            val w = 0.66f + age * 1.65f
            out.streak(px - direction * w, 0.06f, z, w, a, 0f,
                px + direction * (w + 1.35f), 0.06f, z, w, a * 0.58f, 4f,
                0.88f, 0.97f, 1f, SoftBatch.FOAM)
            for (i in 0 until if (quality == 0) 2 else 5) {
                val seed = Noise.hash01(z.toInt(), i, jump)
                val side = if (i % 2 == 0) 1f else -1f
                val vy = (if (entry) 3.4f else 2.7f) + 1.65f * seed
                out.puff(px + direction * age * (i - 1), 0.15f + age * (vy - 0.5f * GRAVITY * age),
                    z + side * age * (1f + seed * 2f), 0.36f + age * 0.92f, SoftBatch.SMOKE,
                    seed, 0.89f, 0.97f, 1f, a * 0.73f)
            }
        }
    }
}
