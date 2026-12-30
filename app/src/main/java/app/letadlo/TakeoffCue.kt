package app.letadlo

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import kotlin.math.roundToInt

/** Ukázka vzletu. Spodní hrana zůstává v rukou, horní se přibližuje nebo vzdaluje. */
internal class TakeoffCue(context: Context) : Drawable(), Animatable, Runnable {
    private val dp = context.resources.displayMetrics.density
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.ink)
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
    }
    private val glass = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.ice) }
    private val projection = Matrix()
    private val screen = floatArrayOf(0f, 0f, 40f, 0f, 40f, 23f, 0f, 23f)
    private val corners = floatArrayOf(0f, 0f, 0f, 0f, 42f, 28f, 2f, 28f)
    private val plane = Path().apply {
        moveTo(9f, 10f)
        lineTo(17f, 10f)
        lineTo(20f, 6f)
        lineTo(23f, 10f)
        lineTo(31f, 10f)
        lineTo(31f, 13f)
        lineTo(23f, 13f)
        lineTo(21f, 17f)
        lineTo(19f, 17f)
        lineTo(17f, 13f)
        lineTo(9f, 13f)
        close()
    }

    var inverted = false
        set(value) {
            if (field == value) return
            field = value
            invalidateSelf()
        }

    private var running = false
    private var scheduled = false
    private var startedAt = 0L

    override fun start() {
        if (running || !ValueAnimator.areAnimatorsEnabled()) return
        startedAt = SystemClock.uptimeMillis()
        running = true
        invalidateSelf()
    }

    override fun stop() {
        if (!running) return
        running = false
        scheduled = false
        unscheduleSelf(this)
    }

    override fun isRunning() = running

    override fun run() {
        scheduled = false
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val ms = (now - startedAt) % 2400L
        val t = if (running) minOf(ms / 700f, 1f, (2400L - ms) / 950f) else .5f
        val pull = t * t * (3f - 2f * t)
        val flat = if (inverted) pull else 1f - pull
        corners[0] = 2f + 4f * flat
        corners[2] = 42f - 4f * flat
        corners[1] = 5f + 9f * flat
        corners[3] = corners[1]
        projection.setPolyToPoly(screen, 0, corners, 0, 4)

        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width() / 58f, bounds.height() / 32f)
        canvas.save()
        canvas.concat(projection)
        canvas.drawRoundRect(0f, 0f, 40f, 23f, 4f, 4f, ink)
        canvas.drawRoundRect(2.5f, 2.5f, 37.5f, 20.5f, 2f, 2f, glass)
        canvas.drawCircle(34.5f, 11.5f, 1.25f, ink)
        canvas.drawPath(plane, ink)
        canvas.restore()

        if (inverted) canvas.scale(1f, -1f, 51f, 16f)
        canvas.translate(0f, -4f * pull)
        canvas.drawLine(51f, 27f, 51f, 10f, ink)
        canvas.drawLine(46f, 15f, 51f, 10f, ink)
        canvas.drawLine(56f, 15f, 51f, 10f, ink)
        canvas.restore()

        // Další snímek plánujeme až po vykreslení, takže skrytý TextView nebudíme.
        if (running && !scheduled && isVisible) {
            scheduled = true
            scheduleSelf(this, now + 33L)
        }
    }

    override fun getIntrinsicWidth() = (58f * dp).roundToInt()
    override fun getIntrinsicHeight() = (32f * dp).roundToInt()
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    override fun setAlpha(alpha: Int) {
        ink.alpha = alpha
        glass.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        ink.colorFilter = colorFilter
        glass.colorFilter = colorFilter
        invalidateSelf()
    }
}
