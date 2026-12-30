package app.letadlo.game

import kotlin.math.exp
import kotlin.math.sqrt

/** Šum deště a jednotlivé kapky na čelním skle. Mono, společný šum motoru ±0,5. */
internal class RainSound(rate: Int = 22050) {
    init { require(rate >= 8000) }

    private val dt = 1.0 / rate
    private val scale = sqrt(12.0 * rate / 22050.0)
    private val fade = 1.0 - exp(-dt / .034)
    private val slow = 1.0 - exp(-6.283185 * 1460.0 * dt)
    private val fast = 1.0 - exp(-6.283185 * 3920.0 * dt)
    private val bass = 1.0 - exp(-6.283185 * 410.0 * dt)
    private var target = 0.0
    private var level = 0.0
    private var cutoff = slow
    private var cutoffTarget = slow
    private var previous = 0.0
    private var wash = 0.0
    private var low = 0.0
    private var glassTarget = 0.0
    private var glass = 0.0
    private var density = 0.0
    private var untilDrop = .34
    private var seed = 0x712ED
    private var frequency = 0.0
    private var damping = 0.0
    private var impact = 0.0
    private var velocity = 0.0
    private var ring = 0.0

    val active: Boolean get() = target > 0.0 || level > .00001 || glass > .0001

    /** Jednou na blok. Nula včetně sněžení a pauzy nechá krátce doběhnout poslední kapky. */
    fun set(tone: Float, speed: Float, cockpit: Boolean) {
        val rain = if (tone.isFinite()) tone.toDouble().coerceIn(0.0, 1.0) else 0.0
        val v = if (speed.isFinite()) speed.toDouble().coerceIn(0.0, 610.0) else 0.0
        val wind = v / (v + 67.0)
        target = rain * (.052 + .043 * wind) * (if (cockpit) 1.0 else .60)
        cutoffTarget = slow + (fast - slow) * wind
        glassTarget = if (cockpit) rain else 0.0
        density = dt * glassTarget * (10.0 + 34.0 * wind)
        if (glassTarget == 0.0 && glass <= .0001) {
            glass = 0.0
            impact = 0.0
            velocity = 0.0
            ring = 0.0
            untilDrop = .34
        }
    }

    /** Jen při dopadu kapky. Nemění posloupnost šumu ostatních zvuků. */
    private fun random(): Double {
        seed = 1664525 * seed + 1013904223
        return (seed ushr 8) * (1.0 / 16777216.0)
    }

    fun sample(sharedNoise: Double): Double {
        if (!active) return 0.0
        level += (target - level) * fade
        cutoff += (cutoffTarget - cutoff) * fade
        // Součin dvou sousedních vzorků dává šustivější šum nezávislý na hlasitosti větru.
        val source = previous * sharedNoise * scale
        previous = sharedNoise
        wash += cutoff * (source - wash)
        low += bass * (wash - low)
        val air = level * (wash - low)
        if (glassTarget == 0.0 && glass <= .0001) return air

        glass += (glassTarget - glass) * fade
        untilDrop -= density
        if (untilDrop <= 0.0) {
            val gap = random()
            untilDrop += .13 + 2.61 * gap * gap
            // Velké kapky zní hlouběji a déle. Občas se potkají dvě rychle za sebou.
            val r = random()
            val size = r * r
            frequency = (6.283185 * dt * (1330.0 + 510.0 * random() - 810.0 * size)).coerceAtMost(1.24)
            damping = (2700.0 - 1240.0 * size) * dt
            impact = .085 + .10 * size
            velocity += .029 + .057 * size
        }
        velocity -= frequency * ring + damping * velocity
        ring += frequency * velocity
        // Krátký širokopásmový náraz před rezonancí skla.
        impact -= impact * (990.0 * dt)
        return (air + glass * (ring + impact * sharedNoise)).coerceIn(-.17, .17)
    }
}
