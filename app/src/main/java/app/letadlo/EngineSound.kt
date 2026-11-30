package app.letadlo

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import app.letadlo.game.AircraftType
import java.util.Random
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Procedurální zvuk pístového motoru a větru. Žádné zvukové soubory –
 * vše se syntetizuje v reálném čase na vlastním vlákně.
 */
class EngineSound(private val type: AircraftType = AircraftType.SPORT) {

    private val jet = type == AircraftType.FIGHTER || type == AircraftType.AIRLINER
    private val heli = type == AircraftType.HELICOPTER
    private val steamEngine = type == AircraftType.AIRSHIP
    private val droneMotors = type == AircraftType.DRONE

    /** Vzducholoď jede na páru naplno – zapíská parní píšťala. */
    @Volatile var boosting = false

    /** Rychlost letadla v m/s – určuje otáčky a sílu větru. */
    @Volatile var speed = 0f

    /** Motor běží (po havárii zhasne). */
    @Volatile var running = true

    @Volatile private var boomRequested = false
    @Volatile private var alive = false
    /** Číslo běhu – starý zvukový vlákno, které se nestihlo ukončit, se samo vypne. */
    @Volatile private var runId = 0
    private var thread: Thread? = null

    fun start() {
        if (alive) return
        alive = true
        val id = ++runId
        thread = Thread({ loop(id) }, "letadlo-zvuk").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        alive = false
        runId++
        thread?.join(400)
        thread = null
    }

    fun explode() {
        boomRequested = true
        running = false
    }

    @Volatile private var launchRequested = false
    @Volatile private var smallBoomRequested = false

    /** Syknutí odpálené rakety. */
    fun launch() {
        launchRequested = true
    }

    @Volatile private var whistleRequested = false

    /** Hvízdání padající bomby (klesající tón). */
    fun whistle() {
        whistleRequested = true
    }

    /** Výbuch rakety (motor běží dál). */
    fun boom() {
        smallBoomRequested = true
    }

    companion object {
        const val CHIME_SMALL = 1
        const val CHIME_BIG = 2
        const val CHIME_BAD = 3
        const val CHIME_COUNT = 4
        const val CHIME_GO = 5
    }

    @Volatile private var chimeRequested = 0
    @Volatile private var warnRequested = false
    @Volatile private var sonicRequested = false

    /** Dvojitý třesk při průrazu zvukové bariéry. */
    fun sonicBoom() {
        sonicRequested = true
    }

    /** Krátká znělka: [CHIME_SMALL] kruh/brána, [CHIME_BIG] zásah/přistání, [CHIME_BAD] nezdar, odpočet. */
    fun chime(kind: Int) {
        chimeRequested = kind
    }

    /** Dvojí pípnutí varování „vytáhni". */
    fun warn() {
        warnRequested = true
    }

    private fun loop(id: Int) {
        val rate = 22050
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(min, 4096))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            return
        }
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            return
        }
        track.play()

        val buf = ShortArray(512)
        val rnd = Random()
        val twoPi = 2.0 * PI
        var phase = 0.0
        var chug = 0.0
        var freq = 30.0
        var vol = 0.0
        var wind = 0.0
        var windVol = 0.0
        var boom = 0.0
        var boomLp = 0.0
        var roar = 0.0
        var hiss = 0.0
        var whistle = 0.0
        var chuffPhase = 0.0
        var m1 = 0.0
        var m2 = 0.0
        var m3 = 0.0
        var m4 = 0.0
        var pipe = 0.0
        var whistlePhase = 0.0
        var chimeKind = 0
        var chimeT = 0.0
        var chimePhase = 0.0
        var warnT = -1.0
        var warnPhase = 0.0
        var sonicT = -1.0
        var sonicLp = 0.0
        val dtS = 1.0 / rate
        try {
            while (alive && runId == id) {
                if (boomRequested) {
                    boomRequested = false
                    boom = 1.0
                }
                if (smallBoomRequested) {
                    smallBoomRequested = false
                    boom = maxOf(boom, 0.55)
                }
                if (launchRequested) {
                    launchRequested = false
                    hiss = 1.0
                }
                if (whistleRequested) {
                    whistleRequested = false
                    whistle = 1.0
                }
                val ch = chimeRequested
                if (ch != 0) {
                    chimeRequested = 0
                    chimeKind = ch
                    chimeT = 0.0
                }
                if (warnRequested) {
                    warnRequested = false
                    if (warnT < 0.0) warnT = 0.0
                }
                if (sonicRequested) {
                    sonicRequested = false
                    sonicT = 0.0
                }
                val v = speed.toDouble()
                val on = running
                val tone = type.engineTone.toDouble()
                val targetF = if (!on) 8.0 else when {
                    jet -> 70.0 * tone + v * 0.45
                    heli -> 28.0
                    else -> (34.0 + v * 0.8) * tone
                }
                val targetV = if (on) 0.20 + min(v, 80.0) / 80.0 * 0.16 else 0.0
                val targetWind = min(v, 110.0) / 110.0 * 0.22
                for (i in buf.indices) {
                    freq += (targetF - freq) * 0.0003
                    vol += (targetV - vol) * 0.0005
                    windVol += (targetWind - windVol) * 0.0004
                    phase += freq / rate
                    if (phase >= 1.0) phase -= 1.0
                    chug += freq * 0.5 / rate
                    if (chug >= 1.0) chug -= 1.0
                    val w = twoPi * phase
                    var s = 0.55 * sin(w) + 0.30 * sin(2 * w + 0.4) + 0.18 * sin(3 * w + 1.1) + 0.10 * sin(5 * w + 0.2)
                    wind = wind * 0.985 + (rnd.nextDouble() - 0.5) * 0.15
                    var out: Double
                    if (jet) {
                        // hvízdání turbíny + hukot výtoku
                        roar = roar * 0.9 + (rnd.nextDouble() - 0.5) * 0.25
                        s = 0.25 * sin(w * 9.0) + 0.15 * sin(w * 13.7) + 0.4 * sin(w)
                        out = s * vol * 0.5 + roar * vol * 2.6 + wind * windVol * 3.0
                    } else if (droneMotors) {
                        // čtyři rychlé motory: vysoké kvílení s mírně rozladěnými vrtulemi
                        val f0 = 210.0 + v * 6.0
                        m1 += f0 / rate; m2 += f0 * 1.013 / rate; m3 += f0 * 0.987 / rate; m4 += f0 * 1.021 / rate
                        if (m1 >= 1.0) m1 -= 1.0
                        if (m2 >= 1.0) m2 -= 1.0
                        if (m3 >= 1.0) m3 -= 1.0
                        if (m4 >= 1.0) m4 -= 1.0
                        val whine = sin(twoPi * m1) + sin(twoPi * m2) + sin(twoPi * m3) + sin(twoPi * m4) +
                            0.4 * (sin(2 * twoPi * m1) + sin(2 * twoPi * m3))
                        roar = roar * 0.6 + (rnd.nextDouble() - 0.5) * 0.4
                        out = (whine * 0.11 + roar * 0.5) * vol + wind * windVol * 2.5
                    } else if (steamEngine) {
                        // parní stroj: rytmické „čuch" + hluboký hukot kotle
                        chuffPhase += (1.3 + v * 0.11) / rate
                        if (chuffPhase >= 1.0) chuffPhase -= 1.0
                        val env = kotlin.math.exp(-chuffPhase * 7.0)
                        roar = roar * 0.86 + (rnd.nextDouble() - 0.5) * 0.3
                        out = (roar * 3.2 * env + 0.18 * sin(w * 0.5)) * vol * 1.4 + wind * windVol * 2.0
                        if (boosting) {
                            pipe += 1.0 / rate
                            out += (sin(twoPi * 740.0 * pipe) + 0.7 * sin(twoPi * 932.0 * pipe) + 0.4 * sin(twoPi * 1110.0 * pipe)) * 0.05
                        }
                    } else if (heli) {
                        // údery listů rotoru
                        roar = roar * 0.8 + (rnd.nextDouble() - 0.5) * 0.4
                        val slap = 0.5 + 0.5 * sin(twoPi * chug * 0.9)
                        val beat = slap * slap * slap * slap
                        out = (roar * 2.2 + 0.5 * sin(w)) * vol * (0.25 + 1.4 * beat) + wind * windVol * 2.0
                    } else {
                        s *= 0.72 + 0.28 * sin(twoPi * chug)
                        out = s * vol + wind * windVol * 3.0
                    }
                    if (chimeKind != 0) {
                        // znělky: jednoduché tóny s rychle doznívající obálkou
                        val t = chimeT
                        var f = 0.0
                        var env = 0.0
                        var dur = 0.3
                        when (chimeKind) {
                            CHIME_SMALL -> { f = if (t < 0.07) 1047.0 else 1568.0; env = kotlin.math.exp(-(if (t < 0.07) t else t - 0.07) * 11.0); dur = 0.4 }
                            CHIME_BIG -> {
                                // stoupající akord C–E–G–C
                                val note = minOf(3, (t / 0.09).toInt())
                                f = when (note) { 0 -> 523.0; 1 -> 659.0; 2 -> 784.0; else -> 1047.0 }
                                env = kotlin.math.exp(-(t - note * 0.09) * (if (note == 3) 4.0 else 9.0))
                                dur = 0.85
                            }
                            CHIME_BAD -> { f = 300.0 - 160.0 * t; env = kotlin.math.exp(-t * 4.5); dur = 0.55 }
                            CHIME_COUNT -> { f = 784.0; env = kotlin.math.exp(-t * 16.0); dur = 0.22 }
                            CHIME_GO -> { f = 1175.0; env = kotlin.math.exp(-t * 5.0); dur = 0.6 }
                        }
                        chimePhase += f / rate
                        if (chimePhase >= 1.0) chimePhase -= 1.0
                        val a = minOf(1.0, t * 400.0) * env
                        out += (sin(twoPi * chimePhase) * 0.2 + sin(2 * twoPi * chimePhase) * 0.05) * a
                        chimeT += dtS
                        if (chimeT > dur) chimeKind = 0
                    }
                    if (sonicT >= 0.0) {
                        // „N-vlna": dva tvrdé údery hned po sobě a dunění
                        val t = sonicT
                        val e = kotlin.math.exp(-t * 20.0) + if (t > 0.13) kotlin.math.exp(-(t - 0.13) * 20.0) else 0.0
                        sonicLp = sonicLp * 0.9 + (rnd.nextDouble() - 0.5) * 0.2
                        out += sonicLp * e * 5.5 + sin(twoPi * 38.0 * t) * e * 0.4
                        sonicT += dtS
                        if (sonicT > 0.7) sonicT = -1.0
                    }
                    if (warnT >= 0.0) {
                        // dvě krátká ostrá pípnutí
                        val on = warnT < 0.12 || (warnT > 0.19 && warnT < 0.31)
                        if (on) {
                            warnPhase += 1050.0 / rate
                            if (warnPhase >= 1.0) warnPhase -= 1.0
                            out += if (warnPhase < 0.5) 0.09 else -0.09
                        }
                        warnT += dtS
                        if (warnT > 0.36) warnT = -1.0
                    }
                    if (whistle > 0.002) {
                        whistlePhase += (450.0 + 1000.0 * whistle) / rate
                        if (whistlePhase >= 1.0) whistlePhase -= 1.0
                        out += sin(twoPi * whistlePhase) * 0.14 * minOf(1.0, whistle * 4.0)
                        whistle *= 0.99994
                    }
                    if (hiss > 0.001) {
                        out += (rnd.nextDouble() * 2.0 - 1.0) * hiss * 0.45
                        hiss *= 0.99965
                    }
                    if (boom > 0.0003) {
                        boomLp = boomLp * 0.93 + (rnd.nextDouble() * 2.0 - 1.0) * 0.07
                        out += boomLp * boom * 4.0 + (rnd.nextDouble() * 2.0 - 1.0) * boom * boom * 0.35
                        boom *= 0.99988
                    }
                    if (out > 1.0) out = 1.0
                    if (out < -1.0) out = -1.0
                    buf[i] = (out * 30000.0).toInt().toShort()
                }
                track.write(buf, 0, buf.size)
            }
        } finally {
            try {
                track.pause()
                track.flush()
            } catch (e: Exception) {
            }
            track.release()
        }
    }
}
