package app.letadlo.game

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/** Elektrický naviják vrtulníku. Zvukové vlákno sdílí bílý šum ±0,5 s EngineSound. */
internal class WinchSound(sampleRate: Int = 22050) {
    init { require(sampleRate >= 8000) }

    private val dt = 1.0 / sampleRate
    private val scale = sqrt(sampleRate / 22050.0)
    private val driveRate = 1.0 - exp(-dt / .024)
    private val loadRate = 1.0 - exp(-dt / .061)
    private val clickRate = 6.283185 * 1610.0 * dt
    private var progress = 0f
    private var reverse = 0.0
    private var motor = 0.0
    private var direction = 0.0
    private var load = 0.0
    private var phase = 0.0
    private var gear = 0.0
    private var housing = 0.0
    private var turn = 0.0
    private var pawl = 0.0
    private var ring = 0.0

    val active: Boolean get() = progress > 0f || motor > .0001

    /** Stejnou hodnotu lze předávat v každém bloku. Nula včetně skoku po dokončení vždy vypíná. */
    fun setProgress(value: Float) {
        val next = if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
        if (next == progress) return
        if (next > 0f) {
            if (!active) direction = 0.0
            if (progress == 0f) turn = .89
            reverse = if (next < progress) 1.0 else 0.0
        }
        progress = next
    }

    fun sample(noise: Double): Double {
        if (!active) return 0.0
        motor += driveRate * ((if (progress > 0f) 1.0 else 0.0) - motor)
        direction += loadRate * (reverse - direction)
        load += loadRate * (progress - load)

        // Při zátěži otáčky lehce poklesnou. Při povolení lana se buben odvíjí rychleji.
        val hz = (452.0 - 31.0 * load + 142.0 * direction) * (.64 + .36 * motor)
        phase += hz * dt
        if (phase >= 1.0) phase -= 1.0
        val x = phase * 4.0 - 2.0
        val hum = x * (2.0 - abs(x))
        val teeth = 6.283185 * dt * (2.17 * hz)
        gear += teeth * (noise * scale - housing - .27 * gear)
        housing += teeth * gear
        val drive = hum * (.038 - .014 * hum * hum) + .093 * gear

        // Šestnáct kovových cvaknutí na třísekundový zdvih, bez navázání na rytmus HUD.
        if (progress > 0f) {
            turn += dt * (16.0 / 3.0) * (1.0 + direction)
            if (turn >= 1.0) {
                turn -= 1.0
                pawl += .074 + .033 * noise
            }
        }
        pawl -= clickRate * ring + 245.0 * dt * pawl
        ring += clickRate * pawl
        return (motor * (drive + ring)).coerceIn(-.20, .20)
    }
}
