package app.letadlo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import app.letadlo.game.World
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Průhledná kruhová mapa okolí natočená ve směru letu (nahoře je vždy
 * směr, kam letadlo letí). Obraz terénu dodává renderer, pozici HUD.
 */
class MiniMapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    /** Tloušťky čar a velikosti teček v dp – na hustých displejích by jinak byly titěrné. */
    private val dp = context.resources.displayMetrics.density
    private var bitmap: Bitmap? = null
    private var capX = 0f
    private var capZ = 0f
    private var metersPerPixel = 1f
    private var mapPixels = 1
    private var planeX = 0f
    private var planeZ = 0f
    private var headingDeg = 0f

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(70, 0, 0, 0) }
    private val img = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 175 }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * dp
    }
    private val runway = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 240, 240, 240)
        strokeWidth = 2.2f * dp
        strokeCap = Paint.Cap.ROUND
    }
    private val plane = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 210, 60) }
    private val planeEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 0, 0, 0)
        style = Paint.Style.STROKE
        strokeWidth = 1f * dp
    }
    private val north = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scaleText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 255, 255, 255)
        textAlign = Paint.Align.CENTER
    }
    private var markers = FloatArray(0)
    private val clip = Path()
    private val arrow = Path()
    private val dst = RectF()

    fun setImage(pixels: IntArray, size: Int, centerX: Float, centerZ: Float, mPerPx: Float) {
        val b = bitmap?.takeIf { it.width == size } ?: Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        b.setPixels(pixels, 0, size, 0, 0, size, size)
        bitmap = b
        mapPixels = size
        capX = centerX
        capZ = centerZ
        metersPerPixel = mPerPx
        invalidate()
    }

    /** Cíle misí: trojice [x, z, druh] (druh = GoalKind.ordinal, -1 = další kruh). */
    fun setMarkers(m: FloatArray) {
        markers = m
    }

    private fun markerColor(kind: Int): Int = when (kind) {
        0 -> Color.rgb(255, 205, 50)
        1 -> Color.rgb(255, 60, 50)
        2 -> Color.rgb(255, 140, 30)
        3 -> Color.rgb(80, 255, 110)
        4 -> Color.rgb(90, 165, 255)
        5 -> Color.WHITE
        6 -> Color.rgb(255, 196, 64)
        7 -> Color.rgb(255, 80, 220)
        8 -> Color.argb(210, 235, 240, 255)
        else -> Color.argb(150, 120, 220, 255)
    }

    fun setPose(x: Float, z: Float, heading: Float) {
        planeX = x
        planeZ = z
        headingDeg = heading
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(cx, cy) - 1f * dp
        clip.reset()
        clip.addCircle(cx, cy, r, Path.Direction.CW)
        canvas.drawCircle(cx, cy, r, bg)
        val b = bitmap
        if (b != null) {
            canvas.save()
            canvas.clipPath(clip)
            canvas.rotate(-headingDeg, cx, cy)
            // obraz pokrývá průměr mapy; posun o kus, který letadlo uletělo od pořízení
            val pxPerM = (2f * r) / (mapPixels * metersPerPixel)
            val dx = (planeX - capX) * pxPerM
            val dz = (planeZ - capZ) * pxPerM
            dst.set(cx - r - dx, cy - r - dz, cx + r - dx, cy + r - dz)
            canvas.drawBitmap(b, null, dst, img)
            // dráha
            val x0 = cx + (0f - planeX) * pxPerM
            canvas.drawLine(
                x0, cy + (-World.RUNWAY_HALF_LENGTH - planeZ) * pxPerM,
                x0, cy + (World.RUNWAY_HALF_LENGTH - planeZ) * pxPerM, runway,
            )
            canvas.restore()
        }
        // cíle – mimo dosah mapy jako tečka na okraji ve správném směru
        if (b != null) {
            val pxPerM = (2f * r) / (mapPixels * metersPerPixel)
            val h = Math.toRadians(headingDeg.toDouble())
            val ch = cos(h).toFloat()
            val shh = sin(h).toFloat()
            var i = 0
            while (i + 2 < markers.size) {
                val wx = markers[i] - planeX
                val wz = markers[i + 1] - planeZ
                val kind = markers[i + 2].toInt()
                i += 3
                // natočení podle kurzu (nahoře = směr letu)
                var mx = (wx * ch + wz * shh) * pxPerM
                var my = (-wx * shh + wz * ch) * pxPerM
                val len = kotlin.math.sqrt(mx * mx + my * my)
                val edge = r - 3.5f * dp
                val outside = len > edge
                if (outside) { mx = mx / len * edge; my = my / len * edge }
                markerPaint.color = markerColor(kind)
                // cizí letadla (8) jsou jen malé tečky a na okraji se neukazují
                if (kind == 8 && outside) continue
                val dot = if (kind == 8) 1.8f * dp else if (outside) 3f * dp else 2.6f * dp
                canvas.drawCircle(cx + mx, cy + my, dot, markerPaint)
                if (outside) canvas.drawCircle(cx + mx, cy + my, 3f * dp, planeEdge)
            }
        }
        // letadlo uprostřed míří vždy nahoru
        val s = r * 0.12f
        arrow.reset()
        arrow.moveTo(cx, cy - s * 1.4f)
        arrow.lineTo(cx + s, cy + s)
        arrow.lineTo(cx, cy + s * 0.45f)
        arrow.lineTo(cx - s, cy + s)
        arrow.close()
        canvas.drawPath(arrow, plane)
        canvas.drawPath(arrow, planeEdge)
        canvas.drawCircle(cx, cy, r, rim)
        // sever
        val h = Math.toRadians(headingDeg.toDouble())
        val nr = r - r * 0.16f
        north.textSize = r * 0.2f
        canvas.drawText("S", cx - sin(h).toFloat() * nr, cy - cos(h).toFloat() * nr + north.textSize * 0.35f, north)
        // měřítko dole v kruhu (ťuknutím se mění)
        if (b != null) {
            val km = mapPixels * metersPerPixel / 2000f
            scaleText.textSize = r * 0.15f
            val label = if (km < 2f) String.format(java.util.Locale.ROOT, "%.1f km", km).replace('.', ',') else "${km.toInt()} km"
            canvas.drawText(label, cx, cy + r * 0.82f, scaleText)
        }
    }
}
