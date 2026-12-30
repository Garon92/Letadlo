package app.letadlo.game

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Mono zvuk proudění kolem kabiny a křídla. Nahrazuje motor i základní vítr. */
internal class GliderSound(sampleRate: Int) {
    init { require(sampleRate >= 8000) }

    private val dt = 1f / sampleRate
    private fun filter(hz: Float) = 1f - exp(-6.283185f * hz * dt)
    private val smooth = filter(3.8f)
    private val gustRate = filter(9f)
    private val bassRate = filter(97f)
    private val slow = filter(410f)
    private val fast = filter(1380f)
    private val trebleRate = filter(3160f)
    private val noiseScale = sqrt(sampleRate / 22050f) / 4294967296f
    private var seed = 0xD17EA
    private var pace = 0f
    private var paceTarget = 0f
    private var spoiler = 0f
    private var spoilerTarget = 0f
    private var gust = 0f
    private var treble = 0f
    private var wing = 0f
    private var bass = 0f

    private val attack = dt / .012f
    private val release = (.023f / dt).toInt()
    private val fade = 1f / release
    private var intervalStep = 0f
    private var interval = 1f
    private var liftRate = 0f
    private var duration = 0
    private var amplitude = 0f
    private var left = 0
    private var age = 0
    private var step = 0f
    private var level = 0f
    private var wave = 0f
    private var velocity = 0f

    /** Jednou na blok. Pro variometr použít čistý vztlak termiky po odečtení klesání. */
    fun update(speed: Float, lift: Float, brake: Float) {
        paceTarget = if (speed.isFinite()) speed.coerceIn(0f, 85f) / 85f else 0f
        spoilerTarget = if (brake.isFinite()) brake.coerceIn(0f, 1f) else 0f
        val climb = if (lift.isFinite()) lift.coerceIn(0f, 8f) else 0f
        // Hystereze u okraje proudu. Při výletu z něj právě probíhající puls ztišíme.
        val threshold = if (intervalStep > 0f) .12f else .26f
        if (paceTarget < .05f || climb <= threshold) {
            intervalStep = 0f
            interval = 1f
            left = minOf(left, release)
            return
        }
        intervalStep = (1.1f + .46f * climb) * dt
        liftRate = 2f * sin(3.141593f * (560f + 54f * climb) * dt)
        duration = ((.132f - .008f * climb) / dt).toInt()
        amplitude = .037f + .002f * climb
    }

    fun sample(): Float {
        if (paceTarget == 0f && pace < .00005f && left == 0) return 0f
        pace += (paceTarget - pace) * smooth
        spoiler += (spoilerTarget - spoiler) * smooth

        // Širší šum ve střemhlavém letu, s brzdami navíc nepravidelné hlubší nárazy.
        seed = 1664525 * seed + 1013904223
        val noise = seed * noiseScale
        gust += (noise - gust) * gustRate
        treble += (noise - treble) * trebleRate
        wing += (treble - wing) * (slow + (fast - slow) * pace)
        bass += (wing - bass) * bassRate
        val buffeting = spoiler * (.62f + abs(gust) * 48f).coerceAtMost(1.45f)
        val pressure = (wing - bass) * (.31f + .12f * pace + .24f * buffeting)
        val air = (treble - wing) * (.042f + .068f * pace + .081f * spoiler)
        var out = pace * (pressure + air) * (.97f + 12f * gust).coerceIn(.68f, 1.24f)

        // Perioda reaguje průběžně. Výšku a délku držíme po celý puls, bez glissanda.
        if (intervalStep > 0f) {
            interval += intervalStep
            if (interval >= 1f && left == 0) {
                interval -= 1f
                left = duration
                age = 0
                step = liftRate
                level = amplitude
                wave = 0f
                velocity = 1f
            }
        }
        if (left > 0) {
            val v = minOf(1f, age * attack, left * fade)
            out += level * wave * v * v * (3f - 2f * v)
            velocity -= step * wave
            wave += step * velocity
            age++
            left--
        }
        return out.coerceIn(-.25f, .25f)
    }
}
