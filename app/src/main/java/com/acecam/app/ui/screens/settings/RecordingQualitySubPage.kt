package com.acecam.app.ui.screens.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.acecam.app.camera.AutoSplitInterval
import com.acecam.app.camera.BitrateTier
import com.acecam.app.camera.VideoCodec
import com.acecam.app.camera.VideoFps
import com.acecam.app.ui.i18n.LocalAceStrings
import java.util.Locale

@Composable
internal fun RecordingQualitySubPage(
    state: SettingsUiState,
    actions: SettingsActions,
    onBack: () -> Unit,
    onOpenDrawer: () -> Unit
) {
    val s = LocalAceStrings.current
    val config = state.config
    val cameraInfo = state.cameraInfo
    val isRecording = state.isRecording
    val bitrateMbps = "%.1f".format(Locale.US, config.computeVideoBitrate() / 1_000_000.0)

    SubPageContainer(
        title = s.settingsHubRecordingTitle,
        onBack = onBack,
        onOpenDrawer = onOpenDrawer
    ) {
        SettingsCard(title = s.videoQualitySectionTitle) {
            SettingLabel(
                title = s.frameRateLabel,
                subtitle = if (!cameraInfo.supports60FpsForSelection) s.fps60Unavailable else null
            )
            OptionRow(
                options = VideoFps.entries.map { fps ->
                    Triple(
                        fps.label,
                        config.fps == fps,
                        !isRecording && (fps != VideoFps.FPS_60 || cameraInfo.supports60FpsForSelection)
                    )
                },
                onSelectIndex = { actions.onSelectFps(VideoFps.entries[it]) }
            )

            Spacer(modifier = Modifier.height(14.dp))

            SettingLabel(
                title = s.codecLabel,
                subtitle = if (cameraInfo.supportsHevc) s.hevcSavingsSubtitle else s.hevcUnavailableSubtitle
            )
            OptionRow(
                options = VideoCodec.entries.map { codec ->
                    val enabled = !isRecording && (codec != VideoCodec.HEVC || cameraInfo.supportsHevc)
                    Triple(codec.label, config.codec == codec, enabled)
                },
                onSelectIndex = { actions.onSelectCodec(VideoCodec.entries[it]) }
            )

            Spacer(modifier = Modifier.height(14.dp))

            SettingLabel(
                title = s.bitrateLabel,
                subtitle = s.currentTargetLabel(bitrateMbps)
            )
            OptionRow(
                options = BitrateTier.entries.map { tier ->
                    Triple(s.bitrateLabelFor(tier), config.bitrateTier == tier, !isRecording)
                },
                onSelectIndex = { actions.onSelectBitrateTier(BitrateTier.entries[it]) }
            )
        }

        SettingsCard(title = s.autoSplitSectionTitle) {
            SettingLabel(
                title = s.segmentDurationLabel,
                subtitle = s.segmentDurationSubtitle
            )
            OptionRow(
                options = AutoSplitInterval.entries.map { interval ->
                    Triple(s.autoSplitLabelFor(interval), config.autoSplit == interval, !isRecording)
                },
                onSelectIndex = { actions.onSelectAutoSplit(AutoSplitInterval.entries[it]) }
            )
        }
    }
}
