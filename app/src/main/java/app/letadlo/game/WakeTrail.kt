package app.letadlo.game

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Dvě vlny, které zůstávají na místě průletu a rozbíhají se do stran.
 * Ukládají se vzorky dráhy, ne samostatné částice. Zatáčka tak neotáčí starou stopu.
 */
internal class WakeTrail(private val boat: Boolean = false) {
    private class Sample {
        var x = 0f
        var z = 0f
        var rightX = 0f
        var rightZ = 0f
        var birth = 0f
        var distance = 0f
        var power = 0f
    }

    private val life = if (boat) 5f else 1.65f
    private val samples = Array(if (boat) 24 else 52) { Sample() }
    private val interval = life / (samples.size - 2)
    private var head = 0
    private var size = 0
    private var clock = 0f
    private var scale = 1f
    var intensity = 0f
        private set

    fun reset() {
        size = 0
        head = 0
        intensity = 0f
        clock = 0f
    }

    fun fly(dt: Float, f: FlightModel) {
        val h = f.y - World.SEA_LEVEL - f.gearHeight
        val reach = WaterRun.ceiling(f.type) * 1.55f
        val power = if (f.phase != FlightPhase.AIRBORNE || h >= reach || f.speed < 3f ||
            !f.world.isWater(f.x, f.z)) 0f
        else (1f - World.smoothstep(0f, reach, h)) * World.smoothstep(3f, 27f, f.speed)
        scale = when (f.type) {
            AircraftType.DRONE -> 0.21f
            AircraftType.AIRLINER, AircraftType.BOMBER -> 2.3f
            AircraftType.FIGHTER -> 1.35f
            AircraftType.AIRSHIP -> 1.7f
            else -> 1f
        }
        update(dt, f.x, f.z, f.heading, power)
    }

    fun sail(dt: Float, b: Boat) {
        val x = b.x - 2.1f * sin(b.heading)
        val z = b.z + 2.1f * cos(b.heading)
        update(dt, x, z, b.heading, if (b.hold) 0f else if (b.sail) 0.65f else 0.98f)
    }

    private fun update(dt: Float, x: Float, z: Float, heading: Float, power: Float) {
        if (dt <= 0f) return
        clock += dt
        if (size == 0 && power <= 0f) return
        // Nultý vzorek je pohyblivá špička. Upevní se až po uplynutí intervalu.
        if (size > 1) {
            val prev = samples[(head + 1) % samples.size]
            if (samples[head].birth - prev.birth >= interval) advance()
        } else if (size > 0) advance()
        if (size == 0) size = 1
        val tip = samples[head]
        val prev = samples[(head + 1) % samples.size]
        val dx = x - prev.x
        val dz = z - prev.z
        tip.distance = if (size == 1) 0f else prev.distance + sqrt(dx * dx + dz * dz)
        tip.x = x
        tip.z = z
        tip.rightX = cos(heading)
        tip.rightZ = sin(heading)
        tip.birth = clock
        tip.power = power
        intensity = power
        if (power > 0f) lastActive = clock
        if (clock - lastActive > life) reset()
    }

    private var lastActive = 0f

    private fun advance() {
        head = (head + samples.size - 1) % samples.size
        size = minOf(size + 1, samples.size)
    }

    fun draw(out: SoftBatch, mist: Boolean) {
        if (size < 2) return
        for (side in -1..1 step 2) {
            var px = 0f
            var pz = 0f
            var width = 0f
            var alpha = 0f
            var uv = 0f
            for (i in 0 until size) {
                val p = samples[(head + i) % samples.size]
                val age = ((clock - p.birth) / life).coerceIn(0f, 1f)
                val spread = if (boat) 0.65f + 6.5f * age else scale * (0.65f + age * (34f - 18f * age))
                val x = p.x + side * spread * p.rightX
                val z = p.z + side * spread * p.rightZ
                val w = if (boat) 0.53f + age * 1.4f else scale * (1.1f + age * 4f)
                val onset = if (boat) 1f else World.smoothstep(0f, 0.034f, age)
                val a = onset * p.power * (1f - age) * (1f - age)
                val v = p.distance / scale
                if (i > 0 && (a > 0.01f || alpha > 0.01f)) {
                    out.streak(px, 0.065f, pz, width, alpha, uv, x, 0.065f, z, w, a, v,
                        0.84f, 0.96f, 1f, SoftBatch.FOAM)
                }
                if (!boat && mist && i > 0 && age < 0.48f && a > 0.1f) {
                    val seed = Noise.hash01(p.distance.toInt(), side, 74)
                    val rise = max(0f, 1f - 13f * (age - 0.16f) * (age - 0.16f))
                    val radius = scale * (0.82f + 2.3f * age + 0.46f * seed)
                    out.puff(x, scale * rise * a * (0.8f + seed), z, radius,
                        SoftBatch.SMOKE, seed, 0.82f, 0.94f, 1f, a * rise * 0.65f)
                }
                px = x
                pz = z
                width = w
                alpha = a
                uv = v
                if (age >= 1f) break
            }
        }
    }
}
