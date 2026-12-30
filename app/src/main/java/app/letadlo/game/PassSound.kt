package app.letadlo.game

import kotlin.math.sqrt

/** Krátké míjení jednoho stroje. Používá bílý šum ±0,5 z EngineSound. */
internal class PassSound(private val sampleRate: Int = 22050) {
    init { require(sampleRate >= 8000) }

    private val dt = 1.0 / sampleRate
    private val scale = 22050.0 * dt
    private val noiseGain = sqrt(1.0 / scale)
    private var frame = 0
    private var peak = 0
    private var end = -1
    private var sweep = 0.0
    private var mach = 0.0
    private var gain = 0.0
    private var focus = 0.0
    private var blades = 0.0
    private var rotor = false
    private var phase = 0.0
    private var air = 0.0
    private var body = 0.0
    private var bass = 0.0
    private var band = 0.0
    private var low = 0.0

    val active: Boolean get() = frame <= end

    /** Nejmenší rozestup v metrech, relativní rychlost v m/s, čas do minutí v sekundách. */
    fun start(type: AircraftType, miss: Float, speed: Float, eta: Float) {
        if (active || !miss.isFinite() || !speed.isFinite() || !eta.isFinite() ||
            miss < 0f || miss >= AirTraffic.NEAR_PASS || speed < 30f) return
        val v = speed.toDouble()
        val d = miss.toDouble()
        val pace = (v / 300.0).coerceAtMost(1.0)
        frame = 0
        // Při těsném křížení zbývá i po posledním kroku fyziky čas na krátký náběh.
        peak = (eta.coerceIn(.09f, .34f) * sampleRate).toInt()
        end = peak + ((.55 - .19 * pace) * sampleRate).toInt()
        // Podélný posun za snímek v násobcích odstupu. Vyhladit průchod nulou
        // i při téměř souběžném letu a omezit posun frekvence nad Mach 1.
        sweep = dt / (d / v).coerceIn(.043, .22)
        mach = (104.0 / 343.0) * v / sqrt(v * v + 104.0 * 104.0)
        gain = (.80 + .20 * pace) * (1.0 - .61 * d / AirTraffic.NEAR_PASS)
        focus = 6.283185 * dt * when (type) {
            AircraftType.FIGHTER -> 1110.0
            AircraftType.AIRLINER -> 745.0
            AircraftType.HELICOPTER -> 305.0
            else -> 455.0
        }
        rotor = type == AircraftType.HELICOPTER
        blades = dt * when (type) {
            AircraftType.FIGHTER, AircraftType.AIRLINER -> 0.0
            AircraftType.HELICOPTER -> 18.0
            else -> 82.0
        }
        phase = 0.0
        air = 0.0
        body = 0.0
        bass = 0.0
        band = 0.0
        low = 0.0
    }

    fun sample(noise: Double): Double {
        if (!active) return 0.0
        val i = frame++
        val along = (i - peak) * sweep
        val radial = along / sqrt(1.0 + along * along)
        val ratio = 1.0 / (1.0 + mach * radial)
        val t = if (i < peak) i.toDouble() / peak else (end - i).toDouble() / (end - peak)
        val envelope = t * t * (3.0 - 2.0 * t)

        // Širší šum u náběžné hrany, po přeletu hlavně hlubší hukot motoru.
        val source = noise * noiseGain
        val rate = scale * ratio
        air += (source - air) * (.52 * rate).coerceAtMost(.91)
        body += (air - body) * (.14 * rate)
        bass += (body - bass) * (.025 * rate)
        val wash = (body - bass) * (.65 + .12 * radial) + (air - body) * (.23 - .12 * radial)

        // Šum rozkmitá užší pásmo turbíny nebo vrtule. Bez samostatného tónu.
        val step = (focus * ratio).coerceAtMost(1.15)
        band += step * (source - low - .096 * band)
        low += step * band
        var engine = wash + .135 * band
        if (blades > 0.0) {
            phase += blades * ratio
            if (phase >= 1.0) phase -= 1.0
            val blade = 4.0 * phase * (1.0 - phase)
            engine = (wash + .23 * band) * if (rotor) .33 + 1.44 * blade * blade else .49 + .79 * blade
        }
        return (gain * envelope * engine).coerceIn(-.33, .33)
    }
}
