package com.acecam.app.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.acecam.app.ui.i18n.LocalAceStrings
import com.acecam.app.ui.theme.AceColors

@Composable
internal fun BatteryAlertSubPage(
    state: SettingsUiState,
    actions: SettingsActions,
    onBack: () -> Unit,
    onOpenDrawer: () -> Unit
) {
    val s = LocalAceStrings.current
    val sosConfig = state.sosConfig

    SubPageContainer(
        title = s.settingsHubBatteryTitle,
        onBack = onBack,
        onOpenDrawer = onOpenDrawer
    ) {
        SettingsCard(title = s.batteryAlertSectionTitle) {
            SettingLabel(
                title = s.batteryAlertToggleLabel,
                subtitle = s.batteryAlertToggleSubtitle
            )
            OptionRow(
                options = listOf(
                    Triple(s.toggleOn, sosConfig.batteryAlertEnabled, true),
                    Triple(s.toggleOff, !sosConfig.batteryAlertEnabled, true)
                ),
                onSelectIndex = { actions.onSetBatteryAlertEnabled(it == 0) }
            )

            if (sosConfig.batteryAlertEnabled) {
                Spacer(modifier = Modifier.height(14.dp))

                SettingLabel(title = s.batteryAlertThresholdLabel)
                val thresholds = listOf(10, 15, 20)
                OptionRow(
                    options = thresholds.map { pct ->
                        Triple("$pct%", sosConfig.batteryAlertThresholdPercent == pct, true)
                    },
                    onSelectIndex = { actions.onSelectBatteryThreshold(thresholds[it]) }
                )

                Spacer(modifier = Modifier.height(14.dp))

                SettingLabel(
                    title = s.batteryAlertSmsLabel,
                    subtitle = s.batteryAlertSmsSubtitle
                )
                OptionRow(
                    options = listOf(
                        Triple(s.toggleOn, sosConfig.batteryAlertSendSms, true),
                        Triple(s.toggleOff, !sosConfig.batteryAlertSendSms, true)
                    ),
                    onSelectIndex = { actions.onSetBatteryAlertSendSms(it == 0) }
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = actions.onTestBatteryAlert,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AceColors.Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AceColors.TextPrimary)
                ) {
                    Text(s.batteryAlertTestButton)
                }
            }
        }
    }
}
