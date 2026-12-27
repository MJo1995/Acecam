package com.acecam.app.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.acecam.app.BuildConfig
import com.acecam.app.camera.AutoSplitInterval
import com.acecam.app.camera.BitrateTier
import com.acecam.app.camera.RecordingConfig
import com.acecam.app.camera.VideoCodec
import com.acecam.app.camera.VideoFps
import com.acecam.app.data.OemGuide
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
    val onCheckUpdates: () -> Unit,
    val onOpenSetupGuide: () -> Unit,
    val onOpenAbout: () -> Unit
)

private enum class SettingsSubPage {
    HUB,
    RECORDING,
    SOS,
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
        resolvedPhones.size == 1 -> s.settingsHubSosReady(resolvedPhones.first())
        else -> s.settingsHubSosReadyMultiple(resolvedPhones.first(), resolvedPhones.size - 1)
    }
    val permsList = listOf(
        status.hasCameraPermission && status.hasAudioPermission,
        status.hasNotificationPermission,
        status.hasSmsPermission,
        status.hasLocationPermission,
        status.isBatteryUnrestricted
    )
    val grantedPermsCount = permsList.count { it }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AceColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = s.settingsTitle,
            style = MaterialTheme.typography.headlineMedium,
            color = AceColors.TextPrimary
        )

        Spacer(modifier = Modifier.height(2.dp))

        // 1. Recording & Quality
        val recSummary = "${config.fps.label} • ${config.codec.label} • ${s.autoSplitLabelFor(config.autoSplit)}"
        HubCategoryCard(
            title = s.settingsHubRecordingTitle,
            subtitle = recSummary,
            statusBadge = null,
            statusColor = AceColors.TextSecondary,
            needsAttention = false,
            onClick = { onOpenSubPage(SettingsSubPage.RECORDING) }
        )

        // 2. Emergency & SOS
        HubCategoryCard(
            title = s.settingsHubSosTitle,
            subtitle = sosHubSubtitle,
            statusBadge = if (sosConfigured) s.toggleOn else s.permMissingBadge,
            statusColor = if (sosConfigured) AceColors.SuccessGreen else AceColors.AmberFlash,
            needsAttention = !sosConfigured,
            onClick = { onOpenSubPage(SettingsSubPage.SOS) }
        )

        // 3. Low Battery Alert
        HubCategoryCard(
            title = s.settingsHubBatteryTitle,
            subtitle = s.settingsHubBatterySummary(
                sosConfig.batteryAlertEnabled,
                sosConfig.batteryAlertThresholdPercent
            ),
            statusBadge = if (sosConfig.batteryAlertEnabled) "${sosConfig.batteryAlertThresholdPercent}%" else s.toggleOff,
            statusColor = if (sosConfig.batteryAlertEnabled) AceColors.SuccessGreen else AceColors.TextMuted,
            needsAttention = false,
            onClick = { onOpenSubPage(SettingsSubPage.BATTERY_ALERT) }
        )

        // 4. Permissions, Widgets & System
        val allPermsReady = grantedPermsCount == permsList.size
        HubCategoryCard(
            title = s.settingsHubPermissionsTitle,
            subtitle = s.settingsHubPermissionsSummary(grantedPermsCount, permsList.size),
            statusBadge = "$grantedPermsCount/${permsList.size}",
            statusColor = if (allPermsReady) AceColors.SuccessGreen else AceColors.AmberFlash,
            needsAttention = !allPermsReady,
            onClick = { onOpenSubPage(SettingsSubPage.PERMISSIONS) }
        )

        Spacer(modifier = Modifier.height(4.dp))

        // 5. General — Language, Updates, Quick Setup Guide, About
        SettingsCard(title = s.languageSectionTitle) {
            OptionRow(
                options = AppLanguage.entries.map { lang ->
                    Triple(lang.nativeLabel, state.language == lang, true)
                },
                onSelectIndex = { actions.onSelectLanguage(AppLanguage.entries[it]) }
            )
        }

        SettingsCard(title = s.updatesSectionTitle) {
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

        HubCategoryCard(
            title = s.setupGuideTitle,
            subtitle = s.setupGuideSubtitle,
            statusBadge = null,
            statusColor = AceColors.TextSecondary,
            needsAttention = false,
            onClick = actions.onOpenSetupGuide
        )

        HubCategoryCard(
            title = s.aboutTitle,
            subtitle = s.aboutSubtitle(BuildConfig.VERSION_NAME),
            statusBadge = "v${BuildConfig.VERSION_NAME}",
            statusColor = AceColors.TextSecondary,
            needsAttention = false,
            onClick = actions.onOpenAbout
        )

        Spacer(modifier = Modifier.height(8.dp))
    }
}
