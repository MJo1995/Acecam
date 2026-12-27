package com.acecam.app.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.acecam.app.R
import com.acecam.app.camera.CameraLens
import com.acecam.app.camera.RecordingConfig
import com.acecam.app.camera.VideoResolution
import com.acecam.app.service.RecordingRuntimeState
import com.acecam.app.service.RecordingService
import com.acecam.app.sos.SosRuntimeState
import com.acecam.app.storage.PrivateStorageManager
import com.acecam.app.ui.DeviceCameraInfo
import com.acecam.app.ui.i18n.LocalAceStrings
import com.acecam.app.ui.theme.AceColors

@Composable
fun RecordScreen(
    config: RecordingConfig,
    runtimeState: RecordingRuntimeState,
    sosRuntimeState: SosRuntimeState,
    cameraInfo: DeviceCameraInfo,
    freeBytes: Long,
    showWidgetSuggestion: Boolean,
    onAddWidget: () -> Unit,
    onDismissWidgetSuggestion: () -> Unit,
    onStopSosLive: () -> Unit,
    onToggleRecord: () -> Unit,
    onSelectLens: (CameraLens) -> Unit,
    onSelectResolution: (VideoResolution) -> Unit,
    onToggleAudio: () -> Unit,
    onToggleFlash: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val s = LocalAceStrings.current
    val isRecording = runtimeState.isRecording
    val isBusy = runtimeState.isRecording || runtimeState.isStarting
    val availableResolutions = if (config.lens == CameraLens.BACK) {
        cameraInfo.backResolutions
    } else {
        cameraInfo.frontResolutions
    }

    val flashSupported = if (isRecording) {
        runtimeState.isTorchAvailable
    } else {
        config.lens == CameraLens.BACK && cameraInfo.backHasFlash
    }
    val flashOn = if (isRecording) runtimeState.isTorchOn else config.torchEnabled

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AceColors.Background)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Minimal top header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "AceCam",
                    style = MaterialTheme.typography.headlineMedium,
                    color = AceColors.TextPrimary
                )
                Text(
                    text = s.developerSignature,
                    style = MaterialTheme.typography.labelSmall,
                    color = AceColors.TextMuted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onOpenAbout)
                        .padding(vertical = 2.dp)
                )
            }
            StatusPill(
                isRecording = isRecording,
                isStarting = runtimeState.isStarting,
                segmentIndex = runtimeState.segmentIndex
            )
        }

        if (sosRuntimeState.isLiveTrackingActive) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = AceColors.RecordRedSoft,
                border = BorderStroke(1.dp, AceColors.RecordRed.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = s.sosLiveBannerText(sosRuntimeState.liveUpdatesSent),
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(AceColors.RecordRed)
                            .clickable(onClick = onStopSosLive)
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = s.sosLiveStopButton,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Timer & status telemetry
        Text(
            text = if (isRecording) {
                RecordingService.formatElapsed(runtimeState.elapsedSeconds)
            } else {
                "00:00"
            },
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Light,
            fontSize = 48.sp,
            color = if (isRecording) AceColors.TextPrimary else AceColors.TextMuted,
            letterSpacing = 1.sp
        )

        Spacer(modifier = Modifier.height(8.dp))

        val subtitle = if (isRecording) {
            val sizeLabel = PrivateStorageManager.formatBytes(runtimeState.currentFileBytes)
            "${runtimeState.activeQualitySummary}  •  $sizeLabel"
        } else {
            val bytesPerMin = config.estimateBytesPerMinute().coerceAtLeast(1L)
            val usableBytes = (freeBytes - PrivateStorageManager.MIN_FREE_BYTES).coerceAtLeast(0L)
            val estMins = usableBytes / bytesPerMin
            val timeStr = formatEstMinutes(estMins)
            "${PrivateStorageManager.formatBytes(freeBytes)} ${s.freeSuffix}  •  ~$timeStr"
        }

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = AceColors.TextSecondary
        )

        Spacer(modifier = Modifier.height(34.dp))

        // Center minimalist record/stop button
        RecordButton(
            isRecording = isRecording,
            isStarting = runtimeState.isStarting,
            onClick = onToggleRecord
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = when {
                runtimeState.isStarting -> s.hintStartingCamera
                isRecording -> s.hintSafeToLock
                else -> s.hintHeadless
            },
            style = MaterialTheme.typography.bodySmall,
            color = AceColors.TextMuted
        )

        Spacer(modifier = Modifier.weight(1f))

        // Subtle, dismissible 1x1 Home Screen Widget suggestion (amber stroke matching pending setup items)
        if (showWidgetSuggestion) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                shape = RoundedCornerShape(14.dp),
                color = AceColors.Surface,
                border = BorderStroke(1.dp, AceColors.AmberFlash.copy(alpha = 0.65f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_widgets),
                        contentDescription = null,
                        tint = AceColors.AmberFlash,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = s.widgetBannerText,
                        style = MaterialTheme.typography.bodySmall,
                        color = AceColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(AceColors.AmberFlash.copy(alpha = 0.14f))
                            .border(1.dp, AceColors.AmberFlash.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                            .clickable(onClick = onAddWidget)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = s.widgetBannerAdd,
                            style = MaterialTheme.typography.labelMedium,
                            color = AceColors.AmberFlash
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismissWidgetSuggestion)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = s.widgetBannerDismissDesc,
                            tint = AceColors.TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        // Compact minimal controls card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = AceColors.Surface,
            border = BorderStroke(1.dp, AceColors.Border)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Camera lens selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CameraLens.entries.forEach { lens ->
                        val selected = (if (isRecording) runtimeState.activeLens else config.lens) == lens
                        SegmentedOption(
                            label = s.lensButtonLabel(lens),
                            selected = selected,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f),
                            onClick = { onSelectLens(lens) }
                        )
                    }
                }

                // Resolution selector (dynamically matches lens capabilities)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableResolutions.forEach { res ->
                        SegmentedOption(
                            label = res.label,
                            selected = config.resolution == res,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f),
                            onClick = { onSelectResolution(res) }
                        )
                    }
                }

                // Audio & Flash quick toggles (Flash stays interactive live during back-cam recording!)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickToggleButton(
                        iconRes = if (config.recordAudio) R.drawable.ic_mic_on else R.drawable.ic_mic_off,
                        label = if (config.recordAudio) s.audioOn else s.muted,
                        active = config.recordAudio,
                        activeTint = AceColors.TextPrimary,
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f),
                        onClick = onToggleAudio
                    )

                    QuickToggleButton(
                        iconRes = if (flashOn && flashSupported) R.drawable.ic_flash_on else R.drawable.ic_flash_off,
                        label = when {
                            !flashSupported -> s.noFlash
                            flashOn -> s.flashOn
                            else -> s.flashOff
                        },
                        active = flashOn && flashSupported,
                        activeTint = AceColors.AmberFlash,
                        enabled = flashSupported && !runtimeState.isStarting,
                        modifier = Modifier.weight(1f),
                        onClick = onToggleFlash
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusPill(isRecording: Boolean, isStarting: Boolean, segmentIndex: Int) {
    val s = LocalAceStrings.current
    val infinite = rememberInfiniteTransition(label = "rec_dot")
    val alpha by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rec_dot_alpha"
    )

    val label = when {
        isStarting -> s.statusStarting
        isRecording && segmentIndex > 1 -> "${s.statusRecPartPrefix}$segmentIndex"
        isRecording -> s.statusRec
        else -> s.statusIdle
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (isRecording) AceColors.RecordRedSoft else AceColors.Surface,
        border = BorderStroke(1.dp, if (isRecording) AceColors.RecordRed.copy(alpha = 0.5f) else AceColors.Border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(
                        if (isRecording) AceColors.RecordRed.copy(alpha = alpha)
                        else AceColors.TextMuted
                    )
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (isRecording) AceColors.RecordRed else AceColors.TextSecondary,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun RecordButton(
    isRecording: Boolean,
    isStarting: Boolean,
    onClick: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infinite.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val innerSize by animateDpAsState(
        targetValue = if (isRecording) 34.dp else 72.dp,
        animationSpec = tween(220),
        label = "inner_size"
    )
    val innerCorner by animateDpAsState(
        targetValue = if (isRecording) 10.dp else 36.dp,
        animationSpec = tween(220),
        label = "inner_corner"
    )
    val ringColor by animateColorAsState(
        targetValue = if (isRecording) AceColors.RecordRed else AceColors.TextPrimary,
        animationSpec = tween(220),
        label = "ring_color"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(124.dp)
    ) {
        if (isRecording) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(AceColors.RecordRedSoft)
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(100.dp)
                .clip(CircleShape)
                .border(width = 3.dp, color = ringColor, shape = CircleShape)
                .clickable(enabled = !isStarting, onClick = onClick)
        ) {
            Box(
                modifier = Modifier
                    .size(innerSize)
                    .clip(RoundedCornerShape(innerCorner))
                    .background(AceColors.RecordRed)
            )
        }
    }
}

@Composable
private fun SegmentedOption(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = when {
        selected -> AceColors.SurfaceElevated
        else -> Color.Transparent
    }
    val border = when {
        selected -> AceColors.TextPrimary.copy(alpha = 0.35f)
        else -> AceColors.Border
    }
    val textColor = when {
        !enabled && !selected -> AceColors.TextMuted.copy(alpha = 0.55f)
        selected -> AceColors.TextPrimary
        else -> AceColors.TextSecondary
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = textColor
        )
    }
}

@Composable
private fun QuickToggleButton(
    @DrawableRes iconRes: Int,
    label: String,
    active: Boolean,
    activeTint: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = if (active && enabled) AceColors.SurfaceElevated else Color.Transparent
    val border = if (active && enabled) activeTint.copy(alpha = 0.45f) else AceColors.Border
    val contentColor = when {
        !enabled -> AceColors.TextMuted.copy(alpha = 0.45f)
        active -> activeTint
        else -> AceColors.TextSecondary
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp)
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor
        )
    }
}

private fun formatEstMinutes(minutes: Long): String {
    if (minutes <= 0L) return "0m"
    val h = minutes / 60L
    val m = minutes % 60L
    return if (h > 0L) "${h}h ${m}m" else "${m}m"
}
