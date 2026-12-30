package app.letadlo.game

import kotlin.math.exp
import kotlin.math.sqrt

/** Hořák horkovzdušného balónu. Sdílí bílý šum ±0,5 s EngineSound. */
internal class BurnerSound(sampleRate: Int = 22050) {
    init { require(sampleRate >= 8000) }

    private val dt = 1.0 / sampleRate
    private val scale = sqrt(sampleRate / 22050.0)
    private fun follow(seconds: Double) = 1.0 - exp(-dt / seconds)
    private fun filter(hz: Double) = 1.0 - exp(-6.283185 * hz * dt)
    private val valveRate = follow(.006)
    private val fill = follow(.041)
    private val release = follow(.029)
    private val nozzleRate = filter(2840.0)
    private val flameRate = filter(540.0)
    private val bassRate = filter(78.0)
    private val gustRate = filter(13.0)
    private val roarRate = 6.283185 * 206.0 * dt
    private var target = 0.0
    private var gas = 0.0
    private var plume = 0.0
    private var nozzle = 0.0
    private var flame = 0.0
    private var bass = 0.0
    private var gust = 0.0
    private var rumble = 0.0
    private var flow = 0.0

    val active: Boolean get() = target > 0.0 || plume + gas > .0001

    /** Jednou na blok včetně nuly při zhasnutí nebo opuštění dosahu. */
    fun setLevel(level: Float) {
        target = if (level.isFinite()) level.toDouble().coerceIn(0.0, 1.0) else 0.0
    }

    fun sample(noise: Double): Double {
        if (!active) return 0.0
        // Plyn vyrazí tryskou dřív, než se rozvine plamen. Zážeh vznikne jen při nárůstu.
        gas += valveRate * (target - gas)
        plume += (if (gas > plume) fill else release) * (gas - plume)
        val ignition = (gas - plume).coerceAtLeast(0.0)

        nozzle += nozzleRate * (scale * noise - nozzle)
        flame += flameRate * (nozzle - flame)
        bass += bassRate * (flame - bass)
        gust += gustRate * (bass - gust)
        val turbulence = (gust * 16.0).coerceIn(-.33, .33)

        // Tlumený hukot mění barvu se zážehem i nepravidelným prouděním horkého vzduchu.
        val rate = roarRate * (1.0 + .54 * ignition + .23 * turbulence)
        flow += rate * (nozzle - rumble - .64 * flow)
        rumble += rate * flow
        val roar = (.53 * (flame - bass) + .47 * flow) * (plume + 1.38 * ignition)
        val hiss = (nozzle - flame) * (.055 * gas + .065 * gas * gas + .17 * ignition)
        return (roar * (.93 + turbulence) + hiss).coerceIn(-.29, .29)
    }
}
