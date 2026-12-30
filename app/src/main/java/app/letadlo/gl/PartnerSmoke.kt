package app.letadlo.gl

import app.letadlo.game.AiPlane
import kotlin.math.cos
import kotlin.math.sin

/** Stopa samostatného akrobata. Už při odpočtu je vidět, odkud přilétá. */
internal class PartnerSmoke(plane: AiPlane) {
    companion object {
        const val N = 48
        const val LIFE = 3.5f
        private const val STEP = 0.08f
    }

    val color = floatArrayOf(0.06f, 0.72f, 1f)
    val points = FloatArray(N * 4)
    val tip = FloatArray(3)
    var head = 0
        private set
    private var elapsed = 0f

    init { reset(plane) }

    fun reset(p: AiPlane) {
        head = 0
        elapsed = 0f
        tail(p)
        for (i in 0 until N) {
            val age = (N - i) * STEP
            val behind = age * p.speed
            points[4 * i] = tip[0] - behind * sin(p.heading)
            points[4 * i + 1] = tip[1]
            points[4 * i + 2] = tip[2] + behind * cos(p.heading)
            points[4 * i + 3] = age
        }
    }

    fun update(p: AiPlane, dt: Float) {
        tail(p)
        for (i in 0 until N) points[4 * i + 3] += dt
        elapsed += dt
        if (elapsed < STEP) return
        elapsed -= STEP
        tip.copyInto(points, head * 4)
        points[head * 4 + 3] = 0f
        head = (head + 1) % N
    }

    private fun tail(p: AiPlane) {
        val back = 3.9f * cos(p.pitch)
        tip[0] = p.x - back * sin(p.heading)
        tip[1] = p.y + 0.6f - 3.9f * sin(p.pitch)
        tip[2] = p.z + back * cos(p.heading)
    }
}
