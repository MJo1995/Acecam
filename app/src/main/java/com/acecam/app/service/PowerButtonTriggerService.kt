package com.acecam.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.acecam.app.AceCamApp
import com.acecam.app.MainActivity
import com.acecam.app.R
import com.acecam.app.WidgetTrampolineActivity
import com.acecam.app.data.SettingsRepository
import com.acecam.app.sos.SosDispatchService
import com.acecam.app.sos.SosStateHolder
import com.acecam.app.sos.SosTapGuard
import com.acecam.app.sos.SosTrampolineActivity
import com.acecam.app.sos.SosVibrationPatterns
import com.acecam.app.ui.i18n.AppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Ultra-lightweight, zero-polling, zero-WakeLock Foreground Service (`specialUse`) that listens
 * dynamically for [Intent.ACTION_SCREEN_ON] and [Intent.ACTION_SCREEN_OFF] broadcasts while
 * [PowerButtonTriggerMode] is set to [PowerButtonTriggerMode.SOS] or [PowerButtonTriggerMode.RECORD].
 *
 * Automatically stops itself immediately whenever the mode returns to [PowerButtonTriggerMode.OFF].
 */
class PowerButtonTriggerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var notificationManager: NotificationManager
    private lateinit var settingsRepository: SettingsRepository

    private val tapDetector = PowerButtonTapDetector(
        clockMs = SystemClock::elapsedRealtime
    )

    @Volatile
    private var currentMode: PowerButtonTriggerMode = PowerButtonTriggerMode.OFF

    @Volatile
    private var isArabicCurrent: Boolean = false

    private var isReceiverRegistered: Boolean = false
    private var isForegroundStarted: Boolean = false
    private var lastPowerSosDispatchElapsedMs: Long = 0L

    private val screenToggleReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val event = when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> ScreenToggleEvent.SCREEN_ON
                Intent.ACTION_SCREEN_OFF -> ScreenToggleEvent.SCREEN_OFF
                else -> return
            }
            if (currentMode == PowerButtonTriggerMode.OFF) {
                stopSelf()
                return
            }
            if (tapDetector.onScreenEvent(event)) {
                onPowerTriggerFired()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isServiceAlive = true
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        settingsRepository = AceCamApp.settingsRepository(applicationContext)
        currentMode = settingsRepository.getPowerButtonTriggerModeSync()
        isArabicCurrent = settingsRepository.isArabicSync()

        ensureNotificationChannel(this)
        registerScreenReceiverSafely()

        serviceScope.launch {
            settingsRepository.powerButtonTriggerModeFlow.collect { mode ->
                currentMode = mode
                if (mode == PowerButtonTriggerMode.OFF) {
                    stopSelf()
                } else if (isForegroundStarted) {
                    notificationManager.notify(NOTIFICATION_ID, buildNotification(mode))
                }
            }
        }

        serviceScope.launch {
            settingsRepository.appLanguageCodeFlow.collect { code ->
                val lang = AppLanguage.fromCode(code) ?: AppLanguage.defaultForLocale()
                isArabicCurrent = (lang == AppLanguage.ARABIC)
                if (isForegroundStarted && currentMode != PowerButtonTriggerMode.OFF) {
                    notificationManager.notify(NOTIFICATION_ID, buildNotification(currentMode))
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        currentMode = settingsRepository.getPowerButtonTriggerModeSync()
        isArabicCurrent = settingsRepository.isArabicSync()

        if (intent?.action == ACTION_STOP || currentMode == PowerButtonTriggerMode.OFF) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!promoteForeground(currentMode)) {
            stopSelf()
            return START_NOT_STICKY
        }

        return START_STICKY
    }

    override fun onDestroy() {
        unregisterScreenReceiverSafely()
        tapDetector.reset()
        isForegroundStarted = false
        isServiceAlive = false
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun registerScreenReceiverSafely() {
        if (isReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                screenToggleReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            isReceiverRegistered = true
        }
    }

    private fun unregisterScreenReceiverSafely() {
        if (!isReceiverRegistered) return
        runCatching {
            unregisterReceiver(screenToggleReceiver)
        }
        isReceiverRegistered = false
    }

    private fun promoteForeground(mode: PowerButtonTriggerMode): Boolean {
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        return try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(mode),
                serviceType
            )
            isForegroundStarted = true
            true
        } catch (_: Exception) {
            isForegroundStarted = false
            false
        }
    }

    private fun buildNotification(mode: PowerButtonTriggerMode): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            NOTIF_REQUEST_CODE,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (isArabicCurrent) {
            "اختصار زر الباور نشط"
        } else {
            "Power Button Shortcut Active"
        }
        val content = when (mode) {
            PowerButtonTriggerMode.SOS -> if (isArabicCurrent) {
                "4 ضغطات سريعة لإطلاق الاستغاثة (SOS)"
            } else {
                "4 rapid presses trigger offline SOS"
            }

            PowerButtonTriggerMode.RECORD -> if (isArabicCurrent) {
                "4 ضغطات سريعة لبدء أو إيقاف التصوير"
            } else {
                "4 rapid presses start or stop recording"
            }

            PowerButtonTriggerMode.OFF -> ""
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_record)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPendingIntent)
            .build()
    }

    private fun onPowerTriggerFired() {
        val appCtx = applicationContext
        when (currentMode) {
            PowerButtonTriggerMode.SOS -> dispatchSosFromPowerButton(appCtx)
            PowerButtonTriggerMode.RECORD -> toggleRecordingFromPowerButton(appCtx)
            PowerButtonTriggerMode.OFF -> stopSelf()
        }
    }

    private fun dispatchSosFromPowerButton(appCtx: Context) {
        SosDispatchService.selfHealIfDead(appCtx)
        val st = SosStateHolder.state.value
        if (SosDispatchService.isServiceAlive &&
            (st.isCountdownActive || st.isDispatching || st.isLiveTrackingActive)
        ) {
            return
        }
        if (!settingsRepository.hasAnyEmergencyPhoneSync()) {
            SosStateHolder.resetIdle(
                if (isArabicCurrent) {
                    "أضف رقم طوارئ أولاً لتفعيل الاستغاثة بزر الباور"
                } else {
                    "Add an emergency contact first to use Power Button SOS"
                }
            )
            return
        }
        if (!settingsRepository.hasAnySosChannelEnabledSync()) {
            SosStateHolder.resetIdle(
                if (isArabicCurrent) {
                    "يرجى تفعيل واتساب أو SMS من إعدادات الطوارئ أولاً"
                } else {
                    "Enable WhatsApp or SMS in Emergency Settings first"
                }
            )
            return
        }

        // Respect shared 60s SosTapGuard cooldown without burning it early (SosDispatchService
        // marks cooldown exclusively after full validation), plus a short in-memory debounce
        // guard against rapid double-launch before the bridge/service promotes.
        val nowElapsed = SystemClock.elapsedRealtime()
        val guardState = SosTapGuard.readState(appCtx)
        if (SosTapGuard.isInCooldown(guardState, nowElapsed)) {
            return
        }
        val sinceLastLocal = nowElapsed - lastPowerSosDispatchElapsedMs
        if (lastPowerSosDispatchElapsedMs > 0L && sinceLastLocal in 0L until POWER_SOS_LOCAL_DEBOUNCE_MS) {
            return
        }
        lastPowerSosDispatchElapsedMs = nowElapsed

        // Confirm trigger via vibration ONLY after all preconditions pass
        SosVibrationPatterns.vibrate(appCtx, SosVibrationPatterns.POWER_TRIGGER_CONFIRMED_MS)

        // When SYSTEM_ALERT_WINDOW is granted, route through the silent 1x1 SosTrampolineActivity
        // bridge so Android 14–16 grants full LOCATION FGS (enabling SOS Live) & CAMERA FGS
        // (enabling auto-record) from a locked screen without waking it up.
        if (Settings.canDrawOverlays(appCtx)) {
            val launchedBridge = runCatching {
                startActivity(
                    Intent(appCtx, SosTrampolineActivity::class.java).apply {
                        action = SosTrampolineActivity.ACTION_POWER_SOS_BRIDGE
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_NO_ANIMATION
                        )
                    }
                )
                true
            }.getOrDefault(false)
            if (launchedBridge) {
                return
            }
        }

        // Graceful fallback when overlay permission is missing or blocked by OEM:
        // dispatch directly via SosDispatchService so silent SMS still fires via SHORT_SERVICE.
        val useCountdown = settingsRepository.isSosCountdownEnabledSync()
        if (useCountdown) {
            SosDispatchService.startCountdown(
                context = appCtx,
                activityAlreadyLaunched = false
            )
        } else {
            SosDispatchService.dispatchNow(
                context = appCtx,
                activityAlreadyLaunched = false
            )
        }
    }

    private fun toggleRecordingFromPowerButton(appCtx: Context) {
        RecordingToggleHelper.selfHealIfDead(appCtx)
        if (RecordingToggleHelper.isActivelyRecordingOrStarting()) {
            SosVibrationPatterns.vibrate(appCtx, SosVibrationPatterns.POWER_TRIGGER_CONFIRMED_MS)
            // Stopping an active recording never requires overlay permission
            RecordingService.stop(appCtx)
            return
        }

        // Starting FOREGROUND_SERVICE_TYPE_CAMERA from background on Android 14–16 requires a
        // visible foreground Activity, which can legally be launched from background when
        // SYSTEM_ALERT_WINDOW ("Display over other apps") is granted by the user.
        if (Settings.canDrawOverlays(appCtx)) {
            val launched = runCatching {
                startActivity(
                    Intent(appCtx, WidgetTrampolineActivity::class.java).apply {
                        action = WidgetTrampolineActivity.ACTION_TOGGLE
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_NO_ANIMATION
                        )
                    }
                )
                true
            }.getOrDefault(false)
            if (launched) {
                SosVibrationPatterns.vibrate(appCtx, SosVibrationPatterns.POWER_TRIGGER_CONFIRMED_MS)
                return
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            RecordingStateHolder.resetIdle(
                if (isArabicCurrent) {
                    "يلزم إذن «الظهور فوق التطبيقات» لبدء التصوير بزر الباور من الخلفية."
                } else {
                    "Allow 'Display over other apps' to start recording via Power Button from background."
                }
            )
        } else {
            SosVibrationPatterns.vibrate(appCtx, SosVibrationPatterns.POWER_TRIGGER_CONFIRMED_MS)
            RecordingToggleHelper.toggle(appCtx)
        }
    }

    companion object {
        const val CHANNEL_ID = "acecam_power_trigger_channel"
        internal const val NOTIFICATION_ID = 1003
        private const val NOTIF_REQUEST_CODE = 4410
        internal const val POWER_SOS_LOCAL_DEBOUNCE_MS = 3_000L

        const val ACTION_START = "com.acecam.app.service.POWER_TRIGGER_START"
        const val ACTION_STOP = "com.acecam.app.service.POWER_TRIGGER_STOP"

        @Volatile
        var isServiceAlive: Boolean = false
            private set

        fun ensureNotificationChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Power Button Shortcut",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Lightweight listener for 4-press power button shortcut"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(channel)
        }

        fun start(context: Context): Boolean {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, PowerButtonTriggerService::class.java).setAction(ACTION_START)
            return runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
                true
            }.getOrDefault(false)
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            runCatching {
                appCtx.stopService(Intent(appCtx, PowerButtonTriggerService::class.java))
            }
        }

        fun syncWithMode(context: Context, mode: PowerButtonTriggerMode) {
            if (mode == PowerButtonTriggerMode.OFF) {
                stop(context)
            } else {
                start(context)
            }
        }
    }
}
