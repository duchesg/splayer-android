package app.splayer.mobile

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Restrained system haptic helper respecting user toggle (`ui.haptics`, default on).
 * Uses only official Android HapticFeedbackConstants (no VIBRATE permission required).
 */
object Haptics {
    const val PREF_ENABLED = "ui.haptics"

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences("local", 0).getBoolean(PREF_ENABLED, true)

    fun tick(view: View) {
        if (!enabled(view.context)) return
        val code = if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK
        else HapticFeedbackConstants.CLOCK_TICK
        view.performHapticFeedback(code)
    }

    fun confirm(view: View) {
        if (!enabled(view.context)) return
        val code = if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
        else HapticFeedbackConstants.VIRTUAL_KEY
        view.performHapticFeedback(code)
    }

    fun select(view: View) {
        if (!enabled(view.context)) return
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }
}
