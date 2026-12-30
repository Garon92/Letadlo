package app.letadlo.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/** Dvě protiběžné kabiny v bočním údolí. Stejná dráha pro obraz, kolize i návrat po pádu. */
internal object Cableway {
    const val WEST = 772f
    const val EAST = 2232f
    const val Z = -4231f
    const val OFFSET = 7f
    const val MID = (EAST + WEST) * .5f
    const val SIGNAL = 3.5f
    const val MARKERS = 16
    private const val LENGTH = EAST - WEST
    private const val MEET = 6.05f
    private const val TRAVEL = 142f
    private const val RAMP = 4f
    private const val LEG = TRAVEL + 8f
    private const val SPEED = (LENGTH - 8f) / (TRAVEL - RAMP)

    fun height(x: Float): Float {
        val t = (x - WEST) / LENGTH
        return 256f + t * (497f - 160f * (1f - t))
    }

    /** Plynulé dobrzdění, nástup a rozjezd opačným směrem bez skoku na koncích trati. */
    fun redX(time: Float): Float {
        val u = (time + TRAVEL * .5f - MEET) % (2f * LEG)
        val t = (if (u >= LEG) TRAVEL + LEG - u else u).coerceIn(0f, TRAVEL)
        return when {
            t < RAMP -> WEST + 4f + SPEED * t * t / (2f * RAMP)
            t > TRAVEL - RAMP -> EAST - 4f - SPEED * (TRAVEL - t) * (TRAVEL - t) / (2f * RAMP)
            else -> MID + SPEED * (t - TRAVEL * .5f)
        }
    }

    fun start(f: FlightModel) {
        val angle = FlightModel.rad(-133f)
        f.placeInAir(MID - 395f * sin(angle), height(MID) - 18f, Z + 395f * cos(angle), angle, 52f)
    }

    /** Při náletu nechat v horní části výhledu místo i pro míjející se kabiny. */
    fun lookUp(f: FlightModel, fx: Float, fz: Float): Float {
        if (abs(fz) < .25f || abs(f.z - Z) > 200f) return 0f
        val distance = (Z - f.z) / fz
        if (distance < -85f || distance > 200f) return 0f
        val x = f.x + fx * distance
        if (x <= WEST || x >= EAST) return 0f
        val above = height(x) - f.y
        return World.smoothstep(-85f, -8f, distance) * World.smoothstep(200f, 60f, distance) *
            World.smoothstep(1f, 12f, above) * World.smoothstep(58f, 24f, above) *
            World.smoothstep(.25f, .52f, abs(fz)) * World.smoothstep(10f, 40f, f.speed)
    }

    fun hit(x: Float, y: Float, z: Float, r: Float): Boolean {
        val dz = abs(z - Z)
        if (dz > 12f + r || x < WEST - 12f - r || x > EAST + 12f + r) return false
        if (abs(x - WEST) <= 12f + r && CableStation.hit(x - WEST, y - 256f, dz, r, false)) return true
        if (abs(x - EAST) <= 12f + r && CableStation.hit(EAST - x, y - 753f, dz, r, true)) return true
        if (x < WEST || x > EAST) return false
        val dy = y - height(x)
        if (abs(dy) > (r + 4.5f) * 1.12f) return false
        // Kolmá vzdálenost od tečny nosného lana nebo značeného horního vedení.
        val slope = (337f + 320f * (x - WEST) / LENGTH) / LENGTH
        val k = 1f / (1f + slope * slope)
        val radius = r + .16f
        val d = dz - OFFSET
        if (d * d + dy * dy * k <= radius * radius) return true
        if (dz > r + .85f) return false
        val sy = dy - SIGNAL
        if (dz * dz + sy * sy * k <= radius * radius) return true
        val marker = round((x - WEST) * MARKERS / LENGTH)
        if (marker <= 0f || marker >= MARKERS) return false
        val center = WEST + marker * LENGTH / MARKERS
        val dx = x - center
        val h = y - height(center) - SIGNAL
        return dx * dx + h * h + dz * dz <= (r + .85f) * (r + .85f)
    }

    fun hitCar(x: Float, y: Float, z: Float, r: Float, time: Float): Boolean {
        if (abs(z - Z) > OFFSET + 1.75f + r || x < WEST - r || x > EAST + r) return false
        val red = redX(time)
        return car(x - red, y - height(red), z - Z + OFFSET, r) ||
            car(x - (2f * MID - red), y - height(2f * MID - red), z - Z - OFFSET, r)
    }

    private fun car(x: Float, y: Float, z: Float, r: Float): Boolean {
        val dx = abs(x)
        val dz = abs(z)
        if (dx > 2.8f + r || dz > 1.75f + r || y < -6.8f - r || y > .81f + r) return false
        val a = (dx - 2.8f).coerceAtLeast(0f)
        val b = y - y.coerceIn(-6.8f, -3.4f)
        val c = (dz - 1.75f).coerceAtLeast(0f)
        return a * a + b * b + c * c <= r * r || dx < 1.45f + r && dz < .38f + r && y >= -3.4f - r
    }
}
