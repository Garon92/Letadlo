package app.letadlo.game

import kotlin.math.abs

/** Kola na viaduktu a závan při míjení. Mono 22 050 Hz jako vítr v EngineSound. */
internal class TrainSound(speedMps: Float) {
    private val metresPerSample = abs(speedMps.toDouble()) / 22050.0
    private var target = 0.0
    private var gain = 0.0
    private var doppler = 1.0
    private var pitch = 1.0
    private var axle = 0
    private var next = 0.0
    private var hit = 0.0
    private var ring = 0.0
    private var velocity = 0.0
    private var rumble = 0.0
    private var wheel = 0.0
    private var air = 0.0
    private var low = 0.0

    /** Jednou na blok. Metry a m/s, kladná rychlost znamená přiblížení. Mimo dosah jen doznívá. */
    fun prepare(distance: Float, closingSpeed: Float): Boolean {
        if (!(distance >= 0f && distance < 200f && metresPerSample > 0.0)) {
            target = 0.0
            return gain > 0.0001
        }
        val near = 1.0 - distance / 200.0
        target = near * near
        // Při nadzvukovém průletu omezíme posun i tempo, aby ruch zůstal čitelný.
        doppler = if (closingSpeed.isFinite()) 1.0 + (closingSpeed / 343.0).coerceIn(-0.33, 0.40) else 1.0
        return true
    }

    /** Sdílený bílý šum motoru v rozsahu −0,5 až 0,5. Přimíchat před limiterem. */
    fun sample(noise: Double): Double {
        gain += (target - gain) * 0.002
        pitch += (doppler - pitch) * 0.0014
        next -= metresPerSample * pitch
        if (next <= 0.0) {
            // Jeden vůz 22 m, dvě dvojice náprav po 2,04 m. Zachovej přesah mezi vzorky.
            next += when (axle) {
                0, 2 -> 2.04
                1 -> 5.30
                else -> 12.62
            }
            hit = if (axle == 0 || axle == 3) 1.0 else 0.80
            axle = (axle + 1) and 3
        }
        // Krátký širokopásmový ráz rozkmitá kov, po uvolnění tlaku rychle ztichne.
        val impact = noise * hit
        val rate = (0.27 + 0.07 * hit) * pitch
        velocity += rate * (impact - ring) - 0.005 * velocity
        ring += rate * velocity
        // Delší, níže položená odezva mostovky na nápravy a nerovnosti trati.
        val deep = .052 * pitch
        wheel += deep * (0.25 * noise + impact - rumble) - .0025 * wheel
        rumble += deep * wheel
        hit *= 0.988

        // V dálce se ztratí nejdřív ostré hrany úderů a výšky svištění.
        air += (noise - air) * ((0.18 + 0.29 * gain) * pitch)
        low += (air - low) * (0.075 * pitch)
        val rush = (air - low) * (0.075 + 0.085 * gain)
        val clack = (0.16 * ring + 0.20 * impact) * (0.54 + 0.46 * gain)
        return gain * (rush + clack + 0.34 * rumble)
    }
}
