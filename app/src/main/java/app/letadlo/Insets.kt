package app.letadlo

import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import kotlin.math.max

/**
 * Odsadí obsah view od výřezu kamery a systémových lišt
 * (Android 15 s targetSdk 35 kreslí aplikaci až k okrajům displeje).
 */
fun View.applySafeInsets() {
    val baseL = paddingLeft
    val baseT = paddingTop
    val baseR = paddingRight
    val baseB = paddingBottom
    setOnApplyWindowInsetsListener { v, insets ->
        val s = safeInsets(insets)
        v.setPadding(baseL + s[0], baseT + s[1], baseR + s[2], baseB + s[3])
        insets
    }
    requestApplyInsets()
}

@Suppress("DEPRECATION")
private fun safeInsets(insets: WindowInsets): IntArray {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        return intArrayOf(i.left, i.top, i.right, i.bottom)
    }
    var l = insets.systemWindowInsetLeft
    var t = insets.systemWindowInsetTop
    var r = insets.systemWindowInsetRight
    var b = insets.systemWindowInsetBottom
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        insets.displayCutout?.let {
            l = max(l, it.safeInsetLeft)
            t = max(t, it.safeInsetTop)
            r = max(r, it.safeInsetRight)
            b = max(b, it.safeInsetBottom)
        }
    }
    return intArrayOf(l, t, r, b)
}

@Suppress("DEPRECATION")
fun Window.hideSystemBars() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        setDecorFitsSystemWindows(false)
        insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    } else {
        // bez LAYOUT_STABLE: skryté lišty pak HUD zbytečně neodsazují
        decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
    }
}
