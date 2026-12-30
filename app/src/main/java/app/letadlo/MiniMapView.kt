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
import app.letadlo.game.Carrier
import app.letadlo.game.World
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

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
    private var radiusMeters = 3000f
    private var planeX = 0f
    private var planeZ = 0f
    private var headingDeg = 0f
    var showAirport = false
    var showCarrier = false
    var deckGuide = false

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE70B2139.toInt() }
    private val img = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 175 }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xBFBCEDFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1f * dp
    }
    private val runway = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 240, 240, 240)
        strokeWidth = 2.2f * dp
        strokeCap = Paint.Cap.ROUND
    }
    private val plane = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.accent) }
    private val planeEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCC0B2139.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * dp
        strokeJoin = Paint.Join.ROUND
    }
    private val north = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
        textSize = 10f * dp
    }
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scaleText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 10f * dp
        isFakeBoldText = true
    }
    private var scaleLabel = ""
    private var markers = FloatArray(0)
    private val clip = Path()
    private val arrow = Path()
    private val dst = RectF()

    /** Značky i dosavadní podklad reagují hned, i když ještě čekáme na jemnější rastr. */
    fun setRange(meters: Float) {
        radiusMeters = meters
        scaleLabel = if (meters < 1000f) "${meters.toInt()} m" else (meters / 1000f).toString().removeSuffix(".0").replace('.', ',') + " km"
        contentDescription = "Mapa do $scaleLabel. Klepnutím změníš měřítko."
        invalidate()
    }

    fun setImage(pixels: IntArray, size: Int, centerX: Float, centerZ: Float, mPerPx: Float) {
        val b = bitmap?.takeIf { it.width == size } ?: Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        b.setPixels(pixels, 0, size, 0, 0, size, size)
        bitmap = b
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
        10 -> Color.rgb(89, 255, 201)
        9 -> Color.rgb(255, 91, 28)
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
        val cy = height / 2f - 5f * dp
        val r = min(cx, cy) - 3.5f * dp
        clip.reset()
        clip.addCircle(cx, cy, r, Path.Direction.CW)
        canvas.drawCircle(cx, cy, r + 3f * dp, bg)
        val b = bitmap
        val h = Math.toRadians(headingDeg.toDouble())
        val ch = cos(h).toFloat()
        val shh = sin(h).toFloat()
        val pxPerM = r / radiusMeters
        val distance = sqrt(planeX * planeX + planeZ * planeZ)
        run {
            canvas.save()
            canvas.clipPath(clip)
            canvas.rotate(-headingDeg, cx, cy)
            if (b != null) {
                val half = b.width * metersPerPixel * pxPerM * 0.5f
                val x = cx + (capX - planeX) * pxPerM
                val z = cy + (capZ - planeZ) * pxPerM
                dst.set(x - half, z - half, x + half, z + half)
                canvas.drawBitmap(b, null, dst, img)
            }
            // dráha
            val x0 = cx + (0f - planeX) * pxPerM
            canvas.drawLine(
                x0, cy + (-World.RUNWAY_HALF_LENGTH - planeZ) * pxPerM,
                x0, cy + (World.RUNWAY_HALF_LENGTH - planeZ) * pxPerM, runway,
            )
            if (showCarrier) {
                val x = cx + (Carrier.X - planeX) * pxPerM
                val y = cy + (Carrier.Z - planeZ) * pxPerM
                val w = maxOf(2.4f * dp, 38f * pxPerM)
                val l = maxOf(5f * dp, Carrier.HALF * pxPerM)
                canvas.drawRoundRect(x - w, y - l, x + w, y + l, w, w, bg)
                canvas.drawRoundRect(x - w, y - l, x + w, y + l, w, w, rim)
                canvas.drawLine(x, y - l + dp, x, y + l - dp, rim)
                canvas.drawCircle(x + w, y, 1.3f * dp, north)
                if (deckGuide) {
                    val gap = maxOf(5f * dp, 300f * pxPerM)
                    for (i in 1..5) canvas.drawCircle(x, y + l + i * gap, .8f * dp, north)
                }
            }
            canvas.restore()
            // Písmeno severu nesmí zakrýt cíl ve stejném směru.
            // Ve volném letu bývá dráha daleko mimo mapu. Při shodě směrů
            // posuneme sever blíž ke středu, aby zůstaly obě značky čitelné.
            val guide = showAirport && distance * pxPerM > r
            val nr = r - (if (guide && planeZ > distance * 0.88f) 21f else 10f) * dp
            val nx = cx - shh * nr
            val ny = cy - ch * nr
            canvas.drawCircle(nx, ny, 6.5f * dp, bg)
            canvas.drawText("S", nx, ny + 3.5f * dp, north)
            if (guide) {
                val scale = (r - 6.5f * dp) / distance
                val ax = cx - (planeX * ch + planeZ * shh) * scale
                val ay = cy + (planeX * shh - planeZ * ch) * scale
                canvas.drawCircle(ax, ay, 7f * dp, bg)
                canvas.drawCircle(ax, ay, 7f * dp, rim)
                // Stylizovaná dráha se stejně jako skutečná otáčí s mapou.
                canvas.save()
                canvas.translate(ax, ay)
                canvas.rotate(-headingDeg)
                canvas.scale(dp, dp)
                canvas.drawRect(-3.2f, -4.5f, -1.9f, 4.5f, north)
                canvas.drawRect(1.9f, -4.5f, 3.2f, 4.5f, north)
                for (j in -1..1) canvas.drawRect(-0.6f, j * 3f - 1f, 0.6f, j * 3f + 1f, plane)
                canvas.restore()
            }
            // Cíle mimo dosah mapy přitáhnout na okraj ve správném směru.
            var i = 0
            while (i + 2 < markers.size) {
                val wx = markers[i] - planeX
                val wz = markers[i + 1] - planeZ
                val kind = markers[i + 2].toInt()
                i += 3
                // natočení podle kurzu (nahoře = směr letu)
                var mx = (wx * ch + wz * shh) * pxPerM
                var my = (-wx * shh + wz * ch) * pxPerM
                val len = sqrt(mx * mx + my * my)
                val edge = r - 3.5f * dp
                val outside = len > edge
                if (outside) { mx = mx / len * edge; my = my / len * edge }
                // cizí letadla (8) jsou jen malé tečky a na okraji se neukazují
                if (kind == 8 && outside) continue
                markerPaint.color = markerColor(kind)
                // Kroužení je snazší, když hráč vidí, kde z proudu vylétá.
                if (kind == 10 && !outside && radiusMeters < 1000f) {
                    canvas.save()
                    canvas.clipPath(clip)
                    val radius = 175f * pxPerM
                    markerPaint.alpha = 66
                    canvas.drawCircle(cx + mx, cy + my, radius, markerPaint)
                    markerPaint.alpha = 220
                    markerPaint.style = Paint.Style.STROKE
                    markerPaint.strokeWidth = 1.3f * dp
                    canvas.drawCircle(cx + mx, cy + my, radius, markerPaint)
                    markerPaint.style = Paint.Style.FILL
                    markerPaint.alpha = 255
                    canvas.restore()
                }
                val dot = if (kind == 8) 1.8f * dp else if (outside) 3f * dp else 2.6f * dp
                canvas.drawCircle(cx + mx, cy + my, dot, markerPaint)
                canvas.drawCircle(cx + mx, cy + my, dot, planeEdge)
            }
        }
        // letadlo uprostřed míří vždy nahoru
        val s = r * 0.145f
        arrow.reset()
        arrow.moveTo(cx, cy - s * 1.4f)
        arrow.lineTo(cx + s, cy + s)
        arrow.lineTo(cx, cy + s * 0.45f)
        arrow.lineTo(cx - s, cy + s)
        arrow.close()
        canvas.drawPath(arrow, plane)
        canvas.drawPath(arrow, planeEdge)
        canvas.drawCircle(cx, cy, r + 2.5f * dp, rim)
        canvas.save()
        canvas.rotate(-headingDeg, cx, cy)
        repeat(12) {
            canvas.drawLine(cx, cy - r - 2f * dp, cx, cy - r + (if (it % 3 == 0) 3f else 0f) * dp, rim)
            canvas.rotate(30f, cx, cy)
        }
        canvas.restore()
        // Měřítko mimo kruh, aby se ani při letu na jih nekrylo s písmenem severu.
        if (scaleLabel.isNotEmpty()) {
            val base = height - 7f * dp
            canvas.drawRoundRect(cx - 21 * dp, base - 7 * dp, cx + 21 * dp, base + 7 * dp, 7 * dp, 7 * dp, bg)
            canvas.drawText(scaleLabel, cx, base + 3.5f * dp, scaleText)
        }
    }
}
