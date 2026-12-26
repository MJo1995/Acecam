package com.acecam.app

import android.app.Activity
import android.os.Bundle
import com.acecam.app.service.RecordingToggleHelper

/**
 * 1x1-pixel transparent, zero-zoom foreground Activity invoked by the Home Screen Widget
 * fallback and Quick Settings Tile. Satisfies Android 14–16's visible-Activity contract for
 * FOREGROUND_SERVICE_TYPE_CAMERA while producing identical, instant, subtle feedback
 * on both Start and Stop with zero full-screen ColorOS window zoom.
 *
 * Self-heals automatically if ColorOS SIGKILLed the process while the widget showed active state.
 */
class WidgetTrampolineActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        TrampolineWindowHelper.disableWindowTransitions(this)
        super.onCreate(savedInstanceState)
        TrampolineWindowHelper.configureOneByOneWindow(this)

        if (intent?.action == ACTION_TOGGLE) {
            RecordingToggleHelper.toggle(this)
        }

        TrampolineWindowHelper.finishWithoutAnimation(this)
    }

    companion object {
        const val ACTION_TOGGLE = "com.acecam.app.action.WIDGET_TOGGLE"
    }
}
