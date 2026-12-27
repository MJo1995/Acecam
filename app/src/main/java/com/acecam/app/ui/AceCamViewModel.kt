package com.acecam.app.ui

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.acecam.app.AceCamApp
import com.acecam.app.BuildConfig
import com.acecam.app.battery.BatteryAlertMonitor
import com.acecam.app.camera.AutoSplitInterval
import com.acecam.app.camera.BitrateTier
import com.acecam.app.camera.CameraCapabilitiesHelper
import com.acecam.app.camera.CameraLens
import com.acecam.app.camera.RecordingConfig
import com.acecam.app.camera.VideoCodec
import com.acecam.app.camera.VideoFps
import com.acecam.app.camera.VideoResolution
import com.acecam.app.data.OemBatteryGuide
import com.acecam.app.data.OemGuide
import com.acecam.app.data.UpdateReminderState
import com.acecam.app.service.RecordingRuntimeState
import com.acecam.app.service.RecordingService
import com.acecam.app.service.RecordingStateHolder
import com.acecam.app.sos.SosConfig
import com.acecam.app.sos.SosDispatchService
import com.acecam.app.sos.SosLiveDuration
import com.acecam.app.sos.SosLocationProvider
import com.acecam.app.sos.SosMessageBuilder
import com.acecam.app.sos.SosPhoneFormatter
import com.acecam.app.sos.SmsSendResult
import com.acecam.app.sos.SosRuntimeState
import com.acecam.app.sos.SosSmsSender
import com.acecam.app.sos.SosStateHolder
import com.acecam.app.sos.SosVibrationPatterns
import com.acecam.app.sos.SosWhatsAppLauncher
import com.acecam.app.sos.WhatsAppVariant
import com.acecam.app.storage.RecordingItem
import com.acecam.app.ui.i18n.AppLanguage
import com.acecam.app.ui.i18n.stringsFor
import com.acecam.app.widget.AceCamSosWidgetProvider
import com.acecam.app.widget.AceCamTileService
import com.acecam.app.widget.AceCamWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DeviceCameraInfo(
    val backResolutions: List<VideoResolution> = listOf(
        VideoResolution.HD_720P,
        VideoResolution.FHD_1080P,
        VideoResolution.UHD_4K
    ),
    val frontResolutions: List<VideoResolution> = listOf(
        VideoResolution.HD_720P,
        VideoResolution.FHD_1080P
    ),
    val backHasFlash: Boolean = true,
    val supports60FpsForSelection: Boolean = true,
    val supportsHevc: Boolean = true
)

data class SystemStatusState(
    val freeBytes: Long = 0L,
    val isBatteryUnrestricted: Boolean = false,
    val hasPinnedWidget: Boolean = false,
    val hasSosPinnedWidget: Boolean = false,
    val canPinWidget: Boolean = false,
    val hasCameraPermission: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val hasSmsPermission: Boolean = false,
    val isDualSimWithoutDefaultSmsSim: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val isLocationServiceEnabled: Boolean = false,
    val isNotificationVisible: Boolean = true
)

class AceCamViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AceCamApp
    private val settings = app.settingsRepository
    private val storage = app.storageManager
    private val exporter = app.galleryExporter
    private val capabilities = CameraCapabilitiesHelper(application)
    private val locationProvider = SosLocationProvider(application)

    val oemGuide: OemGuide = OemBatteryGuide.currentDevice()

    val config: StateFlow<RecordingConfig> = settings.configFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = RecordingConfig()
    )

    val sosConfig: StateFlow<SosConfig> = settings.sosConfigFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SosConfig()
    )

    val language: StateFlow<AppLanguage> = settings.appLanguageCodeFlow
        .map { code -> AppLanguage.fromCode(code) ?: AppLanguage.defaultForLocale() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = settings.resolveAppLanguageSync()
        )

    val onboardingCompleted: StateFlow<Boolean?> = settings.onboardingCompletedFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    val initialPermissionsPrompted: StateFlow<Boolean?> = settings.initialPermissionsPromptedFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    val widgetHintDismissed: StateFlow<Boolean> = settings.widgetHintDismissedFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false
    )

    val updateReminderState: StateFlow<UpdateReminderState> = settings.updateReminderStateFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UpdateReminderState()
    )

    val runtimeState: StateFlow<RecordingRuntimeState> = RecordingStateHolder.state
    val sosRuntimeState: StateFlow<SosRuntimeState> = SosStateHolder.state

    private val _recordings = MutableStateFlow<List<RecordingItem>>(emptyList())
    val recordings: StateFlow<List<RecordingItem>> = _recordings.asStateFlow()

    private val _isLoadingLibrary = MutableStateFlow(false)
    val isLoadingLibrary: StateFlow<Boolean> = _isLoadingLibrary.asStateFlow()

    private val _exportingFileName = MutableStateFlow<String?>(null)
    val exportingFileName: StateFlow<String?> = _exportingFileName.asStateFlow()

    private val _systemStatus = MutableStateFlow(readSystemStatus())
    val systemStatus: StateFlow<SystemStatusState> = _systemStatus.asStateFlow()

    private val _deviceCameraInfo = MutableStateFlow(DeviceCameraInfo())
    val deviceCameraInfo: StateFlow<DeviceCameraInfo> = _deviceCameraInfo.asStateFlow()

    private val _isTestingRealSms = MutableStateFlow(false)
    val isTestingRealSms: StateFlow<Boolean> = _isTestingRealSms.asStateFlow()

    private val _smsTestFeedback = MutableStateFlow<Pair<Boolean, String>?>(null)
    val smsTestFeedback: StateFlow<Pair<Boolean, String>?> = _smsTestFeedback.asStateFlow()

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbar = _snackbar.asSharedFlow()

    init {
        loadCameraCapabilities()
        refreshLibrary()
        viewModelScope.launch {
            settings.syncUpdateBaselineIfNeeded(
                currentVersionCode = BuildConfig.VERSION_CODE,
                nowMs = System.currentTimeMillis()
            )
        }

        // Re-check 60fps support whenever lens/resolution changes
        viewModelScope.launch {
            config.collect { cfg ->
                val can60 = withContext(Dispatchers.IO) {
                    capabilities.supports60Fps(cfg.lens, cfg.resolution)
                }
                _deviceCameraInfo.value = _deviceCameraInfo.value.copy(
                    supports60FpsForSelection = can60
                )
            }
        }

        // Auto-refresh library and surface service messages when recording stops
        viewModelScope.launch {
            var wasRecording = false
            runtimeState.collect { st ->
                if (wasRecording && !st.isRecording) {
                    refreshLibrary()
                    refreshSystemStatus()
                }
                wasRecording = st.isRecording
                st.lastMessage?.let { msg ->
                    _snackbar.tryEmit(msg)
                    RecordingStateHolder.clearMessage()
                }
            }
        }

        // Surface SOS dispatch status notices cleanly
        viewModelScope.launch {
            sosRuntimeState.collect { st ->
                st.lastStatusMessage?.let { msg ->
                    _snackbar.tryEmit(msg)
                    SosStateHolder.clearMessage()
                }
            }
        }

        // Keep library exported badges in sync with DataStore
        viewModelScope.launch {
            combine(settings.exportedFileNamesFlow, _recordings) { exported, items ->
                exported to items
            }.collect { (exported, items) ->
                if (items.any { it.isExportedToGallery != exported.contains(it.name) }) {
                    _recordings.value = items.map {
                        it.copy(isExportedToGallery = exported.contains(it.name))
                    }
                }
            }
        }
    }

    private fun loadCameraCapabilities() {
        viewModelScope.launch(Dispatchers.IO) {
            val backRes = capabilities.supportedResolutions(CameraLens.BACK)
            val frontRes = capabilities.supportedResolutions(CameraLens.FRONT)
            val backFlash = capabilities.hasFlash(CameraLens.BACK)
            val hasHevc = capabilities.supportsHevcEncoding()
            val cfg = settings.configFlow.first()
            val can60 = capabilities.supports60Fps(cfg.lens, cfg.resolution)
            if (!hasHevc && cfg.codec == VideoCodec.HEVC) {
                settings.setCodec(VideoCodec.H264)
            }
            _deviceCameraInfo.value = DeviceCameraInfo(
                backResolutions = backRes,
                frontResolutions = frontRes,
                backHasFlash = backFlash,
                supports60FpsForSelection = can60,
                supportsHevc = hasHevc
            )
        }
    }

    fun postNotice(message: String) {
        _snackbar.tryEmit(message)
    }

    fun refreshSystemStatus() {
        _systemStatus.value = readSystemStatus()
    }

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch {
            settings.setAppLanguageCode(lang.code)
            AceCamTileService.requestTileSync(app)
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch { settings.markOnboardingCompleted() }
    }

    fun markInitialPermissionsPrompted() {
        viewModelScope.launch { settings.markInitialPermissionsPrompted() }
    }

    fun dismissWidgetHint() {
        viewModelScope.launch { settings.dismissWidgetHint() }
    }

    fun markUpdateChecked() {
        viewModelScope.launch {
            settings.markUpdateChecked(
                currentVersionCode = BuildConfig.VERSION_CODE,
                nowMs = System.currentTimeMillis()
            )
        }
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            _isLoadingLibrary.value = true
            val exported = settings.exportedFileNamesFlow.first()
            val activePath = runtimeState.value.activeFilePath
            _recordings.value = storage.listRecordings(exported, activePath)
            _systemStatus.value = _systemStatus.value.copy(freeBytes = storage.availableBytes())
            _isLoadingLibrary.value = false
        }
    }

    fun setLens(lens: CameraLens) {
        viewModelScope.launch {
            settings.setLens(lens)
            val supported = if (lens == CameraLens.BACK) {
                _deviceCameraInfo.value.backResolutions
            } else {
                _deviceCameraInfo.value.frontResolutions
            }
            val currentRes = config.value.resolution
            val effectiveRes = if (currentRes !in supported) {
                val fallback = supported.lastOrNull() ?: VideoResolution.HD_720P
                settings.setResolution(fallback)
                fallback
            } else {
                currentRes
            }
            val can60 = withContext(Dispatchers.IO) {
                capabilities.supports60Fps(lens, effectiveRes)
            }
            if (!can60 && config.value.fps == VideoFps.FPS_60) {
                settings.setFps(VideoFps.FPS_30)
            }
        }
    }

    fun setResolution(resolution: VideoResolution) {
        viewModelScope.launch {
            settings.setResolution(resolution)
            val can60 = withContext(Dispatchers.IO) {
                capabilities.supports60Fps(config.value.lens, resolution)
            }
            if (!can60 && config.value.fps == VideoFps.FPS_60) {
                settings.setFps(VideoFps.FPS_30)
            }
        }
    }

    fun setFps(fps: VideoFps) {
        viewModelScope.launch { settings.setFps(fps) }
    }

    fun setCodec(codec: VideoCodec) {
        viewModelScope.launch { settings.setCodec(codec) }
    }

    fun setBitrateTier(tier: BitrateTier) {
        viewModelScope.launch { settings.setBitrateTier(tier) }
    }

    fun toggleAudio() {
        viewModelScope.launch { settings.setRecordAudio(!config.value.recordAudio) }
    }

    fun toggleFlash() {
        if (runtimeState.value.isRecording) {
            RecordingService.toggleFlash(app)
        } else {
            if (config.value.lens == CameraLens.FRONT) return
            viewModelScope.launch { settings.setTorchEnabled(!config.value.torchEnabled) }
        }
    }

    fun setAutoSplit(interval: AutoSplitInterval) {
        viewModelScope.launch { settings.setAutoSplit(interval) }
    }

    // ---- SOS & Low-Battery settings ----

    fun saveEmergencyContact(rawPrimaryPhone: String, rawSecondaryPhone: String, message: String) {
        viewModelScope.launch {
            val strings = stringsFor(language.value)
            val normalizedPrimary = SosPhoneFormatter.normalizePhone(rawPrimaryPhone)
            val storedPrimary = if (normalizedPrimary.isNotEmpty()) normalizedPrimary else rawPrimaryPhone.trim()
            val normalizedSecondary = SosPhoneFormatter.normalizePhone(rawSecondaryPhone)
            val storedSecondary = if (normalizedSecondary.isNotEmpty()) normalizedSecondary else rawSecondaryPhone.trim()
            settings.setEmergencyPhone(storedPrimary)
            settings.setSecondaryEmergencyPhone(storedSecondary)
            settings.setSosMessage(message.trim().take(SosMessageBuilder.MAX_CUSTOM_SOS_CHARS))
            AceCamSosWidgetProvider.updateAllWidgets(app)
            _snackbar.tryEmit(strings.noticeSosContactSaved)
        }
    }

    fun setWhatsAppEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.setWhatsAppEnabled(enabled) }
    }

    fun setWhatsAppVariant(variant: WhatsAppVariant) {
        viewModelScope.launch { settings.setWhatsAppVariant(variant) }
    }

    fun setAutoSmsEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.setAutoSmsEnabled(enabled) }
    }

    fun setSmsIncludeMapLink(enabled: Boolean) {
        viewModelScope.launch { settings.setSmsIncludeMapLink(enabled) }
    }

    fun setIncludeGps(enabled: Boolean) {
        viewModelScope.launch { settings.setIncludeGps(enabled) }
    }

    fun setAutoRecordOnSos(enabled: Boolean) {
        viewModelScope.launch { settings.setAutoRecordOnSos(enabled) }
    }

    fun setSosCountdownEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.setSosCountdownEnabled(enabled) }
    }

    fun setSosLiveDuration(duration: SosLiveDuration) {
        viewModelScope.launch { settings.setSosLiveDuration(duration) }
    }

    fun setBatteryAlertEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val wasEnabled = sosConfig.value.batteryAlertEnabled
            settings.setBatteryAlertEnabled(enabled)
            if (enabled) {
                if (!wasEnabled) {
                    BatteryAlertMonitor.resetCycleState(app)
                }
                BatteryAlertMonitor.startMonitoring(app)
                withContext(Dispatchers.IO) {
                    runCatching { BatteryAlertMonitor.checkAndAlert(app) }
                }
            } else {
                BatteryAlertMonitor.stopMonitoring(app)
            }
        }
    }

    fun setBatteryAlertThreshold(percent: Int) {
        viewModelScope.launch {
            val changed = sosConfig.value.batteryAlertThresholdPercent != percent
            settings.setBatteryAlertThreshold(percent)
            if (changed) {
                BatteryAlertMonitor.resetCycleState(app)
            }
            if (settings.isBatteryAlertEnabledSync()) {
                BatteryAlertMonitor.startMonitoring(app)
                withContext(Dispatchers.IO) {
                    runCatching { BatteryAlertMonitor.checkAndAlert(app) }
                }
            }
        }
    }

    fun syncBatteryAlertOnResume() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { locationProvider.refreshCachedLocationSilently() }
            if (settings.isBatteryAlertEnabledSync()) {
                BatteryAlertMonitor.ensureLiveReceiverRegistered(app)
                runCatching { BatteryAlertMonitor.checkAndAlert(app) }
            }
        }
    }

    fun setBatteryAlertSendSms(enabled: Boolean) {
        viewModelScope.launch { settings.setBatteryAlertSendSms(enabled) }
    }

    fun stopSosLive() {
        SosDispatchService.stopLive(app)
    }

    fun runSosSafeTest() {
        val strings = stringsFor(language.value)
        SosVibrationPatterns.vibrate(app, SosVibrationPatterns.SOS_TRIGGERED_MS)
        _snackbar.tryEmit(strings.noticeSosTestDone)
    }

    fun runRealSmsTest(rawPrimaryCandidate: String, rawSecondaryCandidate: String = "") {
        if (_isTestingRealSms.value) return
        viewModelScope.launch {
            val strings = stringsFor(language.value)
            val isArabic = language.value == AppLanguage.ARABIC
            val recipients = SosPhoneFormatter.resolveDistinctPhones(
                rawPrimaryCandidate,
                rawSecondaryCandidate
            ).ifEmpty {
                sosConfig.value.resolvedEmergencyPhones()
            }
            if (recipients.isEmpty()) {
                _smsTestFeedback.value = false to strings.noticeSosNeedPhone
                _snackbar.tryEmit(strings.noticeSosNeedPhone)
                return@launch
            }
            if (!SosSmsSender.hasSmsPermission(app)) {
                _smsTestFeedback.value = false to strings.sosTestRealSmsNeedPerm
                _snackbar.tryEmit(strings.sosTestRealSmsNeedPerm)
                return@launch
            }
            _isTestingRealSms.value = true
            _smsTestFeedback.value = null
            val testBody = SosMessageBuilder.buildRealSmsTestMessage(isArabic)
            val result = withContext(Dispatchers.IO) {
                var overall: SmsSendResult = SmsSendResult.Sent
                recipients.forEachIndexed { index, phone ->
                    if (index > 0) kotlinx.coroutines.delay(600L)
                    val r = SosSmsSender.sendSmsVerified(app, phone, testBody)
                    if (r != SmsSendResult.Sent && overall == SmsSendResult.Sent) {
                        overall = r
                    }
                }
                overall
            }
            _isTestingRealSms.value = false
            val feedback = when (result) {
                SmsSendResult.Sent -> true to strings.sosTestRealSmsSuccess
                SmsSendResult.NoDefaultSim -> false to strings.sosTestRealSmsNoDefaultSim
                SmsSendResult.NoService -> false to strings.sosTestRealSmsNoService
                SmsSendResult.PermissionMissing -> false to strings.sosTestRealSmsNeedPerm
                SmsSendResult.InvalidPhone -> false to strings.noticeSosNeedPhone
                is SmsSendResult.Failed -> false to strings.sosTestRealSmsFailed(result.reason)
            }
            _smsTestFeedback.value = feedback
            _snackbar.tryEmit(feedback.second)
            refreshSystemStatus()
        }
    }

    fun testLocalBatteryAlert() {
        val strings = stringsFor(language.value)
        val isArabic = language.value == AppLanguage.ARABIC
        BatteryAlertMonitor.triggerTestLocalAlert(
            context = app,
            thresholdPercent = sosConfig.value.batteryAlertThresholdPercent,
            isArabic = isArabic
        )
        _snackbar.tryEmit(strings.noticeBatteryTestDone)
    }

    fun sendRecordingToEmergencyWhatsApp(item: RecordingItem) {
        viewModelScope.launch {
            val strings = stringsFor(language.value)
            val cfg = sosConfig.value
            val phone = cfg.resolvedEmergencyPhones().firstOrNull().orEmpty()
            if (phone.isEmpty()) {
                _snackbar.tryEmit(strings.noticeSosNeedPhone)
                return@launch
            }

            val isArabic = language.value == AppLanguage.ARABIC
            val loc = if (cfg.includeGps) locationProvider.getBestLastKnown() else null
            val caption = SosMessageBuilder.buildPrimaryMessage(
                customText = cfg.sosMessage,
                location = loc,
                isArabic = isArabic,
                locationOffHint = false
            )

            val ok = SosWhatsAppLauncher.launchVideoWithCaption(
                context = app,
                rawPhone = phone,
                videoFile = item.file,
                caption = caption,
                preferredVariant = cfg.whatsAppVariant
            )
            if (!ok) {
                _snackbar.tryEmit(strings.noticeNoShareApp)
            }
        }
    }

    fun exportToGallery(item: RecordingItem) {
        viewModelScope.launch {
            val strings = stringsFor(language.value)
            _exportingFileName.value = item.name
            val result = exporter.exportToGallery(
                sourceFile = item.file,
                durationMs = item.durationMs,
                availableBytes = storage.availableBytes()
            )
            _exportingFileName.value = null
            result.onSuccess {
                val alreadyExported = item.isExportedToGallery
                settings.markExportedToGallery(item.name)
                _snackbar.tryEmit(
                    if (alreadyExported) strings.noticeSavedFreshCopy else strings.noticeSavedToGallery
                )
            }.onFailure { err ->
                _snackbar.tryEmit(strings.noticeExportFailed(err.message ?: "unknown error"))
            }
        }
    }

    fun deleteRecording(item: RecordingItem) {
        viewModelScope.launch {
            val strings = stringsFor(language.value)
            if (storage.deleteRecording(item.file)) {
                settings.removeExportedRecord(item.name)
                refreshLibrary()
                _snackbar.tryEmit(strings.noticeRecordingDeleted)
            } else {
                _snackbar.tryEmit(strings.noticeDeleteFailed)
            }
        }
    }

    suspend fun loadThumbnail(item: RecordingItem) = storage.loadThumbnail(item.file)

    private fun readSystemStatus(): SystemStatusState = SystemStatusState(
        freeBytes = storage.availableBytes(),
        isBatteryUnrestricted = checkBatteryUnrestricted(),
        hasPinnedWidget = checkHasPinnedWidget(AceCamWidgetProvider::class.java),
        hasSosPinnedWidget = checkHasPinnedWidget(AceCamSosWidgetProvider::class.java),
        canPinWidget = checkCanPinWidget(),
        hasCameraPermission = checkPermission(Manifest.permission.CAMERA),
        hasAudioPermission = checkPermission(Manifest.permission.RECORD_AUDIO),
        hasNotificationPermission = checkNotificationPermission(),
        hasSmsPermission = SosSmsSender.hasSmsPermission(app),
        isDualSimWithoutDefaultSmsSim = SosSmsSender.isDualSimWithoutDefaultSmsSim(app),
        hasLocationPermission = locationProvider.hasLocationPermission(),
        isLocationServiceEnabled = locationProvider.isLocationEnabled(),
        isNotificationVisible = checkNotificationVisible()
    )

    private fun checkBatteryUnrestricted(): Boolean {
        val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(app.packageName)
    }

    private fun checkHasPinnedWidget(providerClass: Class<out AppWidgetProvider>): Boolean {
        return runCatching {
            val manager = AppWidgetManager.getInstance(app)
            val component = ComponentName(app, providerClass)
            manager.getAppWidgetIds(component).isNotEmpty()
        }.getOrDefault(false)
    }

    private fun checkCanPinWidget(): Boolean {
        return runCatching {
            AppWidgetManager.getInstance(app).isRequestPinAppWidgetSupported
        }.getOrDefault(false)
    }

    private fun checkPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(app, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun checkNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true
        }
        return checkPermission(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun checkNotificationVisible(): Boolean {
        return runCatching {
            if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) {
                return@runCatching false
            }
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = nm.getNotificationChannel(RecordingService.CHANNEL_ID)
            channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
        }.getOrDefault(true)
    }

    companion object {
        fun shouldPromptInitialPermissions(
            alreadyPrompted: Boolean?,
            missingPermissionsCount: Int
        ): Boolean {
            return alreadyPrompted == false && missingPermissionsCount > 0
        }

        fun shouldShowWidgetBanner(
            hasPinnedWidget: Boolean,
            hintDismissed: Boolean,
            canPinWidget: Boolean,
            isBusy: Boolean
        ): Boolean {
            return !hasPinnedWidget && !hintDismissed && canPinWidget && !isBusy
        }

        fun shouldExcludeFromRecents(
            isRecording: Boolean,
            isStarting: Boolean,
            isCountdownActive: Boolean = false,
            isDispatching: Boolean = false,
            isLiveTrackingActive: Boolean = false
        ): Boolean {
            return isRecording ||
                isStarting ||
                isCountdownActive ||
                isDispatching ||
                isLiveTrackingActive
        }
    }
}
