package com.acecam.app

import android.app.Activity
import android.os.Build
import android.view.Gravity
import android.view.WindowManager

/**
 * Shared 1x1 transparent, zero-animation window setup for non-exported widget trampoline
 * Activities (WidgetTrampolineActivity & SosTrampolineActivity).
 */
object TrampolineWindowHelper {

    fun disableWindowTransitions(activity: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
    }

    fun configureOneByOneWindow(activity: Activity) {
        activity.window?.apply {
            setLayout(1, 1)
            setGravity(Gravity.TOP or Gravity.START)
            addFlags(
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            )
        }
    }

    fun finishWithoutAnimation(activity: Activity) {
        activity.finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            activity.overridePendingTransition(0, 0)
        }
    }
}
