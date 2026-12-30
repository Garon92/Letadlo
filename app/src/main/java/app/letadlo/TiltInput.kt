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
import app.letadlo.game.TiltMath

/**
 * Čte gravitaci z telefonu drženého na šířku.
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

        private fun referenceDeg(sens: Int) = 30f - sens.coerceIn(0, 10) * 2.2f

        /** Náklon telefonu (°) pro plnou stabilní zatáčku, zobrazený v nastavení. */
        fun fullRollDeg(sens: Int) = TiltMath.fullTilt(referenceDeg(sens))
    }

    private var gx = 0f
    private var gy = 9.81f
    private var gz = 0f
    private var lastSample = 0L
    private val tilt = TiltMath()
    private var calibGx = 0f
    private var calibGy = 0f
    private var calibGz = 0f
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
        lastSample = 0L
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
        // Při dvojklepnutí během letu nesmí přehmátnutí spustit výkrut.
        roll = 0f
        pitch = 0f
        calibSum = 0f
        calibGx = 0f
        calibGy = 0f
        calibGz = 0f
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
                lastSample = 0L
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
        if (lastSample == 0L) {
            gx = sx; gy = sy; gz = sz
            tilt.restart()
        } else {
            val a = TiltMath.filterAlpha(event.timestamp - lastSample, rawAccelerometer)
            gx += (sx - gx) * a
            gy += (sy - gy) * a
            gz += (sz - gz) * a
        }
        lastSample = event.timestamp
        tilt.update(gx, gy, gz)

        if (calibrating) {
            val rollDeg = tilt.roll
            val pitchDeg = tilt.rawPitch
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
            calibGz += gz
            calibCount++
            val forced = event.timestamp - calibFirst > 3_000_000_000L
            if ((calibMax - calibMin > 6f || rollMax - rollMin > 6f) && !forced) {
                calibStart = 0L
                calibSum = 0f
                calibGx = 0f
                calibGy = 0f
                calibGz = 0f
                calibCount = 0
                return
            }
            if ((event.timestamp - calibStart > 800_000_000L || forced) && calibCount >= 5) {
                tilt.calibrate(calibGx / calibCount, calibGy / calibCount, calibGz / calibCount, calibSum / calibCount)
                calibrating = false
            }
            return
        }
        val reference = referenceDeg(sensitivity)
        roll = TiltMath.shape(tilt.roll, reference)
        // telefon víc „naležato" než při kalibraci = nos dolů
        val p = -TiltMath.shape(tilt.pitch, reference * .85f)
        pitch = if (invertPitch) -p else p
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
