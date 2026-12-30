package app.letadlo.game

import kotlin.math.abs

/** Průlet oběma hranami mostovky. Při vysoké rychlosti mohou obě padnout do téhož snímku. */
internal class BridgePass {
    private var px = 0f
    private var py = 0f
    private var pz = Float.NaN
    private var inside: RiverBridge? = null
    private var direction = 0f

    fun reset() {
        pz = Float.NaN
        inside = null
    }

    fun update(f: FlightModel): Boolean {
        if (f.phase != FlightPhase.AIRBORNE) {
            reset()
            return false
        }
        val passed = !pz.isNaN() && cross(f.x, f.y, f.z)
        px = f.x
        py = f.y
        pz = f.z
        return passed
    }

    private fun cross(x: Float, y: Float, z: Float): Boolean {
        if (y >= RiverBridge.BOTTOM && py >= RiverBridge.BOTTOM) {
            inside = null
            return false
        }
        val dz = z - pz
        if (dz == 0f) return false
        val sign = if (dz > 0) 1f else -1f
        for (i in RiverBridge.all.indices) {
            val bridge = RiverBridge.all[i]
            val entry = bridge.z - sign * RiverBridge.HALF_WIDTH
            val exit = bridge.z + sign * RiverBridge.HALF_WIDTH
            if ((z - entry) * sign < 0f || (pz - exit) * sign >= 0f) continue
            if ((pz - entry) * sign < 0f) {
                val t = (entry - pz) / dz
                if (opening(bridge, x, y, t)) {
                    inside = bridge
                    direction = sign
                }
            }
            if ((z - exit) * sign >= 0f) {
                val success = inside === bridge && sign == direction && opening(bridge, x, y, (exit - pz) / dz)
                inside = null
                return success
            }
        }
        return false
    }

    private fun opening(bridge: RiverBridge, x: Float, y: Float, t: Float): Boolean =
        abs(World.lerp(px, x, t) - bridge.x) < RiverBridge.TOWER_X &&
            World.lerp(py, y, t) < RiverBridge.BOTTOM
}
