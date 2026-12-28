package com.acecam.app.battery

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.acecam.app.AceCamApp
import com.acecam.app.MainActivity
import com.acecam.app.R
import com.acecam.app.sos.SosLocationProvider
import com.acecam.app.sos.SosLocationSnapshot
import com.acecam.app.sos.SosMessageBuilder
import com.acecam.app.sos.SosSmsSender
import com.acecam.app.sos.SosVibrationPatterns
import com.acecam.app.util.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Monitors battery level and handles:
 * 1) Low-battery local alert (distinct 3-long-pulse vibration + high-priority notification) and
 *    optional automatic SMS with live/cached GPS to the saved emergency number — repeating gently
 *    every 5 minutes up to [BatteryAlertGuard.MAX_ALERTS_PER_CYCLE] while still discharging.
 * 2) Reassuring charger-connected / recovery SMS (with GPS) + calm local notification sent ONCE
 *    when the charger is plugged in (verified for 10s) or battery recovers after an alert.
 *
 * Uses a 3-layer monitoring strategy:
 * - Dynamic `ACTION_BATTERY_CHANGED` receiver while the app process is alive (instant reaction)
 * - Adaptive Doze-safe `AlarmManager` fallback + system `ACTION_BATTERY_LOW` / power / boot receiver
 * - Built-in 15-minute `BatteryMonitorJobService` backup
 */
object BatteryAlertMonitor {
    const val CHANNEL_ID = "acecam_battery_alert_channel"
    internal const val NOTIFICATION_ID = 1005
    private const val PREFS_NAME = "acecam_battery_alert_prefs"
    private const val KEY_ALERTED_IN_CYCLE = "alerted_in_cycle"
    private const val KEY_ALERT_COUNT = "alert_count_in_cycle"
    private const val KEY_LAST_ALERT_ELAPSED_MS = "last_alert_elapsed_ms"
    private const val KEY_LAST_ALERTED_PERCENT = "last_alerted_percent"
    private const val KEY_CHARGER_NOTIFIED = "charger_notified_in_cycle"

    private const val CHARGER_VERIFY_DELAY_MS = 10_000L

    private val stateLock = Any()
    private val receiverLock = Any()
    private val liveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var liveReceiver: BroadcastReceiver? = null
    private var lastLivePercent: Int = -1
    private var lastLiveCharging: Boolean? = null
    private var pendingChargerVerifyJob: Job? = null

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

    /**
     * Enables real-time dynamic battery listening plus background JobScheduler + adaptive AlarmManager.
     */
    fun startMonitoring(context: Context) {
        val appCtx = context.applicationContext
        ensureLiveReceiverRegistered(appCtx)
        BatteryMonitorJobService.schedule(appCtx)

        val reading = readBatteryStatus(appCtx)
        if (reading != null) {
            val settings = AceCamApp.settingsRepository(appCtx)
            val state = synchronized(stateLock) { readState(appCtx) }
            BatteryAlertReceiver.scheduleNext(
                context = appCtx,
                percent = reading.percent,
                isCharging = reading.isCharging,
                thresholdPercent = settings.getBatteryAlertThresholdSync(),
                alertedInCurrentCycle = state.alertedInCurrentCycle,
                alertCountInCycle = state.alertCountInCycle,
                chargerNotifiedInCurrentCycle = state.chargerNotifiedInCurrentCycle
            )
        } else {
            BatteryAlertReceiver.scheduleAfter(appCtx, BatteryAlertGuard.INTERVAL_APPROACHING_MS)
        }
    }

    /**
     * Stops live receiver, JobScheduler, and AlarmManager checks when user turns the feature off.
     */
    fun stopMonitoring(context: Context) {
        val appCtx = context.applicationContext
        synchronized(receiverLock) {
            pendingChargerVerifyJob?.cancel()
            pendingChargerVerifyJob = null
            liveReceiver?.let { receiver ->
                runCatching { appCtx.unregisterReceiver(receiver) }
            }
            liveReceiver = null
            lastLivePercent = -1
            lastLiveCharging = null
        }
        BatteryMonitorJobService.cancel(appCtx)
        BatteryAlertReceiver.cancel(appCtx)
    }

    /**
     * Registers a process-scoped dynamic `ACTION_BATTERY_CHANGED` receiver (idempotent) so any
     * battery drop to or below threshold — or charger connection — triggers promptly.
     */
    fun ensureLiveReceiverRegistered(context: Context) {
        val appCtx = context.applicationContext
        synchronized(receiverLock) {
            if (liveReceiver != null) return
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent?) {
                    if (intent?.action != Intent.ACTION_BATTERY_CHANGED) return
                    val settings = AceCamApp.settingsRepository(appCtx)
                    if (!settings.isBatteryAlertEnabledSync()) return

                    val reading = readBatteryStatus(appCtx, intent) ?: return
                    var becameCharging = false
                    var becameDischarging = false
                    val changed = synchronized(receiverLock) {
                        val prevCharging = lastLiveCharging
                        if (reading.percent == lastLivePercent && reading.isCharging == prevCharging) {
                            false
                        } else {
                            becameCharging = prevCharging == false && reading.isCharging
                            becameDischarging = prevCharging == true && !reading.isCharging
                            lastLivePercent = reading.percent
                            lastLiveCharging = reading.isCharging
                            true
                        }
                    }
                    if (!changed) return

                    if (becameDischarging) {
                        synchronized(receiverLock) {
                            pendingChargerVerifyJob?.cancel()
                            pendingChargerVerifyJob = null
                        }
                    }

                    if (becameCharging) {
                        scheduleLiveChargerVerification(appCtx)
                    } else {
                        liveScope.launch {
                            runCatchingCancellable { checkAndAlert(appCtx, intent) }
                        }
                    }
                }
            }
            val registered = runCatching {
                ContextCompat.registerReceiver(
                    appCtx,
                    receiver,
                    IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                true
            }.getOrDefault(false)
            if (registered) {
                liveReceiver = receiver
            }
        }
    }

    private fun scheduleLiveChargerVerification(appCtx: Context) {
        val needsNotice = synchronized(stateLock) {
            val st = readState(appCtx)
            st.alertedInCurrentCycle && !st.chargerNotifiedInCurrentCycle
        }
        if (!needsNotice) {
            liveScope.launch { runCatchingCancellable { checkAndAlert(appCtx) } }
            return
        }
        synchronized(receiverLock) {
            pendingChargerVerifyJob?.cancel()
            pendingChargerVerifyJob = liveScope.launch {
                runCatchingCancellable { checkAfterChargerConnected(appCtx) }
            }
        }
    }

    /**
     * Waits [CHARGER_VERIFY_DELAY_MS] (10s) after `ACTION_POWER_CONNECTED` to confirm the cable
     * stayed connected before sending the single reassuring charger-connected SMS.
     */
    suspend fun checkAfterChargerConnected(context: Context): Boolean {
        val appCtx = context.applicationContext
        val needsNotice = synchronized(stateLock) {
            val st = readState(appCtx)
            st.alertedInCurrentCycle && !st.chargerNotifiedInCurrentCycle
        }
        if (!needsNotice) {
            return checkAndAlert(appCtx)
        }
        delay(CHARGER_VERIFY_DELAY_MS)
        val fresh = readBatteryStatus(appCtx) ?: return false
        if (!fresh.isCharging) return false
        return checkAndAlert(appCtx)
    }

    /**
     * Clears the cycle guard so changing the alert threshold or re-enabling the feature
     * evaluates cleanly without being suppressed by an earlier cycle's alert flag.
     */
    fun resetCycleState(context: Context) {
        val appCtx = context.applicationContext
        synchronized(stateLock) {
            writeState(appCtx, BatteryAlertState())
        }
        synchronized(receiverLock) {
            pendingChargerVerifyJob?.cancel()
            pendingChargerVerifyJob = null
            lastLivePercent = -1
            lastLiveCharging = null
        }
    }

    suspend fun checkAndAlert(context: Context, batteryIntent: Intent? = null): Boolean {
        val appCtx = context.applicationContext
        val settings = AceCamApp.settingsRepository(appCtx)
        val cfg = settings.sosConfigFlow.first()
        settings.syncBatteryAlertMirror(
            enabled = cfg.batteryAlertEnabled,
            thresholdPercent = cfg.batteryAlertThresholdPercent
        )
        if (!cfg.batteryAlertEnabled) {
            stopMonitoring(appCtx)
            return false
        }

        ensureLiveReceiverRegistered(appCtx)

        val reading = readBatteryStatus(appCtx, batteryIntent) ?: return false
        val nowElapsedMs = SystemClock.elapsedRealtime()
        val (savedState, evaluated) = synchronized(stateLock) {
            val saved = readState(appCtx)
            val evaluation = BatteryAlertGuard.evaluateCycle(
                percent = reading.percent,
                isCharging = reading.isCharging,
                thresholdPercent = cfg.batteryAlertThresholdPercent,
                nowElapsedMs = nowElapsedMs,
                state = saved
            )
            if (evaluation.second == BatteryAlertDecision.NONE && evaluation.first != saved) {
                writeState(appCtx, evaluation.first)
            }
            saved to evaluation
        }
        val (candidateNextState, decision) = evaluated

        if (decision == BatteryAlertDecision.NONE) {
            BatteryAlertReceiver.scheduleNext(
                context = appCtx,
                percent = reading.percent,
                isCharging = reading.isCharging,
                thresholdPercent = cfg.batteryAlertThresholdPercent,
                alertedInCurrentCycle = candidateNextState.alertedInCurrentCycle,
                alertCountInCycle = candidateNextState.alertCountInCycle,
                chargerNotifiedInCurrentCycle = candidateNextState.chargerNotifiedInCurrentCycle
            )
            return false
        }

        val isArabic = settings.isArabicSync()
        val recipients = cfg.resolvedEmergencyPhones()
        val canSendSms = cfg.batteryAlertSendSms &&
            recipients.isNotEmpty() &&
            SosSmsSender.hasSmsPermission(appCtx)

        val finalState: BatteryAlertState = when (decision) {
            BatteryAlertDecision.SEND_LOW_BATTERY_ALERT -> {
                // 1) Local phone alert: distinct 3-long-pulse vibration + high-priority notification
                fireLocalPhoneAlert(appCtx, reading.percent, isArabic, isTest = false)

                // 2) Optional automatic SMS — commit incremented alertCount only if SMS succeeded (or SMS disabled)
                var smsSucceeded = !canSendSms
                if (canSendSms) {
                    val location = resolveBatterySmsLocation(appCtx, cfg.includeGps)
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
                    val smsRes = SosSmsSender.sendSosSmsToRecipients(
                        context = appCtx,
                        rawPhones = recipients,
                        messages = smsMessages,
                        isSos = false
                    )
                    smsSucceeded = smsRes.anySubmittedOrSent
                }
                if (smsSucceeded) {
                    candidateNextState
                } else {
                    // Record timestamp to avoid tight local vibration loops, but don't burn alertCountInCycle
                    savedState.copy(
                        alertedInCurrentCycle = true,
                        lastAlertElapsedMs = nowElapsedMs,
                        lastAlertedPercent = reading.percent
                    )
                }
            }

            BatteryAlertDecision.SEND_CHARGER_CONNECTED_ALERT -> {
                // Send reassuring SMS first so local notice and persisted state reflect real delivery
                var smsSucceeded = !canSendSms
                if (canSendSms) {
                    val location = resolveBatterySmsLocation(appCtx, cfg.includeGps)
                    val smsMessages = buildList {
                        add(
                            SosMessageBuilder.buildSmsBatterySafeMessage(
                                batteryPercent = reading.percent,
                                location = location,
                                isArabic = isArabic
                            )
                        )
                        if (cfg.smsIncludeMapLink && location != null) {
                            add(SosMessageBuilder.buildSmsMapLinkMessage(location.latitude, location.longitude))
                        }
                    }
                    val smsRes = SosSmsSender.sendSosSmsToRecipients(
                        context = appCtx,
                        rawPhones = recipients,
                        messages = smsMessages,
                        isSos = false
                    )
                    smsSucceeded = smsRes.anySubmittedOrSent
                }
                fireLocalChargerSafeNotice(appCtx, reading.percent, isArabic, sentSms = canSendSms && smsSucceeded)
                if (smsSucceeded) {
                    candidateNextState
                } else {
                    // Keep chargerNotifiedInCurrentCycle = false so a retry can succeed once signal returns
                    savedState
                }
            }

            BatteryAlertDecision.NONE -> return false
        }

        synchronized(stateLock) {
            if (finalState != savedState) {
                writeState(appCtx, finalState)
            }
        }
        BatteryAlertReceiver.scheduleNext(
            context = appCtx,
            percent = reading.percent,
            isCharging = reading.isCharging,
            thresholdPercent = cfg.batteryAlertThresholdPercent,
            alertedInCurrentCycle = finalState.alertedInCurrentCycle,
            alertCountInCycle = finalState.alertCountInCycle,
            chargerNotifiedInCurrentCycle = finalState.chargerNotifiedInCurrentCycle
        )

        return true
    }

    private fun resolveBatterySmsLocation(
        context: Context,
        includeGps: Boolean
    ): SosLocationSnapshot? {
        if (!includeGps) return null
        val locProvider = SosLocationProvider(context)
        // Battery alerts run from JobScheduler without a LOCATION FGS; use OS last-known or
        // the protected private foreground cache rather than blocking on background GNSS.
        return locProvider.getBestAvailableOrCached()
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
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setVibrate(SosVibrationPatterns.BATTERY_LOW_ALERT_MS)
            .setContentIntent(openAppPi)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // Cancel any lingering prior notification first so Android 15–16 always delivers a fresh alert
        runCatching { nm.cancel(NOTIFICATION_ID) }
        runCatching { nm.notify(NOTIFICATION_ID, notif) }
    }

    private fun fireLocalChargerSafeNotice(
        context: Context,
        batteryPercent: Int,
        isArabic: Boolean,
        sentSms: Boolean
    ) {
        ensureNotificationChannel(context)
        val title = if (isArabic) {
            "تم توصيل الشاحن ($batteryPercent%)"
        } else {
            "Charger Connected ($batteryPercent%)"
        }
        val body = when {
            sentSms && isArabic -> "تم إرسال رسالة طمأنة بالموقع لرقم الطوارئ وإيقاف تنبيهات البطارية."
            sentSms -> "Sent a safe-charging SMS with location to your emergency contact."
            isArabic -> "تم إيقاف تنبيهات انخفاض البطارية مؤقتاً أثناء الشحن."
            else -> "Low-battery reminders paused while charging."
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
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(openAppPi)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(NOTIFICATION_ID, notif) }
    }

    private data class BatteryReading(val percent: Int, val isCharging: Boolean)

    private fun readBatteryStatus(context: Context, batteryIntent: Intent? = null): BatteryReading? {
        val intent = batteryIntent ?: runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        if (intent != null) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) {
                val percent = ((level * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL ||
                    plugged != 0
                return BatteryReading(percent, isCharging)
            }
        }

        return runCatching {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                ?: return@runCatching null
            val capacity = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (capacity !in 1..100) return@runCatching null
            BatteryReading(percent = capacity, isCharging = bm.isCharging)
        }.getOrNull()
    }

    private fun readState(context: Context): BatteryAlertState {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return BatteryAlertState(
            alertedInCurrentCycle = prefs.getBoolean(KEY_ALERTED_IN_CYCLE, false),
            alertCountInCycle = prefs.getInt(KEY_ALERT_COUNT, 0),
            lastAlertElapsedMs = prefs.getLong(KEY_LAST_ALERT_ELAPSED_MS, 0L),
            lastAlertedPercent = prefs.getInt(KEY_LAST_ALERTED_PERCENT, 0),
            chargerNotifiedInCurrentCycle = prefs.getBoolean(KEY_CHARGER_NOTIFIED, false)
        )
    }

    private fun writeState(context: Context, state: BatteryAlertState) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ALERTED_IN_CYCLE, state.alertedInCurrentCycle)
            .putInt(KEY_ALERT_COUNT, state.alertCountInCycle)
            .putLong(KEY_LAST_ALERT_ELAPSED_MS, state.lastAlertElapsedMs)
            .putInt(KEY_LAST_ALERTED_PERCENT, state.lastAlertedPercent)
            .putBoolean(KEY_CHARGER_NOTIFIED, state.chargerNotifiedInCurrentCycle)
            .apply()
    }
}
