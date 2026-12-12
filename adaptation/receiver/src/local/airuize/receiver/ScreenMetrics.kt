package local.airuize.receiver

import android.content.Context
import android.view.WindowManager

/** Reads the head-unit physical screen size; prefers the real default display over display metrics. */
object ScreenMetrics {
    data class Size(val width: Int, val height: Int) {
        val ratio: Double get() = if (height > 0) width.toDouble() / height else 1.0
    }

    fun realSize(context: Context): Size {
        try {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            val display = wm?.defaultDisplay
            val w = display?.width ?: 0
            val h = display?.height ?: 0
            if (w > 0 && h > 0) return Size(w, h)
        } catch (_: Exception) {}
        val dm = context.resources.displayMetrics
        return Size(dm.widthPixels, dm.heightPixels)
    }
}
