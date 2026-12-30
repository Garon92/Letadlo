package app.letadlo.game

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Rozloží výbuchy, požáry, kouř a stopy střel na měkké částice ([SoftBatch]). Tvar každého
 * výbuchu plyne jen z jeho místa a stáří, nic dalšího se mezi snímky nepamatuje.
 */
class SoftEffects(private val out: SoftBatch) {

    private companion object {
        const val FLASH = 0.16f
        const val GRAVITY = 9.81f
    }

    private fun rand(key: Int, i: Int, k: Int) = Noise.hash01(key + i * 131, k, 977)
    private fun ramp(a: Float, b: Float, x: Float) = World.smoothstep(a, b, x)

    /** Od středu rotoru utíká po zemi prach nebo vodní tříšť. Při rozletu zůstává za strojem. */
    fun downwash(f: FlightModel, time: Float) {
        if (f.phase == FlightPhase.CRASHED || f.rotorSpin < 0.45f || f.speed >= 28f) return
        val ground = f.world.groundHeight(f.x, f.z)
        val water = ground < World.SEA_LEVEL
        val y = max(ground, World.SEA_LEVEL)
        val h = f.y - f.gearHeight - y
        val strength = ramp(0.45f, 1f, f.rotorSpin) * (1f - ramp(2f, if (water) 30f else 14f, h)) * (1f - ramp(7f, 28f, f.speed))
        if (strength < 0.01f) return
        val alpha = strength * when {
            water -> 0.55f
            f.world.onRunway(f.x, f.z) -> 0.19f
            else -> 0.41f
        }
        val dx = sin(f.heading) * f.speed
        val dz = -cos(f.heading) * f.speed
        for (i in 0 until 18) {
            val seed = rand(51, i, 1)
            val clock = time * (0.95f + 0.32f * seed) + rand(51, i, 2)
            val age = clock - floor(clock)
            val theta = i * 2.4f + 0.35f * age
            val radius = 3.3f + age * (6f + 3f * seed)
            val a = alpha * ramp(0f, 0.23f, age) * (1f - ramp(0.4f, 1f, age))
            val x = f.x + cos(theta) * radius - dx * age * 0.65f
            val z = f.z + sin(theta) * radius - dz * age * 0.65f
            out.puff(x, y + 0.1f + age * age, z, 1.15f + age * 2.35f, SoftBatch.SMOKE, seed,
                if (water) 0.79f else 0.73f, if (water) 0.94f else 0.61f, if (water) 1f else 0.47f, a)
        }
    }

    /** Forsáž. Žhavý střed a slábnoucí rázové vlny pevně v ose trysky i v zatáčce. */
    fun afterburner(body: FloatArray, speed: Float, time: Float, airBrake: Float = 0f) {
        val dx = body[8]
        val dy = body[9]
        val dz = body[10]
        val x = body[12] + dx * 7.72f - body[4] * 0.05f
        val y = body[13] + dy * 7.72f - body[5] * 0.05f
        val z = body[14] + dz * 7.72f - body[6] * 0.05f
        val power = 1f - airBrake
        val thrust = (0.32f + 0.68f * speed) * power
        val length = (1.1f + 4.4f * speed) * (1f + 0.045f * sin(time * 31f)) * power
        out.puff(x, y, z, 1.42f, SoftBatch.GLOW, 0f, 1f, 0.32f, 0.06f, 0.53f + 0.30f * thrust - 0.34f * airBrake)
        if (power < 0.01f) return
        out.streak(x, y, z, 0.61f, 0.96f * power, 0f,
            x + dx * length, y + dy * length, z + dz * length, 0.18f, 0f, 1f,
            1f, 0.48f, 0.18f, SoftBatch.SPARK)
        for (i in 0..4) {
            val t = (i + 0.25f) * 0.19f
            val offset = length * t
            out.puff(x + dx * offset, y + dy * offset, z + dz * offset,
                0.66f - 0.22f * t, SoftBatch.GLOW, 0f, 1f - t * 0.48f, 0.74f, 0.57f + t * 0.43f,
                (1f - t) * (0.50f * power + 0.55f * thrust))
        }
    }

    /** Výbuch: záblesk, ohnivé chuchvalce chladnoucí v kouř, jiskry a prach (nad vodou tříšť). */
    fun blast(b: Blast, detail: Boolean) {
        val t = b.age
        val s = b.size
        val key = Noise.hash(b.x.toInt(), b.z.toInt(), 5)
        val end = 1f - ramp(Combat.BLAST_LIFE * 0.62f, Combat.BLAST_LIFE, t)
        if (t < FLASH) {
            val k = t / FLASH
            out.puff(b.x, b.y + 5f * s, b.z, (26f + 22f * k) * s, SoftBatch.GLOW, 0f, 1f, 0.84f, 0.58f, 1f - k * k)
        }

        // ohnivé chuchvalce: rozletí se, zpomalí, stoupají a chladnou v tmavý kouř
        val fireballs = if (detail) 14 else 7
        for (i in 0 until fireballs) {
            val h = rand(key, i, 1)
            val h2 = rand(key, i, 2)
            val h3 = rand(key, i, 3)
            val age = t - 0.07f * h3
            if (age <= 0f) continue
            val around = (2.0 * PI * (i + 0.7 * h) / fireballs).toFloat()
            val up = (if (b.surface == Blast.AIR) -1.2f else 0.1f) + (if (b.surface == Blast.AIR) 2.4f else 1.2f) * h2
            val spread = (7f + 11f * h3) * s * (1f - exp(-4.2f * age))
            val grown = 1f - exp(-6f * age)
            val size = ((4.6f + 4.2f * h) * (0.35f + 0.65f * grown) + 2.3f * age) * s
            var y = b.y + sin(up) * spread + (2f + 2.6f * h2) * sqrt(s) * age + 2f * s
            if (b.surface != Blast.AIR) y = max(y, b.y + size * 0.62f)
            val heat = (1f - age / (0.45f + 0.95f * h2)).coerceIn(0f, 1f)
            val soot = 0.11f + 0.05f * h + 0.035f * age
            val alpha = 0.96f * (1f - ramp(0.9f + 1.2f * h, 4.6f, age)) * end
            out.puff(
                b.x + cos(around) * cos(up) * spread + World.WIND_X * age, y, b.z + sin(around) * cos(up) * spread + World.WIND_Z * age,
                size, SoftBatch.FIRE, h3, heat, soot, 0f, alpha,
            )
        }

        // sloup kouře, který z místa výbuchu ještě chvíli stoupá
        val column = if (detail) 6 else 3
        for (i in 0 until column) {
            val age = t - 0.28f - 0.24f * i
            if (age <= 0f) continue
            val h = rand(key, i, 4)
            val size = (4.6f + 3.6f * age) * s
            val a = 0.52f * ramp(0f, 0.5f, age) * (1f - ramp(1.8f, 4.8f, age)) * end
            val c = 0.13f + 0.05f * age
            out.puff(
                b.x + (h - 0.5f) * 9f * s + World.WIND_X * age, b.y + (4f + 5.2f * age) * s, b.z + (rand(key, i, 5) - 0.5f) * 9f * s + World.WIND_Z * age,
                size, SoftBatch.SMOKE, h, c * 1.05f, c, c * 0.96f, a,
            )
        }

        if (b.surface != Blast.AIR && t < 3f) skirt(b, key, t, if (detail) 11 else 6)

        // jiskry a žhavé úlomky po balistických drahách
        if (t < 1.4f) {
            for (i in 0 until if (detail) 14 else 6) {
                val life = 0.55f + 0.8f * rand(key, i, 6)
                if (t > life) continue
                val around = (2.0 * PI * rand(key, i, 7)).toFloat()
                val up = 0.25f + 1.2f * rand(key, i, 8)
                val v = (26f + 44f * rand(key, i, 9)) * sqrt(s)
                val a = 1f - t / life
                val now = flight(v, t)
                val before = flight(v, max(0f, t - 0.07f))
                val y1 = b.y + sin(up) * now - 0.5f * GRAVITY * t * t
                if (y1 < b.y && b.surface != Blast.AIR) continue
                val back = max(0f, t - 0.07f)
                val c = cos(around) * cos(up)
                val d = sin(around) * cos(up)
                out.streak(
                    b.x + c * before, b.y + sin(up) * before - 0.5f * GRAVITY * back * back, b.z + d * before, 0.06f * s, 0f, 0f,
                    b.x + c * now, y1, b.z + d * now, 0.24f * s, a, 1f, 1f, 0.72f, 0.30f, SoftBatch.SPARK,
                )
            }
        }
    }

    /** Dráha úlomku brzděného vzduchem. */
    private fun flight(v: Float, t: Float) = v * (1f - exp(-1.3f * t)) / 1.3f

    /** Prach rozlétnutý po zemi; nad vodou bílá tříšť vystříknutá vzhůru. */
    private fun skirt(b: Blast, key: Int, t: Float, n: Int) {
        val s = b.size
        val water = b.surface == Blast.WATER
        for (i in 0 until n) {
            val h = rand(key, i, 10)
            val h2 = rand(key, i, 11)
            val around = (2.0 * PI * (i + 0.8 * h) / n).toFloat()
            if (water) {
                val v = (15f + 17f * h2) * sqrt(s)
                val y = v * t - 0.5f * GRAVITY * t * t
                val size = (2f + 4.5f * t) * s
                if (y < -size * 0.4f) continue
                val out2 = (1.5f + 7f * h) * s * (0.3f + t)
                val a = 0.75f * ramp(0f, 0.12f, t) * (1f - ramp(0.8f, 2.6f, t))
                out.puff(b.x + cos(around) * out2, b.y + max(y, size * 0.5f), b.z + sin(around) * out2, size, SoftBatch.SMOKE, h, 0.90f, 0.95f, 1f, a)
            } else {
                val dx = cos(around) * (17f + 13f * h) * s * (1f - exp(-2.4f * t))
                val dz = sin(around) * (17f + 13f * h) * s * (1f - exp(-2.4f * t))
                val size = (3f + 5.5f * (1f - exp(-1.4f * t))) * s
                val a = 0.58f * ramp(0f, 0.1f, t) * (1f - ramp(0.5f, 2.8f, t))
                val ground = b.y + (b.slopeX * dx + b.slopeZ * dz).coerceIn(-22f * s, 22f * s)
                out.puff(b.x + dx, ground + size * 0.5f, b.z + dz, size, SoftBatch.SMOKE, h, b.dust[0], b.dust[1], b.dust[2], a)
            }
        }
    }

    /** Hořící trosky: olizující plameny a teplá záře kolem. */
    fun fire(f: Fire, time: Float, detail: Boolean) {
        val fade = ramp(0f, 0.7f, f.age) * (1f - ramp(Combat.FIRE_LIFE * 0.7f, Combat.FIRE_LIFE, f.age))
        if (fade <= 0.01f) return
        val s = f.size * (0.5f + 0.5f * fade)
        val key = Noise.hash(f.x.toInt(), f.z.toInt(), 6)
        out.puff(
            f.x, f.y + s * 0.6f, f.z, s * 2.1f, SoftBatch.GLOW, 0f,
            1f, 0.42f, 0.13f, 0.34f * fade * (0.85f + 0.15f * sin(time * 17f + f.x)),
        )
        val flames = if (detail) 8 else 5
        for (i in 0 until flames) {
            val h = rand(key, i, 1)
            val h2 = rand(key, i, 2)
            val cycle = time * (0.8f + 0.5f * h) + h2
            val k = cycle - floor(cycle)
            val seed = (h + floor(cycle) * 0.37f).let { it - floor(it) }
            val side = (1f - 0.55f * k) * s
            out.puff(
                f.x + (h - 0.5f) * side + World.WIND_X * k * k * s * 0.16f, f.y + s * (0.18f + 1.5f * k),
                f.z + (h2 - 0.5f) * side + World.WIND_Z * k * k * s * 0.16f, s * (0.55f - 0.32f * k),
                SoftBatch.FIRE, seed, 1f - 0.72f * k, 0.12f, 1f, 0.95f * fade * ramp(0f, 0.14f, k) * (1f - ramp(0.6f, 1f, k)),
            )
        }
    }

    /** Šířka stopy střely podle stáří. */
    private fun trailWidth(size: Float, age: Float) = size * (0.3f + 0.85f * sqrt(age))
    private fun trailAlpha(k: Float) = 0.72f * (1f - k) * (1f - k)

    fun puff(p: Puff) {
        val k = min(1f, p.age / p.life)
        if (p.trail) {
            val k0 = min(1f, (p.age + p.lead) / p.life)
            val w = trailWidth(p.size, p.age)
            val a = trailAlpha(k)
            out.streak(
                p.fromX, p.fromY, p.fromZ, trailWidth(p.size, p.age + p.lead), if (p.first) 0f else trailAlpha(k0), p.along - p.length,
                p.x, p.y, p.z, w, a, p.along, 0.93f, 0.92f, 0.90f,
            )
            // pruh je vidět z boku, chuchvalec při pohledu podél stopy (rakety z kabiny)
            out.puff(p.x, p.y, p.z, w * 1.35f, SoftBatch.SMOKE, p.seed, 0.93f, 0.92f, 0.90f, a * 0.62f)
        } else if (p.dark) {
            val c = 0.09f + 0.17f * k
            out.puff(
                p.x, p.y, p.z, p.size * (0.55f + 0.6f * p.age), SoftBatch.SMOKE, p.seed, c * 1.05f, c, c * 0.96f,
                0.74f * ramp(0f, 0.7f, p.age) * (1f - ramp(0.4f, 1f, k)),
            )
        } else {
            out.puff(
                p.x, p.y, p.z, p.size * (0.6f + 1.4f * p.age), SoftBatch.SMOKE, p.seed, 0.97f, 0.97f, 0.98f,
                0.66f * (1f - k) * (1f - k * 0.5f),
            )
        }
    }

    /** Úsek stopy od posledního dílu ke střele, která ještě letí. */
    fun trailHead(t: SmokeTrail, x: Float, y: Float, z: Float) {
        val dx = x - t.x
        val dy = y - t.y
        val dz = z - t.z
        val l = sqrt(dx * dx + dy * dy + dz * dz)
        out.streak(
            t.x, t.y, t.z, trailWidth(t.size, t.time), if (t.length == 0f) 0f else trailAlpha(t.time / t.life), t.length,
            x, y, z, trailWidth(t.size, 0f), trailAlpha(0f), t.length + l, 0.93f, 0.92f, 0.90f,
        )
    }

    /** Hořící motor rakety. */
    fun exhaust(r: Rocket) {
        val v = sqrt(r.vx * r.vx + r.vy * r.vy + r.vz * r.vz).coerceAtLeast(1f)
        val x = r.x - r.vx / v * 1.4f
        val y = r.y - r.vy / v * 1.4f
        val z = r.z - r.vz / v * 1.4f
        out.puff(x, y, z, 1.7f, SoftBatch.GLOW, 0f, 1f, 0.62f, 0.26f, 0.95f)
        out.streak(
            x - r.vx / v * 6f, y - r.vy / v * 6f, z - r.vz / v * 6f, 0.05f, 0f, 0f,
            x, y, z, 0.42f, 1f, 1f, 1f, 0.70f, 0.32f, SoftBatch.SPARK,
        )
    }
}
