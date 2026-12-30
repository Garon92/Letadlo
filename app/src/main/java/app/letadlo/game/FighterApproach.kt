package app.letadlo.game

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class FighterCue { NONE, HOLD_BRAKE, ALIGN, DESCEND, FLARE, GO_AROUND }

/** Krátké finále na běžnou dráhu. Řídí jen knipl a tah, polohu i dotyk řeší FlightModel. */
class FighterApproach {
    var cue = FighterCue.NONE
        private set
    val active: Boolean get() = cue == FighterCue.ALIGN || cue == FighterCue.DESCEND || cue == FighterCue.FLARE
    var roll = 0f
        private set
    var pitch = 0f
        private set

    private var departing = false
    private var cancelled = false
    private var blend = 0f

    fun reset(departing: Boolean = false) {
        this.departing = departing
        cancelled = false
        blend = 0f
        roll = 0f
        pitch = 0f
        cue = FighterCue.NONE
    }

    fun update(f: FlightModel, dt: Float, held: Boolean, r: Float = 0f, p: Float = 0f) {
        val height = f.y - f.gearHeight - f.world.airportHeight
        if (f.type != AircraftType.FIGHTER || f.phase != FlightPhase.AIRBORNE || f.deckRun ||
            abs(f.x) > 225f || abs(f.z) > World.CORRIDOR_Z || height !in 0f..300f) {
            reset()
            return
        }

        // Souřadnice v pohledu pilota: +x vpravo, +z k bližšímu prahu, kurz 0 po ose.
        val forward = cos(f.heading)
        val dir = if (forward >= 0f) 1f else -1f
        val x = f.x * dir
        val z = f.z * dir
        val across = sin(f.heading) * dir
        val left = z + World.RUNWAY_HALF_LENGTH
        if (z < -World.RUNWAY_HALF_LENGTH || abs(forward) < .84f) {
            reset()
            return
        }
        if (departing) return

        // Po úmyslném zásahu nepřebírat řízení znovu, dokud pilot brzdu nepustí.
        val manual = abs(r) > .52f || p > .38f || p < -.48f
        if (!held) cancelled = false
        if (active && manual && held) cancelled = true
        if (cancelled || manual || abs(f.pitch) > .32f || abs(f.bank) > .72f ||
            !active && (abs(x) > 150f || abs(across) > .30f || height > 245f || f.pitch > .09f)) {
            blend = 0f
            cue = FighterCue.NONE
            return
        }

        // Brzdění, sestup i návrat k ose probíhají současně. Nech místo i na výdrž
        // těsně nad dráhou a dojezd (78² / 2 / 7 ≈ 435 m).
        val v = f.speed
        val brakeDistance = max(0f, v * v - FINAL_SPEED * FINAL_SPEED) / 80f + v * .8f
        val descent = height * 9.5f + min(height, 16f) * 12f
        val lateral = abs(x) + abs(across) * v
        // Po větším zásahu ještě několik sekund na srovnání křídel a podrovnání.
        val settle = 3.5f * FINAL_SPEED * World.smoothstep(0f, 20f, max(v - 82f, lateral - 6f))
        val needed = max(descent, max(brakeDistance, lateral * 5f + v) + settle)
        // Před zachycením nech asi čtvrt sekundy na vyrovnání dosavadního klesání.
        // Při prudkém pádu připočti i prostor na výběr oblouku při omezeném přetížení.
        val excess = max(0f, -f.verticalSpeed - 4f)
        val recovery = max(excess * .28f, excess * excess / 150f)
        val projectedX = f.x + across * dir * v
        val west = min(f.x, projectedX)
        // Mimo dráhu se do výběru vejde i stoupající terén. Západní stojánku
        // chráníme v obou směrech, od města vede finále nad střechami předměstí.
        val unsafe = !active && (left < needed + 715f || height < recovery ||
            abs(projectedX) > 195f ||
            z < World.RUNWAY_HALF_LENGTH && west < -55f && (height < 36f || west < -150f) ||
            z > World.RUNWAY_HALF_LENGTH + 150f && f.altitudeAgl < recovery + 6f ||
            f.world.hasCity && dir < 0f && z > 2100f && height < 20f + (z - 2100f) * .04f)
        if (v < 68f || v > 400f || left < 615f || unsafe) {
            cue = FighterCue.GO_AROUND
            blend = 0f
            return
        }
        if (!held) {
            cue = FighterCue.HOLD_BRAKE
            blend = 0f
            return
        }

        blend = min(1f, blend + dt * 2.5f)
        // Zachycení osy s výhledem dvě sekundy před sebe. Malé korekce pilota
        // posouvají záměrný bod, před podrovnáním se křídla srovnají.
        val trim = World.smoothstep(8f, 35f, height)
        val course = ((r * 18f * trim - x) / (v * 2f)).coerceIn(-.25f, .25f)
        roll = ((course - across) * 2.2f).coerceIn(-.38f, .38f)

        // Cíl 300 m za prahem, výška vzhledem k dráze, nikoli k údolí pod strojem.
        // Dokud se vracíme k ose nebo ještě brzdíme, nedotknout se země.
        val aim = z - (World.RUNWAY_HALF_LENGTH - 300f)
        var floor = max(0f, (aim - 100f) * .036f)
        floor = max(floor, (v - 82f).coerceAtMost(15f))
        floor = max(floor, ((lateral - 6f) * .6f).coerceAtMost(18f))
        if (z > World.RUNWAY_HALF_LENGTH + 150f) {
            val ahead = f.world.groundHeight(projectedX, f.z - forward * v)
            floor = max(floor, ahead - f.world.airportHeight + 10f)
        }
        val slope = (height - 1.5f) * v / max(115f, aim)
        val sink = minOf(max(1.6f, slope * (1f - .15f * p * trim)),
            1.45f + .38f * height, 2f + .75f * (height - floor))
        pitch = -asin((sink / v).coerceIn(-.085f, .112f)) / FlightModel.rad(f.type.maxPitchDownDeg)
        cue = when {
            lateral > 10f || abs(f.bank) > .14f || v > 105f -> FighterCue.ALIGN
            height < 9f && z < World.RUNWAY_HALF_LENGTH -> FighterCue.FLARE
            else -> FighterCue.DESCEND
        }
    }

    /** S vysouváním štítu stáhni tah, na finále už jen jemně dorovnávej rychlost. */
    fun accel(speed: Float, natural: Float): Float {
        val target = ((FINAL_SPEED - speed) * 1.1f).coerceIn(-45f, 12f)
        return World.lerp(natural, target, blend)
    }

    private companion object {
        const val FINAL_SPEED = 78f
    }
}
