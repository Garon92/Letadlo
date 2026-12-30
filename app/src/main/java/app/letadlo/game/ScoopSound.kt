package app.letadlo.game

import kotlin.math.exp

/** Mono. Ovládání i odběr vzorků patří zvukovému vláknu. */
internal class ScoopSound(sampleRate: Int) {
    init { require(sampleRate >= 8000) }

    private val dt = 1f / sampleRate
    private fun filter(hz: Float) = 1f - exp(-6.283185f * hz * dt)
    private val latchRate = 6.283185f * 1090f * dt
    private val gateRate = 6.283185f * 184f * dt
    private val splashRate = filter(3350f)
    private val flowRate = filter(640f)
    private val bassRate = filter(104f)
    private val gustRate = filter(17f)
    private val mistRate = filter(2370f)
    private val steamRate = filter(980f)
    private val reflectionRate = filter(1230f)
    private val reflections = FloatArray((sampleRate * .091f).toInt())
    private val early = reflections.size - (sampleRate * .037f).toInt()
    private val dropLength = (sampleRate * .91f).toInt()
    private val steamLength = (sampleRate * .78f).toInt()

    private var seed = 0x14A7BD
    private var remaining = 0
    private var water = 0
    private var steam = 0
    private var latch = 0f
    private var latchSpeed = 0f
    private var gate = 0f
    private var gateSpeed = 0f
    private var spray = 0f
    private var flow = 0f
    private var bass = 0f
    private var gust = 0f
    private var mist = 0f
    private var hiss = 0f
    private var reflected = 0f
    private var head = 0

    /** Stačí přečíst jednou před blokem. V tichu lze přeskočit celé míchání. */
    val active: Boolean get() = remaining > 0

    fun drop() {
        latchSpeed = .090f
        gateSpeed = .114f
        water = dropLength
        remaining = maxOf(remaining, water + reflections.size)
    }

    fun putOut() {
        steam = steamLength
        remaining = maxOf(remaining, steam + reflections.size)
    }

    private fun noise(): Float {
        seed = 1664525 * seed + 1013904223
        return seed * (1f / 4294967296f)
    }

    fun sample(): Float {
        if (remaining == 0) return 0f
        remaining--
        var dry = 0f
        if (water > 0) {
            val t = (dropLength - water) * dt
            water--
            // Nejprve západka, pak dunivá odezva plechových dvířek.
            if (t < .32f) {
                latchSpeed -= latchRate * latch + 218f * dt * latchSpeed
                latch += latchRate * latchSpeed
                gateSpeed -= gateRate * gate + 78f * dt * gateSpeed
                gate += gateRate * gateSpeed
                dry = gate + latch
            }
            // Proud vyrazí s malým zpožděním. S úbytkem vody zbývají hlavně kapky.
            spray += splashRate * (noise() - spray)
            flow += flowRate * (spray - flow)
            bass += bassRate * (flow - bass)
            gust += gustRate * (bass - gust)
            val open = ((t - .024f) * 16f).coerceIn(0f, 1f)
            val level = (water * dt * 1.65f).coerceAtMost(1f)
            val swell = (.88f + 12f * gust).coerceIn(.48f, 1.18f)
            dry += open * level * swell * ((flow - bass) * (.28f + .62f * level) + .21f * (spray - flow))
        }
        if (steam > 0) {
            // Vzdálená pára dorazí o 65 ms později, bez ostrého nárazu u ucha.
            val t = (steamLength - steam) * dt - .065f
            steam--
            if (t > 0f) {
                mist += mistRate * (noise() - mist)
                hiss += steamRate * (mist - hiss)
                val swell = (t * 13f).coerceAtMost(1f) * (steam * dt * 2.15f).coerceAtMost(1f)
                dry += (mist - hiss) * (.32f * swell)
            }
        }
        // Dva tlumené odrazy přidají hloubku i na jediném reproduktoru. Bez zpětné vazby.
        var tap = head + early
        if (tap >= reflections.size) tap -= reflections.size
        val echo = reflections[tap] * .28f + reflections[head] * .15f
        if (remaining < reflections.size) reflected = 0f
        else reflected += reflectionRate * (dry - reflected)
        reflections[head] = reflected
        head++
        if (head == reflections.size) head = 0
        return (dry + echo).coerceIn(-.25f, .25f)
    }
}
