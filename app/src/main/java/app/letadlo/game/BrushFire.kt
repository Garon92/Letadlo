package app.letadlo.game

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** Ohniska na mýtině. Celý pohyb vychází z času letu, i když byl ostrov mimo záběr. */
internal class BrushFire {
    // Místní x, z a poloměr. Žhavý střed a čtyři různě velké ostrůvky hořícího porostu.
    private val beds = floatArrayOf(
        0f, 0f, 7.7f, -8.7f, 3f, 5.2f, 5.6f, 7.6f, 4.6f,
        -3.2f, -8.2f, 5.9f, 9.3f, -3.5f, 4.9f,
    )

    fun draw(out: SoftBatch, x: Float, y: Float, z: Float, time: Float, sinceHit: Float, quality: Int) {
        if (sinceHit >= 7f) return
        val key = Noise.hash(x.toInt(), z.toInt(), 790)
        val seed = Noise.hash01(key, 0, 791)
        val wet = sinceHit.coerceAtLeast(0f)
        val heat = 1f - World.smoothstep(0f, .34f, wet)
        if (heat > 0f) {
            val angle = seed * 6.283f
            val c = cos(angle)
            val s = sin(angle)
            for (i in beds.indices step 3) {
                val px = x + c * beds[i] - s * beds[i + 1]
                val pz = z + s * beds[i] + c * beds[i + 1]
                flames(out, px, y, pz, beds[i + 2], time, key + i, heat, quality)
            }
        }
        if (wet > 0f) steam(out, x, y, z, wet, key, quality)

        // Dva výrony za sekundu. Po zásahu zůstane číslo posledního výronu stejné,
        // jeho stáří ale roste dál. Žádné nové saze zpod páry, žádný přeskočený snímek.
        val clock = (time - wet) * 2f + seed
        val head = floor(clock)
        val firstAge = wet + (clock - head) * .5f
        for (i in 0 until 14) {
            val age = firstAge + .5f * i
            if (age >= 7f) break
            val id = head.toInt() - i
            val shape = Noise.hash01(key, id, 792)
            val spin = Noise.hash01(key, id, 793)
            val u = age / 7f
            val drift = age * (.53f + .47f * u)
            val swirl = spin * 6.283f + age * .86f
            val dx = cos(swirl)
            val dz = sin(swirl)
            val width = (9.1f + 11.6f * u) * (.93f + .2f * shape)
            val px = x + World.WIND_X * drift + dx * width * .27f
            val pz = z + World.WIND_Z * drift + dz * width * .27f
            val py = y + 8.5f + 12.1f * age
            val a = (.92f - .34f * u) * World.smoothstep(0f, .38f, age) *
                (1f - World.smoothstep(5f, 7f, age))
            val grey = .10f + .33f * u + .07f * shape
            out.puff(px, py, pz, width, SoftBatch.SMOKE, shape, grey * 1.08f, grey, grey * .96f, a)
            // Okrajové víry se odvalují od jádra. Při změně kvality je hlavní sloup stejný.
            if (quality == 2 && (id and 1) == 0) {
                val reach = width * .69f
                out.puff(px + dx * reach, py + 2f, pz + dz * reach, width * .7f,
                    SoftBatch.SMOKE, spin, grey + .12f, grey + .1f, grey + .08f, a * .61f)
            }
        }
        if (heat > 0f) {
            out.puff(x, y + 3f, z, 17f, SoftBatch.GLOW, seed, 1f, .34f, .065f,
                heat * (.43f + .055f * sin(time * 9f + key % 19)))
        }
    }

    private fun flames(out: SoftBatch, x: Float, y: Float, z: Float, size: Float, time: Float,
                       key: Int, heat: Float, quality: Int) {
        val seed = Noise.hash01(key, 0, 794)
        val pulse = sin(time * (8f + 3f * seed) + 6.28f * seed)
        val r = size * (1f + .078f * pulse)
        out.puff(x, y + .36f * r, z, r, SoftBatch.FIRE, seed, .56f + .08f * pulse, .15f, .78f, heat)

        // Špičky plamenů se zužují a stáčejí po větru. Žhavé uhlíky vynese proud ještě výš.
        for (j in 0..quality) {
            val h = Noise.hash01(key, j, 795)
            val clock = time * (.79f + .38f * seed) + h * .12f + seed + j * .37f
            val k = clock - floor(clock)
            val shape = Noise.hash01(key + j, floor(clock).toInt(), 796)
            val a = heat * World.smoothstep(0f, .16f, k) * (1f - World.smoothstep(.57f, 1f, k))
            val px = x + (h - .5f) * r + World.WIND_X * k * k
            val pz = z + (shape - .5f) * r + World.WIND_Z * k * k
            val py = y + r * (.41f + 1.67f * k)
            out.puff(px, py, pz, r * (.78f - .56f * k), SoftBatch.FIRE, shape,
                .77f - .54f * k, .18f, 1f, a)
            if (j < quality) {
                val rise = k * (6f + 5f * h)
                val vx = 3.8f * (shape - .37f)
                val vz = 3.8f * (h - .61f)
                val sx = px + vx * k
                val sz = pz + vz * k
                out.streak(sx - .1f * vx, py + rise - 1.45f, sz - .1f * vz, .042f, 0f, 0f,
                    sx, py + rise, sz, .16f, a, 1f, 1f, .59f, .13f, SoftBatch.SPARK)
            }
        }
    }

    private fun steam(out: SoftBatch, x: Float, y: Float, z: Float, wet: Float, key: Int, quality: Int) {
        // První vlna se rozběhne po zemi, pozdější oblaky se zvednou mezi ní a odplouvajícím kouřem.
        for (i in 0 until (5 + quality * 2)) {
            val seed = Noise.hash01(key, i, 797)
            val t = wet - if (i < 5) seed * .12f else .3f + seed * .58f
            val life = 3.8f + seed * 2.1f
            if (t <= 0f || t >= life) continue
            val theta = i * 2.4f + .32f * seed
            val spread = if (i < 5) 3f + 9f * t / (.38f + t) else 4f * seed
            val px = x + World.WIND_X * t + cos(theta) * spread
            val pz = z + World.WIND_Z * t + sin(theta) * spread
            val py = y + 1.7f + t * (if (i < 5) 3.2f + seed * 3f else 8.5f)
            val a = World.smoothstep(0f, .23f, t) * (1f - World.smoothstep(.8f, life, t))
            out.puff(px, py, pz, 6f + t * 2.7f + 3.2f * seed, SoftBatch.SMOKE, seed, 1.16f, 1.22f, 1.29f, a * .88f)
        }
    }
}
