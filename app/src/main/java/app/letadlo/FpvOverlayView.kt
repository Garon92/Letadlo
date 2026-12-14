package app.letadlo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.max
import kotlin.math.min

/** Vzhled FPV brýlí: ztmavené rohy, tenký záměrný kříž a blikající ● REC. */
class FpvOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val dp = context.resources.displayMetrics.density
    // Dolní střed sdílí s nápovědou ke vzletu.
    var showRecording = false
        set(value) {
            if (value == field) return
            field = value
            invalidate()
        }
    private val vignette = Paint()
    private val cross = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(170, 255, 255, 255)
        strokeWidth = 1.3f * dp
        strokeCap = Paint.Cap.ROUND
        setShadowLayer(2f * dp, 0f, dp, Color.BLACK)
    }
    private val plate = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xD60B2139.toInt() }
    private val rec = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        isFakeBoldText = true
        textSize = 11f * dp
        textAlign = Paint.Align.CENTER
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 85, 85) }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val r = max(w, h) * 0.62f
        vignette.shader = RadialGradient(
            w / 2f, h / 2f, r,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(150, 0, 0, 0)),
            floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP,
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, h, vignette)
        val cx = w / 2f
        val cy = h / 2f
        val s = min(w, h) * 0.035f
        canvas.drawLine(cx - s * 2f, cy, cx - s * 0.7f, cy, cross)
        canvas.drawLine(cx + s * 0.7f, cy, cx + s * 2f, cy, cross)
        canvas.drawLine(cx, cy - s * 1.4f, cx, cy - s * 0.7f, cross)
        if (!showRecording) return
        val now = android.os.SystemClock.uptimeMillis()
        val ry = h - 26f * dp
        canvas.drawRoundRect(cx - 26 * dp, ry - 11 * dp, cx + 26 * dp, ry + 11 * dp, 9 * dp, 9 * dp, plate)
        if ((now / 600) % 2 == 0L) canvas.drawCircle(cx - 15f * dp, ry, 3f * dp, dot)
        canvas.drawText("REC", cx + 5f * dp, ry + 4f * dp, rec)
        postInvalidateDelayed(600 - now % 600)
    }
}
