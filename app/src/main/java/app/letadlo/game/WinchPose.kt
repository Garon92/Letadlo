package app.letadlo.game

/** Poloha zraněného při zdvihu a spouštění, včetně dobrzdění na obou koncích lana. */
internal class WinchPose {
    private val rotation = FloatArray(9)
    var mountX = 0f
        private set
    var mountY = 0f
        private set
    var mountZ = 0f
        private set
    var x = 0f
        private set
    var y = 0f
        private set
    var z = 0f
        private set

    fun update(g: Goal, f: FlightModel, progress: Float) {
        // Vedení lana je na pravé straně kabiny a zatáčí i naklání se spolu s trupem.
        val m = rotation
        Rot.ypr(-f.heading, f.pitch, -f.bank, m)
        fun offset(i: Int) = m[i] * HeliCabin.HOIST_X + m[i+1] * HeliCabin.HOIST_Y + m[i+2] * HeliCabin.HOIST_Z
        mountX = f.x + offset(0)
        mountY = f.y + offset(3)
        mountZ = f.z + offset(6)
        val pickup = g.kind == GoalKind.PICKUP
        val w = World.smoothstep(0f, 1f, if (pickup) progress else 1f - progress)
        val ground = if (pickup) g.y else g.y + 0.2f
        val top = (mountY - 2.17f).coerceAtLeast(ground)
        // Před přesunem do strany nejprve zvednout ze země nebo ze střechy.
        val sideways = World.smoothstep(0.06f, 0.92f, w)
        x = World.lerp(g.x, mountX, sideways)
        y = World.lerp(ground, top, w)
        z = World.lerp(g.z, mountZ, sideways)
    }
}
