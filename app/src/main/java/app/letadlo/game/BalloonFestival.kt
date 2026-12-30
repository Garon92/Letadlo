package app.letadlo.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Na jezeře se vítr obrací. Polohy jsou funkcí letového času i po návratu o šest sekund. */
internal object BalloonFestival {
    const val X = -2200f
    fun featured(type: AircraftType) = type.airship || type == AircraftType.SPORT

    class Balloon(val dx: Float, val base: Float, val z0: Float, val style: Int, val phase: Float) {
        fun x(t: Float) = X + dx + 9f * sin(t * .154f + phase * .26f)
        fun y(t: Float) = base + 5.2f * sin(t * .213f + phase)
        fun z(t: Float) = z0 + 26f * cos(t * .067f + phase * .18f)

        /** Od kulaté koruny přes hrdlo až po koš. Koule stroje se dotýká i šikmých stěn. */
        fun hit(px: Float, py: Float, pz: Float, r: Float, time: Float): Boolean {
            if (abs(px - X - dx) > 20f + r || abs(pz - z0) > 37f + r || abs(py - base) > 25f + r) return false
            val h = py - y(time)
            if (h > 10.4f + r || h < -19f - r) return false
            val u = px - x(time)
            val v = pz - z(time)
            val d2 = u * u + v * v
            if (d2 > (10.4f + r) * (10.4f + r)) return false
            if (h >= 0f) return d2 + h * h <= (10.4f + r) * (10.4f + r)
            if (h < -14.4f - r) return d2 <= (1.55f + r) * (1.55f + r)
            val radius = max(1.65f + r, minOf(10.2f + r, 12.38f + .74f * h + 1.24f * r))
            return d2 <= radius * radius
        }

        /** Zblízka odpovídají piloti hořákem. V dálce má každý vlastní rytmus. */
        fun heat(time: Float, distance2: Float): Float {
            val t = (time + phase) % (7.2f + .37f * style)
            val pulse = World.smoothstep(0f, .22f, t) * (1f - World.smoothstep(1.65f, 2.45f, t))
            return max(pulse, 1f - World.smoothstep(48f * 48f, 85f * 85f, distance2))
        }
    }

    val fleet = arrayOf(
        Balloon(-49f, 110f, 6540f, 0, .35f),
        Balloon(43f, 95f, 6490f, 1, 5.3f),
        Balloon(116f, 137f, 6377f, 2, 1.1f),
        Balloon(-108f, 65f, 6322f, 3, 3.8f),
        Balloon(-34f, 125f, 6250f, 4, 6.4f),
        Balloon(45f, 115f, 6204f, 0, 4.5f),
        Balloon(-169f, 164f, 6178f, 1, 5.7f),
        Balloon(195f, 67f, 6104f, 4, 1.9f),
        Balloon(-4f, 155f, 6045f, 2, 2.8f),
        Balloon(97f, 194f, 5925f, 3, .5f),
        Balloon(-51f, 81f, 5880f, 1, 7.3f),
        Balloon(56f, 104f, 5790f, 4, 6.1f),
        Balloon(-224f, 113f, 5725f, 3, 1.7f),
        Balloon(-6f, 159f, 5620f, 0, 5.5f),
        Balloon(243f, 129f, 5563f, 2, 4.6f),
        Balloon(137f, 104f, 5473f, 1, 3.1f),
        Balloon(-116f, 192f, 5320f, 2, .8f)
    )

    /** Nadzvednout pohled jen při náletu přímo pod koš, ne při míjení vedle něj. */
    fun lookUp(f: FlightModel, fx: Float, fz: Float): Float {
        if (abs(f.x - X) > 500f || abs(f.z - 5900f) > 900f || f.y > 200f) return 0f
        var lift = 0f
        for (b in fleet) {
            val dy = b.y(f.totalTime) - f.y
            if (dy < 14f || dy > 66f) continue
            val dx = b.x(f.totalTime) - f.x
            val dz = b.z(f.totalTime) - f.z
            val ahead = dx * fx + dz * fz
            val side = abs(dx * fz - dz * fx)
            if (ahead < -50f || ahead > 180f || side > 38f) continue
            val near = World.smoothstep(-50f, 4f, ahead) * (1f - World.smoothstep(42f, 180f, ahead))
            val up = World.smoothstep(14f, 30f, dy) * (1f - World.smoothstep(45f, 66f, dy))
            lift = max(lift, near * up * (1f - World.smoothstep(10f, 38f, side)))
        }
        return lift
    }

    fun hit(x: Float, y: Float, z: Float, r: Float, time: Float): Boolean {
        if (abs(x - X) > 300f || abs(z - 5900f) > 720f || y > 235f || y < 20f) return false
        for (balloon in fleet) if (balloon.hit(x, y, z, r, time)) return true
        return false
    }
}

/** V okamžiku minutí musí koš být přímo nad letadlem. Kontrola i mezi snímky. */
internal class BasketPass {
    private var time = Float.NaN
    private var px = 0f
    private var py = 0f
    private var pz = 0f
    private var last = -3f

    fun reset() {
        time = Float.NaN
        last = -3f
    }

    fun update(f: FlightModel): Boolean {
        if (f.phase != FlightPhase.AIRBORNE || abs(f.x - BalloonFestival.X) > 370f ||
            abs(f.z - 5900f) > 820f || f.y > 200f || f.speed < 15f) {
            time = Float.NaN
            return false
        }
        val passed = !time.isNaN() && f.totalTime - last >= 3f && crossed(f)
        time = f.totalTime
        px = f.x
        py = f.y
        pz = f.z
        if (passed) last = time
        return passed
    }

    private fun crossed(f: FlightModel): Boolean {
        for (b in BalloonFestival.fleet) {
            if (abs(f.z - b.z0) > 130f || abs(f.x - BalloonFestival.X - b.dx) > 115f) continue
            val x = px - b.x(time)
            val z = pz - b.z(time)
            val dx = f.x - b.x(f.totalTime) - x
            val dz = f.z - b.z(f.totalTime) - z
            val along = -(x * dx + z * dz)
            val len2 = dx*dx + dz*dz
            if (along <= 0f || along > len2) continue
            val k = along / len2
            val u = x + dx * k
            val v = z + dz * k
            if (u*u + v*v > 10f * 10f) continue
            val gap = b.y(World.lerp(time, f.totalTime, k)) - 19f - World.lerp(py, f.y, k) - f.type.radius
            if (gap in 0f..14f) return true
        }
        return false
    }
}
