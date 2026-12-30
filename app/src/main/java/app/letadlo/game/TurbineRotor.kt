package app.letadlo.game

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Pohyblivá část LifeMeshes.turbineBlades a přesný průlet dronu kolem celé elektrárny. */
internal object TurbineRotor {
    const val OFFSET = 4.5f
    private val yaw = atan2(World.TURBINE_DIR_X, World.TURBINE_DIR_Z)
    fun angle(t: Turbine, totalTime: Float) = totalTime * 1.3f + t.phase

    fun addTo(batch: DynamicBatch, blades: MeshData, t: Turbine, totalTime: Float) {
        batch.add(blades, t.x + World.TURBINE_DIR_X * OFFSET, t.y + t.hubHeight,
            t.z + World.TURBINE_DIR_Z * OFFSET, yaw, 0f, angle(t, totalTime))
    }

    /** Jedna instance u dronu. Zachytit před každým krokem fyziky, ještě před totalTime += dt. */
    class Sweep(private val f: FlightModel) {
        private var x = 0f
        private var y = 0f
        private var z = 0f
        private var time = 0f
        private var entry: Turbine? = null
        private var side = 0
        private var between = false
        var passes = 0
            private set

        fun reset() {
            entry = null
            side = 0
            between = false
            passes = 0
        }

        fun beginStep() {
            x = f.x
            y = f.y
            z = f.z
            time = f.totalTime
        }

        fun hit(t: Turbine): Boolean {
            val dx = x - t.x
            val dz = z - t.z
            val span = t.rotorRadius + 10f
            if (abs(dx) > span || abs(dz) > span) return false
            if (TurbineRotor.hit(t, x, y, z, time, f.x, f.y, f.z, f.totalTime, f.type.radius)) return true

            val a = dx * World.TURBINE_DIR_X + dz * World.TURBINE_DIR_Z - OFFSET
            val b = (f.x - t.x) * World.TURBINE_DIR_X + (f.z - t.z) * World.TURBINE_DIR_Z - OFFSET
            // Před rotorem i za gondolou necháme místo pro celý dron.
            if (a > 3f || a < -12f) {
                entry = t
                side = if (a > 0) 1 else -1
                between = false
            }
            if (entry !== t) return false
            if (a * side > 0f && b * side <= 0f) {
                val u = a / (a - b)
                val h = y + u * (f.y - y) - t.y - t.hubHeight
                val lateral = (dx + u * (f.x - x)) * World.TURBINE_DIR_Z -
                    (dz + u * (f.z - z)) * World.TURBINE_DIR_X
                val radius = t.rotorRadius - f.type.radius
                between = lateral * lateral + h * h < radius * radius
            }
            if (b * side > 0f) between = false
            if (between && (b > 3f || b < -12f)) {
                passes++
                entry = null
            }
            return false
        }
    }

    fun hit(t: Turbine, x0: Float, y0: Float, z0: Float, t0: Float,
            x1: Float, y1: Float, z1: Float, t1: Float, r: Float): Boolean {
        val reach = t.rotorRadius + OFFSET + r + 1f
        if (min(x0, x1) > t.x + reach || max(x0, x1) < t.x - reach ||
            min(z0, z1) > t.z + reach || max(z0, z1) < t.z - reach) return false
        val dx = x1 - x0
        val dy = y1 - y0
        val dz = z1 - z0
        val phase = angle(t, t0)
        val turn = angle(t, t1) - phase
        val motion = sqrt(dx*dx + dy*dy + dz*dz) + abs(turn) * (t.rotorRadius + .1f)

        // V polovině intervalu je největší možný posun do obou krajů známý.
        // Dělit jen nejasné intervaly. Na hraně přijmout nejvýš 1 cm navíc.
        fun touches(u: Float, half: Float): Boolean {
            val pad = half * motion
            val limit = r + pad
            val d2 = distanceSq(t, x0 - t.x + u*dx, y0 - (t.y + t.hubHeight) + u*dy,
                z0 - t.z + u*dz, phase + u*turn, limit)
            if (d2 > limit*limit) return false
            if (d2 <= r*r || pad <= .01f) return true
            val q = half * .5f
            return touches(u - q, q) || touches(u + q, q)
        }
        return touches(.5f, .5f)
    }

    private fun box(x: Float, y: Float, z: Float, w: Float, h: Float, d: Float): Float {
        val dx = max(0f, abs(x) - w)
        val dy = max(0f, abs(y) - h)
        val dz = max(0f, abs(z) - d)
        return dx*dx + dy*dy + dz*dz
    }

    private fun distanceSq(t: Turbine, dx: Float, y: Float, dz: Float, a: Float, limit: Float): Float {
        // Inverze Rot.ypr(yaw, 0, a). Před otočením listů míří místní +X do (.6, 0, -.8),
        // +Z po větru do (.8, 0, .6). Gondola je pevná v rozsahu -6 až +3 m od stožáru.
        val x = dx * World.TURBINE_DIR_Z - dz * World.TURBINE_DIR_X
        val z = dx * World.TURBINE_DIR_X + dz * World.TURBINE_DIR_Z
        var best = box(x, y, z + 1.5f, 1.6f, 1.6f, 4.5f)

        // Osmiboký stožár podle ChunkMesher.addTurbineTower, nejbližší stěna a její rohy.
        if (y < 0f) {
            val r = when {
                y > -7f -> 1.3f - y * (.13f / 7f)
                y > -10f -> 1.43f - (y + 7f) * (.05f / 3f)
                else -> 1.48f - (max(y, -t.hubHeight) + 10f) * (.72f / (t.hubHeight - 10f))
            }
            val p = max(abs(dx), abs(dz))
            val q = min(abs(dx), abs(dz))
            val normal = max(0f, (p-r)*.9238795f + q*.38268343f)
            val corner = max(0f, abs(q*.9238795f - p*.38268343f) - r*.38268343f)
            val below = max(0f, -t.hubHeight - y)
            // Nejstrmější úsek se zužuje o 13 cm na 7 m. Oprava vzdálenosti ve sklonu.
            best = min(best, .9996f * (normal*normal + corner*corner) + below*below)
        }

        val depth = z - OFFSET
        if (abs(depth) > 1.6f + limit) return best
        val c = cos(a)
        val s = sin(a)
        var along = x*c + y*s
        var side = y*c - x*s
        // Náboj se otáčí s listy. Krabice od -1,6 do +1,2 m na místní ose Z.
        best = min(best, box(along, side, depth + .2f, 1.4f, 1.4f, 1.4f))
        val split = t.rotorRadius * .35f
        repeat(3) {
            if (abs(side) <= 1.3f + limit && along >= 1f - limit) {
                best = min(best, box(along - (1f + split)*.5f, side, depth,
                    (split - 1f)*.5f, 1.3f, .25f))
                best = min(best, box(along - (split + t.rotorRadius)*.5f, side, depth,
                    (t.rotorRadius - split)*.5f, .75f, .175f))
            }
            // Další list je pootočen o +120°, bod tedy o -120°.
            val next = -.5f*along + .8660254f*side
            side = -.8660254f*along - .5f*side
            along = next
        }
        return best
    }
}
