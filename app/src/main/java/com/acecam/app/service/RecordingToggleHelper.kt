package com.acecam.app.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.acecam.app.MainActivity
import com.acecam.app.sos.EmergencyRecordingCoordinator
import com.acecam.app.sos.RecordingWidgetAction
import com.acecam.app.widget.AceCamTileService
import com.acecam.app.widget.AceCamWidgetProvider

enum class RecordingToggleOutcome {
    STOPPED,
    STARTED,
    START_BLOCKED_BY_OS,
    OPENED_APP_FOR_PERMISSION
}

/**
 * Shared self-healing Recording toggle helper used by AceCamWidgetProvider,
 * WidgetTrampolineActivity, and AceCamTileService.
 *
 * Strictly delegates decisions to EmergencyRecordingCoordinator so Recording controls
 * remain 100% independent of SOS Live.
 */
object RecordingToggleHelper {

    fun selfHealIfDead(context: Context): Boolean {
        val state = RecordingStateHolder.state.value
        if (!RecordingService.isServiceAlive && (state.isRecording || state.isStarting)) {
            RecordingStateHolder.resetIdle()
            AceCamWidgetProvider.updateAllWidgets(context.applicationContext)
            AceCamTileService.requestTileSync(context.applicationContext)
            return true
        }
        return false
    }

    fun isActivelyRecordingOrStarting(): Boolean {
        val state = RecordingStateHolder.state.value
        return RecordingService.isServiceAlive && (state.isRecording || state.isStarting)
    }

    fun toggle(context: Context): RecordingToggleOutcome {
        val appCtx = context.applicationContext
        selfHealIfDead(appCtx)

        val state = RecordingStateHolder.state.value
        val hasCamera = ContextCompat.checkSelfPermission(
            appCtx,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        val action = EmergencyRecordingCoordinator.onRecordingWidgetTap(
            isRecordingServiceAlive = RecordingService.isServiceAlive,
            isRecording = state.isRecording,
            isStarting = state.isStarting,
            hasCameraPermission = hasCamera
        )

        return when (action) {
            RecordingWidgetAction.STOP_RECORDING -> {
                RecordingService.stop(appCtx)
                RecordingToggleOutcome.STOPPED
            }

            RecordingWidgetAction.REQUEST_CAMERA_PERMISSION -> {
                runCatching {
                    context.startActivity(
                        Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                    )
                }
                RecordingToggleOutcome.OPENED_APP_FOR_PERMISSION
            }

            RecordingWidgetAction.START_RECORDING -> {
                val started = RecordingService.start(context)
                if (started) RecordingToggleOutcome.STARTED else RecordingToggleOutcome.START_BLOCKED_BY_OS
            }
        }
    }
}
