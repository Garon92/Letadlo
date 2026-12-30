package app.letadlo.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/** Rada pro posledních několik sekund přiblížení. Nemění polohu ani ovládání. */
enum class ApproachCue {
    START, HIGH, LOW, GLIDE, FLARE, EASE, LEFT, RIGHT, SHORT, GO_AROUND;

    companion object {
        fun read(f: FlightModel): ApproachCue {
            val height = f.y - f.type.gearHeight - f.world.airportHeight
            val distance = f.z - (World.RUNWAY_HALF_LENGTH - 300f)
            // Neveď hráče do příliš strmého sestupu, když už by na zabrzdění
            // nezbylo místo. Prudkým přitažením vrátí plný tah.
            val left = f.z + World.RUNWAY_HALF_LENGTH
            val rollout = f.speed * f.speed / 14f + 100f
            if (height * f.speed > (left - rollout) * 4.1f) return GO_AROUND
            if (f.z > World.RUNWAY_HALF_LENGTH && height < 4f + (f.z - World.RUNWAY_HALF_LENGTH) * 0.017f) {
                return SHORT
            }
            if (height < 4f && f.z <= World.RUNWAY_HALF_LENGTH) {
                return if (f.verticalSpeed < -1.6f) FLARE else EASE
            }
            val across = f.x + f.speed * sin(f.heading) * 2f
            if (abs(across) > 14f) return if (across > 0f) LEFT else RIGHT
            if (f.airTime < 4f && f.verticalSpeed > -1f) return START
            // Předvídat i pohyb, aby při opravě pilot nemusel čekat na změnu světel.
            val remaining = max(120f, distance)
            // Za třetí bránou ještě dobíhá zpomalování. Na stejné 3° dráze
            // klesá rychlejší stroj víc, u země už platí mez pro měkký dotyk.
            val extra = World.smoothstep(18f, 48f, height) * (f.speed * 0.0524f - 4.1f).coerceIn(0f, 1.4f)
            val desired = ((height - 1.2f) * f.speed / remaining).coerceIn(1.6f, 4.1f + extra)
            val error = f.verticalSpeed + desired
            return when {
                error > 0.68f -> HIGH
                f.verticalSpeed <= -4.4f - extra || error < -0.68f -> LOW
                else -> GLIDE
            }
        }
    }
}
