package app.letadlo.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Okružní jízda po souběžné pojezdovce. U obratišť má autobus čas zpomalit. */
internal class AirportShuttle(private val ground: Float) {
    private companion object {
        const val X = -54f
        const val START = 290f
        const val END = 1250f
        const val R = 6f
        // Ze 4 na 12 m/s za 4 s, tedy 32 m na rozjezd i dobrzdění.
        const val STRAIGHT = 8f + (END - START - 64f) / 12f
        const val LEG = STRAIGHT + R * PI.toFloat() / 4f
    }

    val bus = Agent(true, Life.CAR_VARIANTS - 1)
    private var clock = 0f
    private var pace = 1f

    init { reset() }

    fun reset() {
        clock = STRAIGHT - 5.8f
        pace = 1f
        bus.active = true
        bus.state = Agent.NORMAL
        bus.pitch = 0f
        bus.roll = 0f
        bus.y = ground + .055f
        place()
    }

    fun update(dt: Float, flight: FlightModel?) {
        val dx = (flight?.x ?: 0f) - bus.x
        val dz = (flight?.z ?: 0f) - bus.z
        // Před strojem těsně nad pojezdovkou zastavit. Na dráze je hráč vždy dost daleko.
        val blocked = flight != null && flight.y < ground + 8f && abs(dx) < 18f &&
            dx * dx + dz * dz < 32f * 32f && dx * bus.dirX + dz * bus.dirZ > -4f
        pace = (pace + dt * (if (blocked) -.8f else .45f)).coerceIn(0f, 1f)
        if (pace == 0f) return
        clock = (clock + dt * pace) % (2f * LEG)
        place()
    }

    private fun place() {
        val sign = if (clock < LEG) 1f else -1f
        val t = if (clock < LEG) clock else clock - LEG
        val end = if (sign > 0) END else START
        if (t <= STRAIGHT) {
            val a = min(t, STRAIGHT - t)
            val distance = if (a < 4f) a * (4f + a) else 32f + (a - 4f) * 12f
            bus.x = X - sign * R
            bus.z = if (t < STRAIGHT * .5f) end + sign * (distance - END + START) else end - sign * distance
            bus.dirX = 0f
            bus.dirZ = sign
        } else {
            val angle = (t - STRAIGHT) * (4f / R)
            bus.dirX = sign * sin(angle)
            bus.dirZ = sign * cos(angle)
            bus.x = X - R * bus.dirZ
            bus.z = end + R * bus.dirX
        }
        bus.yaw = Rot.yawFor(bus.dirX, bus.dirZ)
    }
}
