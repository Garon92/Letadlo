package app.letadlo.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Dobrovolné přistání na výškové budově ve volném letu. Plocha žádnou misi nespouští. */
internal class RoofLanding {
    companion object {
        const val RADIUS = 11f

        /** Přímé přiblížení k široké střeše západně od centra. */
        fun start(f: FlightModel) {
            val tower = ArrayList<Box>(1)
            f.world.placeBlock(-3, 0, tower)
            val pad = tower.first { it.helipad }
            f.placeInAir(pad.centerX, pad.top + f.gearHeight + 34f, pad.centerZ + 380f, 0f, 52f)
        }
    }

    var pad: Box? = null
        private set
    private var scan = 0f
    private var departing = false
    private var distance = 0f
    private var along = 0f
    private var height = 0f
    private var crossing = false

    fun reset() {
        scan = 0f
        pad = null
        departing = false
        crossing = false
    }

    private fun closest(f: FlightModel): Box? {
        var best = 215f * 215f
        var result: Box? = null
        val cx = World.chunkOf(f.x)
        val cz = World.chunkOf(f.z)
        for (z in cz - 1..cz + 1) for (x in cx - 1..cx + 1) {
            val c = f.world.cachedContent(x, z) ?: continue
            for (b in c.buildings) {
                if (!b.helipad || b.destroyed) continue
                val h = f.y - f.gearHeight - b.top
                if (h < -1f || h > 90f) continue
                val dx = b.centerX - f.x
                val dz = b.centerZ - f.z
                val d2 = dx * dx + dz * dz
                if (d2 < best) { result = b; best = d2 }
            }
        }
        return result
    }

    fun update(dt: Float, f: FlightModel) {
        f.hoverAssist = 0f
        scan -= dt
        if (scan <= 0f || pad?.destroyed == true) {
            scan = .15f
            val next = closest(f)
            if (next !== pad) departing = false
            pad = next
        }
        val p = pad ?: return
        val dx = p.centerX - f.x
        val dz = p.centerZ - f.z
        val hx = sin(f.heading)
        val hz = -cos(f.heading)
        along = dx * hx + dz * hz
        distance = sqrt(dx * dx + dz * dz)
        height = f.y - f.gearHeight - p.top
        if (f.phase == FlightPhase.ROLLING) departing = true
        if (distance > 95f) departing = false
        // Pouze zpomalení ve směru přes značku. O zastavení i klesání rozhoduje hráč.
        val across = abs(dx * hz - dz * hx)
        crossing = !departing && along > -12f && across < 16f && height in -1f..61f
        if (crossing) {
            val alignment = 1f - World.smoothstep(9f, 16f, across)
            val near = 1f - World.smoothstep(25f, 155f, distance)
            f.hoverAssist = .88f * alignment * near * World.smoothstep(-12f, -3f, along) *
                (1f - World.smoothstep(43f, 61f, height))
        }
    }

    // Na závěrečném úseku ukázat vzdálenost ližin od střechy místo výšky nad ulicí.
    val clearance: Int get() = if (pad != null && distance <= 40f && height in -0.5f..65f)
        height.roundToInt().coerceAtLeast(0) else -1

    val onMark: Boolean get() = pad != null && distance <= RADIUS && abs(height) < .5f
    val centered: Boolean get() = distance <= 4f
    val focus: Box? get() = if (!departing && (crossing || distance < 25f)) pad else null

    /** Obnovuje se v rytmu HUD. */
    fun hint(f: FlightModel): String? {
        if (pad == null || departing || f.phase != FlightPhase.AIRBORNE) return null
        if (f.hoverInput && f.speed < 4f && distance <= RADIUS) {
            return when {
                height < 12f && f.verticalSpeed < -4.3f -> "Zpomal klesání"
                f.verticalSpeed < -0.5f -> "Nad plochou · $clearance m"
                else -> "Drž H a pomalu klesej"
            }
        }
        if (!crossing || f.hoverInput) return null
        return when {
            along in 0f..13f -> "Teď podrž H"
            along in 13f..125f -> "Plocha před tebou · ${along.roundToInt()} m"
            else -> null
        }
    }
}
