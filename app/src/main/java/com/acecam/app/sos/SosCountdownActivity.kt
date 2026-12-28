package com.acecam.app.sos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.acecam.app.AceCamApp
import com.acecam.app.service.RecordingService
import com.acecam.app.ui.i18n.AppLanguage
import com.acecam.app.ui.i18n.LocalAceStrings
import com.acecam.app.ui.i18n.stringsFor
import com.acecam.app.ui.theme.AceCamTheme
import com.acecam.app.ui.theme.AceColors

/**
 * Translucent, excluded-from-recents SOS countdown & foreground dispatch bridge Activity.
 *
 * - During countdown: displays a huge Cancel button and instant Send Now button.
 * - During Stage 1 GPS + WhatsApp + optional local-only auto-record launch: stays briefly visible
 *   in foreground so Android 14–16 BAL & FOREGROUND_SERVICE_TYPE_CAMERA rules NEVER block dispatch.
 * - Locking the screen does NOT cancel the countdown because the timer lives in SosDispatchService.
 */
class SosCountdownActivity : ComponentActivity() {

    override fun onStart() {
        super.onStart()
        SosStateHolder.isForegroundSosActivityVisible = true
    }

    override fun onStop() {
        SosStateHolder.isForegroundSosActivityVisible = false
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)

        val settings = AceCamApp.settingsRepository(this)
        val initialLangCode = settings.getAppLanguageCodeSync()
        val langFlow = settings.appLanguageCodeFlow

        setContent {
            val langCode by langFlow.collectAsStateWithLifecycle(initialValue = initialLangCode)
            val language = remember(langCode) {
                AppLanguage.fromCode(langCode) ?: AppLanguage.defaultForLocale()
            }
            val strings = remember(language) { stringsFor(language) }
            val layoutDirection = if (language == AppLanguage.ARABIC) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }
            val sosState by SosStateHolder.state.collectAsStateWithLifecycle()

            LaunchedEffect(Unit) {
                SosStateHolder.autoRecordStartEvent.collect {
                    runCatching { RecordingService.start(this@SosCountdownActivity) }
                }
            }

            LaunchedEffect(Unit) {
                SosStateHolder.whatsAppLaunchIntent.collect { intent ->
                    runCatching { startActivity(intent) }
                    finish()
                }
            }

            LaunchedEffect(sosState.isCountdownActive, sosState.keepOverlayVisible) {
                if (!sosState.isCountdownActive && !sosState.keepOverlayVisible) {
                    finish()
                }
            }

            CompositionLocalProvider(
                LocalAceStrings provides strings,
                LocalLayoutDirection provides layoutDirection
            ) {
                AceCamTheme {
                    SosCountdownOverlay(
                        isDispatching = sosState.keepOverlayVisible && !sosState.isCountdownActive,
                        remainingSeconds = sosState.countdownRemainingSec,
                        onCancel = {
                            SosDispatchService.cancelCountdown(applicationContext)
                            finish()
                        },
                        onSendNow = {
                            // Keep Activity briefly alive for foreground auto-record / WhatsApp handoff;
                            // closes immediately before Stage 1 GPS whenever WhatsApp is OFF.
                            SosDispatchService.dispatchNow(
                                context = applicationContext,
                                activityAlreadyLaunched = true
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SosCountdownOverlay(
    isDispatching: Boolean,
    remainingSeconds: Int,
    onCancel: () -> Unit,
    onSendNow: () -> Unit
) {
    val s = LocalAceStrings.current
    BackHandler(enabled = !isDispatching, onBack = onCancel)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = AceColors.Surface,
            border = BorderStroke(1.5.dp, AceColors.RecordRed.copy(alpha = 0.6f))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = s.sosCountdownTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = AceColors.RecordRed,
                    textAlign = TextAlign.Center
                )

                if (isDispatching) {
                    Spacer(modifier = Modifier.height(8.dp))
                    CircularProgressIndicator(
                        color = AceColors.RecordRed,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = s.sosDispatchingStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Text(
                        text = remainingSeconds.coerceAtLeast(0).toString(),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 64.sp,
                        color = AceColors.TextPrimary
                    )

                    Text(
                        text = s.sosCountdownSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Button(
                        onClick = onCancel,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AceColors.SurfaceElevated,
                            contentColor = AceColors.TextPrimary
                        ),
                        border = BorderStroke(1.dp, AceColors.TextPrimary.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = s.sosCountdownCancel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    OutlinedButton(
                        onClick = onSendNow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AceColors.RecordRed.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AceColors.RecordRed)
                    ) {
                        Text(
                            text = s.sosCountdownSendNow,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
    }
}
