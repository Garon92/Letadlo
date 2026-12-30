package app.letadlo.game

import kotlin.math.cos
import kotlin.math.sin

/** Kouř zůstane u dotyku hlavních kol, včetně přistání na palubě. */
internal class Touchdown(private val flight: FlightModel) {
    var nose = 0f
        private set
    private var lastLanding = 0
    private var age = 3f
    private var x = 0f
    private var y = 0f
    private var z = 0f
    private var sine = 0f
    private var cosine = 1f
    private var speed = 0f
    private var density = 0f

    init { reset() }

    fun reset() {
        age = 3f
        lastLanding = flight.landings
        nose = if (flight.landingFlaps) 3.6f else 0f
    }

    fun step(dt: Float) {
        val target = if (flight.landingFlaps) 3.6f else 0f
        nose += (target - nose).coerceIn(-3.1f * dt, 3.1f * dt)
        age += dt
        if (flight.landings == lastLanding) return
        lastLanding = flight.landings
        if (!flight.lastLandingOnRunway && !flight.onDeck) return
        age = 0f
        x = flight.x
        y = if (flight.onDeck) Carrier.DECK else flight.world.airportHeight
        z = flight.z
        sine = sin(flight.heading)
        cosine = cos(flight.heading)
        speed = flight.speed
        density = (0.54f - 0.09f * flight.touchdownVs) * World.smoothstep(30f, 70f, speed)
    }

    fun draw(out: SoftBatch) {
        if (age > 2.2f) return
        for (side in -1..1 step 2) for (i in 0..6) {
            val t = age - i * 0.024f
            if (t <= 0f) break
            val seed = Noise.hash01(side, i, 41)
            val along = speed * (i * 0.024f + 0.09f * t) - 1f
            val across = side * ((if (flight.type == AircraftType.FIGHTER) 1.8f else 3f) + t * (0.65f + seed))
            val alpha = density * (1f - 0.09f * i) * (1f - World.smoothstep(0f, 2f, t))
            out.puff(x + along * sine + across * cosine, y + 0.32f + t * 1.1f,
                z - along * cosine + across * sine, 0.68f + t * (2f + seed), SoftBatch.SMOKE,
                seed, 0.91f, 0.91f, 0.94f, alpha)
        }
    }
}
