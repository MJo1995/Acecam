package com.acecam.app.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaRecorder
import android.util.Range
import android.util.Size
import android.view.Surface

data class ResolvedCameraProfile(
    val cameraId: String,
    val lens: CameraLens,
    val width: Int,
    val height: Int,
    val fps: Int,
    val fpsRange: Range<Int>,
    val sensorOrientation: Int,
    val hasFlash: Boolean,
    val supportsContinuousVideoAf: Boolean,
    val supportsOis: Boolean,
    val supportsEis: Boolean
)

class CameraCapabilitiesHelper(context: Context) {

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    fun findCameraId(lens: CameraLens): String? = runCatching {
        val targetFacing = when (lens) {
            CameraLens.BACK -> CameraCharacteristics.LENS_FACING_BACK
            CameraLens.FRONT -> CameraCharacteristics.LENS_FACING_FRONT
        }
        val matchingIds = cameraManager.cameraIdList.filter { id ->
            val chars = cameraManager.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.LENS_FACING) == targetFacing
        }
        // Prefer standard BACKWARD_COMPATIBLE logical cameras (skips auxiliary depth/macro sensors)
        matchingIds.firstOrNull { id ->
            val caps = cameraManager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
            caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE)
        } ?: matchingIds.firstOrNull()
    }.getOrNull()

    fun hasFlash(lens: CameraLens): Boolean = runCatching {
        val id = findCameraId(lens) ?: return@runCatching false
        val chars = cameraManager.getCameraCharacteristics(id)
        chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
    }.getOrDefault(false)

    fun supportsHevcEncoding(): Boolean = runCatching {
        val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        codecs.any { info ->
            info.isEncoder && info.supportedTypes.any {
                it.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true)
            }
        }
    }.getOrDefault(false)

    fun supportedResolutions(lens: CameraLens): List<VideoResolution> = runCatching {
        val id = findCameraId(lens)
            ?: return@runCatching listOf(VideoResolution.HD_720P, VideoResolution.FHD_1080P)
        val chars = cameraManager.getCameraCharacteristics(id)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?: return@runCatching listOf(VideoResolution.HD_720P, VideoResolution.FHD_1080P)
        val sizes = map.getOutputSizes(MediaRecorder::class.java)?.toSet() ?: emptySet()
        val supported = VideoResolution.entries.filter { res ->
            sizes.any { it.width == res.width && it.height == res.height }
        }
        supported.ifEmpty { listOf(VideoResolution.HD_720P, VideoResolution.FHD_1080P) }
    }.getOrDefault(listOf(VideoResolution.HD_720P, VideoResolution.FHD_1080P))

    fun supports60Fps(lens: CameraLens, resolution: VideoResolution): Boolean = runCatching {
        val id = findCameraId(lens) ?: return@runCatching false
        val chars = cameraManager.getCameraCharacteristics(id)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?: return@runCatching false
        val size = Size(resolution.width, resolution.height)
        val minFrameDurationNs = map.getOutputMinFrameDuration(MediaRecorder::class.java, size)
        val fpsRanges =
            chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES) ?: emptyArray()
        val has60Range = fpsRanges.any { it.upper >= 60 }
        val sizeCanDo60 = minFrameDurationNs in 1L..17_500_000L
        has60Range && sizeCanDo60
    }.getOrDefault(false)

    /**
     * Resolves a safe, guaranteed-supported camera configuration on the physical device,
     * falling back gracefully (e.g. front camera 4K/60fps -> 1080p@30fps).
     */
    fun resolveProfile(config: RecordingConfig): ResolvedCameraProfile? = runCatching {
        val cameraId = findCameraId(config.lens) ?: return@runCatching null
        val chars = cameraManager.getCameraCharacteristics(cameraId)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?: return@runCatching null
        val outputSizes = map.getOutputSizes(MediaRecorder::class.java)?.toList().orEmpty()

        val chosenSize = pickBestSize(outputSizes, config.resolution)
        val canDoRequestedFps = if (config.fps == VideoFps.FPS_60) {
            supports60Fps(config.lens, resolutionForSize(chosenSize))
        } else {
            true
        }
        val actualFps = if (canDoRequestedFps) config.fps.value else 30

        val availableRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.toList().orEmpty()
        val fpsRange = pickBestFpsRange(availableRanges, actualFps)

        val sensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        val afModes = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: IntArray(0)
        val supportsContinuousAf =
            afModes.contains(CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_VIDEO)

        val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
            ?: IntArray(0)
        val supportsOis = oisModes.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON)

        val eisModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
            ?: IntArray(0)
        val supportsEis = eisModes.contains(CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_ON)

        ResolvedCameraProfile(
            cameraId = cameraId,
            lens = config.lens,
            width = chosenSize.width,
            height = chosenSize.height,
            fps = actualFps,
            fpsRange = fpsRange,
            sensorOrientation = sensorOrientation,
            hasFlash = hasFlash,
            supportsContinuousVideoAf = supportsContinuousAf,
            supportsOis = supportsOis,
            supportsEis = supportsEis
        )
    }.getOrNull()

    private fun pickBestSize(available: List<Size>, requested: VideoResolution): Size {
        available.firstOrNull { it.width == requested.width && it.height == requested.height }
            ?.let { return it }

        val fallbacks = listOf(
            Size(1920, 1080),
            Size(1280, 720)
        )
        for (candidate in fallbacks) {
            if (candidate.width <= requested.width) {
                available.firstOrNull { it.width == candidate.width && it.height == candidate.height }
                    ?.let { return it }
            }
        }
        return available.firstOrNull { it.width <= 1920 && it.height <= 1080 }
            ?: available.firstOrNull()
            ?: Size(1280, 720)
    }

    private fun pickBestFpsRange(ranges: List<Range<Int>>, targetFps: Int): Range<Int> {
        ranges.firstOrNull { it.lower == targetFps && it.upper == targetFps }?.let { return it }
        ranges.filter { it.upper == targetFps }
            .maxByOrNull { it.lower }
            ?.let { return it }
        return Range(targetFps, targetFps)
    }

    private fun resolutionForSize(size: Size): VideoResolution = when {
        size.width >= 3840 -> VideoResolution.UHD_4K
        size.width >= 1920 -> VideoResolution.FHD_1080P
        else -> VideoResolution.HD_720P
    }

    companion object {
        /**
         * Computes the MP4 rotation metadata hint for both Portrait and Landscape orientations.
         * Uses raw integer rotation values (0=0°, 1=90°, 2=180°, 3=270°) matching Surface.ROTATION_*.
         */
        fun computeOrientationHint(
            sensorOrientation: Int,
            lens: CameraLens,
            displayRotation: Int
        ): Int {
            val deviceDegrees = when (displayRotation) {
                Surface.ROTATION_0, 0 -> 0
                Surface.ROTATION_90, 1 -> 90
                Surface.ROTATION_180, 2 -> 180
                Surface.ROTATION_270, 3 -> 270
                else -> 0
            }
            return when (lens) {
                CameraLens.BACK -> (sensorOrientation - deviceDegrees + 360) % 360
                CameraLens.FRONT -> (sensorOrientation + deviceDegrees) % 360
            }
        }
    }
}
