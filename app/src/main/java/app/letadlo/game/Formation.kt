package app.letadlo.game

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Akrobat nad kaňonem má vlastní trať nad všemi překážkami. Přilétá zprava,
 * srovná kurz a po dvaceti sekundách odlétá stoupavou zatáčkou do mlhy.
 * Polohu hráče po startu využívá jen k měření souběhu a bezpečnému odletu.
 */
internal class Formation(val plane: AiPlane, start: FlightModel) {
    private val course = start.travelHeading
    private val approach = FlightModel.rad(5.2f)
    private var time = 0f
    private var leavingAt = Float.NaN
    private var leavingCourse = 0f
    private var leavingTurn = 0f
    private var climb = 0f
    var seconds = 0f
        private set

    init {
        val s = sin(course)
        val c = cos(course)
        plane.x = start.x + 122f * s + 86f * c
        plane.z = start.z - 122f * c + 86f * s
        plane.y = start.y + 20f
        plane.heading = FlightModel.wrapPi(course - approach)
        plane.speed = 76f
        plane.bank = 0f
        plane.pitch = 0f
        plane.turn = 0f
        plane.propeller = 0f
        plane.passed = false
        plane.active = true
    }

    fun step(dt: Float, f: FlightModel) {
        time += dt
        val p = plane
        val align = World.smoothstep(6.5f, 9.5f, time)
        val previous = p.heading
        p.speed = World.lerp(76f, p.type.cruise, align)
        if (leavingAt.isNaN()) {
            p.heading = FlightModel.wrapPi(course - approach * (1f - align))
        } else {
            val t = time - leavingAt
            p.heading = FlightModel.wrapPi(leavingCourse + leavingTurn * World.smoothstep(0f, 12f, t))
            p.pitch = climb * World.smoothstep(0f, 1.8f, t) * (1f - World.smoothstep(8f, 13f, t))
        }
        p.turn = FlightModel.wrapPi(p.heading - previous) / dt
        val bank = atan2(p.speed * p.turn, FlightModel.G)
        p.bank += (bank - p.bank) * min(1f, 5f * dt)
        val along = cos(p.pitch) * p.speed * dt
        p.x += sin(p.heading) * along
        p.z -= cos(p.heading) * along
        p.y += sin(p.pitch) * p.speed * dt
        p.propeller += dt * (20f + p.speed * 0.6f)
        if (p.propeller > 1000f) p.propeller -= 1000f

        val dx = f.x - p.x
        val dy = f.y - p.y
        val dz = f.z - p.z
        val d2 = dx * dx + dy * dy + dz * dz
        seconds = if (f.phase == FlightPhase.AIRBORNE && d2 >= 16f * 16f && d2 <= 85f * 85f &&
            abs(dy) <= 12f && abs(FlightModel.wrapPi(f.travelHeading - p.heading)) <= FlightModel.rad(12f)
        ) seconds + dt else 0f

        if (leavingAt.isNaN() && (time >= 30f || d2 < 25f * 25f)) {
            // Leť od hráče. Pokud je přímo nad námi, nestoupej mu do cesty.
            leavingAt = time
            leavingCourse = p.heading
            val right = dx * cos(p.heading) + dz * sin(p.heading)
            leavingTurn = FlightModel.rad(if (right > 0f) -80f else 80f)
            climb = if (dy > 0f && d2 < 100f * 100f) 0f else FlightModel.rad(8f)
        }
    }
}
