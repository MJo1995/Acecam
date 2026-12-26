package com.acecam.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.acecam.app.ui.i18n.AppLanguage
import com.acecam.app.ui.i18n.LocalAceStrings
import com.acecam.app.ui.theme.AceColors

@Composable
fun OnboardingScreen(
    language: AppLanguage,
    hasCameraPermission: Boolean,
    hasPinnedWidget: Boolean,
    hasSosPinnedWidget: Boolean,
    isBatteryUnrestricted: Boolean,
    isNotificationVisible: Boolean,
    onSelectLanguage: (AppLanguage) -> Unit,
    onRequestPermissions: () -> Unit,
    onPinWidget: () -> Unit,
    onPinSosWidget: () -> Unit,
    onRequestBatteryUnrestricted: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onContinue: () -> Unit
) {
    val s = LocalAceStrings.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AceColors.Background)
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        // Top header with instant Arabic / English toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "AceCam",
                style = MaterialTheme.typography.headlineMedium,
                color = AceColors.TextPrimary
            )
            LanguagePill(
                selected = language,
                onSelect = onSelectLanguage
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Simple personal-safety & offline purpose card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = AceColors.Surface,
                border = BorderStroke(1.dp, AceColors.Border)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = s.onboardingTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = AceColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = s.onboardingPurpose,
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextSecondary,
                        lineHeight = 20.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = s.onboardingStepsHeader,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = AceColors.TextMuted
            )

            // Step 1: Camera & Microphone Permissions
            SetupStepCard(
                title = s.onboardingStep1Title,
                description = s.onboardingStep1Desc,
                actionLabel = s.onboardingStep1Action,
                isDone = hasCameraPermission,
                doneLabel = s.onboardingDoneBadge,
                onAction = onRequestPermissions
            )

            // Step 2: 1x1 Home Screen Widget
            SetupStepCard(
                title = s.onboardingStep2Title,
                description = s.onboardingStep2Desc,
                actionLabel = s.onboardingStep2Action,
                isDone = hasPinnedWidget,
                doneLabel = s.onboardingDoneBadge,
                onAction = onPinWidget
            )

            // Step 3: Battery Unrestricted
            SetupStepCard(
                title = s.onboardingStep3Title,
                description = s.onboardingStep3Desc,
                actionLabel = s.onboardingStep3Action,
                isDone = isBatteryUnrestricted,
                doneLabel = s.onboardingDoneBadge,
                onAction = onRequestBatteryUnrestricted
            )

            // Step 4: Optional Hide Recording Notification
            SetupStepCard(
                title = s.onboardingStep4Title,
                description = s.onboardingStep4Desc,
                actionLabel = s.onboardingStep4Action,
                isDone = !isNotificationVisible,
                doneLabel = s.notificationHidden,
                badgeOverride = if (isNotificationVisible) s.onboardingOptionalBadge else null,
                onAction = onOpenNotificationSettings
            )

            // Step 5: Optional 1x1 SOS Widget
            SetupStepCard(
                title = s.onboardingStep5Title,
                description = s.onboardingStep5Desc,
                actionLabel = s.onboardingStep5Action,
                isDone = hasSosPinnedWidget,
                doneLabel = s.onboardingDoneBadge,
                badgeOverride = if (!hasSosPinnedWidget) s.onboardingOptionalBadge else null,
                onAction = onPinSosWidget
            )

            Text(
                text = s.onboardingRecentsNote,
                style = MaterialTheme.typography.bodySmall,
                color = AceColors.TextMuted,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = onContinue,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AceColors.TextPrimary,
                contentColor = AceColors.Background
            )
        ) {
            Text(
                text = s.onboardingStartButton,
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

@Composable
private fun LanguagePill(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(AceColors.Surface)
            .border(1.dp, AceColors.Border, RoundedCornerShape(10.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        listOf(AppLanguage.ARABIC, AppLanguage.ENGLISH).forEach { lang ->
            val isSelected = selected == lang
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (isSelected) AceColors.SurfaceElevated else Color.Transparent)
                    .clickable { onSelect(lang) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = lang.nativeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) AceColors.TextPrimary else AceColors.TextMuted
                )
            }
        }
    }
}

@Composable
private fun SetupStepCard(
    title: String,
    description: String,
    actionLabel: String,
    isDone: Boolean,
    doneLabel: String,
    badgeOverride: String? = null,
    onAction: () -> Unit
) {
    val isPendingRequired = !isDone && badgeOverride == null
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = AceColors.Surface,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isDone -> AceColors.SuccessGreen.copy(alpha = 0.35f)
                isPendingRequired -> AceColors.AmberFlash.copy(alpha = 0.6f)
                else -> AceColors.Border
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = AceColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = AceColors.TextMuted,
                    lineHeight = 18.sp
                )
            }

            if (isDone) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = AceColors.SuccessGreen.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, AceColors.SuccessGreen.copy(alpha = 0.35f)),
                    modifier = Modifier.clickable(onClick = onAction)
                ) {
                    Text(
                        text = doneLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = AceColors.SuccessGreen,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(
                                if (isPendingRequired) AceColors.AmberFlash.copy(alpha = 0.14f)
                                else AceColors.SurfaceElevated
                            )
                            .border(
                                1.dp,
                                if (isPendingRequired) AceColors.AmberFlash.copy(alpha = 0.65f)
                                else AceColors.TextPrimary.copy(alpha = 0.25f),
                                RoundedCornerShape(9.dp)
                            )
                            .clickable(onClick = onAction)
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isPendingRequired) AceColors.AmberFlash else AceColors.TextPrimary
                        )
                    }
                    if (badgeOverride != null) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = badgeOverride,
                            style = MaterialTheme.typography.labelMedium,
                            fontSize = 10.sp,
                            color = AceColors.TextMuted
                        )
                    }
                }
            }
        }
    }
}
