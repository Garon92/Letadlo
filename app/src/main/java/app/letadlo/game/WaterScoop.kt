package app.letadlo.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

enum class ScoopCue { DESCEND, FILL, LIFT, CLIMB, AIM, LEFT, RIGHT, DROP, FALL, MISS, OUT, CLEAR }

/** Hasičský let nad ostrůvky. Vodu nabírá průjezd po hladině, tlačítkem otevřeme nádrž. */
internal class WaterScoop(private val f: FlightModel) {
    private val fire = BrushFire()
    private var site = Islands.cays.lastIndex
    val fireX get() = Islands.cays[site].x
    val fireZ get() = Islands.cays[site].z
    val burning get() = sinceHit < 0f
    val level get() = f.tank
    var ready = false
        private set
    var airborne = false
        private set
    var sinceHit = -1f
        private set
    private var age = 0f
    private var splash = 10f
    private var ox = 0f
    private var oy = 0f
    private var oz = 0f
    private var vx = 0f
    private var vy = 0f
    private var vz = 0f
    var x = 0f
        private set
    var y = 0f
        private set
    var z = 0f
        private set
    private var requested = false
    val camera get() = World.smoothstep(0f, 1.25f, age) * (1f - World.smoothstep(.36f, 2.5f, splash))

    fun reset(restored: Boolean) {
        requested = false
        ready = false
        airborne = false
        age = 0f
        splash = 10f
        if (!restored) {
            site = Islands.cays.lastIndex
            sinceHit = -1f
        }
    }

    /** Událost převezme nejbližší krok simulace. Pauza ani restart ji nesmějí odložit. */
    fun release() {
        if (canDrop()) requested = true
    }

    private fun canDrop() = level >= 1f && !airborne && f.phase == FlightPhase.AIRBORNE && f.altitudeAgl > 3f

    // Odpor vzduchu rozprostře proud podél směru letu. Střed i nápověda používají stejnou dráhu.
    private fun travel(t: Float) = (1f - exp(-.145f * t)) / .145f

    private fun hits(px: Float, pz: Float): Boolean {
        val dx = px - fireX
        val dz = pz - fireZ
        val speed2 = vx * vx + vz * vz
        if (speed2 < 1f) return dx * dx + dz * dz < 32f * 32f
        val side = dx * vz - dz * vx
        val along = dx * vx + dz * vz
        return side * side / (34f * 34f) + along * along / (62f * 62f) <= speed2
    }

    fun update(dt: Float) {
        if (dt <= 0f) return
        if (!burning) {
            sinceHit += dt
            if (sinceHit > 7f && site > 0) {
                site--
                sinceHit = -1f
            }
        }
        if (!airborne) splash += dt
        if (f.onWater && !airborne && f.speed > 12f) f.tank = (level + dt * f.speed / 105f).coerceAtMost(1f)
        if (airborne) {
            age += dt
            val forward = travel(age)
            x = ox + vx * forward
            z = oz + vz * forward
            y = oy + age * (vy - 4.905f * age)
            val surface = f.world.surfaceHeight(x, z)
            if (y <= surface) {
                y = surface
                airborne = false
                splash = 0f
                if (burning && hits(x, z)) sinceHit = 0f
            }
        }
        ready = false
        if (canDrop()) {
            val speed = f.speed * cos(f.pitch)
            vx = speed * sin(f.heading)
            vz = -speed * cos(f.heading)
            vy = f.verticalSpeed - 3f
            val height = f.y - 1.1f
            if (burning && height >= 6f) {
                // Všechny tři mýtiny leží šest metrů nad mořem.
                val time = (vy + sqrt(vy * vy + 19.62f * (height - 6f))) / 9.81f
                val forward = travel(time)
                ready = hits(f.x + vx * forward, f.z + vz * forward)
            }
            if (requested) {
                ready = false
                airborne = true
                age = 0f
                splash = 0f
                ox = f.x
                oy = height
                oz = f.z
                x = ox
                y = oy
                z = oz
                f.tank = 0f
            }
        }
        requested = false
    }

    fun cue(): ScoopCue? = when {
        airborne -> ScoopCue.FALL
        !burning && sinceHit < 4f -> if (site == 0) ScoopCue.CLEAR else ScoopCue.OUT
        burning && splash < 3f -> ScoopCue.MISS
        f.onWater && level < 1f -> ScoopCue.FILL
        f.onWater -> ScoopCue.LIFT
        level < 1f && f.y < 35f && f.floatsOverWater && (f.airTime < 7f || level > 0f) -> ScoopCue.DESCEND
        ready -> ScoopCue.DROP
        level >= 1f && f.y < 39f -> ScoopCue.CLIMB
        level >= 1f && burning -> courseCue()
        else -> null
    }

    private fun courseCue(): ScoopCue? {
        val dx = fireX - f.x
        val dz = fireZ - f.z
        val s = sin(f.travelHeading)
        val c = cos(f.travelHeading)
        val ahead = dx * s - dz * c
        val side = dx * c + dz * s
        if (ahead !in 90f..1180f || abs(side) > ahead) return null
        return when {
            side > 28f -> ScoopCue.RIGHT
            side < -28f -> ScoopCue.LEFT
            else -> ScoopCue.AIM
        }
    }

    fun draw(out: SoftBatch, quality: Int) {
        if (abs(fireX - f.x) < 3400f && abs(fireZ - f.z) < 3400f && sinceHit < 7f) {
            fire.draw(out, fireX, 6f, fireZ, f.totalTime, sinceHit, quality)
        }
        if (!airborne && splash >= 1.5f) return
        val count = if (quality == 0) 13 else 25
        val spread = (age * 2.8f).coerceIn(1f, 11f)
        val fade = 1f - World.smoothstep(.05f, 1.5f, splash)
        val t = splash
        val v = max(1f, sqrt(vx * vx + vz * vz))
        for (i in 0 until count) {
            val a = Noise.hash01(i, 0, 164)
            val b = Noise.hash01(i, 0, 165) - .5f
            val lateral = b * (spread * 2f + t * 31f)
            val ahead = (a - .5f) * (5f * spread + 42f * t)
            val px = x + (ahead * vx - lateral * vz) / v
            val pz = z + (ahead * vz + lateral * vx) / v
            val mix = Noise.hash01(i, 3, 641)
            val py = y + if (airborne) (mix - .4f) * spread else (1f + 13f * t) * mix
            val size = .75f + spread * (.27f + mix * .42f) + t * 8f
            out.puff(px, py, pz, size * 1.9f, SoftBatch.SMOKE, a, .74f, .94f, 1f, .71f * fade)
            if (airborne && i % 2 == 0) {
                val past = max(0f, age - .11f - .20f * mix)
                val step = travel(age) - travel(past)
                val dy = (past - age) * (vy - 4.905f * (past + age))
                // Přechod do ztracena na obou koncích, i když voda padá napříč záběrem.
                val mx = px - vx * step * .38f
                val my = py + dy * .38f
                val mz = pz - vz * step * .38f
                val width = size * .64f
                out.streak(px, py, pz, width * .45f, 0f, a, mx, my, mz, width, .52f, a + 2f, .59f, .90f, 1f)
                out.streak(mx, my, mz, width, .52f, a + 2f, px - vx * step, py + dy, pz - vz * step,
                    width * .45f, 0f, a + 5f, .59f, .90f, 1f)
            }
        }
    }
}
