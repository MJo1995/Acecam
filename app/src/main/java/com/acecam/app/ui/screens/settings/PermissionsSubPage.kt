package com.acecam.app.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.acecam.app.data.OemBatteryGuide
import com.acecam.app.ui.i18n.AppLanguage
import com.acecam.app.ui.i18n.LocalAceStrings
import com.acecam.app.ui.theme.AceColors

@Composable
internal fun PermissionsAndWidgetsSubPage(
    state: SettingsUiState,
    actions: SettingsActions,
    onBack: () -> Unit,
    onOpenDrawer: () -> Unit
) {
    val s = LocalAceStrings.current
    val status = state.systemStatus
    val localizedGuide = OemBatteryGuide.localized(
        state.oemGuide,
        isArabic = state.language == AppLanguage.ARABIC
    )

    SubPageContainer(
        title = s.settingsHubPermissionsTitle,
        onBack = onBack,
        onOpenDrawer = onOpenDrawer
    ) {
        // 1. Camera & Mic
        PermissionActionCard(
            title = s.permCameraMicTitle,
            subtitle = s.permCameraMicSubtitle,
            isGranted = status.hasCameraPermission && status.hasAudioPermission,
            grantedLabel = s.permGrantedBadge,
            missingLabel = s.permMissingBadge,
            actionLabel = s.permEnableButton,
            onAction = actions.onRequestCameraMicPermissions
        )

        // 2. Notifications + Channel Settings
        PermissionActionCard(
            title = s.permNotificationsTitle,
            subtitle = s.permNotificationsSubtitle,
            isGranted = status.hasNotificationPermission,
            grantedLabel = if (status.isNotificationVisible) s.permGrantedBadge else s.notificationHidden,
            missingLabel = s.permMissingBadge,
            actionLabel = s.permEnableButton,
            onAction = actions.onRequestNotificationPermission,
            secondaryLabel = s.notificationOpenSettings,
            onSecondaryAction = actions.onOpenNotificationSettings
        )

        // 3. SMS Permission + Restricted Settings shortcut
        PermissionActionCard(
            title = s.permSmsTitle,
            subtitle = if (status.hasSmsPermission) {
                s.permSmsSubtitle
            } else {
                "${s.permSmsSubtitle}\n${s.sosSmsRestrictedHint}"
            },
            isGranted = status.hasSmsPermission,
            grantedLabel = s.permGrantedBadge,
            missingLabel = s.permMissingBadge,
            actionLabel = s.sosSmsAllowButton,
            onAction = actions.onRequestSmsPermission,
            secondaryLabel = if (!status.hasSmsPermission) s.permOpenRestrictedSettings else null,
            onSecondaryAction = if (!status.hasSmsPermission) actions.onOpenAppSettings else null
        )

        // 4. Location (GPS) Permission + Phone Location Toggle
        PermissionActionCard(
            title = s.permGpsTitle,
            subtitle = if (status.hasLocationPermission && !status.isLocationServiceEnabled) {
                "${s.permGpsSubtitle}\n${s.sosGpsOffWarning}"
            } else {
                s.permGpsSubtitle
            },
            isGranted = status.hasLocationPermission && status.isLocationServiceEnabled,
            grantedLabel = s.permGrantedBadge,
            missingLabel = if (!status.hasLocationPermission) s.permMissingBadge else s.toggleOff,
            actionLabel = if (!status.hasLocationPermission) s.sosGpsAllowButton else s.permOpenLocationToggle,
            onAction = if (!status.hasLocationPermission) {
                actions.onRequestLocationPermission
            } else {
                actions.onOpenLocationSettings
            }
        )

        // 5. Both 1x1 Home Screen Widgets in one clean place
        SettingsCard(title = s.widgetsHubSectionTitle) {
            StatusHeaderRow(
                title = s.widgetQuickToggleLabel,
                badge = if (status.hasPinnedWidget) s.widgetAdded else s.widgetNotAdded,
                badgeColor = if (status.hasPinnedWidget) AceColors.SuccessGreen else AceColors.AmberFlash
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (status.hasPinnedWidget) {
                OutlinedButton(
                    onClick = actions.onPinWidget,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AceColors.Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AceColors.TextPrimary)
                ) {
                    Text(s.widgetAddAnotherButton)
                }
            } else {
                AmberActionButton(label = s.widgetAddButton, onClick = actions.onPinWidget)
            }

            Spacer(modifier = Modifier.height(14.dp))

            StatusHeaderRow(
                title = s.sosWidgetLabel,
                badge = if (status.hasSosPinnedWidget) s.widgetAdded else s.widgetNotAdded,
                badgeColor = if (status.hasSosPinnedWidget) AceColors.SuccessGreen else AceColors.AmberFlash
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (status.hasSosPinnedWidget) {
                OutlinedButton(
                    onClick = actions.onPinSosWidget,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AceColors.Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AceColors.TextPrimary)
                ) {
                    Text(s.sosWidgetAddAnotherButton)
                }
            } else {
                AmberActionButton(label = s.sosWidgetAddButton, onClick = actions.onPinSosWidget)
            }
        }

        // 6. Battery Optimization & OEM Guide
        SettingsCard(
            title = localizedGuide.title,
            borderColor = if (status.isBatteryUnrestricted) {
                AceColors.Border
            } else {
                AceColors.AmberFlash.copy(alpha = 0.55f)
            }
        ) {
            StatusHeaderRow(
                title = s.batteryOptimizationLabel,
                badge = if (status.isBatteryUnrestricted) s.batteryUnrestricted else s.batteryRestricted,
                badgeColor = if (status.isBatteryUnrestricted) AceColors.SuccessGreen else AceColors.AmberFlash
            )
            Spacer(modifier = Modifier.height(10.dp))
            if (!status.isBatteryUnrestricted) {
                AmberActionButton(
                    label = s.allowUnrestrictedBattery,
                    onClick = actions.onRequestBatteryUnrestricted
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            OutlinedButton(
                onClick = actions.onOpenAppSettings,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AceColors.Border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AceColors.TextPrimary)
            ) {
                Text(s.openAppSettings)
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "${s.recommendedSetupHeader}\n" +
                    localizedGuide.steps.joinToString("\n") { "• $it" },
                style = MaterialTheme.typography.bodySmall,
                color = AceColors.TextMuted,
                lineHeight = 18.sp
            )
        }
    }
}
