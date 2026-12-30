package app.letadlo.game

import kotlin.math.*

/** Člun chytí letadlo zezadu. K přídi se stočí až za koncem křídla. */
internal class RiverResponse {
    private val launch = RescueLaunch.mesh()
    val boat = Boat(0f, 0f, 0f, 18f, false)
    var side = 0f
        private set
    var visible = false
        private set

    fun reset() {
        side = 0f
        visible = false
        boat.wake.reset()
    }

    fun step(dt: Float, f: FlightModel) {
        if (!f.onRiver) {
            if (side != 0f) reset()
            return
        }
        val s = sin(f.heading)
        val c = cos(f.heading)
        val t = f.splashTime
        val remaining = RiverGlide.slide(f.speed)
        val x = f.x + remaining * s
        val z = f.z - remaining * c
        if (side == 0f) side = if (x > World.riverX(z)) 1f else -1f
        if (t < 3.5f) return
        val u = ((t - 3.5f) / 10.5f).coerceIn(0f, 1f)
        val forward = 12f - 164f * (1f - u).pow(1.43f)
        val inward = World.smoothstep(.70f, .98f, u)
        val across = side * (26f - 18f * inward)
        boat.x = x + s * forward + c * across
        boat.z = z - c * forward + s * across
        // Před zatáčkou může odchylný nálet protnout břeh. Člun zůstane v řečišti.
        val centre = World.riverX(boat.z)
        boat.x = boat.x.coerceIn(centre - 49f, centre + 49f)
        boat.heading = f.heading - side * 1.03f * World.smoothstep(.66f, .87f, u) *
            (1f - World.smoothstep(.87f, 1f, u))
        boat.bob = t
        boat.hold = u >= .99f
        visible = true
        boat.wake.sail(dt, boat)
    }

    private val height get() = World.SEA_LEVEL + sin(boat.bob * 2.4f) * .075f

    fun append(batch: DynamicBatch) {
        if (visible) batch.add(launch, boat.x, height, boat.z, -boat.heading,
            .026f * sin(boat.bob * 2.4f), .045f * sin(boat.bob * 1.6f))
    }

    fun draw(out: SoftBatch) {
        if (!visible) return
        boat.wake.draw(out, false)
        val flash = boat.bob % .86f
        if (flash < .10f || flash in .19f.. .27f) {
            val x = boat.x - RescueLaunch.BEACON_Z * sin(boat.heading)
            val z = boat.z + RescueLaunch.BEACON_Z * cos(boat.heading)
            out.puff(x, height + RescueLaunch.BEACON_Y, z, 2.4f, SoftBatch.GLOW, 0f, .1f, .53f, 1f, 1f)
            out.puff(x, height + RescueLaunch.BEACON_Y, z, .57f, SoftBatch.GLOW, 0f, .55f, .75f, 1f, 1f)
        }
    }
}
