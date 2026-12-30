package app.letadlo.game

/** Poloha zraněného při zdvihu a spouštění, včetně dobrzdění na obou koncích lana. */
internal class WinchPose {
    var x = 0f
        private set
    var y = 0f
        private set
    var z = 0f
        private set

    fun update(g: Goal, f: FlightModel, progress: Float) {
        val pickup = g.kind == GoalKind.PICKUP
        val w = World.smoothstep(0f, 1f, if (pickup) progress else 1f - progress)
        val ground = if (pickup) g.y else g.y + 0.2f
        val top = (f.y - f.gearHeight - 1.8f).coerceAtLeast(ground)
        // Před přesunem do strany nejprve zvednout ze země nebo ze střechy.
        val sideways = World.smoothstep(0.06f, 0.92f, w)
        x = World.lerp(g.x, f.x, sideways)
        y = World.lerp(ground, top, w)
        z = World.lerp(g.z, f.z, sideways)
    }
}
