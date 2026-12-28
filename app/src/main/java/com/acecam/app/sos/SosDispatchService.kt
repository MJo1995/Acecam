package com.acecam.app.sos

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.acecam.app.AceCamApp
import com.acecam.app.WidgetTrampolineActivity
import com.acecam.app.data.SettingsRepository
import com.acecam.app.service.RecordingService
import com.acecam.app.service.RecordingStateHolder
import com.acecam.app.util.runCatchingCancellable
import com.acecam.app.widget.AceCamSosWidgetProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Isolated service for SOS countdown, 2-stage accurate GPS, automatic SMS, BAL-safe text-only
 * WhatsApp launch, optional local-only auto-record coordination, and optional SOS Live SMS updates.
 *
 * Delegates notification construction to [SosNotificationFactory] and live/refinement tracking loops
 * to [SosLiveLoopRunner]. Completely independent from [RecordingService] so video recording is
 * never interrupted or risked.
 */
class SosDispatchService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var notificationManager: NotificationManager
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var locationProvider: SosLocationProvider
    private lateinit var liveLoopRunner: SosLiveLoopRunner

    private var wakeLock: PowerManager.WakeLock? = null
    private var activeJob: Job? = null
    private var inForeground: Boolean = false
    private var activeFgsType: Int = 0
    private var isArabicCurrent: Boolean = false
    private var isCountdownRunning: Boolean = false
    private var isDispatchRunning: Boolean = false

    @Volatile
    private var liveSleepWakeup: CompletableDeferred<Unit>? = null

    override fun onCreate() {
        super.onCreate()
        isServiceAlive = true
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        settingsRepository = AceCamApp.settingsRepository(applicationContext)
        locationProvider = SosLocationProvider(applicationContext)
        isArabicCurrent = settingsRepository.isArabicSync()
        liveLoopRunner = SosLiveLoopRunner(
            appContext = applicationContext,
            locationProvider = locationProvider,
            isActiveCheck = { serviceScope.isActive },
            onUpdateNotification = ::updateNotificationIfForeground,
            onAcquireWakeLock = ::acquireWakeLock,
            onSleepUntilNextTick = ::sleepUntilNextLiveTick
        )
        SosNotificationFactory.ensureNotificationChannel(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isArabicCurrent = settingsRepository.isArabicSync()
        when (intent?.action) {
            ACTION_CANCEL_COUNTDOWN -> {
                isCountdownRunning = false
                isDispatchRunning = false
                activeJob?.cancel()
                activeJob = null
                SosTapGuard.clearCooldown(applicationContext)
                SosStateHolder.resetIdle(
                    if (isArabicCurrent) "تم إلغاء الاستغاثة" else "SOS cancelled"
                )
                AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
                stopCleanly()
                return START_NOT_STICKY
            }

            ACTION_STOP_LIVE -> {
                isCountdownRunning = false
                isDispatchRunning = false
                activeJob?.cancel()
                activeJob = null
                // Explicit stop clears cooldown so user can immediately start a new SOS if needed
                SosTapGuard.clearCooldown(applicationContext)
                SosStateHolder.resetIdle(
                    if (isArabicCurrent) "تم إيقاف الاستغاثة" else "SOS stopped"
                )
                AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
                // Stopping SOS Live NEVER stops local video recording (protects evidence)
                stopCleanly()
                return START_NOT_STICKY
            }

            ACTION_START_COUNTDOWN -> {
                if (isCountdownRunning || isDispatchRunning) {
                    return START_NOT_STICKY
                }
                isServiceAlive = true
                isCountdownRunning = true
                acquireWakeLock()
                promoteForeground(
                    contentText = if (isArabicCurrent) "جاري العد التنازلي للاستغاثة..." else "SOS countdown...",
                    showCancel = true,
                    showStopAction = false,
                    isLiveMode = false
                )
                val activityAlreadyLaunched = intent.getBooleanExtra(EXTRA_ACTIVITY_LAUNCHED, false)
                startCountdownFlow(activityAlreadyLaunched)
                return START_NOT_STICKY
            }

            ACTION_DISPATCH_NOW -> {
                if (isDispatchRunning) {
                    return START_NOT_STICKY
                }
                isServiceAlive = true
                isCountdownRunning = false
                isDispatchRunning = true
                acquireWakeLock()
                promoteForeground(
                    contentText = if (isArabicCurrent) "جاري إرسال الاستغاثة..." else "Sending SOS...",
                    showCancel = false,
                    showStopAction = false,
                    isLiveMode = false
                )
                val expectForegroundActivity =
                    intent.getBooleanExtra(EXTRA_ACTIVITY_LAUNCHED, false) ||
                        SosStateHolder.isForegroundSosActivityVisible
                val autoRecordAlreadyHandled =
                    intent.getBooleanExtra(EXTRA_AUTO_RECORD_HANDLED, false)
                activeJob?.cancel()
                activeJob = serviceScope.launch {
                    executeSosDispatch(
                        expectForegroundActivity = expectForegroundActivity,
                        autoRecordAlreadyHandled = autoRecordAlreadyHandled
                    )
                }
                return START_NOT_STICKY
            }

            ACTION_LIVE_WAKEUP -> {
                if (isDispatchRunning && serviceScope.isActive) {
                    acquireWakeLock(DEFAULT_WAKELOCK_MS)
                    liveSleepWakeup?.complete(Unit)
                } else if (!isCountdownRunning && !isDispatchRunning) {
                    stopCleanly()
                }
                return START_NOT_STICKY
            }

            else -> {
                stopCleanly()
                return START_NOT_STICKY
            }
        }
    }

    private fun startCountdownFlow(activityAlreadyLaunched: Boolean) {
        activeJob?.cancel()
        activeJob = serviceScope.launch {
            isArabicCurrent = settingsRepository.isArabicSync()
            val cfg = settingsRepository.sosConfigFlow.first()
            val totalSeconds = cfg.countdownSeconds.coerceIn(3, 10)

            SosStateHolder.update {
                it.copy(
                    isCountdownActive = true,
                    countdownRemainingSec = totalSeconds,
                    isDispatching = false,
                    lastStatusMessage = null
                )
            }
            AceCamSosWidgetProvider.updateAllWidgets(applicationContext)

            // Fallback launch only if Trampoline did not already launch SosCountdownActivity
            if (!activityAlreadyLaunched && !SosStateHolder.isForegroundSosActivityVisible) {
                runCatching {
                    startActivity(
                        Intent(this@SosDispatchService, SosCountdownActivity::class.java).apply {
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                    Intent.FLAG_ACTIVITY_NO_ANIMATION
                            )
                        }
                    )
                }
            }

            // Pre-warm GPS silently during countdown so dispatch gets an accurate fix in 0ms;
            // automatically cancelled if user taps Cancel.
            val warmupJob = if (cfg.includeGps) {
                launch {
                    runCatchingCancellable {
                        locationProvider.fetchQuickLocation(timeoutMs = totalSeconds * 1_000L)
                    }
                }
            } else {
                null
            }

            for (sec in totalSeconds downTo 1) {
                if (!isActive) {
                    warmupJob?.cancel()
                    return@launch
                }
                SosStateHolder.update {
                    it.copy(isCountdownActive = true, countdownRemainingSec = sec)
                }
                updateNotificationIfForeground(
                    contentText = if (isArabicCurrent) {
                        "سيتم إرسال الاستغاثة خلال ${sec}ث — اضغط إلغاء للتراجع"
                    } else {
                        "Sending SOS in ${sec}s — tap Cancel to abort"
                    },
                    showCancel = true,
                    showStopAction = false,
                    isLiveMode = false
                )
                delay(1_000L)
            }

            warmupJob?.cancel()
            if (isActive) {
                isCountdownRunning = false
                isDispatchRunning = true
                executeSosDispatch(expectForegroundActivity = SosStateHolder.isForegroundSosActivityVisible)
            }
        }
    }

    private suspend fun executeSosDispatch(
        expectForegroundActivity: Boolean,
        autoRecordAlreadyHandled: Boolean = false
    ) {
        acquireWakeLock()

        val cfg = settingsRepository.sosConfigFlow.first()
        val isArabic = settingsRepository.isArabicSync()
        isArabicCurrent = isArabic
        val recipients = cfg.resolvedEmergencyPhones()

        // Validate phone & channels BEFORE burning the 60s cooldown
        if (recipients.isEmpty()) {
            SosTapGuard.clearArmedTaps(applicationContext)
            SosStateHolder.resetIdle(
                if (isArabic) "يرجى إضافة رقم الطوارئ في الإعدادات أولاً"
                else "Please set an emergency number in Settings first"
            )
            AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
            stopCleanly()
            return
        }

        if (!cfg.autoSmsEnabled && !cfg.whatsAppEnabled) {
            SosTapGuard.clearArmedTaps(applicationContext)
            SosStateHolder.resetIdle(
                if (isArabic) "يرجى تفعيل واتساب أو SMS من إعدادات الطوارئ أولاً"
                else "Enable WhatsApp or SMS in Emergency Settings first"
            )
            AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
            stopCleanly()
            return
        }

        val primaryPhone = recipients.first()

        // Validation succeeded — mark cooldown now
        val nowElapsed = SystemClock.elapsedRealtime()
        SosTapGuard.writeState(
            applicationContext,
            SosTapGuard.markDispatched(SosTapGuard.readState(applicationContext), nowElapsed)
        )

        val needsForegroundOverlay = cfg.whatsAppEnabled ||
            (!autoRecordAlreadyHandled && cfg.autoRecordOnSos)
        SosStateHolder.update {
            it.copy(
                isCountdownActive = false,
                countdownRemainingSec = 0,
                isDispatching = true,
                keepOverlayVisible = needsForegroundOverlay,
                lastStatusMessage = null
            )
        }
        AceCamSosWidgetProvider.updateAllWidgets(applicationContext)

        updateNotificationIfForeground(
            contentText = if (isArabic) "جاري تحديد الموقع وإرسال الاستغاثة..." else "Getting GPS & sending SOS...",
            showCancel = false,
            showStopAction = false,
            isLiveMode = false
        )

        // Wait briefly for SosCountdownActivity.onStart() when launched from Trampoline in immediate mode
        if (expectForegroundActivity && !SosStateHolder.isForegroundSosActivityVisible) {
            withTimeoutOrNull(300L) {
                SosStateHolder.isForegroundActivityVisibleFlow.first { it }
            }
        }

        // Optional local-only auto-recording at dispatch confirmation (NEVER sent in SOS messages).
        // Isolated from SOS dispatch so camera permission/hardware errors NEVER interrupt SMS/WhatsApp.
        var autoRecordDispatchedToFg = false
        if (!autoRecordAlreadyHandled) {
            val hasCameraPerm = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            val recState = RecordingStateHolder.state.value
            val recordDecision = EmergencyRecordingCoordinator.onSosDispatchConfirmed(
                autoRecordOnSos = cfg.autoRecordOnSos,
                isRecordingServiceAlive = RecordingService.isServiceAlive,
                isRecording = recState.isRecording,
                isStarting = recState.isStarting,
                hasCameraPermission = hasCameraPerm
            )
            if (recordDecision == SosAutoRecordDecision.START_LOCAL_RECORDING) {
                autoRecordDispatchedToFg = SosStateHolder.emitAutoRecordStart()
                if (!autoRecordDispatchedToFg) {
                    val launchedViaOverlay = if (Settings.canDrawOverlays(applicationContext)) {
                        runCatching {
                            startActivity(
                                Intent(applicationContext, WidgetTrampolineActivity::class.java).apply {
                                    action = WidgetTrampolineActivity.ACTION_START_ONLY
                                    addFlags(
                                        Intent.FLAG_ACTIVITY_NEW_TASK or
                                            Intent.FLAG_ACTIVITY_NO_ANIMATION
                                    )
                                }
                            )
                            true
                        }.getOrDefault(false)
                    } else {
                        false
                    }
                    if (!launchedViaOverlay) {
                        if (isShortServiceRestricted(activeFgsType, Build.VERSION.SDK_INT)) {
                            // Android 14+ officially forbids a shortService FGS from starting
                            // any other foreground service (including camera RecordingService).
                            RecordingStateHolder.update {
                                it.copy(
                                    lastMessage = if (isArabic) {
                                        "يتطلب التصوير التلقائي من الشاشة المقفولة إذن «الظهور فوق التطبيقات»."
                                    } else {
                                        "Auto-recording from a locked screen requires 'Display over other apps' permission."
                                    }
                                )
                            }
                        } else {
                            runCatching { RecordingService.start(applicationContext) }
                        }
                    }
                }
                if (cfg.whatsAppEnabled) {
                    delay(AUTO_RECORD_WHATSAPP_HANDOFF_MS)
                }
            }
        }

        // Dismiss SosCountdownActivity BEFORE Stage 1 GPS (10s) whenever WhatsApp is OFF,
        // preventing lockscreen Compose lag while keeping isDispatching = true in background.
        if (!cfg.whatsAppEnabled) {
            if (autoRecordDispatchedToFg) {
                delay(150L)
            }
            SosStateHolder.update { it.copy(keepOverlayVisible = false) }
        }

        // Stage 1: Fast yet accurate GPS (<= 10s, or 0–2s if countdown pre-warmed / sharp GNSS lock)
        val quickLocation = if (cfg.includeGps) {
            locationProvider.fetchQuickLocation(timeoutMs = STAGE1_GPS_TIMEOUT_MS)
        } else {
            QuickLocationResult(snapshot = null, isLocationDisabled = false)
        }

        val whatsappText = SosMessageBuilder.buildPrimaryMessage(
            customText = cfg.sosMessage,
            location = quickLocation.snapshot,
            isArabic = isArabic,
            locationOffHint = cfg.includeGps && quickLocation.isLocationDisabled
        )
        val smsMessages = buildList {
            add(
                SosMessageBuilder.buildSmsPrimaryMessage(
                    customText = cfg.sosMessage,
                    isArabic = isArabic,
                    locationOffHint = cfg.includeGps && quickLocation.isLocationDisabled
                )
            )
            val snap = quickLocation.snapshot
            if (snap != null) {
                add(
                    SosMessageBuilder.buildSmsLocationInstructionMessage(
                        location = snap,
                        isArabic = isArabic
                    )
                )
                if (cfg.smsIncludeMapLink) {
                    add(SosMessageBuilder.buildSmsMapLinkMessage(snap.latitude, snap.longitude))
                }
            }
        }

        // Optional WhatsApp (OFF by default — opens Primary contact only if user explicitly turned it ON)
        var launchedWhatsAppByFg = false
        if (cfg.whatsAppEnabled) {
            val waIntent = SosWhatsAppLauncher.buildTextIntent(
                context = applicationContext,
                rawPhone = primaryPhone,
                message = whatsappText,
                preferredVariant = cfg.whatsAppVariant
            )

            launchedWhatsAppByFg = SosStateHolder.emitWhatsAppLaunch(waIntent)
            if (!launchedWhatsAppByFg) {
                val directOk = runCatching { startActivity(waIntent); true }.getOrDefault(false)
                SosNotificationFactory.postWhatsAppTapNotification(
                    context = this,
                    notificationManager = notificationManager,
                    waIntent = waIntent,
                    isArabic = isArabic,
                    failedDirect = !directOk
                )
            }
        }

        // Brief handoff yield so foreground SosCountdownActivity processes WhatsApp before closing
        if (launchedWhatsAppByFg) {
            delay(150L)
        }

        // Clear both isDispatching and keepOverlayVisible so SosCountdownActivity never stalls
        SosStateHolder.update {
            it.copy(
                isDispatching = false,
                keepOverlayVisible = false
            )
        }

        // Priority #1: Automatic Background SMS to all configured contacts (Primary + optional Secondary)
        var smsSequence: SmsSequenceResult? = null
        if (cfg.autoSmsEnabled) {
            smsSequence = SosSmsSender.sendSosSmsToRecipients(
                context = applicationContext,
                rawPhones = recipients,
                messages = smsMessages
            )
        }
        val smsResult = smsSequence?.primaryResult
        val smsComplete = smsSequence?.isCompleteSuccess == true
        val smsPartial = smsSequence?.isPartialSuccess == true
        val smsTimedOutOnly = smsSequence != null && !smsSequence.anyConfirmedSent && smsSequence.timedOutCount > 0
        val initialSentElapsedMs = SystemClock.elapsedRealtime()

        val canRefineOrTrackSms = cfg.includeGps &&
            cfg.autoSmsEnabled &&
            SosSmsSender.hasSmsPermission(applicationContext) &&
            locationProvider.hasLocationPermission()

        // If we fell back to SHORT_SERVICE on Android 14–16 during cold background launch,
        // try upgrading to LOCATION FGS once if the foreground activity became visible.
        if (isShortServiceRestricted(activeFgsType, Build.VERSION.SDK_INT) &&
            locationProvider.hasLocationPermission()
        ) {
            tryUpgradeToLocationForeground(
                contentText = if (isArabic) "جاري متابعة الاستغاثة..." else "Continuing SOS...",
                showCancel = false,
                showStopAction = true,
                isLiveMode = cfg.sosLiveDuration != SosLiveDuration.OFF
            )
        }
        val shortServiceLimited = isShortServiceRestricted(activeFgsType, Build.VERSION.SDK_INT)

        val liveDuration = cfg.sosLiveDuration
        if (canRefineOrTrackSms && liveDuration != SosLiveDuration.OFF) {
            if (shortServiceLimited) {
                // Android enforces a ~3-minute hard cap on SHORT_SERVICE and blocks background GNSS;
                // never pretend a multi-hour SOS Live session is running.
                SosStateHolder.resetIdle(
                    if (isArabic) {
                        "تم إرسال الاستغاثة — يمنع أندرويد التتبع الحي الطويل من الشاشة المقفلة؛ افتح التطبيق لتشغيل SOS Live"
                    } else {
                        "SOS sent — Android restricts long SOS Live from a locked background; open the app to start live tracking"
                    }
                )
                AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
                stopCleanly()
                return
            }
            liveLoopRunner.runSosLiveLoop(
                recipients = recipients,
                duration = liveDuration,
                initialFix = quickLocation.snapshot,
                initialSentElapsedMs = initialSentElapsedMs,
                includeMapLink = cfg.smsIncludeMapLink,
                isArabic = isArabic
            )
            SosStateHolder.resetIdle(
                if (isArabic) "انتهى التحديث الحي للطوارئ (SOS Live)" else "SOS Live tracking finished"
            )
            AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
            stopCleanly()
            return
        }

        // Even when SOS Live is OFF: if initial fix was missing or not yet <= 20m GNSS/fused,
        // run a bounded 90s progressive refinement window (skip if restricted to SHORT_SERVICE).
        if (canRefineOrTrackSms && !shortServiceLimited &&
            (quickLocation.snapshot == null || !SosLocationEvaluator.isImmediatelyUsable(quickLocation.snapshot))
        ) {
            liveLoopRunner.runBoundedRefinementWindow(
                recipients = recipients,
                initialFix = quickLocation.snapshot,
                initialSentElapsedMs = initialSentElapsedMs,
                includeMapLink = cfg.smsIncludeMapLink,
                isArabic = isArabic
            )
        }

        val doneMsg = when {
            smsComplete && cfg.whatsAppEnabled && isArabic -> "تم إرسال رسالة الاستغاثة وفتح واتساب"
            smsComplete && cfg.whatsAppEnabled -> "SOS SMS sent & WhatsApp opened"
            smsComplete && recipients.size > 1 && isArabic -> "تم إرسال الاستغاثة (SMS) للرقمين بنجاح"
            smsComplete && recipients.size > 1 -> "Silent SOS SMS sent to both contacts"
            smsComplete && isArabic -> "تم إرسال رسالة الاستغاثة (SMS) بنجاح"
            smsComplete -> "Silent SOS SMS sent"
            smsPartial && isArabic ->
                "تم إرسال ${smsSequence!!.sentCount}/${smsSequence.expectedTotal} رسائل استغاثة — تعذّر إرسال الباقي"
            smsPartial ->
                "Partial SOS SMS sent (${smsSequence!!.sentCount}/${smsSequence.expectedTotal}) — check signal"
            smsTimedOutOnly && isArabic ->
                "تم تسليم رسالة الاستغاثة للشبكة بانتظار تأكيد المودم"
            smsTimedOutOnly ->
                "SOS SMS submitted — awaiting carrier confirmation"
            smsResult is SmsSendResult.NoDefaultSim && isArabic ->
                "فشل SMS: اختر شريحة SMS افتراضية من إعدادات الشرائح"
            smsResult is SmsSendResult.NoDefaultSim ->
                "SMS failed: set a default SMS SIM in phone settings"
            smsResult is SmsSendResult.NoService && isArabic ->
                "فشل SMS: لا توجد شبكة محمول حالياً"
            smsResult is SmsSendResult.NoService ->
                "SMS failed: no cellular service"
            smsResult is SmsSendResult.Failed && isArabic ->
                "فشل إرسال SMS (${smsResult.reason}) — تحقق من الرصيد والشريحة"
            smsResult is SmsSendResult.Failed ->
                "SMS failed (${smsResult.reason}) — check SIM & credit"
            cfg.whatsAppEnabled && isArabic -> "تم فتح واتساب برسالة الاستغاثة"
            cfg.whatsAppEnabled -> "WhatsApp opened with SOS message"
            isArabic -> "تعذّر إرسال الاستغاثة"
            else -> "Could not send SOS"
        }
        SosStateHolder.resetIdle(doneMsg)
        AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
        stopCleanly()
    }

    private fun promoteForeground(
        contentText: String,
        showCancel: Boolean,
        showStopAction: Boolean,
        isLiveMode: Boolean
    ) {
        val notification = SosNotificationFactory.buildServiceNotification(
            context = this,
            contentText = contentText,
            isArabic = isArabicCurrent,
            showCancel = showCancel,
            showStopAction = showStopAction,
            isLiveMode = isLiveMode
        )
        val candidates = resolveForegroundServiceTypeCandidates(
            hasLocationPermission = locationProvider.hasLocationPermission(),
            sdkInt = Build.VERSION.SDK_INT
        )
        var started = false
        var chosenType = 0
        for (serviceType in candidates) {
            val ok = runCatching {
                ServiceCompat.startForeground(
                    this,
                    SosNotificationFactory.NOTIFICATION_ID,
                    notification,
                    serviceType
                )
                true
            }.getOrDefault(false)
            if (ok) {
                started = true
                chosenType = serviceType
                break
            }
        }
        inForeground = started
        activeFgsType = if (started) chosenType else 0
    }

    private fun tryUpgradeToLocationForeground(
        contentText: String,
        showCancel: Boolean,
        showStopAction: Boolean,
        isLiveMode: Boolean
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val notification = SosNotificationFactory.buildServiceNotification(
            context = this,
            contentText = contentText,
            isArabic = isArabicCurrent,
            showCancel = showCancel,
            showStopAction = showStopAction,
            isLiveMode = isLiveMode
        )
        val ok = runCatching {
            ServiceCompat.startForeground(
                this,
                SosNotificationFactory.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
            true
        }.getOrDefault(false)
        if (ok) {
            inForeground = true
            activeFgsType = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        }
    }

    private fun updateNotificationIfForeground(
        contentText: String,
        showCancel: Boolean,
        showStopAction: Boolean,
        isLiveMode: Boolean
    ) {
        if (!inForeground) return
        notificationManager.notify(
            SosNotificationFactory.NOTIFICATION_ID,
            SosNotificationFactory.buildServiceNotification(
                context = this,
                contentText = contentText,
                isArabic = isArabicCurrent,
                showCancel = showCancel,
                showStopAction = showStopAction,
                isLiveMode = isLiveMode
            )
        )
    }

    private suspend fun sleepUntilNextLiveTick(
        sleepMs: Long,
        useDutyCycling: Boolean,
        duration: SosLiveDuration
    ) {
        if (!useDutyCycling || sleepMs < DUTY_CYCLE_MIN_SLEEP_MS) {
            delay(sleepMs)
            return
        }

        val wakeup = CompletableDeferred<Unit>()
        liveSleepWakeup = wakeup
        val scheduled = scheduleLiveWakeupAlarm(sleepMs)
        // Always release WakeLock during long idle sleep, even if alarm scheduling failed
        releaseWakeLock()
        if (!scheduled) {
            if (liveSleepWakeup === wakeup) liveSleepWakeup = null
            try {
                delay(sleepMs)
            } finally {
                if (isDispatchRunning && serviceScope.isActive) {
                    acquireWakeLock(ACTIVE_TICK_WAKELOCK_MS)
                }
            }
            return
        }

        try {
            withTimeoutOrNull(sleepMs + 30_000L) {
                wakeup.await()
            }
        } finally {
            cancelLiveWakeupAlarm()
            if (liveSleepWakeup === wakeup) {
                liveSleepWakeup = null
            }
            if (isDispatchRunning && serviceScope.isActive) {
                acquireWakeLock(ACTIVE_TICK_WAKELOCK_MS)
            }
        }
    }

    private fun scheduleLiveWakeupAlarm(delayMs: Long): Boolean {
        return runCatching {
            val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
            val triggerAt = SystemClock.elapsedRealtime() + delayMs
            am.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAt,
                buildLiveWakeupPendingIntent()
            )
            true
        }.getOrDefault(false)
    }

    private fun cancelLiveWakeupAlarm() {
        runCatching {
            val am = getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            am.cancel(buildLiveWakeupPendingIntent())
        }
    }

    private fun buildLiveWakeupPendingIntent(): PendingIntent {
        val intent = Intent(this, SosDispatchService::class.java).setAction(ACTION_LIVE_WAKEUP)
        return PendingIntent.getService(
            this,
            ALARM_LIVE_WAKEUP_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun acquireWakeLock(timeoutMs: Long = DEFAULT_WAKELOCK_MS) {
        val clampedMs = timeoutMs.coerceIn(DEFAULT_WAKELOCK_MS, MAX_WAKELOCK_MS)
        val existing = wakeLock
        if (existing != null && existing.isHeld) {
            runCatching { existing.acquire(clampedMs) }
            return
        }
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "AceCam::SosDispatchWakeLock"
        ).apply {
            setReferenceCounted(false)
            acquire(clampedMs)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) runCatching { it.release() }
        }
        wakeLock = null
    }

    private fun stopCleanly() {
        isCountdownRunning = false
        isDispatchRunning = false
        isServiceAlive = false
        cancelLiveWakeupAlarm()
        liveSleepWakeup?.cancel()
        liveSleepWakeup = null
        releaseWakeLock()
        if (inForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            inForeground = false
        }
        stopSelf()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        isCountdownRunning = false
        isDispatchRunning = false
        activeFgsType = 0
        activeJob?.cancel()
        activeJob = null
        SosStateHolder.resetIdle(
            if (isArabicCurrent) {
                "توقف التتبع الحي بسبب حد وقت النظام للخلفية"
            } else {
                "SOS Live stopped due to Android background time limit"
            }
        )
        AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
        stopCleanly()
    }

    override fun onDestroy() {
        isServiceAlive = false
        isCountdownRunning = false
        isDispatchRunning = false
        cancelLiveWakeupAlarm()
        liveSleepWakeup?.cancel()
        liveSleepWakeup = null
        activeJob?.cancel()
        activeJob = null
        releaseWakeLock()
        inForeground = false

        val current = SosStateHolder.state.value
        if (current.isCountdownActive || current.isDispatching || current.keepOverlayVisible || current.isLiveTrackingActive) {
            SosStateHolder.resetIdle()
            AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
        }

        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = SosNotificationFactory.CHANNEL_ID
        internal const val DEFAULT_WAKELOCK_MS = 10L * 60L * 1000L // 10 min for dispatch
        internal const val ACTIVE_TICK_WAKELOCK_MS = 10L * 60L * 1000L // Bounded per-tick WakeLock
        internal const val MAX_WAKELOCK_MS = (8L * 60L + 30L) * 60L * 1000L // 8h 30m safety cap

        internal fun isShortServiceRestricted(activeFgsType: Int, sdkInt: Int): Boolean {
            return sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                activeFgsType == ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
        }
        private const val ALARM_LIVE_WAKEUP_REQUEST_CODE = 4405
        internal const val STAGE1_GPS_TIMEOUT_MS = 10_000L
        internal const val AUTO_RECORD_WHATSAPP_HANDOFF_MS = 100L
        internal const val DUTY_CYCLE_MIN_INTERVAL_MINUTES = 10
        internal const val DUTY_CYCLE_MIN_SLEEP_MS = 60_000L

        internal fun resolveForegroundServiceTypeCandidates(
            hasLocationPermission: Boolean,
            sdkInt: Int
        ): List<Int> {
            return when {
                hasLocationPermission && sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                    listOf(
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
                    )
                hasLocationPermission && sdkInt >= Build.VERSION_CODES.Q ->
                    listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
                !hasLocationPermission && sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                    listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
                else -> listOf(0)
            }
        }

        internal fun shouldDutyCycleWakeLock(duration: SosLiveDuration): Boolean {
            return duration.intervalMinutes >= DUTY_CYCLE_MIN_INTERVAL_MINUTES
        }

        internal fun computeWakeLockTimeoutMs(duration: SosLiveDuration): Long {
            if (duration == SosLiveDuration.OFF) return DEFAULT_WAKELOCK_MS
            val neededMs = (duration.minutes + 10L) * 60L * 1000L
            return neededMs.coerceIn(DEFAULT_WAKELOCK_MS, MAX_WAKELOCK_MS)
        }

        internal fun formatLiveIntervalText(intervalMinutes: Int, isArabic: Boolean): String {
            return SosLiveLoopRunner.formatLiveIntervalText(intervalMinutes, isArabic)
        }

        const val ACTION_START_COUNTDOWN = "com.acecam.app.sos.START_COUNTDOWN"
        const val ACTION_CANCEL_COUNTDOWN = "com.acecam.app.sos.CANCEL_COUNTDOWN"
        const val ACTION_DISPATCH_NOW = "com.acecam.app.sos.DISPATCH_NOW"
        const val ACTION_STOP_LIVE = "com.acecam.app.sos.STOP_LIVE"
        const val ACTION_LIVE_WAKEUP = "com.acecam.app.sos.LIVE_WAKEUP"
        const val EXTRA_ACTIVITY_LAUNCHED = "com.acecam.app.sos.EXTRA_ACTIVITY_LAUNCHED"
        const val EXTRA_AUTO_RECORD_HANDLED = "com.acecam.app.sos.EXTRA_AUTO_RECORD_HANDLED"

        @Volatile
        var isServiceAlive: Boolean = false
            private set

        fun selfHealIfDead(context: Context): Boolean {
            val st = SosStateHolder.state.value
            val anyActive = st.isCountdownActive || st.isDispatching || st.keepOverlayVisible || st.isLiveTrackingActive
            if (!isServiceAlive && anyActive) {
                SosStateHolder.resetIdle()
                SosTapGuard.clearArmedTaps(context.applicationContext)
                AceCamSosWidgetProvider.updateAllWidgets(context.applicationContext)
                return true
            }
            return false
        }

        fun ensureNotificationChannel(context: Context) {
            SosNotificationFactory.ensureNotificationChannel(context)
        }

        fun startCountdown(context: Context, activityAlreadyLaunched: Boolean = false) {
            launchService(context, ACTION_START_COUNTDOWN, activityAlreadyLaunched)
        }

        fun dispatchNow(
            context: Context,
            activityAlreadyLaunched: Boolean = false,
            autoRecordAlreadyHandled: Boolean = false
        ) {
            launchService(
                context = context,
                action = ACTION_DISPATCH_NOW,
                activityAlreadyLaunched = activityAlreadyLaunched,
                autoRecordAlreadyHandled = autoRecordAlreadyHandled
            )
        }

        fun cancelCountdown(context: Context) {
            if (!isServiceAlive) {
                SosTapGuard.clearCooldown(context.applicationContext)
                SosStateHolder.resetIdle()
                AceCamSosWidgetProvider.updateAllWidgets(context.applicationContext)
                return
            }
            val intent = Intent(context, SosDispatchService::class.java).setAction(ACTION_CANCEL_COUNTDOWN)
            runCatching { context.startService(intent) }
        }

        fun stopLive(context: Context) {
            if (!isServiceAlive) {
                SosTapGuard.clearCooldown(context.applicationContext)
                SosStateHolder.resetIdle()
                AceCamSosWidgetProvider.updateAllWidgets(context.applicationContext)
                return
            }
            val intent = Intent(context, SosDispatchService::class.java).setAction(ACTION_STOP_LIVE)
            runCatching { context.startService(intent) }
        }

        private fun launchService(
            context: Context,
            action: String,
            activityAlreadyLaunched: Boolean,
            autoRecordAlreadyHandled: Boolean = false
        ) {
            val intent = Intent(context, SosDispatchService::class.java)
                .setAction(action)
                .putExtra(EXTRA_ACTIVITY_LAUNCHED, activityAlreadyLaunched)
                .putExtra(EXTRA_AUTO_RECORD_HANDLED, autoRecordAlreadyHandled)
            val startedFgs = runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrDefault(false)
            if (!startedFgs) {
                val startedPlain = runCatching {
                    context.startService(intent)
                    true
                }.getOrDefault(false)
                if (!startedPlain) {
                    SosStateHolder.resetIdle()
                    AceCamSosWidgetProvider.updateAllWidgets(context.applicationContext)
                }
            }
        }
    }
}
