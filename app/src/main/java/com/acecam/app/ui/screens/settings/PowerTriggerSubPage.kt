package com.acecam.app.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.acecam.app.service.PowerButtonTriggerMode
import com.acecam.app.sos.SosLiveDuration
import com.acecam.app.ui.i18n.LocalAceStrings
import com.acecam.app.ui.theme.AceColors

@Composable
internal fun PowerTriggerSubPage(
    state: SettingsUiState,
    actions: SettingsActions,
    onBack: () -> Unit,
    onOpenSosSettings: () -> Unit
) {
    val s = LocalAceStrings.current
    val mode = state.powerButtonTriggerMode
    val status = state.systemStatus
    val sosConfigured = state.sosConfig.resolvedEmergencyPhones().isNotEmpty()

    SubPageContainer(
        title = s.settingsHubPowerTriggerTitle,
        onBack = onBack
    ) {
        SettingsCard(title = s.powerTriggerSectionTitle) {
            SettingLabel(
                title = s.powerTriggerModeLabel,
                subtitle = s.powerTriggerModeSubtitle
            )
            OptionRow(
                options = listOf(
                    Triple(s.powerTriggerOptionOff, mode == PowerButtonTriggerMode.OFF, true),
                    Triple(s.powerTriggerOptionSos, mode == PowerButtonTriggerMode.SOS, true),
                    Triple(s.powerTriggerOptionRecord, mode == PowerButtonTriggerMode.RECORD, true)
                ),
                onSelectIndex = { index ->
                    val chosen = when (index) {
                        1 -> PowerButtonTriggerMode.SOS
                        2 -> PowerButtonTriggerMode.RECORD
                        else -> PowerButtonTriggerMode.OFF
                    }
                    actions.onSelectPowerButtonTriggerMode(chosen)
                }
            )
        }

        if (mode == PowerButtonTriggerMode.RECORD && !status.hasOverlayPermission) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = AceColors.Surface,
                border = BorderStroke(1.dp, AceColors.AmberFlash.copy(alpha = 0.65f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = s.powerTriggerOverlayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = AceColors.AmberFlash
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = s.powerTriggerOverlayBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextMuted,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    AmberActionButton(
                        label = s.powerTriggerOverlayButton,
                        onClick = actions.onOpenOverlaySettings
                    )
                }
            }
        }

        if (mode == PowerButtonTriggerMode.SOS && !sosConfigured) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = AceColors.Surface,
                border = BorderStroke(1.dp, AceColors.AmberFlash.copy(alpha = 0.65f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = s.powerTriggerSosMissingTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = AceColors.AmberFlash
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = s.powerTriggerSosMissingBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextMuted,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    AmberActionButton(
                        label = s.powerTriggerOpenSosButton,
                        onClick = onOpenSosSettings
                    )
                }
            }
        }

        if (mode == PowerButtonTriggerMode.SOS && state.sosConfig.autoRecordOnSos) {
            if (!status.hasOverlayPermission) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = AceColors.Surface,
                    border = BorderStroke(1.dp, AceColors.AmberFlash.copy(alpha = 0.65f))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = s.powerTriggerSosAutoRecordTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = AceColors.AmberFlash
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = s.powerTriggerSosAutoRecordBodyNeedsOverlay,
                            style = MaterialTheme.typography.bodySmall,
                            color = AceColors.TextMuted,
                            lineHeight = 18.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        AmberActionButton(
                            label = s.powerTriggerOverlayButton,
                            onClick = actions.onOpenOverlaySettings
                        )
                    }
                }
            } else {
                SettingsCard(title = s.powerTriggerSosAutoRecordTitle) {
                    Text(
                        text = s.powerTriggerSosAutoRecordBodyGranted,
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextMuted,
                        lineHeight = 18.sp
                    )
                }
            }
        } else if (
            mode == PowerButtonTriggerMode.SOS &&
            !state.sosConfig.autoRecordOnSos &&
            state.sosConfig.sosLiveDuration != SosLiveDuration.OFF &&
            !status.hasOverlayPermission
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = AceColors.Surface,
                border = BorderStroke(1.dp, AceColors.AmberFlash.copy(alpha = 0.65f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = s.powerTriggerSosLiveOverlayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = AceColors.AmberFlash
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = s.powerTriggerSosLiveOverlayBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextMuted,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    AmberActionButton(
                        label = s.powerTriggerOverlayButton,
                        onClick = actions.onOpenOverlaySettings
                    )
                }
            }
        }

        SettingsCard(title = s.powerTriggerNoteTitle) {
            Text(
                text = s.powerTriggerNoteBody,
                style = MaterialTheme.typography.bodySmall,
                color = AceColors.TextMuted,
                lineHeight = 18.sp
            )
        }
    }
}
