package com.acecam.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.RemoteViews
import android.widget.Toast
import com.acecam.app.AceCamApp
import com.acecam.app.MainActivity
import com.acecam.app.R
import com.acecam.app.sos.SosDispatchService
import com.acecam.app.sos.SosPhoneFormatter
import com.acecam.app.sos.SosStateHolder
import com.acecam.app.sos.SosTapGuard
import com.acecam.app.sos.SosTrampolineActivity
import com.acecam.app.sos.SosVibrationPatterns
import com.acecam.app.sos.TapGuardOutcome
import com.acecam.app.ui.i18n.stringsFor

/**
 * Independent 1x1 Home Screen SOS Widget protected by a 3-tap accidental-press guard.
 *
 * - Tap 1 & Tap 2: Executed via silent PendingIntent.getBroadcast (zero screen flicker),
 *   showing distinct armed visuals (1/3 -> 2/3) + distinct haptic vibrations.
 * - Tap 3 (within 3.5s): Uses PendingIntent.getActivity(SosTrampolineActivity) so Android 14–16
 *   allows launching SosCountdownActivity, WhatsApp, SOS FGS, and optional local-only camera FGS.
 * - Cooldown-blocked taps provide clear haptic buzz + short Toast so widget never feels stuck.
 * - Auto-resets to Idle after 3.5s if Tap 2/3 does not arrive.
 */
class AceCamSosWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_SOS_WIDGET_TAP) {
            handleWidgetTap(context.applicationContext)
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, appWidgetId)
        }
    }

    private fun handleWidgetTap(context: Context) {
        // Self-heal stale SOS state if OS killed SosDispatchService
        SosDispatchService.selfHealIfDead(context)

        // If SOS Live is genuinely active, tapping opens app so user can inspect or stop it
        if (SosDispatchService.isServiceAlive && SosStateHolder.state.value.isLiveTrackingActive) {
            runCatching {
                context.startActivity(
                    Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                )
            }
            return
        }

        val now = SystemClock.elapsedRealtime()
        val current = SosTapGuard.readState(context)
        val (nextState, outcome) = SosTapGuard.onTap(current, now)

        when (outcome) {
            is TapGuardOutcome.Armed -> {
                SosTapGuard.writeState(context, nextState)
                SosVibrationPatterns.vibrate(
                    context,
                    if (outcome.tapCount == 1) SosVibrationPatterns.SOS_TAP_1_MS
                    else SosVibrationPatterns.SOS_TAP_2_MS
                )
                updateAllWidgets(context)
                scheduleArmedReset(context)
            }

            is TapGuardOutcome.CooldownBlocked -> {
                SosVibrationPatterns.vibrate(context, SosVibrationPatterns.SOS_COOLDOWN_BLOCKED_MS)
                val settings = AceCamApp.settingsRepository(context)
                val msg = stringsFor(settings.resolveAppLanguageSync())
                    .sosCooldownWaitToast(outcome.remainingSeconds)
                runCatching { Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                updateAllWidgets(context)
            }

            TapGuardOutcome.Triggered -> {
                // Fallback path if Tap 3 somehow arrived via broadcast: delegate cleanly to Trampoline
                SosTapGuard.writeState(
                    context,
                    nextState.copy(
                        tapCount = 2,
                        lastTapElapsedMs = now,
                        lastDispatchedElapsedMs = current.lastDispatchedElapsedMs
                    )
                )
                runCatching {
                    context.startActivity(
                        Intent(context, SosTrampolineActivity::class.java).apply {
                            action = SosTrampolineActivity.ACTION_CONFIRM_SOS
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_NO_ANIMATION
                        }
                    )
                }
            }
        }
    }

    companion object {
        const val ACTION_SOS_WIDGET_TAP = "com.acecam.app.action.SOS_WIDGET_TAP"
        private val mainHandler = Handler(Looper.getMainLooper())
        private var pendingResetRunnable: Runnable? = null

        fun scheduleArmedReset(context: Context) {
            val appCtx = context.applicationContext
            pendingResetRunnable?.let { mainHandler.removeCallbacks(it) }
            val runnable = Runnable {
                val now = SystemClock.elapsedRealtime()
                val st = SosTapGuard.readState(appCtx)
                if (!SosTapGuard.isArmedAndValid(st, now)) {
                    SosTapGuard.clearArmedTaps(appCtx)
                    updateAllWidgets(appCtx)
                }
            }
            pendingResetRunnable = runnable
            mainHandler.postDelayed(runnable, SosTapGuard.TAP_WINDOW_MS + 250L)
        }

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, AceCamSosWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return
            for (id in ids) {
                updateSingleWidget(context, manager, id)
            }
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val now = SystemClock.elapsedRealtime()
            val tapState = SosTapGuard.readState(context)
            val sosRuntime = SosStateHolder.state.value
            val serviceAlive = SosDispatchService.isServiceAlive
            val isSosActive = serviceAlive &&
                (sosRuntime.isLiveTrackingActive || sosRuntime.isDispatching || sosRuntime.isCountdownActive)
            val isArmed = SosTapGuard.isArmedAndValid(tapState, now)
            val armedCount = if (isArmed) tapState.tapCount else 0

            val iconRes = when {
                isSosActive -> R.drawable.ic_widget_sos_active
                armedCount == 2 -> R.drawable.ic_widget_sos_armed_2
                armedCount == 1 -> R.drawable.ic_widget_sos_armed_1
                else -> R.drawable.ic_widget_sos_idle
            }

            val views = RemoteViews(context.packageName, R.layout.widget_acecam_sos_1x1)
            views.setImageViewResource(R.id.sos_widget_icon, iconRes)

            val settings = AceCamApp.settingsRepository(context)
            val hasPhone = SosPhoneFormatter.isValidPhone(settings.getEmergencyPhoneSync())

            val pendingIntent = when {
                !hasPhone -> {
                    val openSettings = Intent(context, MainActivity::class.java).apply {
                        action = MainActivity.ACTION_OPEN_SOS_SETTINGS
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                    PendingIntent.getActivity(
                        context,
                        3000 + appWidgetId,
                        openSettings,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                }

                // On Tap 2/3, swap to Trampoline Activity PendingIntent so Tap 3 launches legally on Android 14–16!
                armedCount == SosTapGuard.REQUIRED_TAPS - 1 || (serviceAlive && sosRuntime.isLiveTrackingActive) -> {
                    val confirmIntent = Intent(context, SosTrampolineActivity::class.java).apply {
                        action = SosTrampolineActivity.ACTION_CONFIRM_SOS
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION
                    }
                    PendingIntent.getActivity(
                        context,
                        2000 + appWidgetId,
                        confirmIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                }

                else -> {
                    val tapBroadcast = Intent(context, AceCamSosWidgetProvider::class.java).apply {
                        action = ACTION_SOS_WIDGET_TAP
                    }
                    PendingIntent.getBroadcast(
                        context,
                        1000 + appWidgetId,
                        tapBroadcast,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                }
            }

            views.setOnClickPendingIntent(R.id.sos_widget_root, pendingIntent)
            views.setOnClickPendingIntent(R.id.sos_widget_icon, pendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
