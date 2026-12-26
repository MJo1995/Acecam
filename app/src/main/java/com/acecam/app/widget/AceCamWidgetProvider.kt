package com.acecam.app.widget

import android.Manifest
import android.app.ActivityOptions
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.acecam.app.MainActivity
import com.acecam.app.R
import com.acecam.app.WidgetTrampolineActivity
import com.acecam.app.service.RecordingService
import com.acecam.app.service.RecordingStateHolder
import com.acecam.app.service.RecordingToggleHelper
import com.acecam.app.service.RecordingToggleOutcome

/**
 * 1x1 Home Screen Widget using Android 14–16's official AppWidget foreground-service exemption.
 * Both Start and Stop execute via direct PendingIntent.getBroadcast with zero Activity launch
 * and zero full-screen launcher zoom animation, leaving only the subtle circular ripple.
 */
class AceCamWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_WIDGET_TOGGLE) {
            handleWidgetToggle(context.applicationContext)
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val isRecording = isActuallyRecording()
        for (appWidgetId in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, appWidgetId, isRecording)
        }
    }

    private fun handleWidgetToggle(context: Context) {
        val outcome = RecordingToggleHelper.toggle(context)
        if (outcome == RecordingToggleOutcome.START_BLOCKED_BY_OS) {
            // Safe fallback for any non-standard OEM ROM that rejects broadcast FGS start
            runCatching {
                val fallback = Intent(context, WidgetTrampolineActivity::class.java).apply {
                    action = WidgetTrampolineActivity.ACTION_TOGGLE
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                }
                val options = ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle()
                context.startActivity(fallback, options)
            }
        }
    }

    companion object {
        const val ACTION_WIDGET_TOGGLE = "com.acecam.app.action.WIDGET_TOGGLE_BROADCAST"

        private fun isActuallyRecording(): Boolean {
            return RecordingService.isServiceAlive && RecordingStateHolder.state.value.isRecording
        }

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, AceCamWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return
            val isRecording = isActuallyRecording()
            for (id in ids) {
                updateSingleWidget(context, manager, id, isRecording)
            }
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            isRecording: Boolean
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_acecam_1x1)
            views.setImageViewResource(
                R.id.widget_icon,
                if (isRecording) R.drawable.ic_widget_recording else R.drawable.ic_widget_idle
            )

            val hasCamera = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED

            val pendingIntent = if (hasCamera) {
                val toggleBroadcast = Intent(context, AceCamWidgetProvider::class.java).apply {
                    action = ACTION_WIDGET_TOGGLE
                }
                PendingIntent.getBroadcast(
                    context,
                    appWidgetId,
                    toggleBroadcast,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                val openAppIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                PendingIntent.getActivity(
                    context,
                    appWidgetId,
                    openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            views.setOnClickPendingIntent(R.id.widget_icon, pendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
