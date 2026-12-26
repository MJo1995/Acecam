package com.acecam.app.service

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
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
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.acecam.app.AceCamApp
import com.acecam.app.BuildConfig
import com.acecam.app.MainActivity
import com.acecam.app.R
import com.acecam.app.battery.BatteryAlertMonitor
import com.acecam.app.camera.CameraCapabilitiesHelper
import com.acecam.app.camera.CameraLens
import com.acecam.app.camera.HeadlessCameraRecorder
import com.acecam.app.data.SettingsRepository
import com.acecam.app.storage.PrivateStorageManager
import com.acecam.app.widget.AceCamTileService
import com.acecam.app.widget.AceCamWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class RecordingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var notificationManager: NotificationManager
    private lateinit var storageManager: PrivateStorageManager
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var capabilitiesHelper: CameraCapabilitiesHelper

    private var wakeLock: PowerManager.WakeLock? = null
    private var recorder: HeadlessCameraRecorder? = null
    private var tickerJob: Job? = null
    private var startupWatchdogJob: Job? = null
    private var activeStopJob: Job? = null
    private var sessionGeneration: Long = 0L
    private var sessionPrefix: String = ""
    private var isArabicCurrent: Boolean = false

    override fun onCreate() {
        super.onCreate()
        isServiceAlive = true
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        storageManager = AceCamApp.storageManager(applicationContext)
        settingsRepository = AceCamApp.settingsRepository(applicationContext)
        capabilitiesHelper = CameraCapabilitiesHelper(applicationContext)
        isArabicCurrent = settingsRepository.isArabicSync()
        ensureNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        val state = RecordingStateHolder.state.value
        debugLog("Task removed from recents while recording=${state.isRecording}, starting=${state.isStarting}")
        if (state.isRecording || state.isStarting || recorder != null) {
            isArabicCurrent = settingsRepository.isArabicSync()
            // Reset widget & tile synchronously FIRST so they never stay stuck even if OS SIGKILLs next
            startupWatchdogJob?.cancel()
            startupWatchdogJob = null
            tickerJob?.cancel()
            tickerJob = null
            isServiceAlive = false
            RecordingStateHolder.resetIdle(
                if (isArabicCurrent) "تم حفظ التسجيل" else "Recording saved"
            )
            refreshExternalSurfaces()

            // Finalize MP4 moov atom synchronously before the OS terminates the swiped task
            val activeRecorder = recorder
            recorder = null
            runCatching { activeRecorder?.stopAndRelease() }
            releaseWakeLock()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isArabicCurrent = settingsRepository.isArabicSync()
        when (intent?.action) {
            ACTION_STOP -> {
                stopRecordingCleanly(
                    message = if (isArabicCurrent) "تم حفظ التسجيل" else "Recording saved"
                )
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_FLASH -> {
                toggleTorchLive()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                if (RecordingStateHolder.state.value.isRecording ||
                    RecordingStateHolder.state.value.isStarting
                ) {
                    return START_NOT_STICKY
                }
                startRecordingFlow()
                return START_NOT_STICKY
            }
            else -> {
                if (!RecordingStateHolder.state.value.isRecording) {
                    stopSelf()
                }
                return START_NOT_STICKY
            }
        }
    }

    private fun startRecordingFlow() {
        sessionGeneration += 1L
        val currentGen = sessionGeneration
        isServiceAlive = true
        isArabicCurrent = settingsRepository.isArabicSync()

        val hasCameraPerm = ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasCameraPerm) {
            isServiceAlive = false
            RecordingStateHolder.resetIdle(
                if (isArabicCurrent) "إذن الكاميرا مطلوب" else "Camera permission is required"
            )
            refreshExternalSurfaces()
            stopSelf()
            return
        }

        val hasAudioPerm = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val wantsAudio = settingsRepository.isAudioEnabledSync()

        // Promote to foreground IMMEDIATELY to satisfy Android 14–16 foreground service timeout.
        // Only declare FOREGROUND_SERVICE_TYPE_MICROPHONE when audio is both enabled and permitted.
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            if (hasAudioPerm && wantsAudio) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            type
        } else {
            0
        }

        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(
                    contentText = if (isArabicCurrent) "جاري تشغيل الكاميرا..." else "Starting camera...",
                    showFlashAction = false,
                    torchOn = false
                ),
                serviceType
            )
        } catch (e: Exception) {
            debugLog("startForeground rejected by OS: ${e.javaClass.simpleName}")
            isServiceAlive = false
            RecordingStateHolder.resetIdle(
                if (isArabicCurrent) "تعذّر تشغيل الكاميرا في الخلفية. افتح AceCam للبدء."
                else "Could not start background camera. Open AceCam to start."
            )
            refreshExternalSurfaces()
            stopSelf()
            return
        }

        RecordingStateHolder.update { it.copy(isStarting = true, lastMessage = null) }

        // Watchdog guarantees isStarting can never stay stuck if camera HAL hangs
        startupWatchdogJob?.cancel()
        startupWatchdogJob = serviceScope.launch {
            delay(STARTUP_WATCHDOG_MS)
            if (RecordingStateHolder.state.value.isStarting && !RecordingStateHolder.state.value.isRecording) {
                stopRecordingCleanly(
                    if (isArabicCurrent) "انتهت مهلة تشغيل الكاميرا. حاول مرة أخرى."
                    else "Camera timed out while starting. Please try again."
                )
            }
        }

        serviceScope.launch {
            // Wait for any in-flight async stop/release from a rapid double-tap before opening camera
            activeStopJob?.join()
            if (currentGen != sessionGeneration) return@launch

            val savedConfig = settingsRepository.configFlow.first()
            val effectiveConfig = savedConfig.copy(
                recordAudio = savedConfig.recordAudio && hasAudioPerm && wantsAudio
            )

            // Guard against low free storage before opening camera
            if (!storageManager.hasEnoughStorage()) {
                stopRecordingCleanly(
                    if (isArabicCurrent) "المساحة المتاحة غير كافية (يلزم 500 ميجابايت على الأقل)."
                    else "Not enough free storage (need at least 500 MB)."
                )
                return@launch
            }

            val profile = capabilitiesHelper.resolveProfile(effectiveConfig)
            if (profile == null) {
                stopRecordingCleanly(
                    if (isArabicCurrent) "الكاميرا المحددة غير متاحة."
                    else "Selected camera is unavailable."
                )
                return@launch
            }

            acquireWakeLock()

            sessionPrefix = storageManager.createSessionPrefix(effectiveConfig.lens)
            val firstFile = storageManager.createSegmentFile(sessionPrefix, 1)

            // Publish activeFilePath immediately upon allocation so Library never inspects an open file
            RecordingStateHolder.update { it.copy(activeFilePath = firstFile.absolutePath) }

            val lensLabel = if (isArabicCurrent) {
                if (profile.lens == CameraLens.FRONT) "أمامية" else "خلفية"
            } else {
                profile.lens.label
            }
            val qualitySummary = "$lensLabel • ${profile.height}p ${profile.fps}fps"
            val initialTorch = effectiveConfig.torchEnabled && profile.hasFlash

            val headless = HeadlessCameraRecorder(
                context = applicationContext,
                onSegmentStarted = { newFile, segIndex ->
                    RecordingStateHolder.update {
                        it.copy(
                            segmentIndex = segIndex,
                            activeFilePath = newFile.absolutePath
                        )
                    }
                },
                onError = { errorMsg ->
                    serviceScope.launch {
                        stopRecordingCleanly(message = errorMsg)
                    }
                }
            )
            recorder = headless

            headless.start(
                config = effectiveConfig,
                profile = profile,
                initialFile = firstFile,
                createNextSegmentFile = { segIndex ->
                    storageManager.createSegmentFile(sessionPrefix, segIndex)
                },
                onStarted = {
                    serviceScope.launch {
                        startupWatchdogJob?.cancel()
                        startupWatchdogJob = null
                        RecordingStateHolder.update {
                            it.copy(
                                isRecording = true,
                                isStarting = false,
                                elapsedSeconds = 0L,
                                currentFileBytes = 0L,
                                segmentIndex = 1,
                                activeLens = profile.lens,
                                activeQualitySummary = qualitySummary,
                                isTorchOn = initialTorch,
                                isTorchAvailable = profile.hasFlash,
                                isAudioEnabled = effectiveConfig.recordAudio,
                                activeFilePath = firstFile.absolutePath,
                                lastMessage = null
                            )
                        }
                        refreshExternalSurfaces()
                        startTicker()
                    }
                }
            )
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            var seconds = 0L
            while (isActive) {
                isArabicCurrent = settingsRepository.isArabicSync()
                val fileSize = recorder?.currentOutputFile?.length() ?: 0L
                val state = RecordingStateHolder.state.value
                RecordingStateHolder.update {
                    it.copy(
                        elapsedSeconds = seconds,
                        currentFileBytes = fileSize
                    )
                }

                val partSuffix = if (state.segmentIndex > 1) {
                    if (isArabicCurrent) " • جزء ${state.segmentIndex}" else " • Part ${state.segmentIndex}"
                } else {
                    ""
                }
                val text = "${state.activeQualitySummary} • ${formatElapsed(seconds)}$partSuffix"
                notificationManager.notify(
                    NOTIFICATION_ID,
                    buildNotification(
                        contentText = text,
                        showFlashAction = state.isTorchAvailable,
                        torchOn = state.isTorchOn
                    )
                )

                // Check free storage every 5 seconds to finalize cleanly before disk fills up
                if (seconds > 0L && seconds % 5L == 0L && !storageManager.hasEnoughStorage()) {
                    stopRecordingCleanly(
                        if (isArabicCurrent) "تم الإيقاف تلقائياً: انخفاض مساحة التخزين."
                        else "Stopped automatically: low storage space."
                    )
                    return@launch
                }

                // Lightweight non-blocking low-battery alert check every 60 seconds during recording
                if (seconds > 0L && seconds % 60L == 0L) {
                    serviceScope.launch(Dispatchers.IO) {
                        runCatching {
                            BatteryAlertMonitor.checkAndAlert(applicationContext)
                        }
                    }
                }

                delay(1000L)
                seconds += 1L
            }
        }
    }

    private fun toggleTorchLive() {
        val current = RecordingStateHolder.state.value
        if (!current.isRecording || !current.isTorchAvailable) return
        val desired = !current.isTorchOn
        val ok = recorder?.setTorchEnabled(desired) == true
        if (ok) {
            isArabicCurrent = settingsRepository.isArabicSync()
            RecordingStateHolder.update { it.copy(isTorchOn = desired) }
            val text = "${current.activeQualitySummary} • ${formatElapsed(current.elapsedSeconds)}"
            notificationManager.notify(
                NOTIFICATION_ID,
                buildNotification(
                    contentText = text,
                    showFlashAction = true,
                    torchOn = desired
                )
            )
        }
    }

    private fun stopRecordingCleanly(message: String? = null) {
        startupWatchdogJob?.cancel()
        startupWatchdogJob = null
        tickerJob?.cancel()
        tickerJob = null

        val activeRecorder = recorder
        recorder = null
        val gen = sessionGeneration

        isServiceAlive = false
        RecordingStateHolder.resetIdle(message)
        refreshExternalSurfaces()

        if (activeRecorder == null) {
            releaseWakeLock()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        // Keep ForegroundService + WakeLock alive while MediaRecorder flushes MP4 moov atom off Main Thread.
        // NonCancellable protects the MP4 moov flush even if onDestroy() runs before IO finishes.
        activeStopJob = serviceScope.launch {
            try {
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { activeRecorder.stopAndRelease() }
                }
            } finally {
                if (gen == sessionGeneration) {
                    releaseWakeLock()
                    ServiceCompat.stopForeground(this@RecordingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "AceCam::RecordingWakeLock"
        ).apply {
            setReferenceCounted(false)
            acquire(MAX_WAKELOCK_MS)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) {
                runCatching { it.release() }
            }
        }
        wakeLock = null
    }

    private fun refreshExternalSurfaces() {
        AceCamWidgetProvider.updateAllWidgets(applicationContext)
        AceCamTileService.requestTileSync(applicationContext)
    }

    private fun ensureNotificationChannel() {
        ensureNotificationChannel(this)
    }

    private fun buildNotification(
        contentText: String,
        showFlashAction: Boolean,
        torchOn: Boolean
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, RecordingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (isArabicCurrent) "تسجيل AceCam" else "AceCam Recording"
        val stopLabel = if (isArabicCurrent) "إيقاف" else "Stop"
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_record)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent)
            .addAction(0, stopLabel, stopPendingIntent)

        if (showFlashAction) {
            val flashPendingIntent = PendingIntent.getService(
                this,
                2,
                Intent(this, RecordingService::class.java).setAction(ACTION_TOGGLE_FLASH),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val flashLabel = when {
                torchOn && isArabicCurrent -> "إيقاف الفلاش"
                torchOn -> "Flash Off"
                isArabicCurrent -> "تشغيل الفلاش"
                else -> "Flash On"
            }
            builder.addAction(0, flashLabel, flashPendingIntent)
        }

        return builder.build()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        debugLog("Foreground service timeout signaled (type=$fgsType); finalizing recording")
        isArabicCurrent = settingsRepository.isArabicSync()
        stopRecordingCleanly(
            message = if (isArabicCurrent) "أوقف النظام التسجيل بعد انتهاء المهلة — تم حفظ الملف."
            else "Recording stopped by system timeout — file saved."
        )
    }

    override fun onDestroy() {
        startupWatchdogJob?.cancel()
        startupWatchdogJob = null
        tickerJob?.cancel()
        tickerJob = null
        val activeRecorder = recorder
        recorder = null
        if (activeRecorder != null) {
            runCatching { activeRecorder.stopAndRelease() }
        }
        // If an async stopAndRelease() is flushing MP4 moov atom via NonCancellable, let its
        // finally block release the wakeLock once flush finishes instead of cutting it early.
        if (activeStopJob?.isActive != true) {
            releaseWakeLock()
        }
        isServiceAlive = false

        // Ensure UI, 1x1 widget, and QS tile never remain stuck in "Recording" state
        // if the user stops the service via Android's Active Apps drawer or ColorOS kills it.
        val current = RecordingStateHolder.state.value
        if (current.isRecording || current.isStarting) {
            RecordingStateHolder.resetIdle(
                if (isArabicCurrent) "توقف التسجيل." else "Recording stopped."
            )
            refreshExternalSurfaces()
        }

        serviceScope.cancel()
        super.onDestroy()
    }

    private fun debugLog(message: String) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, message)
        }
    }

    companion object {
        private const val TAG = "RecordingService"
        const val CHANNEL_ID = "acecam_recording_channel"
        private const val NOTIFICATION_ID = 1001
        private const val MAX_WAKELOCK_MS = 12L * 60L * 60L * 1000L // 12h safety cap
        private const val STARTUP_WATCHDOG_MS = 8_000L

        fun ensureNotificationChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Active Recording",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shown while AceCam is recording video in the background"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(channel)
        }

        @Volatile
        var isServiceAlive: Boolean = false
            private set

        const val ACTION_START = "com.acecam.app.action.START"
        const val ACTION_STOP = "com.acecam.app.action.STOP"
        const val ACTION_TOGGLE_FLASH = "com.acecam.app.action.TOGGLE_FLASH"

        fun start(context: Context): Boolean {
            val intent = Intent(context, RecordingService::class.java).setAction(ACTION_START)
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: Exception) {
                val isArabic = AceCamApp.settingsRepository(context).isArabicSync()
                val isFgsBlocked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    e is ForegroundServiceStartNotAllowedException
                val msg = if (isFgsBlocked || e is SecurityException) {
                    if (isArabic) "منع أندرويد تشغيل الكاميرا من الخلفية. افتح AceCam للبدء."
                    else "Android blocked background camera start. Open AceCam to record."
                } else {
                    if (isArabic) "تعذّر تشغيل خدمة التسجيل."
                    else "Could not start recording service."
                }
                RecordingStateHolder.resetIdle(msg)
                AceCamWidgetProvider.updateAllWidgets(context.applicationContext)
                AceCamTileService.requestTileSync(context.applicationContext)
                false
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, RecordingService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }

        fun toggleFlash(context: Context) {
            val intent = Intent(context, RecordingService::class.java).setAction(ACTION_TOGGLE_FLASH)
            runCatching { context.startService(intent) }
        }

        fun formatElapsed(totalSeconds: Long): String {
            val h = totalSeconds / 3600
            val m = (totalSeconds % 3600) / 60
            val s = totalSeconds % 60
            return if (h > 0) {
                "%02d:%02d:%02d".format(Locale.US, h, m, s)
            } else {
                "%02d:%02d".format(Locale.US, m, s)
            }
        }
    }
}
