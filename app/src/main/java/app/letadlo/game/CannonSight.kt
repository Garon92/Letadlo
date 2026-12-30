package app.letadlo.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Pomůcka pro hráče. Dělo pořád míří pevně podél trupu a výstřel řídí hráč. */
internal class CannonSight {
    val aim = FloatArray(3)
    var target: Goal? = null
        private set
    var leadX = 0f
        private set
    var leadZ = 0f
        private set
    private val point = FloatArray(3)

    /** Vzdálenost měříme ve směru letu, ať sedí i příčná poloha střídajících se děl. */
    fun update(f: FlightModel, combat: Combat, goals: List<Goal>): Boolean {
        target = null
        val fx = sin(f.heading)
        val fz = -cos(f.heading)
        val speed = Combat.CANNON_SPEED + f.speed * cos(f.pitch)
        var best = Float.POSITIVE_INFINITY
        var flightTime = 2.4f
        var hit = false
        if (f.phase == FlightPhase.AIRBORNE) for (i in goals.indices) {
            val g = goals[i]
            if (g.dead || g.style != TargetStyle.PIRATE || g.orbit <= 0f) continue
            val dx = g.x - f.x
            val dz = g.z - f.z
            val range = dx * fx + dz * fz
            if (range !in 90f..1450f || abs(dx * fz - dz * fx) > range * 0.55f) continue
            var t = (range - 15f) / speed
            var x = g.x
            var z = g.z
            // Pirát letí po kružnici. Po třech zpřesněních už zbývají jen centimetry.
            repeat(3) {
                val angle = g.pirateAngleAfter(t)
                x = g.cx + cos(angle) * g.orbit
                z = g.cz + sin(angle) * g.orbit
                t = ((x - f.x) * fx + (z - f.z) * fz - 15f) / speed
            }
            combat.predictCannon(f, t, point)
            val ex = point[0] - x
            val ey = point[1] - g.y
            val ez = point[2] - z
            val error = ex * ex + ey * ey + ez * ez
            val angleError = error / (range * range)
            val margin = g.radius + Combat.SHELL_MARGIN - 2f
            val close = error < margin * margin
            if (angleError > .16f || (hit && !close) || (close == hit && angleError >= best)) continue
            best = angleError
            target = g
            leadX = x
            leadZ = z
            flightTime = t
            hit = close
        }
        combat.predictCannon(f, flightTime, aim)
        if (!hit || !combat.readyToFire) return false
        // Kontrolu okolí potřebujeme jen při téměř přesném zamíření.
        val steps = (speed * flightTime / 8f).toInt().coerceAtLeast(1)
        for (i in 1 until steps) {
            combat.predictCannon(f, flightTime * i / steps, point)
            if (point[1] <= f.world.surfaceHeight(point[0], point[2]) ||
                f.world.hitObstacleCached(point[0], point[1], point[2], .8f, null) != null) return false
        }
        return true
    }
}
