package app.letadlo.game

import kotlin.math.cos
import kotlin.math.sin

/** Dvě brázdy za schody plováků a vějíř tříště z jejich vnějších boků. */
internal class FloatSpray(private val airliner: Boolean = false) {
    private class Mark {
        var first = false
        var born = 0f
        var x = 0f
        var z = 0f
        var rx = 0f
        var rz = 0f
        var speed = 0f
        var power = 0f
        var kick = 0f
        var distance = 0f
    }

    // Po dobu jedné sekundy uchovat i původní natočení. Špička sleduje každý snímek.
    private val path = Array(36) { Mark() }
    private var head = 0
    private var count = 0
    private var clock = 0f
    private var entry = 0f
    private var distance = 0f
    var intensity = 0f
        private set

    fun reset() {
        count = 0
        clock = 0f
        distance = 0f
        intensity = 0f
    }

    fun update(dt: Float, f: FlightModel) {
        if (dt <= 0f) return
        val power = if (f.onWater || f.onRiver) World.smoothstep(1f, 25f, f.speed) else 0f
        if (count == 0 && power == 0f) return
        clock += dt
        if (power == 0f) {
            intensity = 0f
            if (clock - path[head].born >= 1f) reset()
            return
        }
        val first = intensity == 0f
        if (first) entry = clock
        val tip = path[head]
        if (first || tip.first || tip.born - path[(head + 1) % path.size].born >= 0.030f) {
            head = (head + path.size - 1) % path.size
            count = minOf(count + 1, path.size)
        }
        intensity = power
        distance += f.speed * dt
        val p = path[head]
        p.first = first
        p.born = clock
        p.rx = cos(f.heading)
        p.rz = sin(f.heading)
        val back = -f.gearHeight * sin(f.pitch)
        val right = -f.gearHeight * sin(f.bank)
        p.x = f.x + p.rx * right - p.rz * back
        p.z = f.z + p.rz * right + p.rx * back
        p.speed = f.speed
        p.power = power
        p.kick = World.smoothstep(0f, 4f, -f.touchdownVs) * (1f - World.smoothstep(0f, 0.24f, clock - entry))
        p.distance = distance
    }

    /** Společný konec dvou sousedních úseků, bez alokací při kreslení. */
    private class Strip(private val kind: Int) {
        private var x = 0f
        private var y = 0f
        private var z = 0f
        private var width = 0f
        private var alpha = 0f
        private var v = 0f

        fun add(out: SoftBatch, join: Boolean, px: Float, py: Float, pz: Float, w: Float, a: Float, uv: Float) {
            if (join) out.streak(x, y, z, width, alpha, v, px, py, pz, w, a, uv, 0.87f, 0.97f, 1f, kind)
            x = px; y = py; z = pz
            width = w; alpha = a; v = uv
        }
    }

    private val foam = Strip(SoftBatch.FOAM)
    private val fan = Strip(SoftBatch.STREAK)

    fun draw(out: SoftBatch, quality: Int) {
        if (count < 2) return
        if (airliner) return drawImpact(out, quality)
        for (side in -1..1 step 2) {
            var join = false
            for (i in 0 until count) {
                val p = path[(head + i) % path.size]
                val t = (clock - p.born).coerceAtMost(1f)
                val force = (p.speed / 65f).coerceAtMost(1f)
                // Po vzletu neuseknout vějíř ani pěnu podél hrany posledního čtyřúhelníku.
                val tail = if (intensity > 0f) 1f else World.smoothstep(0f, 0.1f, path[head].born - p.born)
                val fade = (1f - t) * tail
                val axis = side * (SportFloats.OFFSET + (0.50f + 1.65f * force) * t * (1f - 0.32f * t))
                foam.add(out, join,
                    p.x + p.rx * axis - p.rz * 0.25f, World.SEA_LEVEL + 0.06f,
                    p.z + p.rz * axis + p.rx * 0.25f, 0.43f + t * (0.85f + force),
                    p.power * fade * (1f - 0.46f * t), p.distance * 1.6f)

                // Voda vyražená u přídě zprvu přebírá část dopředné rychlosti,
                // rozbíhá se do stran a padá zpět. Po odlepení se dál pohybuje sama.
                if (t <= 0.5f) {
                    val across = side * (SportFloats.OFFSET + 0.36f + t * (2.9f + 6f * force + 2f * p.kick))
                    val forward = 0.72f + p.speed * 0.58f * t / (1f + 3f * t)
                    val x = p.x + p.rx * across + p.rz * forward
                    val z = p.z + p.rz * across - p.rx * forward
                    val vy = 1.65f + 1.95f * force + 1.3f * p.kick
                    val y = World.SEA_LEVEL + 0.09f + t * (vy - 4.9f * t)
                    val a = p.power * tail * (1f - World.smoothstep(0.06f, 0.42f, t))
                    val w = 0.12f + (1f + force + p.kick) * t
                    fan.add(out, join, x, y, z, w, a * 0.72f, p.distance * 3f)
                    if (quality > 0 && i > 0 && a > 0.03f) {
                        val seed = Noise.hash01(p.distance.toInt(), side, 817)
                        val drift = side * t * (seed * 3f - 1f)
                        val px = x + p.rx * drift
                        val pz = z + p.rz * drift
                        out.puff(px, y + w * (seed - 0.5f), pz, w * (1.2f + seed),
                            SoftBatch.SMOKE, seed, 0.86f, 0.96f, 1f, a * 0.49f)
                        if (quality > 1) {
                            val d = side * (0.18f + seed * 0.34f)
                            val py = y + t * (0.9f + seed * 2f)
                            out.streak(px, py, pz, 0.026f, a * 0.64f, p.distance,
                                px + p.rx * d, py + 0.045f * (vy - 9.8f * t), pz + p.rz * d,
                                0.052f, 0f, p.distance + 1f, 0.91f, 0.98f, 1f)
                        }
                    }
                }
                if (t >= 1f) break
                join = !p.first // při odskoku nespojovat dvě různá dosednutí
            }
        }
    }

    /** Při dosednutí dopraváku vodu odhodí obě gondoly, široká brázda zůstává za trupem. */
    private fun drawImpact(out: SoftBatch, quality: Int) {
        for (side in -1..1 step 2) {
            var join = false
            for (i in 0 until count) {
                val p = path[(head + i) % path.size]
                val t = (clock - p.born).coerceIn(0f, 1f)
                val force = minOf(1f, p.speed / 69f)
                val a = p.power * (1f - World.smoothstep(.35f, 1f, t))
                val across = side * (3.4f + t * (7.5f + 6f * force))
                foam.add(out, join,
                    p.x + p.rx * across, World.SEA_LEVEL + .11f, p.z + p.rz * across,
                    3.8f + 4f * t, a, p.distance * .62f)
                val forward = 1.8f + t * p.speed * .34f / (1f + 1.3f * t)
                val spread = side * (6.2f + t * (7f + 13f * force + 6f * p.kick))
                val x = p.x + p.rx * spread + p.rz * forward
                val z = p.z + p.rz * spread - p.rx * forward
                val vy = 3.8f + force * 6.1f + p.kick * 6f
                val y = World.SEA_LEVEL + .17f + t * (vy - 4.9f * t)
                val width = .65f + t * (2.1f + 2.8f * force)
                fan.add(out, join, x, y, z, width, .86f * a, p.distance * .68f)
                if (a > .025f && i % (if (quality == 0) 3 else 1) == 0) {
                    val seed = Noise.hash01(p.distance.toInt(), side, 527)
                    val lateral = t * (seed - .45f) * 9f
                    val sx = x + lateral * p.rx
                    val sz = z + lateral * p.rz
                    val sy = y + width * (seed - .52f)
                    out.puff(sx, sy, sz, width * (1.3f + seed), SoftBatch.SMOKE, seed, .83f, .94f, 1f, a * .72f)
                    if (quality == 2) {
                        val h = .07f + .085f * seed
                        out.streak(sx, sy, sz, h, a, p.distance,
                            sx + p.rx * h * 6f * side, sy + h * 7f, sz + p.rz * h * 6f * side,
                            .035f, 0f, p.distance + 1f, .9f, .97f, 1f)
                    }
                }
                if (t >= 1f) break
                join = !p.first
            }
        }
    }
}
