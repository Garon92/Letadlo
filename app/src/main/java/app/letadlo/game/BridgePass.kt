package app.letadlo.game

import kotlin.math.abs

/** Průlet oběma hranami mostovky či oběma lany. Při vysoké rychlosti mohou obě padnout do téhož snímku. */
internal class BridgePass(private val alpine: Boolean = false) {
    var underTrain = false
        private set
    var underCable = false
        private set
    var throughStation = false
        private set
    private var time = 0f
    private var px = 0f
    private var py = 0f
    private var pz = Float.NaN
    private var inside = -1
    private var direction = 0f

    fun reset() {
        pz = Float.NaN
        underTrain = false
        underCable = false
        throughStation = false
        inside = -1
    }

    fun update(f: FlightModel): Boolean {
        if (f.phase != FlightPhase.AIRBORNE) {
            reset()
            return false
        }
        if (alpine && !pz.isNaN() && pz != f.z) {
            // Rozhoduje vzájemná poloha přímo na ose kolejí. Na výjezdu už může vlak být pryč.
            val t = (AlpineRail.Z - pz) / (f.z - pz)
            if (t in 0f..1f) {
                val train = AlpineRail.trainX(World.lerp(time, f.totalTime, t))
                underTrain = abs(World.lerp(px, f.x, t) - train) < AlpineRail.TRAIN_HALF
            }
        }
        val passed = !pz.isNaN() && cross(f.x, f.y, f.z)
        time = f.totalTime
        px = f.x
        py = f.y
        pz = f.z
        return passed
    }

    private fun cross(x: Float, y: Float, z: Float): Boolean {
        val top = if (alpine) Cableway.height(Cableway.EAST) else RiverBridge.BOTTOM
        if (y >= top && py >= top) {
            inside = -1
            return false
        }
        val dz = z - pz
        if (dz == 0f) return false
        val sign = if (dz > 0) 1f else -1f
        val count = if (alpine) 2 else RiverBridge.all.size
        for (i in 0 until count) {
            val bridge = if (alpine) null else RiverBridge.all[i]
            val cable = alpine && i == 1
            val center = bridge?.z ?: if (cable) Cableway.Z else AlpineRail.Z
            val station = cable && (abs(x - Cableway.WEST) < 12f || abs(x - Cableway.EAST) < 12f)
            val half = when {
                station -> 12f
                cable -> Cableway.OFFSET
                alpine -> AlpineRail.HALF_DEPTH
                else -> RiverBridge.HALF_WIDTH
            }
            val entry = center - sign * half
            val exit = center + sign * half
            if ((z - entry) * sign < 0f || (pz - exit) * sign >= 0f) continue
            if ((pz - entry) * sign < 0f) {
                val t = (entry - pz) / dz
                if (opening(bridge, cable, x, y, t)) {
                    inside = i
                    direction = sign
                }
            }
            if ((z - exit) * sign >= 0f) {
                val success = inside == i && sign == direction && opening(bridge, cable, x, y, (exit - pz) / dz)
                underCable = success && cable
                throughStation = success && station
                inside = -1
                return success
            }
        }
        return false
    }

    private fun opening(bridge: RiverBridge?, cable: Boolean, x: Float, y: Float, t: Float): Boolean {
        val u = World.lerp(px, x, t)
        val v = World.lerp(py, y, t)
        if (cable) return CableStation.opening(u, v) ||
            u > Cableway.WEST + 12f && u < Cableway.EAST - 12f && Cableway.height(u) - v in 0f..38f
        if (bridge == null) return AlpineRail.opening(u, v)
        return abs(u - bridge.x) < RiverBridge.TOWER_X && v < RiverBridge.BOTTOM
    }
}
