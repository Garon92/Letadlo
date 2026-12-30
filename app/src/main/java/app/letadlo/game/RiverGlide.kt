package app.letadlo.game

import kotlin.math.*

enum class RiverCue { OUTAGE, BRIDGE, GLIDE, LEFT, RIGHT, LEVEL, PREPARE, FLARE, HOLD, SLIDE, RESCUE, REPLAY }

/** Volný nouzový let dopraváku. Bez tahu se výška mění v rychlost a naopak. */
internal object RiverGlide {
    const val CONTACT = 2.2f
    const val TRIM_SINK = 5.85f
    fun drag(speed: Float) = 4.6f + .23f * speed
    /** Dráha do zastavení po vodě při odporu 4,6 + 0,23 v. */
    fun slide(speed: Float) = (speed - 20f * ln(1f + speed / 20f)) / .23f
    const val BRIDGE_Z = -6639f
    const val SLOPE = .62f
    val heading = atan2(-SLOPE, -1f)
    val pivot = World.riverX(BRIDGE_Z)
    fun axis(z: Float) = pivot - (z - BRIDGE_Z) * SLOPE

    fun start(f: FlightModel) {
        f.placeInAir(axis(-7720f), 130f, -7720f, heading, 116f)
        f.ditching = true
    }

    /** Podrovnání má široký rozsah náklonu telefonu, potlačení zůstává k dispozici. */
    fun pitchInput(height: Float, stick: Float): Float {
        if (stick < 0f) return stick.coerceAtLeast(-1f) * .52f
        val flare = 1f - World.smoothstep(14f, 27f, height)
        val lift = min(stick, 1f) * .4f
        return World.lerp(lift, .128f * World.smoothstep(0f, .27f, stick), flare)
    }

    fun sink(f: FlightModel): Float {
        val stall = max(0f, 69f - f.speed)
        return TRIM_SINK + 2.4f * abs(sin(f.bank)) + .82f * stall
    }

    fun touchdown(f: FlightModel): CrashReason? {
        if (f.verticalSpeed < -4f || f.pitch < 0f || f.pitch > FlightModel.rad(10f)) return CrashReason.HARD_SPLASH
        if (abs(f.bank) > FlightModel.rad(8f)) return CrashReason.WING
        if (f.speed !in 57f..96f) return CrashReason.WATER_SPEED
        if (!clear(f)) return CrashReason.SHORE
        return null
    }

    /** Nenechat křídlo zabořit do nábřeží, ani když je střed trupu stále nad hladinou. */
    fun clear(f: FlightModel): Boolean {
        val dx = 17f * cos(f.heading)
        val dz = 17f * sin(f.heading)
        return f.world.isWater(f.x - dx, f.z - dz) && f.world.isWater(f.x + dx, f.z + dz)
    }

    fun cue(f: FlightModel): RiverCue? {
        if (!f.ditching) return null
        if (f.onRiver) return when {
            f.splashTime > 14f -> RiverCue.REPLAY
            f.speed > 2f -> RiverCue.SLIDE
            else -> RiverCue.RESCUE
        }
        val h = f.y - CONTACT
        val s = sin(f.heading)
        val c = cos(f.heading)
        val ahead = (f.speed * 2.2f).coerceIn(100f, 230f)
        val error = f.x + s * ahead - axis(f.z - c * ahead)
        if (abs(f.bank) > FlightModel.rad(7f) && h < 28f) return RiverCue.LEVEL
        if (h <= 10f) {
            if (f.verticalSpeed < -4f) return RiverCue.FLARE
            // Při podrovnání počítej i s dojezdem za místem dotyku.
            val remaining = f.speed * (h / max(2f, -f.verticalSpeed)).coerceIn(0f, 4f) + slide(f.speed)
            val offset = f.x + s * remaining - World.riverX(f.z - c * remaining)
            if (abs(offset) > 55f) return if (offset > 0f) RiverCue.RIGHT else RiverCue.LEFT
            return RiverCue.HOLD
        }
        return when {
            error > 23f -> RiverCue.RIGHT
            error < -23f -> RiverCue.LEFT
            f.airTime < 4.5f -> RiverCue.OUTAGE
            f.z < BRIDGE_Z -> RiverCue.BRIDGE
            h <= 31f -> RiverCue.PREPARE
            else -> RiverCue.GLIDE
        }
    }
}
