package app.letadlo.game

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Volný start nad náhorní plošinou kaňonu. Čtvrté místo v kosočtverci patří hráči. */
internal class DisplayTeam(
    val left: AiPlane, val lead: AiPlane, val right: AiPlane, start: FlightModel,
) {
    private class Member(val p: AiPlane, val side: Float) {
        var entryAngle = 0f
        var turnDelay = 0f
        var climbDelay = 0f
    }

    private val members = arrayOf(Member(left, -1f), Member(lead, 0f), Member(right, 1f))
    private val course = start.travelHeading
    private val s = sin(course)
    private val c = cos(course)
    private var speed = start.speed
    private var splitAt = Float.POSITIVE_INFINITY
    var time = 0f
        private set
    var seconds = 0f
        private set
    val smokeOn: Boolean get() = time < splitAt + 5.5f

    init {
        for (m in members) {
            val p = m.p
            val ahead = if (p === lead) 130f else 98f
            p.x = start.x + ahead*s + m.side*81f*c
            p.z = start.z - ahead*c + m.side*81f*s
            p.y = start.y + if (p === lead) 42f else 20f
            p.px = p.x
            p.py = p.y
            p.pz = p.z
            p.heading = course
            p.bank = 0f
            p.pitch = 0f
            p.speed = speed
            if (p !== lead) align(m, 1f)
            p.turn = 0f
            p.turnTimer = 0f
            p.propeller = 0f
            p.passed = false
            p.active = true
        }
    }

    operator fun contains(p: AiPlane) = p === left || p === lead || p === right

    /** Volat jednou za snímek před společným testem srážek. Ten potřebuje začátek i konec kroku. */
    fun step(dt: Float, f: FlightModel) {
        if (dt <= 0f) return
        time += dt
        val together = splitAt == Float.POSITIVE_INFINITY
        // Vlastní tah a odpor pro neutrální vodorovný let ve stejných podkrocích jako u pilota.
        // Řízení, brzda ani rychlost hráče neovlivní rychlost skupiny.
        var travel = 0f
        val sub = dt / 3f
        if (together) repeat(3) {
            speed += (lead.type.thrust - lead.type.drag * speed * speed) * sub
            travel += speed * sub
        }
        val approach = 1f - World.smoothstep(0f, 5.6f, time)
        val average = 1f - World.smoothstep(0f, 5.6f, time - dt * .5f)
        var close = false
        for (m in members) {
            val p = m.p
            if (!p.active) continue
            p.px = p.x
            p.py = p.y
            p.pz = p.z
            val previous = p.heading
            if (together) {
                // Na začátku stahují krajní stroje odstup 16 m/s, ve směru letu ztrácejí
                // 10 m/s. Integrál hladkého doběhu je 2,8 s → cílové místo 70 m vpředu, ±36,2 m.
                val easing = if (p === lead) 0f else average * dt
                val along = travel - 10f * easing
                val across = -m.side * 16f * easing
                p.x += along*s + across*c
                p.z += across*s - along*c
                if (p === lead) p.speed = speed else align(m, approach)
                if (distance2(p, f) < 32f * 32f) close = true
            } else {
                depart(m, time - splitAt, dt)
            }
            p.turn = FlightModel.wrapPi(p.heading - previous) / dt
            val bank = atan2(p.speed * p.turn * cos(p.pitch), FlightModel.G)
            p.bank += ((bank - p.bank) * 5f * dt).coerceIn(-2f*dt, 2f*dt)
        }
        if (together && (close || time >= 16f)) split(f)
        seconds = if (time >= 5f && time < splitAt && joined(f)) seconds + dt else 0f
    }

    private fun align(m: Member, factor: Float) {
        val side = -m.side * 16f * factor
        val along = speed - 10f * factor
        m.p.heading = FlightModel.wrapPi(course + atan2(side, along))
        m.p.speed = sqrt(along*along + side*side)
    }

    private fun distance2(p: AiPlane, f: FlightModel): Float {
        val x = f.x - p.x
        val y = f.y - p.y
        val z = f.z - p.z
        return x*x + y*y + z*z
    }

    /** Při jemném přitažení v koncové pozici ubrat citlivost těsně před srovnáním.
     * Bez zásahu pilota neměníme výšku, výrazný manévr má vždy celý rozsah. */
    fun trim(f: FlightModel, roll: Float, pitch: Float): Float {
        if (pitch == 0f || abs(pitch) >= .64f || abs(roll) >= .38f || time >= splitAt ||
            abs(f.speed - speed) > 40f || f.airBrakeInput || distance2(lead, f) > 205f * 205f) return pitch
        val error = left.y - f.y
        val outside = World.smoothstep(32f, 65f, abs(error))
        val manual = maxOf(outside, World.smoothstep(.39f, .64f, abs(pitch)),
            World.smoothstep(.14f, .38f, abs(roll)))
        val limit = (.9f * abs(error) + 1.5f) / (f.speed * FlightModel.rad(f.type.maxPitchUpDeg))
        return World.lerp(pitch.coerceIn(-limit, limit), pitch, manual)
    }

    private fun joined(f: FlightModel): Boolean {
        if (!left.active || !right.active || !lead.active || f.phase != FlightPhase.AIRBORNE ||
            abs(f.y - left.y) > 12f || abs(f.speed - speed) > 22f ||
            abs(FlightModel.wrapPi(f.travelHeading - course)) > FlightModel.rad(12f)
        ) return false
        val x = lead.x - f.x
        val z = lead.z - f.z
        val along = x*s - z*c
        return along in 95f..165f && abs(x*c + z*s) <= 23f
    }

    private fun split(f: FlightModel) {
        splitAt = time
        for (m in members) {
            val p = m.p
            m.entryAngle = FlightModel.wrapPi(p.heading - course)
            // Je-li pilot z vnější strany křídla, nejdřív stoupat. Je-li nad námi,
            // nezačít pod ním hned přitahovat. Dráhy se po rozletu již nevracejí.
            if (distance2(p, f) > 105f * 105f) continue
            val side = (f.x - p.x)*c + (f.z - p.z)*s
            if (m.side * side > 0f) m.turnDelay = 2.4f
            if (f.y > p.y && abs(side) < 18f) m.climbDelay = 2.4f
        }
    }

    private fun depart(m: Member, t: Float, dt: Float) {
        val p = m.p
        val centre = p === lead
        val turn = if (centre) {
            // Vedoucí táhne bílý oblouk vzhůru a až vysoko nad oběma křídly zatočí do mlhy.
            FlightModel.rad(65f) * World.smoothstep(6f, 16f, t)
        } else {
            m.side * FlightModel.rad(28f) * World.smoothstep(0f, 7f, t - m.turnDelay)
        }
        val straighten = 1f - World.smoothstep(0f, 1.6f, t)
        p.heading = FlightModel.wrapPi(course + m.entryAngle * straighten + turn)
        val climb = t - m.climbDelay
        p.pitch = FlightModel.rad(if (centre) 22f else 7f) *
            World.smoothstep(0f, if (centre) 5f else 3.2f, climb) * (1f - World.smoothstep(6f, 11f, climb))
        val drag = p.type.drag * (1f + .35f * abs(sin(p.bank)))
        p.speed += (p.type.thrust - drag * p.speed * p.speed - .85f * FlightModel.G * sin(p.pitch)) * dt
        val path = p.speed * dt
        val along = path * cos(p.pitch)
        p.x += along * sin(p.heading)
        p.z -= along * cos(p.heading)
        p.y += path * sin(p.pitch)
    }
}
