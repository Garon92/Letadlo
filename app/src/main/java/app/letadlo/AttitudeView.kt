package app.letadlo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import app.letadlo.game.Controls
import app.letadlo.game.FlightModel
import kotlin.math.abs
import kotlin.math.min

/** Malý umělý horizont – ukazuje náklon křídel a sklon nosu. */
class AttitudeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val dp = context.resources.displayMetrics.density
    private var bankDeg = 0f
    private var pitchDeg = 0f

    private val sky = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(24, 125, 184) }
    private val ground = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(135, 80, 52) }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeWidth = 1.2f * dp
        style = Paint.Style.STROKE
    }
    private val plane = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.accent)
        strokeWidth = 2.8f * dp
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.ink)
        strokeWidth = 4f * dp
        style = Paint.Style.STROKE
    }
    private val ticks = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xBFBCEDFF.toInt()
        strokeWidth = dp
        style = Paint.Style.STROKE
    }
    private val clip = Path()

    /** Náklon telefonu – tečka ukazuje, kde v rozsahu ovládání zrovna je (kruh = plná výchylka). */
    var input: Controls? = null
    /** Za plnou výchylkou se tečka obarví (výkrut / looping) – jen u letadel, která to umí. */
    var aerobatic = true
    private val inputRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(120, 255, 255, 255)
        strokeWidth = 1f * dp
        style = Paint.Style.STROKE
    }
    private val inputDot = Paint(Paint.ANTI_ALIAS_FLAG)

    fun set(bank: Float, pitch: Float) {
        if (kotlin.math.abs(bank - bankDeg) < 0.2f && kotlin.math.abs(pitch - pitchDeg) < 0.2f) return
        bankDeg = bank
        pitchDeg = pitch
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(cx, cy) - 3.5f * dp
        clip.reset()
        clip.addCircle(cx, cy, r, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        canvas.rotate(-bankDeg, cx, cy)
        val offset = pitchDeg / 40f * r
        canvas.drawRect(cx - r * 2, cy - r * 3, cx + r * 2, cy + offset, sky)
        canvas.drawRect(cx - r * 2, cy + offset, cx + r * 2, cy + r * 3, ground)
        canvas.drawLine(cx - r * 2, cy + offset, cx + r * 2, cy + offset, line)
        for (i in -20..20 step 10) {
            if (i == 0) continue
            val y = cy + offset - i / 40f * r
            val w = if (abs(i) == 10) r * 0.19f else r * 0.32f
            canvas.drawLine(cx - w, y, cx + w, y, line)
        }
        canvas.restore()
        canvas.drawCircle(cx, cy, r + dp, rim)
        canvas.drawCircle(cx, cy, r + 2.5f * dp, ticks)
        canvas.save()
        canvas.rotate(-bankDeg - 60f, cx, cy)
        for (angle in -60..60 step 15) {
            val len = if (angle % 30 == 0) 4f * dp else 2f * dp
            canvas.drawLine(cx, cy - r, cx, cy - r + len, if (angle == 0) plane else ticks)
            canvas.rotate(15f, cx, cy)
        }
        canvas.restore()
        canvas.drawLine(cx - r * 0.6f, cy, cx - r * 0.18f, cy, plane)
        canvas.drawLine(cx + r * 0.18f, cy, cx + r * 0.6f, cy, plane)
        canvas.drawCircle(cx, cy, 2f * dp, plane)
        val c = input
        if (c != null) {
            if (!c.calibrating) {
                val k = r * 0.5f
                canvas.drawCircle(cx, cy, k, inputRing)
                val ix = c.roll.coerceIn(-FlightModel.MAX_INPUT, FlightModel.MAX_INPUT)
                val iy = c.pitch.coerceIn(-FlightModel.MAX_INPUT, FlightModel.MAX_INPUT)
                val deflection = maxOf(abs(ix), abs(iy))
                val over = aerobatic && deflection > FlightModel.FREE_START
                // Při souběžném výkrutu a loopingu zůstane tečka uvnitř obroučky.
                val scale = k * 1.7f / maxOf(1.7f, kotlin.math.sqrt(ix * ix + iy * iy))
                val x = cx + ix * scale
                val y = cy - iy * scale
                // Zlatý lem ukazuje rezervu, oranžová tečka samotnou rotaci.
                val margin = if (aerobatic) ((deflection - 1f) / (FlightModel.FREE_START - 1f)).coerceIn(0f, 1f) else 0f
                if (margin > 0f) {
                    inputDot.color = Color.argb((235 * margin).toInt(), 255, 202, 67)
                    canvas.drawCircle(x, y, (4.1f + 1.8f * margin) * dp, inputDot)
                }
                inputDot.color = rim.color
                canvas.drawCircle(x, y, 4.1f * dp, inputDot)
                inputDot.color = if (over) Color.rgb(255, 150, 40) else Color.rgb(116, 222, 255)
                canvas.drawCircle(x, y, 3.1f * dp, inputDot)
            }
            // tečka se hýbe plynule (~30× za sekundu), nezávisle na HUD
            postInvalidateDelayed(33)
        }
    }
}
