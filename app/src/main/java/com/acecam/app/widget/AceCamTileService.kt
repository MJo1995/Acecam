package com.acecam.app.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.acecam.app.AceCamApp
import com.acecam.app.WidgetTrampolineActivity
import com.acecam.app.service.RecordingService
import com.acecam.app.service.RecordingStateHolder
import com.acecam.app.service.RecordingToggleHelper

class AceCamTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        RecordingToggleHelper.selfHealIfDead(this)
        syncTileVisual()
    }

    override fun onClick() {
        super.onClick()
        RecordingToggleHelper.selfHealIfDead(this)
        if (RecordingToggleHelper.isActivelyRecordingOrStarting()) {
            RecordingService.stop(this)
            syncTileVisual()
            return
        }

        val intent = Intent(this, WidgetTrampolineActivity::class.java).apply {
            action = WidgetTrampolineActivity.ACTION_TOGGLE
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_NO_ANIMATION
        }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    this,
                    77,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pi)
            } else {
                startActivityAndCollapseLegacy(intent)
            }
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun startActivityAndCollapseLegacy(intent: Intent) {
        startActivityAndCollapse(intent)
    }

    private fun syncTileVisual() {
        val tile = qsTile ?: return
        val isArabic = AceCamApp.settingsRepository(this).isArabicSync()
        val state = RecordingStateHolder.state.value
        val active = RecordingService.isServiceAlive && state.isRecording
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = when {
            active && isArabic -> "يسجّل"
            active -> "Recording"
            else -> "AceCam"
        }
        tile.subtitle = when {
            active -> RecordingService.formatElapsed(state.elapsedSeconds)
            isArabic -> "اضغط للتسجيل"
            else -> "Tap to record"
        }
        tile.updateTile()
    }

    companion object {
        fun requestTileSync(context: Context) {
            runCatching {
                requestListeningState(
                    context,
                    ComponentName(context, AceCamTileService::class.java)
                )
            }
        }
    }
}
