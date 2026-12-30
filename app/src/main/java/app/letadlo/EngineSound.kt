package app.letadlo

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import app.letadlo.game.AircraftType
import app.letadlo.game.AlpineRail
import app.letadlo.game.GliderSound
import app.letadlo.game.BurnerSound
import app.letadlo.game.WinchSound
import app.letadlo.game.RainSound
import app.letadlo.game.DitchSound
import app.letadlo.game.PassSound
import app.letadlo.game.TrafficPass
import app.letadlo.game.TrainSound
import app.letadlo.game.RunwaySound
import app.letadlo.game.DeckSound
import app.letadlo.game.ScoopSound
import app.letadlo.game.SurfaceRush
import java.util.Random
import java.util.concurrent.atomic.AtomicReference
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
    @Volatile var lift = 0f
    @Volatile var airBrake = 0f
    @Volatile var speed = 0f

    /** Výška podvozku v metrech, mimo let nekonečno. Tříšť má stejnou sílu 0..1 jako ve scéně. */
    @Volatile var flybyHeight = Float.POSITIVE_INFINITY
    @Volatile var spray = 0f

    @Volatile var burnerVolume = 0f
    @Volatile var winchProgress = 0f
    @Volatile var rain = false
    @Volatile var rainOnGlass = false
    @Volatile var riverTime = -1f
    @Volatile var onRiver = false
    @Volatile private var trainDistance = Float.POSITIVE_INFINITY
    @Volatile private var trainClosing = 0f
    private var trainTime = 0f

    fun railway(distance: Float, time: Float) {
        val dt = time - trainTime
        trainClosing = if (dt in .01f..0.5f && trainDistance.isFinite() && distance.isFinite())
            (trainDistance - distance) / dt else 0f
        trainDistance = distance
        trainTime = time
    }

    @Volatile private var runwayState = 0
    @Volatile private var waterEvent = 0

    fun dropWater(extinguished: Boolean) {
        if (alive) waterEvent = if (extinguished) 2 else 1
    }
    @Volatile private var touchdownRequested = Float.NaN

    /** Stav kol po přistání. Svislou rychlost poslat jen jednou při novém dotyku. */
    fun runway(rolling: Boolean, brake: Boolean, touchdownVs: Float = Float.NaN, deck: Boolean = false) {
        if (!jet) return
        runwayState = when {
            !rolling -> 0
            deck -> if (brake) 3 else 4
            brake -> 2
            else -> 1
        }
        if (!rolling) touchdownRequested = Float.NaN
        else if (alive && running && touchdownVs.isFinite()) touchdownRequested = touchdownVs
    }

    /** Motor běží (po havárii zhasne). */
    @Volatile var running = true

    @Volatile private var boomRequested = false
    @Volatile private var alive = false
    /** Číslo běhu – starý zvukový vlákno, které se nestihlo ukončit, se samo vypne. */
    @Volatile private var runId = 0
    private var thread: Thread? = null

    fun start() {
        if (alive) return
        // požadavky z doby, kdy zvuk neběžel (výbuch bomby po havárii…), se nepřehrají
        boomRequested = false
        smallBoomRequested = false
        launchRequested = false
        whistleRequested = false
        chimeRequested = 0
        warnRequested = false
        sonicRequested = false
        whooshRequested = false
        runwayState = 0
        waterEvent = 0
        encounter.set(null)
        touchdownRequested = Float.NaN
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
        if (alive) boomRequested = true
        running = false
    }

    @Volatile private var launchRequested = false
    @Volatile private var smallBoomRequested = false

    /** Syknutí odpálené rakety. */
    fun launch() {
        if (alive) launchRequested = true
    }

    @Volatile private var whistleRequested = false

    /** Hvízdání padající bomby (klesající tón). */
    fun whistle() {
        if (alive) whistleRequested = true
    }

    /** Výbuch rakety (motor běží dál). */
    fun boom() {
        if (alive) smallBoomRequested = true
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
    private val encounter = AtomicReference<TrafficPass?>()
    fun trafficPass(pass: TrafficPass) {
        if (alive) encounter.set(pass)
    }

    @Volatile private var whooshRequested = false

    /** Zasvištění při těsném průletu. */
    fun whoosh() {
        if (alive) whooshRequested = true
    }

    /** Dvojitý třesk při průrazu zvukové bariéry. */
    fun sonicBoom() {
        if (alive) sonicRequested = true
    }

    /** Krátká znělka: [CHIME_SMALL] kruh/brána, [CHIME_BIG] zásah/přistání, [CHIME_BAD] nezdar, odpočet. */
    fun chime(kind: Int) {
        if (alive) chimeRequested = kind
    }

    /** Dvojí pípnutí varování „vytáhni". */
    fun warn() {
        if (alive) warnRequested = true
    }

    /**
     * Hlasitost motoru jednotlivých letadel – změřeno přes simulovaný reproduktor
     * telefonu tak, aby všechna zněla zhruba stejně hlasitě (a znělky byly slyšet).
     */
    private val engineGain = when (type) {
        AircraftType.GLIDER -> 1.0
        AircraftType.SPORT -> 0.9
        AircraftType.FIGHTER, AircraftType.AIRLINER -> 0.3
        AircraftType.HELICOPTER -> 0.33
        AircraftType.BOMBER -> 0.84
        AircraftType.AIRSHIP -> 0.62
        AircraftType.DRONE -> 0.8
    }
    private val cruise = type.cruise.toDouble().coerceAtLeast(1.0)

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
        val surface = SurfaceRush(type)
        val winch = if (heli) WinchSound(rate) else null
        val rainfall = RainSound(rate)
        val emergency = if (type == AircraftType.AIRLINER) DitchSound(rate) else null
        val burner = BurnerSound(rate)
        val train = TrainSound(AlpineRail.TRAIN_SPEED)
        val glider = if (type == AircraftType.GLIDER) GliderSound(rate) else null
        val wheels = if (jet) RunwaySound() else null
        val cable = if (type == AircraftType.FIGHTER) DeckSound() else null
        var passing: PassSound? = null
        var scoop: ScoopSound? = null
        val twoPi = 2.0 * PI
        var phase = 0.0
        var chug = 0.0
        var freq = 30.0
        var vol = 0.0
        var windLp = 0.0
        var windHp = 0.0
        var windVol = 0.0
        var chimeTail = 0.0
        var lastChime = 0.0
        var whooshT = -1.0
        var whLp = 0.0
        var whHp = 0.0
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
                    // znělka přeruší předchozí: ta plynule dozní, ať to necvakne
                    chimeTail = lastChime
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
                if (whooshRequested) {
                    whooshRequested = false
                    whooshT = 0.0
                }
                val v = speed.toDouble()
                val on = running
                val tone = type.engineTone.toDouble()
                val targetF = if (!on) 8.0 else when {
                    jet -> 70.0 * tone + v * 0.45
                    heli -> 28.0
                    else -> (62.0 + v * 0.8) * tone
                }
                // hlasitost a vítr podle rychlosti vůči cestovní (stíhačka sílí až do 2 000 km/h)
                glider?.update(if (on) speed else 0f, if (on) lift else 0f, if (on) airBrake else 0f)
                val rel = if (glider != null) 0.0 else min(v / cruise, 1.3)
                val prop = !(jet || heli || steamEngine || droneMotors)
                val targetV = if (!on) 0.0 else if (prop) 0.36 + rel * 0.04 else 0.28 + rel * 0.1
                val targetWind = Math.pow(rel, 1.2) * 0.16
                val nearSurface = surface.prepare(if (on) v else 0.0, flybyHeight, spray)
                val rail = train.prepare(if (on) trainDistance else Float.POSITIVE_INFINITY, trainClosing)
                val state = if (on) runwayState else 0
                val deck = cable?.takeIf { it.prepare(v, state == 3, state == 4) }
                val event = waterEvent
                if (event != 0) {
                    waterEvent = 0
                    val effect = scoop ?: ScoopSound(rate).also { scoop = it }
                    if (event == 1) effect.drop() else effect.putOut()
                }
                val water = scoop?.takeIf { it.active }
                if (encounter.get() != null) encounter.getAndSet(null)?.let { pass ->
                    val effect = passing ?: PassSound(rate).also { passing = it }
                    effect.start(pass.type, pass.miss, pass.speed, pass.eta)
                }
                winch?.setProgress(if (on) winchProgress else 0f)
                val hoist = winch?.takeIf { it.active }
                rainfall.set(if (on && rain) 1f else 0f, v.toFloat(), rainOnGlass)
                val shower = rainfall.takeIf { it.active }
                val time = riverTime
                emergency?.set(time >= 0f, onRiver, v.toFloat(), time, on && time > 0f)
                val river = emergency?.takeIf { it.active }
                val power = if (time < 0f) engineGain else engineGain * (1.0 - time / 1.15).coerceIn(0.0, 1.0)
                burner.setLevel(if (on) burnerVolume else 0f)
                val flame = burner.takeIf { it.active }
                val crossing = passing?.takeIf { it.active }
                val runway = wheels?.takeIf {
                    val hit = touchdownRequested
                    if (!hit.isNaN()) touchdownRequested = Float.NaN
                    it.prepare(v, state != 0, state == 2 || state == 3, hit)
                }
                for (i in buf.indices) {
                    freq += (targetF - freq) * 0.0003
                    vol += (targetV - vol) * 0.0005
                    windVol += (targetWind - windVol) * 0.0004
                    phase += freq / rate
                    if (phase >= 1.0) phase -= 1.0
                    chug += freq * 0.5 / rate
                    if (chug >= 1.0) chug -= 1.0
                    val w = twoPi * phase
                    // vítr jako pásmový šum ~300–1500 Hz (to telefonní reproduktor zahraje)
                    val noise = rnd.nextDouble() - 0.5
                    windLp += 0.35 * (noise - windLp)
                    windHp += 0.085 * (windLp - windHp)
                    val wind = (windLp - windHp) * 2.2
                    var out: Double
                    if (glider != null) {
                        out = glider.sample().toDouble()
                    } else if (jet) {
                        // hvízdání turbíny + hukot výtoku
                        roar = roar * 0.9 + (rnd.nextDouble() - 0.5) * 0.25
                        val s = 0.25 * sin(w * 9.0) + 0.15 * sin(w * 13.7) + 0.4 * sin(w)
                        out = s * vol * 0.5 + roar * vol * 2.6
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
                        out = (whine * 0.11 + roar * 0.5) * vol
                    } else if (steamEngine) {
                        // parní stroj: rytmické „čuch" + hluboký hukot kotle
                        chuffPhase += (1.3 + v * 0.11) / rate
                        if (chuffPhase >= 1.0) chuffPhase -= 1.0
                        val env = kotlin.math.exp(-chuffPhase * 7.0)
                        roar = roar * 0.86 + (rnd.nextDouble() - 0.5) * 0.3
                        out = (roar * 3.2 * env + 0.18 * sin(w * 0.5)) * vol * 1.4
                        if (boosting) {
                            pipe += 1.0 / rate
                            out += (sin(twoPi * 740.0 * pipe) + 0.7 * sin(twoPi * 932.0 * pipe) + 0.4 * sin(twoPi * 1110.0 * pipe)) * 0.05
                        }
                    } else if (heli) {
                        // údery listů rotoru
                        roar = roar * 0.8 + (rnd.nextDouble() - 0.5) * 0.4
                        val slap = 0.5 + 0.5 * sin(twoPi * chug * 0.9)
                        val beat = slap * slap * slap * slap
                        out = (roar * 2.2 + 0.5 * sin(w)) * vol * (0.25 + 1.4 * beat)
                    } else {
                        // pístový motor: alikvóty až k ~1,2 kHz, ať je slyšet i z malého reproduktoru
                        var s = 0.5 * sin(w) + 0.3 * sin(2 * w + 0.4) + 0.2 * sin(3 * w + 1.1) + 0.14 * sin(4 * w + 0.7) +
                            0.12 * sin(5 * w + 0.2) + 0.09 * sin(7 * w + 1.3) + 0.07 * sin(9 * w + 0.5) + 0.05 * sin(11 * w + 2.1)
                        s *= 0.72 + 0.28 * sin(twoPi * chug)
                        out = s * vol
                    }
                    out = out * power + wind * windVol * 0.8
                    if (river != null) out += river.sample(noise)
                    if (nearSurface) out += surface.sample(noise)
                    if (hoist != null) out += hoist.sample(noise)
                    if (shower != null) out += shower.sample(noise)
                    if (flame != null) out += flame.sample(noise)
                    if (rail) out += train.sample(noise)
                    if (crossing != null) out += crossing.sample(noise)
                    if (runway != null) out += runway.sample(noise)
                    if (deck != null) out += deck.sample(noise)
                    if (water != null) out += water.sample()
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
                            CHIME_BAD -> { f = 520.0 - 260.0 * t; env = kotlin.math.exp(-t * 4.5); dur = 0.55 }
                            CHIME_COUNT -> { f = 784.0; env = kotlin.math.exp(-t * 16.0); dur = 0.22 }
                            CHIME_GO -> { f = 1175.0; env = kotlin.math.exp(-t * 5.0); dur = 0.6 }
                        }
                        chimePhase += f / rate
                        if (chimePhase >= 1.0) chimePhase -= 1.0
                        val a = minOf(1.0, t * 400.0) * env
                        val third = if (chimeKind == CHIME_BAD) sin(3 * twoPi * chimePhase) * 0.15 else 0.0
                        val c = (sin(twoPi * chimePhase) * 0.25 + sin(2 * twoPi * chimePhase) * 0.0625 + third) * a
                        lastChime = c
                        out += c
                        chimeT += dtS
                        if (chimeT > dur) {
                            chimeKind = 0
                            lastChime = 0.0
                        }
                    }
                    if (chimeTail != 0.0) {
                        out += chimeTail
                        chimeTail *= 0.97
                        if (kotlin.math.abs(chimeTail) < 1e-5) chimeTail = 0.0
                    }
                    if (whooshT >= 0.0) {
                        // šum, jehož pásmo klesá z výšek do hloubek (jako když něco prosviští kolem)
                        val t = whooshT
                        val cut = 0.55 * kotlin.math.exp(-t * 4.0) + 0.04
                        whLp += cut * (rnd.nextDouble() - 0.5 - whLp)
                        whHp += 0.03 * (whLp - whHp)
                        val env = minOf(1.0, t * 25.0) * kotlin.math.exp(-t * 6.0)
                        out += (whLp - whHp) * env * 1.1
                        whooshT += dtS
                        if (whooshT > 0.6) whooshT = -1.0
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
                            out += if (warnPhase < 0.5) 0.13 else -0.13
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
                    // měkké omezení místo tvrdého ořezu (třesk a výbuch nechrčí)
                    out = kotlin.math.tanh(out)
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
