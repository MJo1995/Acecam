package com.acecam.app.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.acecam.app.BuildConfig
import com.acecam.app.R
import com.acecam.app.camera.AutoSplitInterval
import com.acecam.app.camera.BitrateTier
import com.acecam.app.camera.RecordingConfig
import com.acecam.app.camera.VideoCodec
import com.acecam.app.camera.VideoFps
import com.acecam.app.data.OemGuide
import com.acecam.app.service.PowerButtonTriggerMode
import com.acecam.app.sos.SosConfig
import com.acecam.app.sos.SosLiveDuration
import com.acecam.app.sos.WhatsAppVariant
import com.acecam.app.ui.DeviceCameraInfo
import com.acecam.app.ui.SystemStatusState
import com.acecam.app.ui.i18n.AppLanguage
import com.acecam.app.ui.i18n.LocalAceStrings
import com.acecam.app.ui.theme.AceColors

@Immutable
data class SettingsUiState(
    val config: RecordingConfig,
    val sosConfig: SosConfig,
    val powerButtonTriggerMode: PowerButtonTriggerMode,
    val language: AppLanguage,
    val isRecording: Boolean,
    val openSosSubPageSignal: Int,
    val cameraInfo: DeviceCameraInfo,
    val oemGuide: OemGuide,
    val systemStatus: SystemStatusState,
    val isTestingRealSms: Boolean,
    val smsTestFeedback: Pair<Boolean, String>?
)

@Immutable
data class SettingsActions(
    val onSelectLanguage: (AppLanguage) -> Unit,
    val onSelectFps: (VideoFps) -> Unit,
    val onSelectCodec: (VideoCodec) -> Unit,
    val onSelectBitrateTier: (BitrateTier) -> Unit,
    val onSelectAutoSplit: (AutoSplitInterval) -> Unit,
    val onSaveEmergencyContact: (String, String, String) -> Unit,
    val onSetWhatsAppEnabled: (Boolean) -> Unit,
    val onSelectWhatsAppVariant: (WhatsAppVariant) -> Unit,
    val onSetAutoSmsEnabled: (Boolean) -> Unit,
    val onSetSmsIncludeMapLink: (Boolean) -> Unit,
    val onSetIncludeGps: (Boolean) -> Unit,
    val onSetAutoRecordOnSos: (Boolean) -> Unit,
    val onSetSosCountdownEnabled: (Boolean) -> Unit,
    val onSelectSosLiveDuration: (SosLiveDuration) -> Unit,
    val onRequestCameraMicPermissions: () -> Unit,
    val onRequestNotificationPermission: () -> Unit,
    val onRequestSmsPermission: () -> Unit,
    val onRequestLocationPermission: () -> Unit,
    val onOpenLocationSettings: () -> Unit,
    val onOpenSimSettings: () -> Unit,
    val onPinSosWidget: () -> Unit,
    val onRunSosSafeTest: () -> Unit,
    val onTestRealSms: (String, String) -> Unit,
    val onSetBatteryAlertEnabled: (Boolean) -> Unit,
    val onSelectBatteryThreshold: (Int) -> Unit,
    val onSetBatteryAlertSendSms: (Boolean) -> Unit,
    val onTestBatteryAlert: () -> Unit,
    val onRequestBatteryUnrestricted: () -> Unit,
    val onOpenAppSettings: () -> Unit,
    val onPinWidget: () -> Unit,
    val onOpenNotificationSettings: () -> Unit,
    val onSelectPowerButtonTriggerMode: (PowerButtonTriggerMode) -> Unit,
    val onOpenOverlaySettings: () -> Unit,
    val onCheckUpdates: () -> Unit,
    val onOpenSetupGuide: () -> Unit,
    val onOpenAbout: () -> Unit
)

private enum class SettingsSubPage {
    HUB,
    RECORDING,
    SOS,
    POWER_TRIGGER,
    BATTERY_ALERT,
    PERMISSIONS
}

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    actions: SettingsActions
) {
    var currentSubPage by remember { mutableStateOf(SettingsSubPage.HUB) }

    LaunchedEffect(state.openSosSubPageSignal) {
        if (state.openSosSubPageSignal > 0) {
            currentSubPage = SettingsSubPage.SOS
        }
    }

    BackHandler(enabled = currentSubPage != SettingsSubPage.HUB) {
        currentSubPage = SettingsSubPage.HUB
    }

    when (currentSubPage) {
        SettingsSubPage.HUB -> SettingsHubPage(
            state = state,
            actions = actions,
            onOpenSubPage = { currentSubPage = it }
        )

        SettingsSubPage.RECORDING -> RecordingQualitySubPage(
            state = state,
            actions = actions,
            onBack = { currentSubPage = SettingsSubPage.HUB }
        )

        SettingsSubPage.SOS -> SosSettingsSubPage(
            state = state,
            actions = actions,
            onBack = { currentSubPage = SettingsSubPage.HUB }
        )

        SettingsSubPage.POWER_TRIGGER -> PowerTriggerSubPage(
            state = state,
            actions = actions,
            onBack = { currentSubPage = SettingsSubPage.HUB },
            onOpenSosSettings = { currentSubPage = SettingsSubPage.SOS }
        )

        SettingsSubPage.BATTERY_ALERT -> BatteryAlertSubPage(
            state = state,
            actions = actions,
            onBack = { currentSubPage = SettingsSubPage.HUB }
        )

        SettingsSubPage.PERMISSIONS -> PermissionsAndWidgetsSubPage(
            state = state,
            actions = actions,
            onBack = { currentSubPage = SettingsSubPage.HUB }
        )
    }
}

@Composable
private fun SettingsHubPage(
    state: SettingsUiState,
    actions: SettingsActions,
    onOpenSubPage: (SettingsSubPage) -> Unit
) {
    val s = LocalAceStrings.current
    val config = state.config
    val sosConfig = state.sosConfig
    val status = state.systemStatus

    val resolvedPhones = sosConfig.resolvedEmergencyPhones()
    val sosConfigured = resolvedPhones.isNotEmpty()
    val sosHubSubtitle = when {
        resolvedPhones.isEmpty() -> s.settingsHubSosNotSet
        resolvedPhones.size == 1 -> s.settingsHubSosReady(resolvedPhones.first().ltrIsolate())
        else -> s.settingsHubSosReadyMultiple(resolvedPhones.first().ltrIsolate(), resolvedPhones.size - 1)
    }
    val permsList = listOf(
        status.hasCameraPermission && status.hasAudioPermission,
        status.hasNotificationPermission,
        status.hasSmsPermission,
        status.hasLocationPermission,
        status.isBatteryUnrestricted
    )
    val grantedPermsCount = permsList.count { it }
    val allPermsReady = grantedPermsCount == permsList.size
    val versionTag = "v${BuildConfig.VERSION_NAME}".ltrIsolate()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AceColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Full-width AceCam header with version tag & clickable developer badge
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = "AceCam",
                    style = MaterialTheme.typography.headlineMedium,
                    color = AceColors.TextPrimary
                )
                Text(
                    text = versionTag,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = AceColors.TextMuted
                )
            }
            DeveloperBadge(
                name = s.developerBadgeName,
                onClick = actions.onOpenAbout
            )
        }

        HorizontalDivider(color = AceColors.Border.copy(alpha = 0.7f))

        // 1. Recording & Quality
        val recSummary = "${config.fps.label.ltrIsolate()} • ${config.codec.label.ltrIsolate()} • ${s.autoSplitLabelFor(config.autoSplit)}"
        HubCategoryCard(
            title = s.settingsHubRecordingTitle,
            subtitle = recSummary,
            statusBadge = config.fps.label.ltrIsolate(),
            statusColor = AceColors.TextSecondary,
            needsAttention = false,
            iconRes = R.drawable.ic_tab_record,
            onClick = { onOpenSubPage(SettingsSubPage.RECORDING) }
        )

        // 2. Emergency & SOS
        HubCategoryCard(
            title = s.settingsHubSosTitle,
            subtitle = sosHubSubtitle,
            statusBadge = if (sosConfigured) s.toggleOn else s.permMissingBadge,
            statusColor = if (sosConfigured) AceColors.SuccessGreen else AceColors.AmberFlash,
            needsAttention = !sosConfigured,
            iconRes = R.drawable.ic_sos_shield,
            onClick = { onOpenSubPage(SettingsSubPage.SOS) }
        )

        // 3. Power Button Shortcut (4 Presses)
        val powerMode = state.powerButtonTriggerMode
        val powerNeedsAttention = (powerMode == PowerButtonTriggerMode.RECORD && !status.hasOverlayPermission) ||
            (powerMode == PowerButtonTriggerMode.SOS && !sosConfigured)
        val powerBadge = when (powerMode) {
            PowerButtonTriggerMode.OFF -> s.powerTriggerBadgeOff
            PowerButtonTriggerMode.SOS -> s.powerTriggerBadgeSos.ltrIsolate()
            PowerButtonTriggerMode.RECORD -> s.powerTriggerBadgeRecord
        }
        val powerBadgeColor = when {
            powerNeedsAttention -> AceColors.AmberFlash
            powerMode == PowerButtonTriggerMode.OFF -> AceColors.TextMuted
            else -> AceColors.SuccessGreen
        }
        val powerSummary = when (powerMode) {
            PowerButtonTriggerMode.OFF -> s.powerTriggerSummaryOff
            PowerButtonTriggerMode.SOS -> s.powerTriggerSummarySos
            PowerButtonTriggerMode.RECORD -> s.powerTriggerSummaryRecord
        }
        HubCategoryCard(
            title = s.settingsHubPowerTriggerTitle,
            subtitle = powerSummary,
            statusBadge = powerBadge,
            statusColor = powerBadgeColor,
            needsAttention = powerNeedsAttention,
            iconRes = R.drawable.ic_power_shortcut,
            onClick = { onOpenSubPage(SettingsSubPage.POWER_TRIGGER) }
        )

        // 4. Low Battery Alert
        HubCategoryCard(
            title = s.settingsHubBatteryTitle,
            subtitle = s.settingsHubBatterySummary(
                sosConfig.batteryAlertEnabled,
                sosConfig.batteryAlertThresholdPercent
            ),
            statusBadge = if (sosConfig.batteryAlertEnabled) {
                "${sosConfig.batteryAlertThresholdPercent}%".ltrIsolate()
            } else {
                s.toggleOff
            },
            statusColor = if (sosConfig.batteryAlertEnabled) AceColors.SuccessGreen else AceColors.TextMuted,
            needsAttention = false,
            iconRes = R.drawable.ic_battery_alert,
            onClick = { onOpenSubPage(SettingsSubPage.BATTERY_ALERT) }
        )

        // 5. Permissions, Widgets & System
        HubCategoryCard(
            title = s.settingsHubPermissionsTitle,
            subtitle = s.settingsHubPermissionsSummary(grantedPermsCount, permsList.size),
            statusBadge = "$grantedPermsCount/${permsList.size}".ltrIsolate(),
            statusColor = if (allPermsReady) AceColors.SuccessGreen else AceColors.AmberFlash,
            needsAttention = !allPermsReady,
            iconRes = R.drawable.ic_widgets,
            onClick = { onOpenSubPage(SettingsSubPage.PERMISSIONS) }
        )

        Spacer(modifier = Modifier.height(2.dp))

        // 6. Compact Language & Updates card
        SettingsCard(title = s.languageAndUpdatesTitle) {
            OptionRow(
                options = AppLanguage.entries.map { lang ->
                    Triple(lang.nativeLabel, state.language == lang, true)
                },
                onSelectIndex = { actions.onSelectLanguage(AppLanguage.entries[it]) }
            )
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = AceColors.Border.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = actions.onCheckUpdates,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AceColors.Border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AceColors.TextPrimary)
            ) {
                Text(s.checkUpdatesButton(BuildConfig.VERSION_NAME))
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = s.checkUpdatesSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = AceColors.TextMuted,
                lineHeight = 18.sp
            )
        }

        HorizontalDivider(
            color = AceColors.Border.copy(alpha = 0.7f),
            modifier = Modifier.padding(vertical = 2.dp)
        )

        // 7. Quick Setup Guide & About (with version and developer badge)
        HubCategoryCard(
            title = s.setupGuideTitle,
            subtitle = s.setupGuideSubtitle,
            statusBadge = null,
            statusColor = AceColors.TextSecondary,
            needsAttention = false,
            iconRes = R.drawable.ic_play_arrow,
            onClick = actions.onOpenSetupGuide
        )

        HubCategoryCard(
            title = s.aboutTitle,
            subtitle = s.aboutSubtitle(BuildConfig.VERSION_NAME),
            statusBadge = s.developerBadgeName,
            statusColor = AceColors.TextSecondary,
            needsAttention = false,
            iconRes = R.drawable.ic_info,
            onClick = actions.onOpenAbout
        )

        Spacer(modifier = Modifier.height(8.dp))
    }
}
