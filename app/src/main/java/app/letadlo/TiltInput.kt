package app.letadlo

import android.app.Activity
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.Surface
import app.letadlo.game.Controls
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * Čte gravitaci z telefonu držného na šířku.
 *  - natočení jako volantem (nebo náklon do strany) = zatáčení
 *  - horní hrana k sobě = stoupání, od sebe = klesání
 * Obojí vůči poloze uložené při kalibraci (jak hráč telefon pohodlně drží).
 */
class TiltInput(private val activity: Activity) : SensorEventListener, Controls {

    private val sensorManager = activity.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val rawAccelerometer = sensor?.type == Sensor.TYPE_ACCELEROMETER

    val available: Boolean get() = sensor != null

    @Volatile override var roll = 0f
        private set

    @Volatile override var pitch = 0f
        private set

    @Volatile override var calibrating = true
        private set

    @Volatile var invertPitch = false

    /** Citlivost 0..10 – kolik stupňů náklonu znamená plnou výchylku. */
    @Volatile var sensitivity = DEFAULT_SENSITIVITY

    companion object {
        const val DEFAULT_SENSITIVITY = 7

        /** Náklon telefonu (°) pro plnou zatáčku při dané citlivosti. */
        fun fullRollDeg(sens: Int): Float = 30f - sens.coerceIn(0, 10) * 2.2f

        fun fullPitchDeg(sens: Int): Float = fullRollDeg(sens) * 0.85f
    }

    private var gx = 0f
    private var gy = 9.81f
    private var gz = 0f
    private var hasSample = false
    private var neutralPitch = 0f
    /**
     * Natočení „volantu", ve kterém hráč drží telefon rovně (ať letadlo samo nezatáčí).
     * Odečítá se otočením gravitace v rovině displeje ještě před výpočtem úhlu, takže
     * sedí i při velkém zaklonění telefonu.
     */
    private var neutralRollCos = 1f
    private var neutralRollSin = 0f
    private var calibGx = 0f
    private var calibGy = 0f
    private var rollMin = 0f
    private var rollMax = 0f
    private var calibSum = 0f
    private var calibCount = 0
    private var calibStart = 0L
    private var calibFirst = 0L
    private var calibMin = 0f
    private var calibMax = 0f
    private var rotation = Surface.ROTATION_90
    private var events = 0

    fun start() {
        // po návratu do hry nesmí filtr ani otočení vycházet ze starých hodnot
        hasSample = false
        events = 0
        rotation = displayRotation()
        sensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        calibrate()
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    /** Aktuální poloha telefonu se bere jako „rovný let". */
    fun calibrate() {
        calibrating = true
        calibSum = 0f
        calibGx = 0f
        calibGy = 0f
        calibCount = 0
        calibStart = 0L
        calibFirst = 0L
    }

    @Suppress("DEPRECATION")
    private fun displayRotation(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.display?.rotation ?: Surface.ROTATION_90
        else activity.windowManager.defaultDisplay.rotation

    override fun onSensorChanged(event: SensorEvent) {
        if (events++ % 8 == 0) {
            val rot = displayRotation()
            if (rot != rotation) {
                // telefon se otočil na druhou stranu – začít filtr znovu, ať neškubne
                rotation = rot
                hasSample = false
            }
        }
        val vx = event.values[0]
        val vy = event.values[1]
        val vz = event.values[2]
        // přepočet do souřadnic obrazovky (x doprava, y nahoru, z ven z displeje)
        val sx: Float
        val sy: Float
        when (rotation) {
            Surface.ROTATION_90 -> { sx = -vy; sy = vx }
            Surface.ROTATION_180 -> { sx = -vx; sy = -vy }
            Surface.ROTATION_270 -> { sx = vy; sy = -vx }
            else -> { sx = vx; sy = vy }
        }
        val sz = vz
        if (!hasSample) {
            gx = sx; gy = sy; gz = sz
            hasSample = true
        } else {
            val a = if (rawAccelerometer) 0.12f else 0.4f
            gx += (sx - gx) * a
            gy += (sy - gy) * a
            gz += (sz - gz) * a
        }
        val g = sqrt(gx * gx + gy * gy + gz * gz).coerceAtLeast(0.1f)
        // gravitace v rovině displeje otočená o uložené „rovně" (kalibrace)
        val rx = gx * neutralRollCos + gy * neutralRollSin
        val ry = gy * neutralRollCos - gx * neutralRollSin
        // úhel „volantu" v rovině displeje – nezávisí na tom, jak moc je telefon zakloněný
        // (dřív asin(gx/g): při zaklonění o 45° dávala zatáčka jen 63 % a sklon přidával zatáčení)
        val inPlane = sqrt(rx * rx + ry * ry)
        val wheelDeg = Math.toDegrees(atan2(-rx, ry).toDouble()).toFloat()
        val edgeDeg = Math.toDegrees(asin((-rx / g).coerceIn(-1f, 1f)).toDouble()).toFloat()
        // telefon skoro naplocho (nebo horní hranou dolů): úhel volantu je nestabilní,
        // plynule přejít na náklon hrany
        val k = if (ry <= 0f) 0f else ((inPlane / g - 0.25f) / 0.2f).coerceIn(0f, 1f)
        val rollDeg = edgeDeg + (wheelDeg - edgeDeg) * k
        val pitchDeg = Math.toDegrees(atan2(gz, sqrt(gx * gx + gy * gy)).toDouble()).toFloat()

        val s = sensitivity
        roll = shape(rollDeg, fullRollDeg(s))
        if (calibrating) {
            // poloha se bere, až telefon ~0,8 s drží v klidu; když se hýbe, začne se znovu
            // (nejdéle po 3 s se přijme i tak, aby se nečekalo věčně)
            if (calibFirst == 0L) calibFirst = event.timestamp
            if (calibStart == 0L) {
                calibStart = event.timestamp
                calibMin = pitchDeg
                calibMax = pitchDeg
                rollMin = rollDeg
                rollMax = rollDeg
            }
            calibMin = minOf(calibMin, pitchDeg)
            calibMax = maxOf(calibMax, pitchDeg)
            rollMin = minOf(rollMin, rollDeg)
            rollMax = maxOf(rollMax, rollDeg)
            calibSum += pitchDeg
            calibGx += gx
            calibGy += gy
            calibCount++
            pitch = 0f
            val forced = event.timestamp - calibFirst > 3_000_000_000L
            if ((calibMax - calibMin > 6f || rollMax - rollMin > 6f) && !forced) {
                calibStart = 0L
                calibSum = 0f
                calibGx = 0f
                calibGy = 0f
                calibCount = 0
                return
            }
            if ((event.timestamp - calibStart > 800_000_000L || forced) && calibCount >= 5) {
                neutralPitch = calibSum / calibCount
                // rovně = jak hráč telefon drží (úhel volantu z průměrné gravitace,
                // nejvýš ±25°, ať se nedá zkalibrovat do zatáčky)
                val nr = if (calibGx == 0f && calibGy == 0f) 0.0
                else atan2(-calibGx, calibGy).toDouble().coerceIn(-Math.toRadians(25.0), Math.toRadians(25.0))
                neutralRollCos = kotlin.math.cos(nr).toFloat()
                neutralRollSin = kotlin.math.sin(nr).toFloat()
                calibrating = false
            }
            return
        }
        // telefon víc „naležato" než při kalibraci = nos dolů
        val p = -shape(pitchDeg - neutralPitch, fullPitchDeg(s))
        pitch = if (invertPitch) -p else p
    }

    /**
     * Malá mrtvá zóna a téměř lineární odezva – už malý náklon něco udělá.
     * Za plnou výchylkou (až do 1,6× plného úhlu) roste výstup dál až na ±1,6:
     * tam letadlo přejde do volné rotace (výkrut, looping).
     */
    private fun shape(deg: Float, full: Float): Float {
        val dead = 1.2f
        val a = abs(deg)
        if (a < dead) return 0f
        val v = ((a - dead) / (full - dead)).coerceIn(0f, 1f)
        val extra = ((a - full) / (full * 0.6f)).coerceIn(0f, 1f)
        return sign(deg) * (v * (0.8f + 0.2f * v) + extra * 0.6f)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
