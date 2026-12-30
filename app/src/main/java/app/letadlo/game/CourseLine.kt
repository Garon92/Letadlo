package app.letadlo.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Souřadnice v rovině cíle. Jednotka je poloměr kruhu nebo polovina šířky brány. */
internal object CourseLine {
    fun error(g: Goal, across: Float, above: Float): Float =
        (if (g.kind == GoalKind.GATE) max(abs(across), abs(above))
        else sqrt(across * across + above * above)) / g.radius

    /** Kde bychom protli cíl při zachování aktuálního směru letu, včetně klesání. */
    fun aim(g: Goal, f: FlightModel): Float {
        if (f.phase != FlightPhase.AIRBORNE || g.preview) return 0f
        val speed = f.speed * cos(f.pitch)
        val vx = speed * sin(f.heading)
        val vz = -speed * cos(f.heading)
        val along = vx * g.nx + vz * g.nz
        if (abs(along) < 1f) return 0f
        val dx = f.x - g.x
        val dz = f.z - g.z
        val t = -(dx * g.nx + dz * g.nz) / along
        if (t <= 0f || t > 7f) return 0f
        val x = dx + vx * t
        val z = dz + vz * t
        val miss = error(g, z * g.nx - x * g.nz, f.y - g.y + f.verticalSpeed * t)
        return (1f - World.smoothstep(0.66f, 1.02f, miss)) * (1f - World.smoothstep(4f, 7f, t))
    }
}
