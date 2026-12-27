package com.acecam.app.sos

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.acecam.app.AceCamApp
import com.acecam.app.MainActivity
import com.acecam.app.R
import com.acecam.app.data.SettingsRepository
import com.acecam.app.service.RecordingService
import com.acecam.app.service.RecordingStateHolder
import com.acecam.app.widget.AceCamSosWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Isolated service for SOS countdown, 2-stage accurate GPS, automatic SMS, BAL-safe text-only
 * WhatsApp launch, optional local-only auto-record coordination, and optional SOS Live SMS updates.
 *
 * SOS NEVER sends any video — messages are strictly fast text + Google Maps GPS link.
 * Completely independent from RecordingService (separate notification ID 1002 & service type)
 * so video recording is NEVER interrupted or risked.
 */
class SosDispatchService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var notificationManager: NotificationManager
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var locationProvider: SosLocationProvider

    private var wakeLock: PowerManager.WakeLock? = null
    private var activeJob: Job? = null
    private var inForeground: Boolean = false
    private var isArabicCurrent: Boolean = false
    private var isCountdownRunning: Boolean = false
    private var isDispatchRunning: Boolean = false

    override fun onCreate() {
        super.onCreate()
        isServiceAlive = true
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        settingsRepository = AceCamApp.settingsRepository(applicationContext)
        locationProvider = SosLocationProvider(applicationContext)
        isArabicCurrent = settingsRepository.isArabicSync()
        ensureNotificationChannel(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isArabicCurrent = settingsRepository.isArabicSync()
        when (intent?.action) {
            ACTION_CANCEL_COUNTDOWN -> {
                activeJob?.cancel()
                activeJob = null
                isCountdownRunning = false
                isDispatchRunning = false
                SosTapGuard.clearCooldown(applicationContext)
                SosStateHolder.resetIdle(
                    if (isArabicCurrent) "تم إلغاء الاستغاثة" else "SOS cancelled"
                )
                AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
                stopCleanly()
                return START_NOT_STICKY
            }

            ACTION_STOP_LIVE -> {
                activeJob?.cancel()
                activeJob = null
                isCountdownRunning = false
                isDispatchRunning = false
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
                activeJob?.cancel()
                activeJob = serviceScope.launch {
                    executeSosDispatch(expectForegroundActivity = expectForegroundActivity)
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
                    runCatching {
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

    private suspend fun executeSosDispatch(expectForegroundActivity: Boolean) {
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

        SosStateHolder.update {
            it.copy(
                isCountdownActive = false,
                countdownRemainingSec = 0,
                isDispatching = true,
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
                runCatching { RecordingService.start(applicationContext) }
            }
        }

        // Stage 1: Fast yet accurate GPS (<= 5s, or 0ms if countdown pre-warmed / fresh <= 20m cached)
        val quickLocation = if (cfg.includeGps) {
            locationProvider.fetchQuickLocation(timeoutMs = 5_000L)
        } else {
            QuickLocationResult(snapshot = null, isLocationDisabled = false, needsAccurateFollowUp = false)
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
                postWhatsAppTapNotification(waIntent, isArabic, !directOk)
            }
        }

        // Brief handoff yield so foreground SosCountdownActivity processes WhatsApp / auto-record before closing
        if (launchedWhatsAppByFg || autoRecordDispatchedToFg) {
            delay(150L)
        }

        // Clear isDispatching flag so SosCountdownActivity finishes promptly
        SosStateHolder.update { it.copy(isDispatching = false) }

        // Priority #1: Automatic Background SMS to all configured contacts (Primary + optional Secondary)
        var smsResult: SmsSendResult? = null
        if (cfg.autoSmsEnabled) {
            val dispatchRes = SosSmsSender.sendSosSmsToRecipients(
                context = applicationContext,
                rawPhones = recipients,
                messages = smsMessages
            )
            smsResult = dispatchRes.primaryResult
        }
        val smsSent = smsResult is SmsSendResult.Sent
        val initialSentElapsedMs = SystemClock.elapsedRealtime()

        val canRefineOrTrackSms = cfg.includeGps &&
            cfg.autoSmsEnabled &&
            SosSmsSender.hasSmsPermission(applicationContext) &&
            locationProvider.hasLocationPermission()

        val liveDuration = cfg.sosLiveDuration
        if (canRefineOrTrackSms && liveDuration != SosLiveDuration.OFF) {
            // Active SOS Live session: continuously refines GPS accuracy between scheduled updates
            // until pinpoint lock is reached, and sends periodic updates until duration ends or Stop.
            runSosLiveLoop(
                recipients = recipients,
                duration = liveDuration,
                initialFix = quickLocation.snapshot,
                initialSentElapsedMs = initialSentElapsedMs,
                includeMapLink = cfg.smsIncludeMapLink,
                isArabic = isArabic
            )
            return
        }

        // Even when SOS Live is OFF: if initial fix was missing or not yet <= 20m accurate,
        // run a bounded 90s progressive refinement window (immediately cancellable via Stop).
        if (canRefineOrTrackSms &&
            (quickLocation.snapshot == null || !SosLocationEvaluator.isImmediatelyUsable(quickLocation.snapshot))
        ) {
            runBoundedRefinementWindow(
                recipients = recipients,
                initialFix = quickLocation.snapshot,
                initialSentElapsedMs = initialSentElapsedMs,
                includeMapLink = cfg.smsIncludeMapLink,
                isArabic = isArabic
            )
        }

        val doneMsg = when {
            smsSent && cfg.whatsAppEnabled && isArabic -> "تم إرسال رسالة الاستغاثة وفتح واتساب"
            smsSent && cfg.whatsAppEnabled -> "SOS SMS sent & WhatsApp opened"
            smsSent && recipients.size > 1 && isArabic -> "تم إرسال الاستغاثة (SMS) للرقمين بنجاح"
            smsSent && recipients.size > 1 -> "Silent SOS SMS sent to both contacts"
            smsSent && isArabic -> "تم إرسال رسالة الاستغاثة (SMS) بنجاح"
            smsSent -> "Silent SOS SMS sent"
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

    private fun postWhatsAppTapNotification(waIntent: Intent, isArabic: Boolean, failedDirect: Boolean) {
        val pi = PendingIntent.getActivity(
            this,
            19,
            waIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (isArabic) "اضغط لفتح واتساب وإرسال الاستغاثة" else "Tap to Open WhatsApp & Send SOS"
        val body = if (isArabic) {
            if (failedDirect) "اضغط هنا لإرسال رسالة الاستغاثة جاهزة عبر واتساب"
            else "رسالة الاستغاثة جاهزة على واتساب عند فتح الشاشة"
        } else {
            if (failedDirect) "Tap here to send your pre-filled SOS on WhatsApp"
            else "Your SOS message is ready on WhatsApp when you unlock"
        }
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_record)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { notificationManager.notify(NOTIFICATION_ID_WA_FALLBACK, notif) }
    }

    /**
     * When SOS Live is OFF but the initial fix was missing or coarse (>20m), keeps improving GPS
     * for up to 90s (with a visible Stop button) and exits early once pinpoint accuracy is sent.
     */
    private suspend fun runBoundedRefinementWindow(
        recipients: List<String>,
        initialFix: SosLocationSnapshot?,
        initialSentElapsedMs: Long,
        includeMapLink: Boolean,
        isArabic: Boolean
    ) {
        var lastSentFix = initialFix
        var lastSentElapsedMs = initialSentElapsedMs
        var refinementsSent = 0

        SosStateHolder.update {
            it.copy(
                isCountdownActive = false,
                isDispatching = false,
                isLiveTrackingActive = true,
                liveUpdatesSent = 0,
                liveEndsAtMs = System.currentTimeMillis() + STANDALONE_REFINEMENT_MS
            )
        }
        AceCamSosWidgetProvider.updateAllWidgets(applicationContext)

        updateNotificationIfForeground(
            contentText = if (isArabic) {
                "جاري تحسين دقة الموقع تلقائياً — اضغط إيقاف للإنهاء"
            } else {
                "Refining exact GPS location — tap Stop to end"
            },
            showCancel = false,
            showStopAction = true,
            isLiveMode = false
        )

        withTimeoutOrNull(STANDALONE_REFINEMENT_MS) {
            locationProvider.streamLocationUpdates(minTimeMs = 2_000L)
                .transformWhile { candidate ->
                    emit(candidate)
                    lastSentFix?.let { !SosLocationEvaluator.isPinpoint(it) } ?: true
                }
                .collect { candidate ->
                    val nowElapsed = SystemClock.elapsedRealtime()
                    if (SosLocationEvaluator.shouldSendProgressiveImprovement(
                            lastSent = lastSentFix,
                            candidate = candidate,
                            nowElapsedMs = nowElapsed,
                            lastSentElapsedMs = lastSentElapsedMs,
                            refinementsSentInWindow = refinementsSent
                        )
                    ) {
                        val followUpMessages = buildList {
                            add(
                                SosMessageBuilder.buildSmsFollowUpGpsMessage(
                                    latitude = candidate.latitude,
                                    longitude = candidate.longitude,
                                    isArabic = isArabic
                                )
                            )
                            if (includeMapLink) {
                                add(SosMessageBuilder.buildSmsMapLinkMessage(candidate.latitude, candidate.longitude))
                            }
                        }
                        SosSmsSender.sendSosSmsToRecipients(
                            context = applicationContext,
                            rawPhones = recipients,
                            messages = followUpMessages
                        )
                        lastSentFix = candidate
                        lastSentElapsedMs = SystemClock.elapsedRealtime()
                        refinementsSent += 1
                        SosStateHolder.update { it.copy(liveUpdatesSent = refinementsSent) }
                    }
                }
        }
    }

    private suspend fun runSosLiveLoop(
        recipients: List<String>,
        duration: SosLiveDuration,
        initialFix: SosLocationSnapshot?,
        initialSentElapsedMs: Long,
        includeMapLink: Boolean,
        isArabic: Boolean
    ) {
        acquireWakeLock(computeWakeLockTimeoutMs(duration))

        val intervalMs = duration.intervalMinutes * 60_000L
        val endsAtMs = System.currentTimeMillis() + (duration.minutes * 60_000L)
        var updatesSent = 0
        var lastSentFix = initialFix
        var lastSentElapsedMs = initialSentElapsedMs

        SosStateHolder.update {
            it.copy(
                isCountdownActive = false,
                isDispatching = false,
                isLiveTrackingActive = true,
                liveUpdatesSent = 0,
                liveEndsAtMs = endsAtMs
            )
        }
        AceCamSosWidgetProvider.updateAllWidgets(applicationContext)

        val intervalText = formatLiveIntervalText(duration.intervalMinutes, isArabic)
        updateNotificationIfForeground(
            contentText = if (isArabic) {
                "SOS Live نشط ($intervalText) — اضغط إيقاف للإنهاء"
            } else {
                "SOS Live active ($intervalText) — tap Stop to end"
            },
            showCancel = false,
            showStopAction = true,
            isLiveMode = true
        )

        while (serviceScope.isActive && System.currentTimeMillis() < endsAtMs) {
            val nextTickTargetMs = (System.currentTimeMillis() + intervalMs).coerceAtMost(endsAtMs)
            // With 2 contacts, allow up to 2 progressive refinements per window (instead of 3)
            // so total SMS stays safely below Android's 30 SMS / 30 min system rate limit.
            var refinementsInWindow = if (recipients.size > 1) 1 else 0

            // Between scheduled ticks: if we don't yet have a pinpoint (<=12m) fix, continuously
            // refine GPS for up to 2 minutes (or until pinpoint lock is sent), then let GPS sleep.
            val needsProgressiveRefinement = lastSentFix == null || !SosLocationEvaluator.isPinpoint(lastSentFix)
            val windowRemainingMs = (nextTickTargetMs - System.currentTimeMillis()).coerceAtLeast(0L)
            if (needsProgressiveRefinement && windowRemainingMs > 10_000L) {
                val refineBudgetMs = minOf(windowRemainingMs - 5_000L, LIVE_REFINEMENT_WINDOW_MS)
                withTimeoutOrNull(refineBudgetMs) {
                    locationProvider.streamLocationUpdates(minTimeMs = 2_500L)
                        .transformWhile { candidate ->
                            emit(candidate)
                            serviceScope.isActive &&
                                (lastSentFix?.let { !SosLocationEvaluator.isPinpoint(it) } ?: true)
                        }
                        .collect { candidate ->
                            val nowElapsed = SystemClock.elapsedRealtime()
                            if (SosLocationEvaluator.shouldSendProgressiveImprovement(
                                    lastSent = lastSentFix,
                                    candidate = candidate,
                                    nowElapsedMs = nowElapsed,
                                    lastSentElapsedMs = lastSentElapsedMs,
                                    refinementsSentInWindow = refinementsInWindow
                                )
                            ) {
                                updatesSent += 1
                                refinementsInWindow += 1
                                val refinedMessages = buildList {
                                    add(
                                        SosMessageBuilder.buildSmsFollowUpGpsMessage(
                                            latitude = candidate.latitude,
                                            longitude = candidate.longitude,
                                            isArabic = isArabic
                                        )
                                    )
                                    if (includeMapLink) {
                                        add(
                                            SosMessageBuilder.buildSmsMapLinkMessage(
                                                candidate.latitude,
                                                candidate.longitude
                                            )
                                        )
                                    }
                                }
                                SosSmsSender.sendSosSmsToRecipients(
                                    context = applicationContext,
                                    rawPhones = recipients,
                                    messages = refinedMessages
                                )
                                lastSentFix = candidate
                                lastSentElapsedMs = SystemClock.elapsedRealtime()
                                SosStateHolder.update { it.copy(liveUpdatesSent = updatesSent) }
                                updateNotificationIfForeground(
                                    contentText = if (isArabic) {
                                        "SOS Live نشط • تم إرسال $updatesSent تحديثات موقع"
                                    } else {
                                        "SOS Live active • $updatesSent location updates sent"
                                    },
                                    showCancel = false,
                                    showStopAction = true,
                                    isLiveMode = true
                                )
                            }
                        }
                }
            }

            val sleepMs = (nextTickTargetMs - System.currentTimeMillis()).coerceAtLeast(0L)
            if (sleepMs > 0L) {
                delay(sleepMs)
            }
            if (!serviceScope.isActive || System.currentTimeMillis() > endsAtMs + 5_000L) break

            // Scheduled SOS Live tick: grab fresh accurate GPS (targeting <=20m, max 15s)
            val fix = locationProvider.fetchQuickLocation(timeoutMs = 15_000L).snapshot
                ?: locationProvider.getBestAvailableOrCached()
            if (fix != null) {
                updatesSent += 1
                val liveMessages = buildList {
                    add(
                        SosMessageBuilder.buildSmsLiveUpdateMessage(
                            latitude = fix.latitude,
                            longitude = fix.longitude,
                            updateNumber = updatesSent,
                            isArabic = isArabic
                        )
                    )
                    if (includeMapLink) {
                        add(SosMessageBuilder.buildSmsMapLinkMessage(fix.latitude, fix.longitude))
                    }
                }
                SosSmsSender.sendSosSmsToRecipients(
                    context = applicationContext,
                    rawPhones = recipients,
                    messages = liveMessages
                )
                lastSentFix = fix
                lastSentElapsedMs = SystemClock.elapsedRealtime()
                SosStateHolder.update { it.copy(liveUpdatesSent = updatesSent) }
                updateNotificationIfForeground(
                    contentText = if (isArabic) {
                        "SOS Live نشط • تم إرسال $updatesSent تحديثات موقع"
                    } else {
                        "SOS Live active • $updatesSent location updates sent"
                    },
                    showCancel = false,
                    showStopAction = true,
                    isLiveMode = true
                )
            }
        }

        SosStateHolder.resetIdle(
            if (isArabic) "انتهى التحديث الحي للطوارئ (SOS Live)" else "SOS Live tracking finished"
        )
        AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
        stopCleanly()
    }

    private fun promoteForeground(
        contentText: String,
        showCancel: Boolean,
        showStopAction: Boolean,
        isLiveMode: Boolean
    ) {
        val hasLocPerm = locationProvider.hasLocationPermission()
        val serviceType = when {
            hasLocPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            !hasLocPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
            else -> 0
        }
        val started = runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(contentText, showCancel, showStopAction, isLiveMode),
                serviceType
            )
            true
        }.getOrDefault(false)
        inForeground = started
    }

    private fun updateNotificationIfForeground(
        contentText: String,
        showCancel: Boolean,
        showStopAction: Boolean,
        isLiveMode: Boolean
    ) {
        if (!inForeground) return
        notificationManager.notify(
            NOTIFICATION_ID,
            buildNotification(contentText, showCancel, showStopAction, isLiveMode)
        )
    }

    private fun buildNotification(
        contentText: String,
        showCancel: Boolean,
        showStopAction: Boolean,
        isLiveMode: Boolean
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (isArabicCurrent) "طوارئ AceCam" else "AceCam SOS"
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_record)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent)

        if (showCancel) {
            val cancelPi = PendingIntent.getService(
                this,
                11,
                Intent(this, SosDispatchService::class.java).setAction(ACTION_CANCEL_COUNTDOWN),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, if (isArabicCurrent) "إلغاء" else "Cancel", cancelPi)
        }
        if (showStopAction) {
            val stopPi = PendingIntent.getService(
                this,
                12,
                Intent(this, SosDispatchService::class.java).setAction(ACTION_STOP_LIVE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val stopLabel = when {
                isLiveMode && isArabicCurrent -> "إيقاف SOS Live"
                isLiveMode -> "Stop SOS Live"
                isArabicCurrent -> "إيقاف"
                else -> "Stop"
            }
            builder.addAction(0, stopLabel, stopPi)
        }

        return builder.build()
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
        releaseWakeLock()
        if (inForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            inForeground = false
        }
        stopSelf()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        activeJob?.cancel()
        activeJob = null
        SosStateHolder.resetIdle()
        AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
        stopCleanly()
    }

    override fun onDestroy() {
        isServiceAlive = false
        isCountdownRunning = false
        isDispatchRunning = false
        activeJob?.cancel()
        activeJob = null
        releaseWakeLock()
        inForeground = false

        val current = SosStateHolder.state.value
        if (current.isCountdownActive || current.isDispatching || current.isLiveTrackingActive) {
            SosStateHolder.resetIdle()
            AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
        }

        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "acecam_sos_channel"
        private const val NOTIFICATION_ID = 1002
        private const val NOTIFICATION_ID_WA_FALLBACK = 1004
        internal const val DEFAULT_WAKELOCK_MS = 10L * 60L * 1000L // 10 min for dispatch
        internal const val MAX_WAKELOCK_MS = (8L * 60L + 30L) * 60L * 1000L // 8h 30m safety cap
        private const val STANDALONE_REFINEMENT_MS = 90_000L // 90s refinement cap when SOS Live is OFF
        private const val LIVE_REFINEMENT_WINDOW_MS = 120_000L // 2m refinement cap per SOS Live interval

        internal fun computeWakeLockTimeoutMs(duration: SosLiveDuration): Long {
            if (duration == SosLiveDuration.OFF) return DEFAULT_WAKELOCK_MS
            val neededMs = (duration.minutes + 10L) * 60L * 1000L
            return neededMs.coerceIn(DEFAULT_WAKELOCK_MS, MAX_WAKELOCK_MS)
        }

        internal fun formatLiveIntervalText(intervalMinutes: Int, isArabic: Boolean): String {
            if (intervalMinutes >= 60 && intervalMinutes % 60 == 0) {
                val hours = intervalMinutes / 60
                return if (isArabic) {
                    if (hours == 1) "كل ساعة" else "كل ${hours} ساعات"
                } else {
                    "every ${hours}h"
                }
            }
            return if (isArabic) "كل $intervalMinutes د" else "every ${intervalMinutes}m"
        }

        const val ACTION_START_COUNTDOWN = "com.acecam.app.sos.START_COUNTDOWN"
        const val ACTION_CANCEL_COUNTDOWN = "com.acecam.app.sos.CANCEL_COUNTDOWN"
        const val ACTION_DISPATCH_NOW = "com.acecam.app.sos.DISPATCH_NOW"
        const val ACTION_STOP_LIVE = "com.acecam.app.sos.STOP_LIVE"
        const val EXTRA_ACTIVITY_LAUNCHED = "com.acecam.app.sos.EXTRA_ACTIVITY_LAUNCHED"

        @Volatile
        var isServiceAlive: Boolean = false
            private set

        fun selfHealIfDead(context: Context): Boolean {
            val st = SosStateHolder.state.value
            val anyActive = st.isCountdownActive || st.isDispatching || st.isLiveTrackingActive
            if (!isServiceAlive && anyActive) {
                SosStateHolder.resetIdle()
                SosTapGuard.clearArmedTaps(context.applicationContext)
                AceCamSosWidgetProvider.updateAllWidgets(context.applicationContext)
                return true
            }
            return false
        }

        fun ensureNotificationChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Emergency SOS",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Active SOS countdown, GPS refinement, and SOS Live updates"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }

        fun startCountdown(context: Context, activityAlreadyLaunched: Boolean = false) {
            launchService(context, ACTION_START_COUNTDOWN, activityAlreadyLaunched)
        }

        fun dispatchNow(context: Context, activityAlreadyLaunched: Boolean = false) {
            launchService(context, ACTION_DISPATCH_NOW, activityAlreadyLaunched)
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
            activityAlreadyLaunched: Boolean
        ) {
            val intent = Intent(context, SosDispatchService::class.java)
                .setAction(action)
                .putExtra(EXTRA_ACTIVITY_LAUNCHED, activityAlreadyLaunched)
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
