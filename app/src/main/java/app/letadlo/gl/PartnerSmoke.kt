package app.letadlo.gl

import app.letadlo.game.AiPlane
import app.letadlo.game.AircraftType
import kotlin.math.cos
import kotlin.math.sin

/** Stopa samostatného akrobata. Už při odpočtu je vidět, odkud přilétá. */
internal class PartnerSmoke(val plane: AiPlane, val color: FloatArray = floatArrayOf(.06f, .72f, 1f)) {
    companion object {
        // Deset dílů stopy přesně vyplní jednu periodu textury.
        const val N = 50
    }

    private val jet = plane.type == AircraftType.FIGHTER
    private val length = if (jet) 11.6f else 3.9f
    private val step = if (jet) .04f else .08f
    val life = if (jet) 1.65f else 3.5f
    var remaining = life
        private set
    val points = FloatArray(N * 4)
    val tip = FloatArray(3)
    var head = 0
        private set
    private var elapsed = 0f

    init { reset(plane) }

    fun reset(p: AiPlane) {
        head = 0
        remaining = life
        elapsed = 0f
        tail(p)
        for (i in 0 until N) {
            val age = (N - i) * step
            val behind = age * p.speed
            points[4 * i] = tip[0] - behind * sin(p.heading)
            points[4 * i + 1] = tip[1]
            points[4 * i + 2] = tip[2] + behind * cos(p.heading)
            points[4 * i + 3] = age
        }
    }

    fun update(p: AiPlane, dt: Float, emitting: Boolean = true) {
        if (remaining <= 0f) return
        for (i in 0 until N) points[4 * i + 3] += dt
        if (!emitting) {
            remaining -= dt
            return
        }
        tail(p)
        elapsed += dt
        if (elapsed < step) return
        elapsed %= step
        tip.copyInto(points, head * 4)
        points[head * 4 + 3] = 0f
        head = (head + 1) % N
    }

    private fun tail(p: AiPlane) {
        val back = length * cos(p.pitch)
        tip[0] = p.x - back * sin(p.heading)
        tip[1] = p.y - length * sin(p.pitch) + if (jet) 0f else .6f
        tip[2] = p.z + back * cos(p.heading)
    }
}
