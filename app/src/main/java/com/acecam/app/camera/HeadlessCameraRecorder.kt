package com.acecam.app.camera

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.hardware.display.DisplayManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Display
import android.view.Surface
import com.acecam.app.BuildConfig
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Headless Camera2 + MediaRecorder video recorder.
 * Captures directly from the ISP into MediaRecorder's hardware Surface with NO preview Surface,
 * allowing rock-solid, low-power background and screen-off recording on Android 14–16 / ColorOS 16.
 */
class HeadlessCameraRecorder(
    private val context: Context,
    private val onSegmentStarted: (file: File, segmentIndex: Int) -> Unit,
    private val onError: (message: String) -> Unit
) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val isReleased = AtomicBoolean(false)

    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null
    private val sessionExecutor = Executors.newSingleThreadExecutor()

    @Volatile private var cameraDevice: CameraDevice? = null
    @Volatile private var captureSession: CameraCaptureSession? = null
    private var captureRequestBuilder: CaptureRequest.Builder? = null
    @Volatile private var mediaRecorder: MediaRecorder? = null

    private var activeProfile: ResolvedCameraProfile? = null
    @Volatile private var torchEnabled: Boolean = false
    @Volatile private var recordingStartedAtMs: Long = 0L

    @Volatile private var currentFile: File? = null
    private var pendingNextFile: File? = null
    private var nextFileProvider: ((segmentIndex: Int) -> File)? = null
    private var segmentIndex: Int = 1

    val currentOutputFile: File?
        get() = currentFile

    @SuppressLint("MissingPermission")
    fun start(
        config: RecordingConfig,
        profile: ResolvedCameraProfile,
        initialFile: File,
        createNextSegmentFile: (segmentIndex: Int) -> File,
        onStarted: () -> Unit
    ) {
        isReleased.set(false)
        activeProfile = profile
        torchEnabled = config.torchEnabled && profile.hasFlash
        currentFile = initialFile
        pendingNextFile = null
        nextFileProvider = createNextSegmentFile
        segmentIndex = 1

        val thread = HandlerThread("AceCam-CameraThread").also { it.start() }
        backgroundThread = thread
        val handler = Handler(thread.looper)
        backgroundHandler = handler

        try {
            val recorder = buildMediaRecorder(config, profile, initialFile)
            mediaRecorder = recorder

            cameraManager.openCamera(
                profile.cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        if (isReleased.get()) {
                            camera.close()
                            return
                        }
                        cameraDevice = camera
                        createRecordingSession(camera, recorder, profile, onStarted)
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        debugLog("Camera disconnected by system")
                        camera.close()
                        cameraDevice = null
                        onError("Camera was disconnected (another app or Face Unlock claimed it).")
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        debugLog("CameraDevice error: $error")
                        camera.close()
                        cameraDevice = null
                        val reason = when (error) {
                            ERROR_CAMERA_IN_USE -> "Camera is already in use by another app."
                            ERROR_MAX_CAMERAS_IN_USE -> "Camera hardware busy."
                            ERROR_CAMERA_DISABLED -> "Camera is disabled by device policy."
                            else -> "Camera hardware error ($error)."
                        }
                        onError(reason)
                    }
                },
                handler
            )
        } catch (e: Exception) {
            debugLog("Failed to initialize headless recording: ${e.javaClass.simpleName}")
            stopAndRelease()
            onError("Failed to start camera. Check if another app is using it.")
        }
    }

    private fun buildMediaRecorder(
        config: RecordingConfig,
        profile: ResolvedCameraProfile,
        outputFile: File
    ): MediaRecorder {
        if (!config.recordAudio) {
            return prepareRecorder(config, profile, outputFile, audioChannels = 0, useMicFallback = false)
        }
        return try {
            prepareRecorder(config, profile, outputFile, audioChannels = 2, useMicFallback = false)
        } catch (e: Exception) {
            debugLog("Stereo CAMCORDER prepare failed (${e.javaClass.simpleName}); retrying mono MIC fallback")
            prepareRecorder(config, profile, outputFile, audioChannels = 1, useMicFallback = true)
        }
    }

    private fun prepareRecorder(
        config: RecordingConfig,
        profile: ResolvedCameraProfile,
        outputFile: File,
        audioChannels: Int,
        useMicFallback: Boolean
    ): MediaRecorder {
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        val resolvedResolution = when {
            profile.width >= 3840 -> VideoResolution.UHD_4K
            profile.width >= 1920 -> VideoResolution.FHD_1080P
            else -> VideoResolution.HD_720P
        }
        val resolvedFps = if (profile.fps >= 60) VideoFps.FPS_60 else VideoFps.FPS_30
        val bitrate = RecordingConfig.computeVideoBitrate(
            resolution = resolvedResolution,
            fps = resolvedFps,
            codec = config.codec,
            tier = config.bitrateTier
        )

        val displayRotation = currentDisplayRotation()
        val orientationHint = CameraCapabilitiesHelper.computeOrientationHint(
            sensorOrientation = profile.sensorOrientation,
            lens = profile.lens,
            displayRotation = displayRotation
        )

        try {
            recorder.apply {
                if (audioChannels > 0) {
                    setAudioSource(
                        if (useMicFallback) MediaRecorder.AudioSource.MIC
                        else MediaRecorder.AudioSource.CAMCORDER
                    )
                }
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setOutputFile(outputFile.absolutePath)

                setVideoEncodingBitRate(bitrate)
                setVideoFrameRate(profile.fps)
                setVideoSize(profile.width, profile.height)
                setVideoEncoder(config.codec.encoder)

                if (audioChannels > 0) {
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioEncodingBitRate(
                        if (audioChannels == 1) 128_000 else RecordingConfig.AUDIO_BITRATE_BPS
                    )
                    setAudioSamplingRate(RecordingConfig.AUDIO_SAMPLE_RATE)
                    setAudioChannels(audioChannels)
                }

                setOrientationHint(orientationHint)

                // Seamless auto-split via setMaxFileSize + setNextOutputFile (API 26+).
                if (config.autoSplit != AutoSplitInterval.OFF) {
                    val estimatedBytes = config.estimateBytesPerMinute() * config.autoSplit.minutes
                    val segmentBytes = estimatedBytes.coerceIn(
                        MIN_SPLIT_SEGMENT_BYTES,
                        MAX_SPLIT_SEGMENT_BYTES
                    )
                    setMaxFileSize(segmentBytes)
                    setOnInfoListener { mr, what, _ ->
                        handleRecorderInfo(mr, what)
                    }
                }

                setOnErrorListener { _, what, extra ->
                    debugLog("MediaRecorder error what=$what extra=$extra")
                    onError("Recorder error ($what/$extra).")
                }

                prepare()
            }
            return recorder
        } catch (e: Exception) {
            runCatching {
                recorder.reset()
                recorder.release()
            }
            throw e
        }
    }

    private fun currentDisplayRotation(): Int {
        return runCatching {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            dm.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        }.getOrDefault(Surface.ROTATION_0)
    }

    private fun handleRecorderInfo(mr: MediaRecorder, what: Int) {
        when (what) {
            MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_APPROACHING -> {
                if (pendingNextFile == null) {
                    val nextIndex = segmentIndex + 1
                    val nextFile = nextFileProvider?.invoke(nextIndex) ?: return
                    try {
                        mr.setNextOutputFile(nextFile)
                        pendingNextFile = nextFile
                        debugLog("Queued next seamless segment #$nextIndex")
                    } catch (e: Exception) {
                        debugLog("Failed to queue next output file: ${e.javaClass.simpleName}")
                    }
                }
            }
            MediaRecorder.MEDIA_RECORDER_INFO_NEXT_OUTPUT_FILE_STARTED -> {
                val startedFile = pendingNextFile
                if (startedFile != null) {
                    segmentIndex += 1
                    currentFile = startedFile
                    pendingNextFile = null
                    onSegmentStarted(startedFile, segmentIndex)
                    debugLog("Switched to segment #$segmentIndex")
                }
            }
            MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED -> {
                if (pendingNextFile == null) {
                    debugLog("Max segment size reached without rollover; stopping cleanly")
                    onError("Segment limit reached — recording saved.")
                }
            }
        }
    }

    private fun createRecordingSession(
        camera: CameraDevice,
        recorder: MediaRecorder,
        profile: ResolvedCameraProfile,
        onStarted: () -> Unit
    ) {
        val handler = backgroundHandler ?: return
        try {
            val recorderSurface = recorder.surface
            val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                addTarget(recorderSurface)
                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
                set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, profile.fpsRange)

                if (profile.supportsContinuousVideoAf) {
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                }

                when {
                    profile.supportsEis -> {
                        set(
                            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                        )
                    }
                    profile.supportsOis -> {
                        set(
                            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                        )
                    }
                }

                if (profile.hasFlash) {
                    set(
                        CaptureRequest.FLASH_MODE,
                        if (torchEnabled) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
                    )
                }
            }
            captureRequestBuilder = builder

            val stateCallback = object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    if (isReleased.get()) {
                        session.close()
                        return
                    }
                    captureSession = session
                    try {
                        session.setRepeatingRequest(builder.build(), null, handler)
                        recorder.start()
                        recordingStartedAtMs = System.currentTimeMillis()
                        onStarted()
                    } catch (e: Exception) {
                        debugLog("Failed to start recorder: ${e.javaClass.simpleName}")
                        onError("Failed to start recording.")
                    }
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    debugLog("CameraCaptureSession configuration failed")
                    onError("Could not configure camera for selected quality.")
                }
            }

            val outputConfig = OutputConfiguration(recorderSurface)
            val sessionConfig = SessionConfiguration(
                SessionConfiguration.SESSION_REGULAR,
                listOf(outputConfig),
                sessionExecutor,
                stateCallback
            )
            camera.createCaptureSession(sessionConfig)
        } catch (e: Exception) {
            debugLog("Error creating capture session: ${e.javaClass.simpleName}")
            onError("Camera session setup failed.")
        }
    }

    /**
     * Toggles rear torch live during recording without interrupting the video stream.
     */
    fun setTorchEnabled(enabled: Boolean): Boolean {
        val profile = activeProfile ?: return false
        if (!profile.hasFlash) return false
        val session = captureSession ?: return false
        val builder = captureRequestBuilder ?: return false
        val handler = backgroundHandler ?: return false

        return try {
            torchEnabled = enabled
            builder.set(
                CaptureRequest.FLASH_MODE,
                if (enabled) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
            )
            session.setRepeatingRequest(builder.build(), null, handler)
            true
        } catch (e: Exception) {
            debugLog("Failed to update torch: ${e.javaClass.simpleName}")
            false
        }
    }

    fun stopAndRelease() {
        if (!isReleased.compareAndSet(false, true)) return

        // Guarantee rear LED torch is explicitly turned off before tearing down the session
        if (torchEnabled) {
            runCatching {
                captureRequestBuilder?.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
                val req = captureRequestBuilder?.build()
                if (req != null) {
                    captureSession?.capture(req, null, backgroundHandler)
                }
            }
            torchEnabled = false
        }

        runCatching { captureSession?.stopRepeating() }
        runCatching { captureSession?.abortCaptures() }

        val recorder = mediaRecorder
        mediaRecorder = null
        if (recorder != null) {
            try {
                if (recordingStartedAtMs > 0L) {
                    recorder.stop()
                }
            } catch (_: RuntimeException) {
                debugLog("MediaRecorder stop threw (likely <1s); cleaning up partial file")
                currentFile?.let { file ->
                    if (file.exists() && file.length() < 4096L) {
                        file.delete()
                    }
                }
            } finally {
                runCatching {
                    recorder.reset()
                    recorder.release()
                }
            }
        }

        pendingNextFile?.let { queued ->
            if (queued.exists() && queued.length() == 0L) {
                queued.delete()
            }
        }
        pendingNextFile = null

        runCatching { captureSession?.close() }
        captureSession = null
        captureRequestBuilder = null

        runCatching { cameraDevice?.close() }
        cameraDevice = null

        backgroundThread?.quitSafely()
        backgroundThread = null
        backgroundHandler = null
        sessionExecutor.shutdown()
    }

    private fun debugLog(message: String) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, message)
        }
    }

    companion object {
        private const val TAG = "HeadlessCameraRecorder"
        private const val MIN_SPLIT_SEGMENT_BYTES = 25L * 1024L * 1024L      // 25 MB floor
        private const val MAX_SPLIT_SEGMENT_BYTES = 3_800L * 1024L * 1024L   // 3.8 GB cap
    }
}
