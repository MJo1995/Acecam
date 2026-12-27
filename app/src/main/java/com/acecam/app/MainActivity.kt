package com.acecam.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.acecam.app.service.RecordingService
import com.acecam.app.sos.SosPhoneFormatter
import com.acecam.app.storage.RecordingItem
import com.acecam.app.ui.AceCamViewModel
import com.acecam.app.ui.i18n.AppLanguage
import com.acecam.app.ui.i18n.LocalAceStrings
import com.acecam.app.ui.i18n.stringsFor
import com.acecam.app.ui.screens.AboutScreen
import com.acecam.app.ui.screens.LibraryScreen
import com.acecam.app.ui.screens.OnboardingScreen
import com.acecam.app.ui.screens.PlayerScreen
import com.acecam.app.ui.screens.RecordScreen
import com.acecam.app.ui.screens.settings.SettingsActions
import com.acecam.app.ui.screens.settings.SettingsScreen
import com.acecam.app.ui.screens.settings.SettingsUiState
import com.acecam.app.ui.theme.AceCamTheme
import com.acecam.app.ui.theme.AceColors
import com.acecam.app.widget.AceCamSosWidgetProvider
import com.acecam.app.widget.AceCamWidgetProvider

private enum class AceTab {
    RECORD,
    LIBRARY,
    SETTINGS
}

class MainActivity : ComponentActivity() {

    private val viewModel: AceCamViewModel by viewModels()
    private val openSosSettingsTrigger = mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == ACTION_OPEN_SOS_SETTINGS) {
            openSosSettingsTrigger.value += 1
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AceColors.Background.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(AceColors.Background.toArgb())
        )

        setContent {
            val language by viewModel.language.collectAsStateWithLifecycle()
            val strings = remember(language) { stringsFor(language) }
            val layoutDirection = if (language == AppLanguage.ARABIC) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }

            CompositionLocalProvider(
                LocalAceStrings provides strings,
                LocalLayoutDirection provides layoutDirection
            ) {
                AceCamTheme {
                    AceCamRoot(
                        viewModel = viewModel,
                        openSosSettingsSignal = openSosSettingsTrigger.value,
                        onRequestBatteryUnrestricted = ::requestBatteryUnrestricted,
                        onOpenAppSettings = ::openAppInfoSettings,
                        onOpenLocationSettings = ::openLocationSourceSettings,
                        onOpenSimSettings = ::openSimSettings,
                        onOpenNotificationSettings = ::openNotificationChannelSettings,
                        onShareItem = ::shareRecording,
                        onOpenExternalVideo = ::openRecordingExternally,
                        onOpenExternalUrl = ::openExternalUrl,
                        onPinWidget = { requestPinWidget(AceCamWidgetProvider::class.java) },
                        onPinSosWidget = { requestPinWidget(AceCamSosWidgetProvider::class.java) },
                        onUpdateRecentsVisibility = ::setExcludeFromRecentsSafely
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_OPEN_SOS_SETTINGS) {
            openSosSettingsTrigger.value += 1
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshSystemStatus()
        viewModel.syncBatteryAlertOnResume()
    }

    private fun currentStrings() = stringsFor(viewModel.language.value)

    private fun setExcludeFromRecentsSafely(exclude: Boolean) {
        runCatching {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.appTasks.firstOrNull()?.setExcludeFromRecents(exclude)
        }
    }

    @SuppressLint("BatteryLife")
    private fun requestBatteryUnrestricted() {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = "package:$packageName".toUri()
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            openAppInfoSettings()
        }
    }

    private fun openAppInfoSettings() {
        val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = "package:$packageName".toUri()
        }
        try {
            startActivity(appDetails)
        } catch (_: Exception) {
            runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
    }

    private fun openLocationSourceSettings() {
        try {
            startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        } catch (_: Exception) {
            openAppInfoSettings()
        }
    }

    private fun openSimSettings() {
        val candidates = listOf(
            Intent("android.settings.MANAGE_ALL_SIM_PROFILES_SETTINGS"),
            Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            if (runCatching { startActivity(intent); true }.getOrDefault(false)) {
                return
            }
        }
    }

    private fun openNotificationChannelSettings() {
        RecordingService.ensureNotificationChannel(this)
        val channelIntent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, RecordingService.CHANNEL_ID)
        }
        val openedChannel = runCatching { startActivity(channelIntent); true }.getOrDefault(false)
        if (!openedChannel) {
            val appNotifIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            }
            val openedAppNotif = runCatching { startActivity(appNotifIntent); true }.getOrDefault(false)
            if (!openedAppNotif) {
                openAppInfoSettings()
            }
        }
    }

    private fun shareRecording(item: RecordingItem) {
        val s = currentStrings()
        runCatching {
            val uri = FileProvider.getUriForFile(
                this,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                item.file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, s.shareChooserTitle))
        }.onFailure {
            viewModel.postNotice(s.noticeNoShareApp)
        }
    }

    private fun openRecordingExternally(item: RecordingItem) {
        val s = currentStrings()
        runCatching {
            val uri = FileProvider.getUriForFile(
                this,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                item.file
            )
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "video/mp4")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(viewIntent, s.openVideoChooserTitle))
        }.onFailure {
            viewModel.postNotice(s.noticeNoExternalPlayer)
        }
    }

    private fun openExternalUrl(url: String) {
        val s = currentStrings()
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        }.onFailure {
            viewModel.postNotice(s.noticeNoBrowser)
        }
    }

    private fun requestPinWidget(providerClass: Class<out AppWidgetProvider>) {
        val s = currentStrings()
        val pinned = runCatching {
            val manager = AppWidgetManager.getInstance(this)
            if (!manager.isRequestPinAppWidgetSupported) {
                false
            } else {
                val provider = ComponentName(this, providerClass)
                manager.requestPinAppWidget(provider, null, null)
            }
        }.getOrDefault(false)

        if (!pinned) {
            viewModel.postNotice(s.noticeWidgetManualHint)
        }
    }

    companion object {
        const val ACTION_OPEN_SOS_SETTINGS = "com.acecam.app.action.OPEN_SOS_SETTINGS"
    }
}

@Composable
private fun AceCamRoot(
    viewModel: AceCamViewModel,
    openSosSettingsSignal: Int,
    onRequestBatteryUnrestricted: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenSimSettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onShareItem: (RecordingItem) -> Unit,
    onOpenExternalVideo: (RecordingItem) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onPinWidget: () -> Unit,
    onPinSosWidget: () -> Unit,
    onUpdateRecentsVisibility: (Boolean) -> Unit
) {
    val s = LocalAceStrings.current
    val context = LocalContext.current
    val config by viewModel.config.collectAsStateWithLifecycle()
    val sosConfig by viewModel.sosConfig.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()
    val runtimeState by viewModel.runtimeState.collectAsStateWithLifecycle()
    val sosRuntimeState by viewModel.sosRuntimeState.collectAsStateWithLifecycle()
    val recordings by viewModel.recordings.collectAsStateWithLifecycle()
    val isLoadingLibrary by viewModel.isLoadingLibrary.collectAsStateWithLifecycle()
    val exportingFileName by viewModel.exportingFileName.collectAsStateWithLifecycle()
    val systemStatus by viewModel.systemStatus.collectAsStateWithLifecycle()
    val onboardingCompleted by viewModel.onboardingCompleted.collectAsStateWithLifecycle()
    val initialPermissionsPrompted by viewModel.initialPermissionsPrompted.collectAsStateWithLifecycle()
    val widgetHintDismissed by viewModel.widgetHintDismissed.collectAsStateWithLifecycle()
    val updateReminderState by viewModel.updateReminderState.collectAsStateWithLifecycle()
    val isTestingRealSms by viewModel.isTestingRealSms.collectAsStateWithLifecycle()
    val smsTestFeedback by viewModel.smsTestFeedback.collectAsStateWithLifecycle()
    val cameraInfo by viewModel.deviceCameraInfo.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(AceTab.RECORD) }
    LaunchedEffect(openSosSettingsSignal) {
        if (openSosSettingsSignal > 0) {
            currentTab = AceTab.SETTINGS
        }
    }

    val sosPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshSystemStatus()
    }
    var playingItem by remember { mutableStateOf<RecordingItem?>(null) }
    var showAbout by remember { mutableStateOf(false) }
    var manualSetupGuide by remember { mutableStateOf(false) }
    var pendingStartAfterPermissions by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val isBusy = runtimeState.isRecording || runtimeState.isStarting
    val excludeFromRecents = AceCamViewModel.shouldExcludeFromRecents(
        isRecording = runtimeState.isRecording,
        isStarting = runtimeState.isStarting,
        isCountdownActive = sosRuntimeState.isCountdownActive,
        isDispatching = sosRuntimeState.isDispatching,
        isLiveTrackingActive = sosRuntimeState.isLiveTrackingActive
    )

    // Automatically hide from Recent Apps while recording OR SOS is active so clearing Recents never interrupts
    LaunchedEffect(excludeFromRecents) {
        onUpdateRecentsVisibility(excludeFromRecents)
    }

    LaunchedEffect(Unit) {
        viewModel.snackbar.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    fun collectMissingPermissions(includeNotifications: Boolean): List<String> {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.CAMERA
        }
        if (config.recordAudio &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.RECORD_AUDIO
        }
        if (includeNotifications &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        return needed
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val shouldStart = pendingStartAfterPermissions
        pendingStartAfterPermissions = false
        viewModel.refreshSystemStatus()

        val cameraGranted = grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (cameraGranted) {
            AceCamWidgetProvider.updateAllWidgets(context.applicationContext)
            if (shouldStart) {
                RecordingService.start(context)
            }
        } else if (shouldStart) {
            viewModel.postNotice(s.noticeCameraPermRequired)
        }
    }

    fun requestSetupPermissions() {
        viewModel.markInitialPermissionsPrompted()
        val missing = collectMissingPermissions(includeNotifications = true)
        if (missing.isNotEmpty()) {
            pendingStartAfterPermissions = false
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            viewModel.refreshSystemStatus()
            AceCamWidgetProvider.updateAllWidgets(context.applicationContext)
        }
    }

    // Request required permissions once after onboarding completes if user skipped Step 1
    LaunchedEffect(onboardingCompleted, initialPermissionsPrompted) {
        if (onboardingCompleted == true && initialPermissionsPrompted == false) {
            viewModel.markInitialPermissionsPrompted()
            val missing = collectMissingPermissions(includeNotifications = true)
            if (AceCamViewModel.shouldPromptInitialPermissions(initialPermissionsPrompted, missing.size)) {
                pendingStartAfterPermissions = false
                permissionLauncher.launch(missing.toTypedArray())
            }
        }
    }

    fun handleToggleRecord() {
        if (isBusy) {
            RecordingService.stop(context)
            return
        }

        // Only require CAMERA (+ RECORD_AUDIO if audio enabled); never re-nag if notifications are off
        val needed = collectMissingPermissions(includeNotifications = false)
        if (needed.isNotEmpty()) {
            pendingStartAfterPermissions = true
            permissionLauncher.launch(needed.toTypedArray())
        } else {
            RecordingService.start(context)
        }
    }

    // First-launch simple setup guide (or opened manually from Settings)
    if (onboardingCompleted == false || manualSetupGuide) {
        androidx.activity.compose.BackHandler(enabled = manualSetupGuide) {
            manualSetupGuide = false
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AceColors.Background)
                .systemBarsPadding()
        ) {
            OnboardingScreen(
                language = language,
                hasCameraPermission = systemStatus.hasCameraPermission,
                hasPinnedWidget = systemStatus.hasPinnedWidget,
                hasSosPinnedWidget = systemStatus.hasSosPinnedWidget,
                isBatteryUnrestricted = systemStatus.isBatteryUnrestricted,
                isNotificationVisible = systemStatus.isNotificationVisible,
                onSelectLanguage = viewModel::setLanguage,
                onRequestPermissions = ::requestSetupPermissions,
                onPinWidget = onPinWidget,
                onPinSosWidget = onPinSosWidget,
                onRequestBatteryUnrestricted = onRequestBatteryUnrestricted,
                onOpenNotificationSettings = onOpenNotificationSettings,
                onContinue = {
                    manualSetupGuide = false
                    viewModel.completeOnboarding()
                }
            )
        }
        return
    }

    val activePlayerItem = playingItem
    if (activePlayerItem != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .systemBarsPadding()
        ) {
            PlayerScreen(
                item = activePlayerItem,
                onBack = { playingItem = null },
                onExportToGallery = { viewModel.exportToGallery(activePlayerItem) },
                onOpenExternally = { onOpenExternalVideo(activePlayerItem) }
            )
        }
        return
    }

    if (showAbout) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AceColors.Background)
                .systemBarsPadding()
        ) {
            AboutScreen(
                onBack = { showAbout = false },
                onOpenUrl = onOpenExternalUrl
            )
        }
        return
    }

    val showWidgetBanner = AceCamViewModel.shouldShowWidgetBanner(
        hasPinnedWidget = systemStatus.hasPinnedWidget,
        hintDismissed = widgetHintDismissed,
        canPinWidget = systemStatus.canPinWidget,
        isBusy = isBusy
    )

    val isSosActive = sosRuntimeState.isCountdownActive ||
        sosRuntimeState.isDispatching ||
        sosRuntimeState.isLiveTrackingActive
    val showMandatoryUpdatePopup = com.acecam.app.data.UpdateReminderPolicy.shouldShowMandatoryUpdatePrompt(
        state = updateReminderState,
        currentVersionCode = BuildConfig.VERSION_CODE,
        nowMs = System.currentTimeMillis(),
        isRecordingOrStarting = isBusy,
        isSosActive = isSosActive
    )

    val handleCheckUpdates: () -> Unit = remember(viewModel, onOpenExternalUrl) {
        {
            viewModel.markUpdateChecked()
            onOpenExternalUrl(com.acecam.app.data.UpdateReminderPolicy.LATEST_RELEASE_URL)
        }
    }

    if (showMandatoryUpdatePopup) {
        Dialog(
            onDismissRequest = { /* Mandatory 30-day update check: user must open GitHub link */ },
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            )
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = AceColors.Surface,
                border = BorderStroke(1.dp, AceColors.Border)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = s.updatePopupTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = AceColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = s.updatePopupBody(BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.bodyMedium,
                        color = AceColors.TextSecondary,
                        lineHeight = 20.sp
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Button(
                        onClick = handleCheckUpdates,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AceColors.TextPrimary,
                            contentColor = AceColors.Background
                        )
                    ) {
                        Text(s.updatePopupOpenButton)
                    }
                }
            }
        }
    }

    val settingsActions = remember(
        viewModel,
        onOpenLocationSettings,
        onOpenSimSettings,
        onPinSosWidget,
        onRequestBatteryUnrestricted,
        onOpenAppSettings,
        onPinWidget,
        onOpenNotificationSettings,
        handleCheckUpdates
    ) {
        SettingsActions(
            onSelectLanguage = viewModel::setLanguage,
            onSelectFps = viewModel::setFps,
            onSelectCodec = viewModel::setCodec,
            onSelectBitrateTier = viewModel::setBitrateTier,
            onSelectAutoSplit = viewModel::setAutoSplit,
            onSaveEmergencyContact = viewModel::saveEmergencyContact,
            onSetWhatsAppEnabled = viewModel::setWhatsAppEnabled,
            onSelectWhatsAppVariant = viewModel::setWhatsAppVariant,
            onSetAutoSmsEnabled = viewModel::setAutoSmsEnabled,
            onSetSmsIncludeMapLink = viewModel::setSmsIncludeMapLink,
            onSetIncludeGps = viewModel::setIncludeGps,
            onSetAutoRecordOnSos = viewModel::setAutoRecordOnSos,
            onSetSosCountdownEnabled = viewModel::setSosCountdownEnabled,
            onSelectSosLiveDuration = viewModel::setSosLiveDuration,
            onRequestCameraMicPermissions = {
                sosPermLauncher.launch(
                    arrayOf(
                        Manifest.permission.CAMERA,
                        Manifest.permission.RECORD_AUDIO
                    )
                )
            },
            onRequestNotificationPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    sosPermLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                } else {
                    onOpenNotificationSettings()
                }
            },
            onRequestSmsPermission = {
                sosPermLauncher.launch(arrayOf(Manifest.permission.SEND_SMS))
            },
            onRequestLocationPermission = {
                sosPermLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            },
            onOpenLocationSettings = onOpenLocationSettings,
            onOpenSimSettings = onOpenSimSettings,
            onPinSosWidget = onPinSosWidget,
            onRunSosSafeTest = viewModel::runSosSafeTest,
            onTestRealSms = viewModel::runRealSmsTest,
            onSetBatteryAlertEnabled = viewModel::setBatteryAlertEnabled,
            onSelectBatteryThreshold = viewModel::setBatteryAlertThreshold,
            onSetBatteryAlertSendSms = viewModel::setBatteryAlertSendSms,
            onTestBatteryAlert = viewModel::testLocalBatteryAlert,
            onRequestBatteryUnrestricted = onRequestBatteryUnrestricted,
            onOpenAppSettings = onOpenAppSettings,
            onPinWidget = onPinWidget,
            onOpenNotificationSettings = onOpenNotificationSettings,
            onCheckUpdates = handleCheckUpdates,
            onOpenSetupGuide = { manualSetupGuide = true },
            onOpenAbout = { showAbout = true }
        )
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(AceColors.Background)
            .systemBarsPadding(),
        containerColor = AceColors.Background,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = AceColors.SurfaceElevated,
                    contentColor = AceColors.TextPrimary
                )
            }
        },
        bottomBar = {
            Box {
                HorizontalDivider(color = AceColors.Border, thickness = 1.dp)
                NavigationBar(
                    containerColor = AceColors.Background,
                    tonalElevation = 0.dp
                ) {
                    AceTab.entries.forEach { tab ->
                        val iconRes = when (tab) {
                            AceTab.RECORD -> R.drawable.ic_tab_record
                            AceTab.LIBRARY -> R.drawable.ic_tab_library
                            AceTab.SETTINGS -> R.drawable.ic_tab_settings
                        }
                        val tabLabel = when (tab) {
                            AceTab.RECORD -> s.tabRecord
                            AceTab.LIBRARY -> s.tabLibrary
                            AceTab.SETTINGS -> s.tabSettings
                        }
                        NavigationBarItem(
                            selected = currentTab == tab,
                            onClick = {
                                currentTab = tab
                                if (tab == AceTab.LIBRARY) viewModel.refreshLibrary()
                                if (tab == AceTab.SETTINGS) viewModel.refreshSystemStatus()
                            },
                            icon = {
                                Icon(
                                    painter = painterResource(iconRes),
                                    contentDescription = tabLabel
                                )
                            },
                            label = { Text(tabLabel) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = if (tab == AceTab.RECORD && runtimeState.isRecording) {
                                    AceColors.RecordRed
                                } else {
                                    AceColors.TextPrimary
                                },
                                selectedTextColor = AceColors.TextPrimary,
                                unselectedIconColor = AceColors.TextMuted,
                                unselectedTextColor = AceColors.TextMuted,
                                indicatorColor = AceColors.SurfaceElevated
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentTab) {
                AceTab.RECORD -> RecordScreen(
                    config = config,
                    runtimeState = runtimeState,
                    sosRuntimeState = sosRuntimeState,
                    cameraInfo = cameraInfo,
                    freeBytes = systemStatus.freeBytes,
                    showWidgetSuggestion = showWidgetBanner,
                    onAddWidget = onPinWidget,
                    onDismissWidgetSuggestion = viewModel::dismissWidgetHint,
                    onStopSosLive = viewModel::stopSosLive,
                    onToggleRecord = ::handleToggleRecord,
                    onSelectLens = viewModel::setLens,
                    onSelectResolution = viewModel::setResolution,
                    onToggleAudio = viewModel::toggleAudio,
                    onToggleFlash = viewModel::toggleFlash
                )

                AceTab.LIBRARY -> LibraryScreen(
                    recordings = recordings,
                    isLoading = isLoadingLibrary,
                    exportingFileName = exportingFileName,
                    hasEmergencyPhone = sosConfig.whatsAppEnabled &&
                        SosPhoneFormatter.isValidPhone(sosConfig.emergencyPhone),
                    onRefresh = viewModel::refreshLibrary,
                    onPlay = { playingItem = it },
                    onExportToGallery = viewModel::exportToGallery,
                    onShare = onShareItem,
                    onSendToEmergencyWhatsApp = viewModel::sendRecordingToEmergencyWhatsApp,
                    onDelete = viewModel::deleteRecording,
                    loadThumbnail = viewModel::loadThumbnail
                )

                AceTab.SETTINGS -> SettingsScreen(
                    state = SettingsUiState(
                        config = config,
                        sosConfig = sosConfig,
                        language = language,
                        isRecording = isBusy,
                        openSosSubPageSignal = openSosSettingsSignal,
                        cameraInfo = cameraInfo,
                        oemGuide = viewModel.oemGuide,
                        systemStatus = systemStatus,
                        isTestingRealSms = isTestingRealSms,
                        smsTestFeedback = smsTestFeedback
                    ),
                    actions = settingsActions
                )
            }
        }
    }
}
