package com.acecam.app.battery

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.app.NotificationCompat
import com.acecam.app.AceCamApp
import com.acecam.app.MainActivity
import com.acecam.app.R
import com.acecam.app.sos.SosLocationProvider
import com.acecam.app.sos.SosMessageBuilder
import com.acecam.app.sos.SosPhoneFormatter
import com.acecam.app.sos.SosSmsSender
import com.acecam.app.sos.SosVibrationPatterns
import kotlinx.coroutines.flow.first

/**
 * Monitors battery level and fires TWO things once per discharge cycle when battery <= threshold:
 * 1) A local high-visibility notification + unmistakable 3-long-pulse vibration on the user's own phone.
 * 2) An optional automatic background SMS with last known/quick GPS to the saved emergency number.
 */
object BatteryAlertMonitor {
    const val CHANNEL_ID = "acecam_battery_alert_channel"
    private const val NOTIFICATION_ID = 1003
    private const val PREFS_NAME = "acecam_battery_alert_prefs"
    private const val KEY_ALERTED_IN_CYCLE = "alerted_in_cycle"

    fun ensureNotificationChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Low Battery Alert",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts you with a distinct vibration and notification when battery is low"
            enableVibration(true)
            vibrationPattern = SosVibrationPatterns.BATTERY_LOW_ALERT_MS
            setShowBadge(true)
        }
        nm.createNotificationChannel(channel)
    }

    suspend fun checkAndAlert(context: Context): Boolean {
        val appCtx = context.applicationContext
        val settings = AceCamApp.settingsRepository(appCtx)
        val cfg = settings.sosConfigFlow.first()
        if (!cfg.batteryAlertEnabled) return false

        val reading = readBatteryStatus(appCtx) ?: return false
        val savedState = readState(appCtx)
        val (nextState, shouldAlert) = BatteryAlertGuard.evaluate(
            percent = reading.percent,
            isCharging = reading.isCharging,
            thresholdPercent = cfg.batteryAlertThresholdPercent,
            state = savedState
        )
        writeState(appCtx, nextState)
        if (!shouldAlert) return false

        val isArabic = settings.isArabicSync()

        // 1) Local phone alert: distinct 3-long-pulse vibration + high-priority notification
        fireLocalPhoneAlert(appCtx, reading.percent, isArabic, isTest = false)

        // 2) Optional automatic SMS with last/quick location
        if (cfg.batteryAlertSendSms &&
            SosPhoneFormatter.isValidPhone(cfg.emergencyPhone) &&
            SosSmsSender.hasSmsPermission(appCtx)
        ) {
            val location = if (cfg.includeGps) {
                val locProvider = SosLocationProvider(appCtx)
                locProvider.fetchQuickLocation(timeoutMs = 3_500L).snapshot
                    ?: locProvider.getBestLastKnown()
            } else {
                null
            }
            val smsMessages = buildList {
                add(
                    SosMessageBuilder.buildSmsBatteryAlertMessage(
                        batteryPercent = reading.percent,
                        location = location,
                        isArabic = isArabic
                    )
                )
                if (cfg.smsIncludeMapLink && location != null) {
                    add(SosMessageBuilder.buildSmsMapLinkMessage(location.latitude, location.longitude))
                }
            }
            SosSmsSender.sendSosSmsSequence(
                context = appCtx,
                rawPhone = cfg.emergencyPhone,
                messages = smsMessages
            )
        }

        return true
    }

    /**
     * Triggers the exact distinct low-battery vibration + notification locally for user testing.
     */
    fun triggerTestLocalAlert(context: Context, thresholdPercent: Int, isArabic: Boolean) {
        fireLocalPhoneAlert(context.applicationContext, thresholdPercent, isArabic, isTest = true)
    }

    private fun fireLocalPhoneAlert(
        context: Context,
        batteryPercent: Int,
        isArabic: Boolean,
        isTest: Boolean
    ) {
        ensureNotificationChannel(context)
        SosVibrationPatterns.vibrate(context, SosVibrationPatterns.BATTERY_LOW_ALERT_MS)

        val title = if (isArabic) {
            if (isTest) "تجربة تنبيه البطارية ($batteryPercent%)"
            else "تنبيه: البطارية وصلت $batteryPercent%"
        } else {
            if (isTest) "Low Battery Alert Test ($batteryPercent%)"
            else "Low Battery Alert ($batteryPercent%)"
        }
        val body = if (isArabic) {
            if (isTest) "هذا هو نمط الاهتزاز والإشعار المميز لانخفاض البطارية."
            else "بطارية هاتفك منخفضة — يُنصح بالشحن قريباً لحفظ تسجيلاتك."
        } else {
            if (isTest) "This is the distinct vibration & notification for low battery."
            else "Your battery is low — charge soon to protect your recordings."
        }

        val openAppPi = PendingIntent.getActivity(
            context,
            21,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_record)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setVibrate(SosVibrationPatterns.BATTERY_LOW_ALERT_MS)
            .setContentIntent(openAppPi)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(NOTIFICATION_ID, notif) }
    }

    private data class BatteryReading(val percent: Int, val isCharging: Boolean)

    private fun readBatteryStatus(context: Context): BatteryReading? {
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return null

        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null

        val percent = ((level * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return BatteryReading(percent, isCharging)
    }

    private fun readState(context: Context): BatteryAlertState {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return BatteryAlertState(alertedInCurrentCycle = prefs.getBoolean(KEY_ALERTED_IN_CYCLE, false))
    }

    private fun writeState(context: Context, state: BatteryAlertState) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ALERTED_IN_CYCLE, state.alertedInCurrentCycle)
            .apply()
    }
}
