package com.acecam.app

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.acecam.app.service.RecordingService
import com.acecam.app.service.RecordingToggleHelper

/**
 * 1x1-pixel transparent, zero-zoom foreground Activity invoked by the Home Screen Widget
 * fallback, Quick Settings Tile, Power Button shortcut, and background SOS auto-record.
 * Uses [setShowWhenLocked] so Android 14–16 recognizes a visible foreground Activity for
 * FOREGROUND_SERVICE_TYPE_CAMERA even when the screen is locked or off, without unlocking.
 *
 * Self-heals automatically if the OS SIGKILLed the process while the widget showed active state.
 */
class WidgetTrampolineActivity : Activity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val deferredFinish = Runnable {
        if (!isFinishing && !isDestroyed) {
            TrampolineWindowHelper.finishWithoutAnimation(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        TrampolineWindowHelper.disableWindowTransitions(this)
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        TrampolineWindowHelper.configureOneByOneWindow(this)

        when (intent?.action) {
            ACTION_TOGGLE -> RecordingToggleHelper.toggle(this)
            ACTION_START_ONLY -> {
                RecordingToggleHelper.selfHealIfDead(this)
                if (!RecordingToggleHelper.isActivelyRecordingOrStarting()) {
                    RecordingService.start(this)
                }
            }
        }

        // Brief non-visible handoff so RecordingService.onStartCommand() can promote to
        // FOREGROUND_SERVICE_TYPE_CAMERA before this 1x1 transparent Activity finishes.
        mainHandler.postDelayed(deferredFinish, FINISH_HANDOFF_DELAY_MS)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(deferredFinish)
        super.onDestroy()
    }

    companion object {
        const val ACTION_TOGGLE = "com.acecam.app.action.WIDGET_TOGGLE"
        const val ACTION_START_ONLY = "com.acecam.app.action.WIDGET_START_ONLY"
        internal const val FINISH_HANDOFF_DELAY_MS = 150L
    }
}
