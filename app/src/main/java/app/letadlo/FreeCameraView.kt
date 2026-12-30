package app.letadlo

import android.content.Context
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.FrameLayout
import app.letadlo.game.Orbit

/** Dočasný pohled v pauze. První tažení schová nápovědu, klepnutí vrací pauzu. */
class FreeCameraView(context: Context, attrs: AttributeSet) : FrameLayout(context, attrs) {
    var onPosition: (Orbit?) -> Unit = {}
    private var orbit = Orbit()
    private val label: View get() = getChildAt(0)

    fun open() {
        visibility = VISIBLE
        hideLabel()
        label.alpha = 1f
        postDelayed(fadeLabel, 2900)
        move(Orbit())
    }

    fun close() {
        visibility = GONE
        hideLabel()
        onPosition(null)
    }

    /** Časovač místo odložené animace, tu Android při vypnutých animacích přeskočí. */
    private val fadeLabel = Runnable { label.animate().alpha(0f).setDuration(350).start() }

    private fun hideLabel() {
        removeCallbacks(fadeLabel)
        label.animate().cancel()
        label.alpha = 0f
    }

    private fun move(next: Orbit) {
        orbit = next
        onPosition(next)
    }

    private val zoom = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            move(orbit.zoom(detector.scaleFactor))
            return true
        }
    })
    private val rotate = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent) = performClick()
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (e2.pointerCount == 1 && !zoom.isInProgress) {
                move(orbit.drag(-distanceX / width, -distanceY / height))
            }
            return true
        }
    }).apply {
        // po podržení prstu by jinak tažení kamerou nehnulo
        setIsLongpressEnabled(false)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        zoom.onTouchEvent(event)
        rotate.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_MOVE) hideLabel()
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
