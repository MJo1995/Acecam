package com.acecam.app.camera

import android.media.MediaRecorder

enum class CameraLens(val label: String) {
    BACK("Back"),
    FRONT("Front")
}

enum class VideoResolution(val width: Int, val height: Int, val label: String) {
    HD_720P(1280, 720, "720p"),
    FHD_1080P(1920, 1080, "1080p"),
    UHD_4K(3840, 2160, "4K")
}

enum class VideoFps(val value: Int, val label: String) {
    FPS_30(30, "30 fps"),
    FPS_60(60, "60 fps")
}

enum class VideoCodec(val label: String, val encoder: Int) {
    H264("H.264", MediaRecorder.VideoEncoder.H264),
    HEVC("H.265", MediaRecorder.VideoEncoder.HEVC)
}

enum class BitrateTier(val label: String, val multiplier: Float) {
    BALANCED("Balanced", 1.0f),
    HIGH("High", 1.35f)
}

enum class AutoSplitInterval(val minutes: Int, val label: String) {
    OFF(0, "Off"),
    MIN_5(5, "5 min"),
    MIN_10(10, "10 min"),
    MIN_15(15, "15 min"),
    MIN_30(30, "30 min");

    val durationMs: Int
        get() = minutes * 60 * 1000
}

data class RecordingConfig(
    val lens: CameraLens = CameraLens.BACK,
    val resolution: VideoResolution = VideoResolution.HD_720P,
    val fps: VideoFps = VideoFps.FPS_30,
    val codec: VideoCodec = VideoCodec.H264,
    val bitrateTier: BitrateTier = BitrateTier.BALANCED,
    val recordAudio: Boolean = true,
    val torchEnabled: Boolean = false,
    val autoSplit: AutoSplitInterval = AutoSplitInterval.MIN_15
) {
    fun computeVideoBitrate(): Int = computeVideoBitrate(resolution, fps, codec, bitrateTier)

    fun estimateBytesPerMinute(): Long {
        val videoBps = computeVideoBitrate().toLong()
        val audioBps = if (recordAudio) AUDIO_BITRATE_BPS.toLong() else 0L
        return ((videoBps + audioBps) / 8L) * 60L
    }

    companion object {
        const val AUDIO_BITRATE_BPS = 192_000
        const val AUDIO_SAMPLE_RATE = 48_000

        /**
         * Computes a crisp, hardware-friendly video bitrate in bits per second.
         * HEVC achieves equivalent visual quality at ~72% of H.264 bitrate.
         */
        fun computeVideoBitrate(
            resolution: VideoResolution,
            fps: VideoFps,
            codec: VideoCodec,
            tier: BitrateTier
        ): Int {
            val baseH264Bps = when (resolution) {
                VideoResolution.HD_720P -> if (fps == VideoFps.FPS_60) 10_000_000 else 7_000_000
                VideoResolution.FHD_1080P -> if (fps == VideoFps.FPS_60) 22_000_000 else 14_000_000
                VideoResolution.UHD_4K -> if (fps == VideoFps.FPS_60) 52_000_000 else 36_000_000
            }
            val codecFactor = if (codec == VideoCodec.HEVC) 0.72f else 1.0f
            return (baseH264Bps * codecFactor * tier.multiplier).toInt()
        }
    }
}
