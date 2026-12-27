package com.acecam.app.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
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
import com.acecam.app.sos.SosConfig
import com.acecam.app.sos.SosLiveDuration
import com.acecam.app.sos.WhatsAppVariant
import com.acecam.app.ui.DeviceCameraInfo
import com.acecam.app.ui.SystemStatusState
import com.acecam.app.ui.i18n.AppLanguage
import com.acecam.app.ui.i18n.LocalAceStrings
import com.acecam.app.ui.theme.AceColors
import kotlinx.coroutines.launch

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
    val s = LocalAceStrings.current
    var currentSubPage by remember { mutableStateOf(SettingsSubPage.HUB) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }
    val navigateFromDrawer: (SettingsSubPage) -> Unit = { target ->
        currentSubPage = target
        scope.launch { drawerState.close() }
    }

    LaunchedEffect(state.openSosSubPageSignal) {
        if (state.openSosSubPageSignal > 0) {
            currentSubPage = SettingsSubPage.SOS
        }
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    BackHandler(enabled = !drawerState.isOpen && currentSubPage != SettingsSubPage.HUB) {
        currentSubPage = SettingsSubPage.HUB
    }

    val sosConfigured = state.sosConfig.resolvedEmergencyPhones().isNotEmpty()
    val status = state.systemStatus
    val permsList = listOf(
        status.hasCameraPermission && status.hasAudioPermission,
        status.hasNotificationPermission,
        status.hasSmsPermission,
        status.hasLocationPermission,
        status.isBatteryUnrestricted
    )
    val grantedPermsCount = permsList.count { it }
    val allPermsReady = grantedPermsCount == permsList.size

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(296.dp),
                drawerContainerColor = AceColors.Surface,
                drawerContentColor = AceColors.TextPrimary,
                windowInsets = WindowInsets(0, 0, 0, 0)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 14.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "AceCam",
                                style = MaterialTheme.typography.titleLarge,
                                color = AceColors.TextPrimary
                            )
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = AceColors.TextMuted
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        DeveloperBadge(
                            name = s.developerBadgeName,
                            onClick = {
                                scope.launch { drawerState.close() }
                                actions.onOpenAbout()
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = AceColors.Border)
                    Spacer(modifier = Modifier.height(8.dp))

                    SettingsDrawerEntry(
                        label = s.drawerOverviewLabel,
                        iconRes = R.drawable.ic_tab_settings,
                        selected = currentSubPage == SettingsSubPage.HUB,
                        badge = null,
                        badgeColor = AceColors.TextSecondary,
                        onClick = { navigateFromDrawer(SettingsSubPage.HUB) }
                    )

                    SettingsDrawerEntry(
                        label = s.settingsHubRecordingTitle,
                        iconRes = R.drawable.ic_tab_record,
                        selected = currentSubPage == SettingsSubPage.RECORDING,
                        badge = state.config.fps.label,
                        badgeColor = AceColors.TextSecondary,
                        onClick = { navigateFromDrawer(SettingsSubPage.RECORDING) }
                    )

                    SettingsDrawerEntry(
                        label = s.settingsHubSosTitle,
                        iconRes = R.drawable.ic_sos_shield,
                        selected = currentSubPage == SettingsSubPage.SOS,
                        badge = if (sosConfigured) s.toggleOn else s.permMissingBadge,
                        badgeColor = if (sosConfigured) AceColors.SuccessGreen else AceColors.AmberFlash,
                        onClick = { navigateFromDrawer(SettingsSubPage.SOS) }
                    )

                    SettingsDrawerEntry(
                        label = s.settingsHubBatteryTitle,
                        iconRes = R.drawable.ic_battery_alert,
                        selected = currentSubPage == SettingsSubPage.BATTERY_ALERT,
                        badge = if (state.sosConfig.batteryAlertEnabled) {
                            "${state.sosConfig.batteryAlertThresholdPercent}%"
                        } else {
                            s.toggleOff
                        },
                        badgeColor = if (state.sosConfig.batteryAlertEnabled) {
                            AceColors.SuccessGreen
                        } else {
                            AceColors.TextMuted
                        },
                        onClick = { navigateFromDrawer(SettingsSubPage.BATTERY_ALERT) }
                    )

                    SettingsDrawerEntry(
                        label = s.settingsHubPermissionsTitle,
                        iconRes = R.drawable.ic_widgets,
                        selected = currentSubPage == SettingsSubPage.PERMISSIONS,
                        badge = "$grantedPermsCount/${permsList.size}",
                        badgeColor = if (allPermsReady) AceColors.SuccessGreen else AceColors.AmberFlash,
                        onClick = { navigateFromDrawer(SettingsSubPage.PERMISSIONS) }
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(color = AceColors.Border)
                    Spacer(modifier = Modifier.height(8.dp))

                    SettingsDrawerEntry(
                        label = s.setupGuideTitle,
                        iconRes = R.drawable.ic_play_arrow,
                        selected = false,
                        badge = null,
                        badgeColor = AceColors.TextSecondary,
                        onClick = {
                            scope.launch { drawerState.close() }
                            actions.onOpenSetupGuide()
                        }
                    )

                    SettingsDrawerEntry(
                        label = s.aboutTitle,
                        iconRes = R.drawable.ic_info,
                        selected = false,
                        badge = "v${BuildConfig.VERSION_NAME}",
                        badgeColor = AceColors.TextSecondary,
                        onClick = {
                            scope.launch { drawerState.close() }
                            actions.onOpenAbout()
                        }
                    )
                }
            }
        }
    ) {
        when (currentSubPage) {
            SettingsSubPage.HUB -> SettingsHubPage(
                state = state,
                actions = actions,
                onOpenSubPage = { currentSubPage = it },
                onOpenDrawer = openDrawer
            )

            SettingsSubPage.RECORDING -> RecordingQualitySubPage(
                state = state,
                actions = actions,
                onBack = { currentSubPage = SettingsSubPage.HUB },
                onOpenDrawer = openDrawer
            )

            SettingsSubPage.SOS -> SosSettingsSubPage(
                state = state,
                actions = actions,
                onBack = { currentSubPage = SettingsSubPage.HUB },
                onOpenDrawer = openDrawer
            )

            SettingsSubPage.BATTERY_ALERT -> BatteryAlertSubPage(
                state = state,
                actions = actions,
                onBack = { currentSubPage = SettingsSubPage.HUB },
                onOpenDrawer = openDrawer
            )

            SettingsSubPage.PERMISSIONS -> PermissionsAndWidgetsSubPage(
                state = state,
                actions = actions,
                onBack = { currentSubPage = SettingsSubPage.HUB },
                onOpenDrawer = openDrawer
            )
        }
    }
}

@Composable
private fun SettingsDrawerEntry(
    label: String,
    @DrawableRes iconRes: Int,
    selected: Boolean,
    badge: String?,
    badgeColor: Color,
    onClick: () -> Unit
) {
    NavigationDrawerItem(
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        selected = selected,
        onClick = onClick,
        icon = {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
        },
        badge = if (badge != null) {
            {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = badgeColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = badgeColor,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        } else {
            null
        },
        shape = RoundedCornerShape(12.dp),
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = AceColors.SurfaceElevated,
            unselectedContainerColor = Color.Transparent,
            selectedIconColor = AceColors.TextPrimary,
            unselectedIconColor = AceColors.TextSecondary,
            selectedTextColor = AceColors.TextPrimary,
            unselectedTextColor = AceColors.TextSecondary
        ),
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
    )
}

@Composable
private fun SettingsHubPage(
    state: SettingsUiState,
    actions: SettingsActions,
    onOpenSubPage: (SettingsSubPage) -> Unit,
    onOpenDrawer: () -> Unit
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
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(
                    painter = painterResource(R.drawable.ic_menu),
                    contentDescription = s.menuDesc,
                    tint = AceColors.TextPrimary
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = s.settingsTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = AceColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            DeveloperBadge(
                name = s.developerBadgeName,
                onClick = actions.onOpenAbout
            )
        }

        // 1. Recording & Quality
        val recSummary = "${config.fps.label} • ${config.codec.label} • ${s.autoSplitLabelFor(config.autoSplit)}"
        HubCategoryCard(
            title = s.settingsHubRecordingTitle,
            subtitle = recSummary,
            statusBadge = null,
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
            iconRes = R.drawable.ic_battery_alert,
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
            iconRes = R.drawable.ic_widgets,
            onClick = { onOpenSubPage(SettingsSubPage.PERMISSIONS) }
        )

        Spacer(modifier = Modifier.height(2.dp))

        // 5. Compact Language & Updates card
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

        // 6. Quick Setup Guide & About (with developer badge)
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
