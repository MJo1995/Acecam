package com.acecam.app.battery

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.acecam.app.AceCamApp
import com.acecam.app.service.PowerButtonTriggerMode
import com.acecam.app.service.PowerButtonTriggerService
import com.acecam.app.util.runCatchingCancellable

/**
 * Manifest-registered receiver that keeps Low-Battery alerts reliable even when the OS
 * kills the app process or delays periodic JobScheduler runs in Doze/App Standby:
 *
 * - Adaptive Doze-safe `AlarmManager.setAndAllowWhileIdle` check (zero special permissions)
 * - Immediate wakeups on system `ACTION_BATTERY_LOW`, `ACTION_POWER_DISCONNECTED`,
 *   `ACTION_POWER_CONNECTED`, `ACTION_BOOT_COMPLETED`, and `ACTION_MY_PACKAGE_REPLACED`
 *
 * Delegates all async work immediately to [BatteryMonitorJobService.scheduleImmediate] so
 * `onReceive()` returns in <1ms and never risks Android's 10-second BroadcastReceiver ANR.
 */
class BatteryAlertReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        val appCtx = context.applicationContext
        BatteryMonitorJobService.scheduleImmediate(
            context = appCtx,
            isPowerConnected = action == Intent.ACTION_POWER_CONNECTED
        )

        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            runCatchingCancellable {
                val mode = AceCamApp.settingsRepository(appCtx).getPowerButtonTriggerModeSync()
                if (mode != PowerButtonTriggerMode.OFF) {
                    PowerButtonTriggerService.start(appCtx)
                }
            }
        }
    }

    companion object {
        const val ACTION_CHECK_BATTERY = "com.acecam.app.battery.ACTION_CHECK_BATTERY"
        internal const val ALARM_REQUEST_CODE = 4402

        private val SUPPORTED_ACTIONS = setOf(
            ACTION_CHECK_BATTERY,
            Intent.ACTION_BATTERY_LOW,
            Intent.ACTION_POWER_DISCONNECTED,
            Intent.ACTION_POWER_CONNECTED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )

        fun scheduleNext(
            context: Context,
            percent: Int,
            isCharging: Boolean,
            thresholdPercent: Int,
            alertedInCurrentCycle: Boolean,
            alertCountInCycle: Int = if (alertedInCurrentCycle) BatteryAlertGuard.MAX_ALERTS_PER_CYCLE else 0,
            chargerNotifiedInCurrentCycle: Boolean = false
        ) {
            val delayMs = BatteryAlertGuard.nextCheckIntervalMs(
                percent = percent,
                isCharging = isCharging,
                thresholdPercent = thresholdPercent,
                alertedInCurrentCycle = alertedInCurrentCycle,
                alertCountInCycle = alertCountInCycle,
                chargerNotifiedInCurrentCycle = chargerNotifiedInCurrentCycle
            )
            scheduleAfter(context, delayMs)
        }

        fun scheduleAfter(context: Context, delayMs: Long) {
            val appCtx = context.applicationContext
            runCatching {
                val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
                val triggerAt = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(60_000L)
                val pi = buildAlarmPendingIntent(appCtx)
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            }
        }

        fun cancel(context: Context) {
            val appCtx = context.applicationContext
            runCatching {
                val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
                am.cancel(buildAlarmPendingIntent(appCtx))
            }
        }

        private fun buildAlarmPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, BatteryAlertReceiver::class.java).apply {
                action = ACTION_CHECK_BATTERY
            }
            return PendingIntent.getBroadcast(
                context,
                ALARM_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
