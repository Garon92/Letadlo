package app.letadlo.game

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sin

enum class DeckCue { ENTER, HOLD, LOW, HIGH, FLARE, LEFT, RIGHT, ARREST, READY, LAUNCH, ABORT }

/** Kotviště u západního ústí laguny. Příď míří k −Z, osa dráhy je vlevo od můstku. */
internal object Carrier {
    const val X = -5080f
    const val Z = -3060f
    const val DECK = 18f
    const val HALF = 165f
    const val PARK_X = X + 31f
    const val PARK_Z = Z + 78f
    const val PARK_STEP = 32f

    fun over(x: Float, z: Float) = x >= X - 34f && x <= X + 42f && abs(z - Z) <= HALF

    /** Včetně délky trasy náhodného člunu a místa na otočení u zádi. */
    fun reserved(x: Float, z: Float) = abs(x - X) < 80f && abs(z - Z) < 260f

    fun catchWire(hookZ: Float): Float {
        for (i in 0..3) {
            val wire = 107f - i * 16f
            if (hookZ >= Z + wire) return wire
        }
        return Float.NaN
    }

    /** Mírné potlačení pomáhá udržet sestup na začátek lan. Neutrál vždy srovná nos. */
    fun slope(f: FlightModel, input: Float): Float {
        if (input >= 0f) return input * 15f
        val height = f.y - f.gearHeight - DECK
        val remaining = (f.z - Z - 124f).coerceAtLeast(1f)
        val target = (atan2(height, remaining) / FlightModel.rad(1f)).coerceIn(2.4f, 3.9f)
        return when {
            input > -.19f -> target * input / .19f
            input < -.32f -> -target + (input + .32f) * 14f
            else -> -target
        }
    }

    fun cue(f: FlightModel): DeckCue? {
        if (!f.deckRun || f.phase == FlightPhase.CRASHED) return null
        if (f.onDeck) return when {
            !f.brake -> DeckCue.LAUNCH
            f.speed > 0f -> DeckCue.ARREST
            else -> DeckCue.READY
        }
        val height = f.y - DECK - f.gearHeight
        val dz = f.z - Z
        val across = f.x - X + sin(f.heading) * f.speed * 1.6f
        val aim = (dz - 124f).coerceAtLeast(1f)
        return when {
            dz < 115f && height > 2.5f || dz < 235f && abs(across) > 15f -> DeckCue.ABORT
            across > 6f -> DeckCue.LEFT
            across < -6f -> DeckCue.RIGHT
            height < 3f && dz < 194f -> DeckCue.FLARE
            height < (dz - HALF) * .035f -> DeckCue.LOW
            f.airTime < 4f && f.verticalSpeed > -1f -> DeckCue.ENTER
            f.verticalSpeed < -5.7f -> DeckCue.LOW
            height > aim * .071f && dz < 420f -> DeckCue.ABORT
            f.verticalSpeed > -2.9f -> DeckCue.HIGH
            else -> DeckCue.HOLD
        }
    }

    /** Palubu pod letadlem řeší kola. Po stranách a pro střely má trup plnou výšku. */
    fun hit(x: Float, y: Float, z: Float, r: Float, wheels: Boolean): Boolean {
        if (y - r > 68f || y + r < -6f) return false
        val a = x - X
        val b = z - Z
        if (a + r < -34f || a - r > 42f || abs(b) > HALF + r) return false
        if (y - r <= DECK && (!wheels || y < DECK)) return true
        // Zaparkovaná dvojice, oddělené obálky pro trup a křídla.
        if (y - r < DECK + 6.6f) {
            val dx = abs(x - PARK_X)
            val dz = minOf(abs(z - PARK_Z), abs(z - PARK_Z - PARK_STEP))
            if (dx < 1.65f + r && dz < 10f + r || dx < 6.7f + r && dz < 4.8f + r) return true
        }
        if (a + r < 22f || a - r > 41f || b + r < -12f || b - r > 46f) return false
        // Můstek, přední radomy, radar se stožárem a nízká zadní anténa.
        if (y - r <= 43f) return true
        if (y - r <= 49f && abs(b + 6f) < 2.7f + r &&
            minOf(abs(a - 26f), abs(a - 37f)) < 2.7f + r) return true
        if (y - r <= 61.5f && abs(a - 31.5f) < 8.4f + r && abs(b - 5f) < 6.5f + r) return true
        if (abs(a - 31.5f) < .8f + r && abs(b - 5f) < .8f + r) return true
        if (y - r <= 47.5f && abs(b - 36f) < 6f + r && a - r < 35.5f) return true
        return y - r <= 52f && abs(a - 38f) <= 2.1f + r && abs(b - 37.7f) <= .6f + r
    }
}
