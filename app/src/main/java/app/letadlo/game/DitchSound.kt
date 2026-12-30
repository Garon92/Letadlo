package app.letadlo.game

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Nouzový skluz dopraváku. Přimíchává se až za útlumem motoru, vedle běžného větru. */
internal class DitchSound(rate: Int) {
    init { require(rate >= 8000) }

    private val dt = 1.0 / rate
    private val angle = 2.0 * PI * dt
    private fun filter(hz: Double) = 1.0 - exp(-angle * hz)
    private val noiseScale = sqrt(12.0 * rate / 22050.0)
    private val fade = 1.0 - exp(-dt / .013)
    private val gustRate = filter(11.0)
    private val hissRate = filter(3450.0)
    private val flowRate = filter(685.0)
    private val lowRate = filter(90.0)
    private val swellRate = 1.0 - exp(-dt / .135)
    private val drainRate = 1.0 - exp(-dt / .21)
    private val impactDecay = exp(-dt / .117)
    private val spinDecay = exp(-dt / 1.47)

    private var playing = false
    private var gain = 0.0
    private var speedTarget = 0.0
    private var pace = 0.0
    private var airborne = false
    private var wet = false
    private var lastTime = 0f
    private var age = -1.0
    private var initialHz = 0.0
    private var spin = 0.0
    private var fan = 0.0
    private var core = 0.0
    private var strike = 0.0
    private var slap = 0.0
    private var spray = 0.0
    private var previous = 0.0
    private var hiss = 0.0
    private var flow = 0.0
    private var low = 0.0
    private var gust = 0.0

    val active: Boolean get() = playing || gain > .00001

    /** Jednou za blok. Pauza zachová obálky, obnovení zvukového vlákna načte stáří z letu. */
    fun set(active: Boolean, onWater: Boolean, speed: Float, time: Float, running: Boolean) {
        playing = false
        if (!active || !running || !time.isFinite() || !speed.isFinite()) return

        // Po úspěchu běží při novém startu stejné zvukové vlákno. Návrat o pár
        // sekund ve vzduchu naproti tomu nesmí znovu rozehrát doběh turbín.
        if (wet && !onWater && time < 1f) {
            age = -1.0
            spray = 0.0
            strike = 0.0
        }
        val v = speed.toDouble().coerceIn(0.0, 280.0)
        speedTarget = (v / 80.0).coerceAtMost(1.38)
        if (age < 0.0) {
            // Stejný základ jako motor dopraváku. Při obnově na hladině už je zastaven.
            initialHz = 119.0 + .45 * v
            age = if (onWater) 4.0 else time.toDouble().coerceAtLeast(0.0)
            spin = exp(-age / 1.47)
        } else if (age < 4.0 && time > age + .12) {
            // Při skoku vpřed přeskoč starý děj. Návrat v čase motor znovu neroztočí.
            age = time.toDouble()
            spin = exp(-age / 1.47)
        }
        if (onWater && airborne && time >= lastTime) {
            strike = speedTarget.coerceAtMost(1.0)
            slap = 0.0
        }
        lastTime = time
        airborne = !onWater
        wet = onWater
        playing = age < 4.0 || v > 0.0 || strike > .0001 || spray > .0001 || pace > .0001
    }

    /** Sdílený bílý šum ±0,5. Vně scénáře lze po doznění přeskočit celý blok. */
    fun sample(noise: Double): Double {
        if (!active) return 0.0
        gain += fade * ((if (playing) 1.0 else 0.0) - gain)
        pace += fade * (speedTarget - pace)
        // Nekorelovaný šum vedle původního větru, bez druhého generátoru.
        val source = noise * previous * noiseScale
        previous = noise
        hiss += hissRate * (source - hiss)
        flow += flowRate * (hiss - flow)
        low += lowRate * (flow - low)
        gust += gustRate * (low - gust)
        val rush = flow - low
        val mist = hiss - flow
        val swell = (.84 + 16.0 * gust).coerceIn(.48, 1.26)
        var out = pace * (.087 * mist + .115 * rush) * (.79 + 9.0 * abs(gust))

        if (age < 4.0) {
            // Ventilátor a jádro dobíhají různě rychle. Turbulence rozostří svištění lopatek.
            val rpm = .09 + .91 * spin
            fan += angle * initialHz * rpm * (1.0 + .048 * noise)
            core += angle * initialHz * 13.7 * (.16 + .84 * spin) * (1.0 + .075 * noise)
            val energy = (1.0 - age * .25) * (.54 + .46 * spin)
            out += energy * (.032 * sin(fan) + .023 * sin(9.0 * fan) +
                .012 * sin(core) + .32 * rush + .078 * spin * mist)
            if (playing) {
                spin *= spinDecay
                age += dt
            }
        }

        // První úder trupu a krátký výstřik. Vysoké proudy nabíhají se zpožděním.
        if (strike > .0001) {
            slap += angle * (65.0 + 112.0 * strike)
            val hit = strike * strike
            out += hit * (.13 * sin(slap) + 1.0 * rush) + strike * .35 * mist
            if (playing) strike *= impactDecay
        }
        val water = if (wet) speedTarget else 0.0
        spray += (water - spray) * if (water > spray) swellRate else drainRate
        out += spray * swell * (.59 * rush + (.095 + .118 * spray) * mist)
        return (gain * out).coerceIn(-.44, .44)
    }
}
