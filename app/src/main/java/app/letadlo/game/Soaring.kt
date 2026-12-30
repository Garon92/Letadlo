package app.letadlo.game

import kotlin.math.*

/** Jeden naviják a deterministické sloupce stoupavého vzduchu. Pouze pro větroň. */
internal class Soaring(map: MapType) {
    private val arch = if (map == MapType.CANYONS) Canyon.riverArch(-5) else null
    val target = Goal(GoalKind.THERMAL, 0f, 0f, 0f, 97f)
    var tow = 0f
        private set
    var centreX = 0f
        private set
    var centreZ = 0f
        private set
    var distance = Float.POSITIVE_INFINITY
        private set
    var vario = 0f
        private set
    var rate = 0f
        private set

    fun reset() {
        tow = 0f
        vario = 0f
        distance = Float.POSITIVE_INFINITY
        rate = 0f
    }

    fun launch() { tow = 12f }

    fun towing(dt: Float, roll: Float, pitch: Float, brake: Boolean): Boolean {
        if (brake || pitch < -.33f || abs(roll) > .67f) tow = 0f
        if (tow <= 0f) return false
        tow = max(0f, tow - dt)
        return true
    }

    // Střed prvního stoupáku a nástupy do volného letu leží v ose náletu.
    // Ostatní mají nepravidelné rozestupy, i když mapa pokračuje donekonečna.
    private fun find(x: Float, z: Float) {
        val i = (x / STEP).roundToInt()
        val j = (z / STEP).roundToInt()
        var best = Float.POSITIVE_INFINITY
        for (u in i - 1..i + 1) for (v in j - 1..j + 1) {
            val a: Float
            val b: Float
            if (arch != null && u == 0 && v == -7) {
                a = arch.x + arch.uz * 204f
                b = arch.z - arch.ux * 204f
            } else {
                val axis = u == 0 && v in -1..1
                if (axis && v != 0) continue
                val start = axis || (u == -1 && v == 4) || (u == -2 && v == -3) ||
                    (u == 1 && v == -3) || (u == 0 && v == -4)
                a = STEP * u + if (start) 0f else (Noise.hash01(u, v, 173) - .5f) * 650f
                b = STEP * v + when {
                    axis -> 390f
                    start -> 0f
                    else -> (Noise.hash01(u, v, 292) - .5f) * 650f
                }
            }
            val d = (a - x) * (a - x) + (b - z) * (b - z)
            if (d < best) {
                best = d
                centreX = a
                centreZ = b
            }
        }
        distance = sqrt(best)
    }

    /** Rychlost a výška si vyměňují energii. Variometr odfiltruje účinek přitažení. */
    fun step(f: FlightModel, dt: Float, towed: Boolean): Float {
        find(f.x, f.z)
        target.x = centreX
        target.z = centreZ
        target.y = f.y + 12f
        val v = f.speed
        if (towed) {
            rate = sin(f.pitch) * v
            vario = 0f
            return v + (42f - v) * min(1f, 1.2f * dt)
        }
        val brake = f.airBrake
        val bank = sin(f.bank)
        val lift = if (distance >= 215f) 0f else 8.2f * (1f - World.smoothstep(97f, 215f, distance)) *
            World.smoothstep(25f, 72f, f.altitudeAgl) * (1f - World.smoothstep(3150f, 3650f, f.y))
        val trim = v - f.type.cruise
        val slope = (sin(f.pitch) + trim * .018f).coerceIn(-.85f, .85f)
        val drag = brake * 1.45f
        val accel = -FlightModel.G * slope - drag
        val next = (v + accel * dt).coerceIn(f.type.minSpeed, f.type.maxSpeed)
        val avg = (v + next) * .5f
        // Při dosažení dolního limitu rychlosti už nelze vybrat další výšku.
        val rise = min(slope, ((v - next) / dt - drag) / FlightModel.G) * avg
        vario = lift - (.9f + trim * trim * .0014f + 1.55f * bank * bank + 3.8f * brake)
        rate = rise + vario
        return next
    }

    companion object {
        const val STEP = 1400f
    }
}
