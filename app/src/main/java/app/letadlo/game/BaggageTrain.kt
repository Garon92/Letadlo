package app.letadlo.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Tahač se dvěma vozíky. Do zatáčky každý vozík zatáhne oj předchozího dílu. */
internal class BaggageTrain(private val ground: Float) {
    companion object {
        const val X = -72f
        const val R = 4.65f
        const val END = 916f
        const val START = 201f
        const val DRAWBAR = 2.5f
        private const val STRAIGHT = END - START
        private const val LEG = STRAIGHT + R * PI.toFloat()
    }

    val units = Array(3) { Agent(true, it) }
    private var along = 0f
    private var velocity = 0f

    init { reset() }

    fun reset() {
        along = END - 806f
        velocity = 7f
        for ((i, a) in units.withIndex()) {
            a.state = Agent.NORMAL
            a.active = true
            a.x = X - R
            a.z = END - along + if (i == 0) 0f else 4.3f + (i - 1) * 4f
            a.y = ground + .105f
            a.dirX = 0f
            a.dirZ = -1f
            a.yaw = 0f
            a.pitch = 0f
            a.roll = 0f
        }
    }

    fun update(dt: Float, flight: FlightModel?) {
        for (a in units) if (!a.active || a.state != Agent.NORMAL) return
        val tug = units[0]
        val dx = (flight?.x ?: 0f) - tug.x
        val dz = (flight?.z ?: 0f) - tug.z
        val blocked = flight != null && flight.y < ground + 8f && abs(dx) < 14f &&
            dx * dx + dz * dz < 24f * 24f && dx * tug.dirX + dz * tug.dirZ > -2f

        val d = along % LEG
        val toBend = min(d, STRAIGHT - d)
        val speed = if (blocked) 0f else 2.4f + 4.6f * World.smoothstep(0f, 19f, toBend)
        velocity += (speed - velocity).coerceIn(-4f * dt, 2.8f * dt)
        if (velocity == 0f) return
        along = (along + dt * velocity) % (2f * LEG)

        val sign = if (along < LEG) 1f else -1f
        val s = along % LEG
        val end = if (sign > 0) START else END
        if (s < STRAIGHT) {
            tug.x = X - sign * R
            tug.z = end + sign * (STRAIGHT - s)
            tug.dirX = 0f
            tug.dirZ = -sign
        } else {
            val a = (s - STRAIGHT) / R
            tug.dirX = sign * sin(a)
            tug.dirZ = -sign * cos(a)
            tug.x = X + R * tug.dirZ
            tug.z = end - R * tug.dirX
        }
        tug.yaw = Rot.yawFor(tug.dirX, tug.dirZ)
        for (i in 1 until units.size) {
            val front = units[i - 1]
            val hitch = if (i == 1) 1.8f else 1.5f
            val hx = front.x - hitch * front.dirX
            val hz = front.z - hitch * front.dirZ
            val a = units[i]
            val x = hx - a.x
            val z = hz - a.z
            val inv = 1f / sqrt(x*x + z*z).coerceAtLeast(.001f)
            a.dirX = x * inv
            a.dirZ = z * inv
            a.x = hx - DRAWBAR * a.dirX
            a.z = hz - DRAWBAR * a.dirZ
            a.yaw = Rot.yawFor(a.dirX, a.dirZ)
        }
    }
}
