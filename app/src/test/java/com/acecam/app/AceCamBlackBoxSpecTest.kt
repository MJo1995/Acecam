package com.acecam.app

import androidx.compose.ui.unit.isSpecified
import com.acecam.app.camera.AutoSplitInterval
import com.acecam.app.camera.BitrateTier
import com.acecam.app.camera.CameraCapabilitiesHelper
import com.acecam.app.camera.CameraLens
import com.acecam.app.camera.RecordingConfig
import com.acecam.app.camera.VideoCodec
import com.acecam.app.camera.VideoFps
import com.acecam.app.camera.VideoResolution
import com.acecam.app.data.OemBatteryGuide
import com.acecam.app.data.OemFamily
import com.acecam.app.data.OemGuide
import com.acecam.app.service.RecordingService
import com.acecam.app.service.RecordingStateHolder
import com.acecam.app.storage.GalleryExporter
import com.acecam.app.storage.PrivateStorageManager
import com.acecam.app.ui.theme.AceTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.lang.reflect.Modifier
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Specification-driven black-box unit tests for AceCam public contracts & invariants.
 */
class AceCamBlackBoxSpecTest {

    // =========================================================================
    // 1. Theme Typography Safety
    // =========================================================================

    @Test
    fun typography_requiredStylesHaveSpecifiedPositiveLineHeightAtLeastFontSize() {
        val styles = listOf(
            "headlineMedium" to AceTypography.headlineMedium,
            "titleMedium" to AceTypography.titleMedium,
            "bodyMedium" to AceTypography.bodyMedium,
            "bodySmall" to AceTypography.bodySmall,
            "labelMedium" to AceTypography.labelMedium,
        )

        for ((name, style) in styles) {
            assertTrue(
                "AceTypography.$name must have a specified lineHeight",
                style.lineHeight.isSpecified,
            )
            assertTrue(
                "AceTypography.$name lineHeight must be > 0f, was ${style.lineHeight}",
                style.lineHeight.value > 0f,
            )
            assertTrue(
                "AceTypography.$name lineHeight (${style.lineHeight}) must be >= fontSize (${style.fontSize})",
                style.lineHeight.value >= style.fontSize.value,
            )
        }
    }

    @Test
    fun typography_scalingBodySmallLineHeightSucceedsWithoutThrowing() {
        val scaled = AceTypography.bodySmall.lineHeight * 1.25f
        assertTrue("Scaled lineHeight must be specified", scaled.isSpecified)
        assertEquals(
            AceTypography.bodySmall.lineHeight.value * 1.25f,
            scaled.value,
            0.01f,
        )
    }

    // =========================================================================
    // 2. Thermal & Battery Defaults
    // =========================================================================

    @Test
    fun recordingConfig_defaultsMatchThermalAndBatterySpec() {
        val config = RecordingConfig()
        assertEquals(CameraLens.BACK, config.lens)
        assertEquals(VideoResolution.HD_720P, config.resolution)
        assertEquals(VideoFps.FPS_30, config.fps)
        assertEquals(VideoCodec.H264, config.codec)
        assertEquals(BitrateTier.BALANCED, config.bitrateTier)
        assertTrue(config.recordAudio)
        assertFalse(config.torchEnabled)
        assertEquals(AutoSplitInterval.MIN_15, config.autoSplit)
    }

    @Test
    fun recordingConfig_computeVideoBitrate_increasesMonotonicallyWithResolution() {
        val fpsOptions = listOf(VideoFps.FPS_30, VideoFps.FPS_60)
        val codecs = listOf(VideoCodec.H264, VideoCodec.HEVC)
        val tiers = listOf(BitrateTier.BALANCED, BitrateTier.HIGH)

        for (fps in fpsOptions) {
            for (codec in codecs) {
                for (tier in tiers) {
                    val b720 = RecordingConfig.computeVideoBitrate(
                        VideoResolution.HD_720P, fps, codec, tier
                    ).toLong()
                    val b1080 = RecordingConfig.computeVideoBitrate(
                        VideoResolution.FHD_1080P, fps, codec, tier
                    ).toLong()
                    val b4k = RecordingConfig.computeVideoBitrate(
                        VideoResolution.UHD_4K, fps, codec, tier
                    ).toLong()

                    assertTrue("720p bitrate must be > 0", b720 > 0L)
                    assertTrue(
                        "Expected 720p ($b720) < 1080p ($b1080) for $fps/$codec/$tier",
                        b720 < b1080,
                    )
                    assertTrue(
                        "Expected 1080p ($b1080) < 4K ($b4k) for $fps/$codec/$tier",
                        b1080 < b4k,
                    )
                }
            }
        }
    }

    @Test
    fun recordingConfig_computeVideoBitrate_increasesMonotonicallyWithFps() {
        val resolutions = listOf(
            VideoResolution.HD_720P,
            VideoResolution.FHD_1080P,
            VideoResolution.UHD_4K,
        )
        val codecs = listOf(VideoCodec.H264, VideoCodec.HEVC)
        val tiers = listOf(BitrateTier.BALANCED, BitrateTier.HIGH)

        for (res in resolutions) {
            for (codec in codecs) {
                for (tier in tiers) {
                    val b30 = RecordingConfig.computeVideoBitrate(
                        res, VideoFps.FPS_30, codec, tier
                    ).toLong()
                    val b60 = RecordingConfig.computeVideoBitrate(
                        res, VideoFps.FPS_60, codec, tier
                    ).toLong()

                    assertTrue(
                        "Expected 30fps ($b30) < 60fps ($b60) for $res/$codec/$tier",
                        b30 < b60,
                    )
                }
            }
        }
    }

    @Test
    fun recordingConfig_computeVideoBitrate_highTierExceedsBalanced() {
        val resolutions = listOf(
            VideoResolution.HD_720P,
            VideoResolution.FHD_1080P,
            VideoResolution.UHD_4K,
        )
        val fpsOptions = listOf(VideoFps.FPS_30, VideoFps.FPS_60)
        val codecs = listOf(VideoCodec.H264, VideoCodec.HEVC)

        for (res in resolutions) {
            for (fps in fpsOptions) {
                for (codec in codecs) {
                    val balanced = RecordingConfig.computeVideoBitrate(
                        res, fps, codec, BitrateTier.BALANCED
                    ).toLong()
                    val high = RecordingConfig.computeVideoBitrate(
                        res, fps, codec, BitrateTier.HIGH
                    ).toLong()

                    assertTrue(
                        "Expected HIGH ($high) > BALANCED ($balanced) for $res/$fps/$codec",
                        high > balanced,
                    )
                }
            }
        }
    }

    @Test
    fun recordingConfig_computeVideoBitrate_hevcIsLowerThanH264WithinExpectedRatio() {
        val resolutions = listOf(
            VideoResolution.HD_720P,
            VideoResolution.FHD_1080P,
            VideoResolution.UHD_4K,
        )
        val fpsOptions = listOf(VideoFps.FPS_30, VideoFps.FPS_60)
        val tiers = listOf(BitrateTier.BALANCED, BitrateTier.HIGH)

        for (res in resolutions) {
            for (fps in fpsOptions) {
                for (tier in tiers) {
                    val h264 = RecordingConfig.computeVideoBitrate(
                        res, fps, VideoCodec.H264, tier
                    ).toDouble()
                    val hevc = RecordingConfig.computeVideoBitrate(
                        res, fps, VideoCodec.HEVC, tier
                    ).toDouble()

                    assertTrue(
                        "Expected HEVC ($hevc) < H264 ($h264) for $res/$fps/$tier",
                        hevc < h264,
                    )
                    val ratio = hevc / h264
                    assertTrue(
                        "Expected HEVC/H264 ratio in [0.65, 0.80], was $ratio for $res/$fps/$tier",
                        ratio in 0.65..0.80,
                    )
                }
            }
        }
    }

    @Test
    fun recordingConfig_estimateBytesPerMinute_isPositiveAndHigherWithAudio() {
        val defaultEstimate = RecordingConfig().estimateBytesPerMinute().toLong()
        assertTrue("Default bytes/min must be strictly positive", defaultEstimate > 0L)

        val withAudio = RecordingConfig(recordAudio = true).estimateBytesPerMinute().toLong()
        val withoutAudio = RecordingConfig(recordAudio = false).estimateBytesPerMinute().toLong()

        assertTrue("Bytes/min without audio must be strictly positive", withoutAudio > 0L)
        assertTrue(
            "Expected bytes/min with audio ($withAudio) > without audio ($withoutAudio)",
            withAudio > withoutAudio,
        )
    }

    // =========================================================================
    // 3. Orientation Hints for Portrait & Landscape
    // =========================================================================

    @Test
    fun orientationHint_backCameraSensor90_matchesAllDisplayRotations() {
        assertEquals(90, CameraCapabilitiesHelper.computeOrientationHint(90, CameraLens.BACK, 0))
        assertEquals(0, CameraCapabilitiesHelper.computeOrientationHint(90, CameraLens.BACK, 1))
        assertEquals(270, CameraCapabilitiesHelper.computeOrientationHint(90, CameraLens.BACK, 2))
        assertEquals(180, CameraCapabilitiesHelper.computeOrientationHint(90, CameraLens.BACK, 3))
    }

    @Test
    fun orientationHint_frontCameraSensor270_matchesAllDisplayRotations() {
        assertEquals(270, CameraCapabilitiesHelper.computeOrientationHint(270, CameraLens.FRONT, 0))
        assertEquals(0, CameraCapabilitiesHelper.computeOrientationHint(270, CameraLens.FRONT, 1))
        assertEquals(90, CameraCapabilitiesHelper.computeOrientationHint(270, CameraLens.FRONT, 2))
        assertEquals(180, CameraCapabilitiesHelper.computeOrientationHint(270, CameraLens.FRONT, 3))
    }

    @Test
    fun orientationHint_alwaysNormalizedInZeroTo360Range() {
        val sensorAngles = listOf(0, 90, 180, 270)
        val lenses = listOf(CameraLens.BACK, CameraLens.FRONT)
        val rotations = listOf(0, 1, 2, 3)

        for (sensor in sensorAngles) {
            for (lens in lenses) {
                for (rot in rotations) {
                    val hint = CameraCapabilitiesHelper.computeOrientationHint(sensor, lens, rot)
                    assertTrue(
                        "Orientation hint $hint out of [0, 360) for sensor=$sensor, lens=$lens, rot=$rot",
                        hint in 0 until 360,
                    )
                }
            }
        }
    }

    // =========================================================================
    // 4. Cross-OEM Battery Guide
    // =========================================================================

    @Test
    fun oemBatteryGuide_resolvesOnePlusOppoRealmeCaseInsensitively() {
        val inputs = listOf(
            "OnePlus" to "OnePlus",
            "oneplus" to null,
            "OPPO" to "oppo",
            null to "OPPO",
            "realme" to "REALME",
            "unknown" to "ReAlMe",
        )

        for ((manufacturer, brand) in inputs) {
            val guide = OemBatteryGuide.resolve(manufacturer, brand)
            assertValidGuideStructure(guide, OemFamily.ONEPLUS_OPPO_REALME)
            val combinedSteps = guide.steps.joinToString(" ").lowercase(Locale.US)
            assertTrue(
                "OnePlus/OPPO/realme guide should mention background activity or lock in recents: $combinedSteps",
                combinedSteps.contains("background") ||
                    (combinedSteps.contains("lock") && combinedSteps.contains("recent")),
            )
        }
    }

    @Test
    fun oemBatteryGuide_resolvesXiaomiRedmiPocoCaseInsensitively() {
        val inputs = listOf(
            "Xiaomi" to "Xiaomi",
            "xiaomi" to null,
            "Xiaomi" to "Redmi",
            null to "redmi",
            "Xiaomi" to "POCO",
            "poco" to "POCO",
        )

        for ((manufacturer, brand) in inputs) {
            val guide = OemBatteryGuide.resolve(manufacturer, brand)
            assertValidGuideStructure(guide, OemFamily.XIAOMI)
            val combinedSteps = guide.steps.joinToString(" ").lowercase(Locale.US)
            assertTrue(
                "Xiaomi guide must mention Autostart: $combinedSteps",
                combinedSteps.contains("autostart") ||
                    combinedSteps.contains("auto-start") ||
                    combinedSteps.contains("auto start"),
            )
        }
    }

    @Test
    fun oemBatteryGuide_resolvesSamsungCaseInsensitively() {
        val inputs = listOf(
            "samsung" to "samsung",
            "SAMSUNG" to null,
            null to "Samsung",
        )

        for ((manufacturer, brand) in inputs) {
            val guide = OemBatteryGuide.resolve(manufacturer, brand)
            assertValidGuideStructure(guide, OemFamily.SAMSUNG)
            val combinedSteps = guide.steps.joinToString(" ").lowercase(Locale.US)
            assertTrue(
                "Samsung guide must mention Unrestricted or Never sleeping: $combinedSteps",
                combinedSteps.contains("unrestricted") || combinedSteps.contains("never sleeping"),
            )
        }
    }

    @Test
    fun oemBatteryGuide_resolvesVivoAndIqooCaseInsensitively() {
        val inputs = listOf(
            "vivo" to "vivo",
            "VIVO" to null,
            "vivo" to "iQOO",
            null to "iqoo",
            "IQOO" to "",
        )

        for ((manufacturer, brand) in inputs) {
            val guide = OemBatteryGuide.resolve(manufacturer, brand)
            assertValidGuideStructure(guide, OemFamily.VIVO)
        }
    }

    @Test
    fun oemBatteryGuide_resolvesHuaweiAndHonorCaseInsensitively() {
        val inputs = listOf(
            "HUAWEI" to "HUAWEI",
            "huawei" to null,
            "HONOR" to "HONOR",
            null to "honor",
        )

        for ((manufacturer, brand) in inputs) {
            val guide = OemBatteryGuide.resolve(manufacturer, brand)
            assertValidGuideStructure(guide, OemFamily.HUAWEI_HONOR)
        }
    }

    @Test
    fun oemBatteryGuide_resolvesGenericForOtherOrBlankValues() {
        val inputs = listOf(
            "Google" to "google",
            "Nothing" to "Nothing",
            null to null,
            "" to "",
            "   " to null,
        )

        for ((manufacturer, brand) in inputs) {
            val guide = OemBatteryGuide.resolve(manufacturer, brand)
            assertValidGuideStructure(guide, OemFamily.GENERIC)
        }
    }

    private fun assertValidGuideStructure(guide: OemGuide, expectedFamily: OemFamily) {
        assertEquals(expectedFamily, guide.family)
        assertTrue("Guide title must be non-blank", guide.title.isNotBlank())
        assertTrue(
            "Guide for $expectedFamily must have at least 2 steps, had ${guide.steps.size}",
            guide.steps.size >= 2,
        )
        assertTrue(
            "All guide steps must be non-blank",
            guide.steps.all { it.isNotBlank() },
        )
    }

    // =========================================================================
    // 5. Private Storage & Gallery Export Integrity
    // =========================================================================

    @Test
    fun privateStorage_buildSegmentFileName_formatsSingleAndSplitParts() {
        val prefix = "ACE_20261225_170000"
        assertEquals("$prefix.mp4", PrivateStorageManager.buildSegmentFileName(prefix, 1))
        assertEquals("$prefix.mp4", PrivateStorageManager.buildSegmentFileName(prefix, 0))
        assertEquals("$prefix.mp4", PrivateStorageManager.buildSegmentFileName(prefix, -3))
        assertEquals("${prefix}_part02.mp4", PrivateStorageManager.buildSegmentFileName(prefix, 2))
        assertEquals("${prefix}_part09.mp4", PrivateStorageManager.buildSegmentFileName(prefix, 9))
        assertEquals("${prefix}_part10.mp4", PrivateStorageManager.buildSegmentFileName(prefix, 10))
    }

    @Test
    fun privateStorage_formatBytes_handlesRepresentativeSizesWithAsciiDigits() {
        withLocale(Locale.forLanguageTag("ar-EG")) {
            val zero = PrivateStorageManager.formatBytes(0L)
            val b512 = PrivateStorageManager.formatBytes(512L)
            val kb1 = PrivateStorageManager.formatBytes(1024L)
            val mb500 = PrivateStorageManager.formatBytes(500L * 1024L * 1024L)
            val gb2 = PrivateStorageManager.formatBytes(2L * 1024L * 1024L * 1024L)

            val all = listOf(zero, b512, kb1, mb500, gb2)
            for (formatted in all) {
                assertTrue("Formatted bytes must be non-blank", formatted.isNotBlank())
                assertAsciiOnly("formatBytes output '$formatted' must use ASCII digits/chars", formatted)
                assertFalse(
                    "formatBytes output '$formatted' must not use comma as decimal separator",
                    formatted.contains(','),
                )
            }

            assertTrue("Expected '0' and 'B' in '$zero'", zero.contains("0") && zero.uppercase(Locale.US).contains("B"))
            assertTrue("Expected '512' and 'B' in '$b512'", b512.contains("512") && b512.uppercase(Locale.US).contains("B"))
            assertTrue("Expected '1' and 'KB' in '$kb1'", kb1.contains("1") && kb1.uppercase(Locale.US).contains("KB"))
            assertTrue("Expected '500' and 'MB' in '$mb500'", mb500.contains("500") && mb500.uppercase(Locale.US).contains("MB"))
            assertTrue("Expected '2' and 'GB' in '$gb2'", gb2.contains("2") && gb2.uppercase(Locale.US).contains("GB"))
        }
    }

    @Test
    fun privateStorage_formatDurationMs_formatsAndClampsWithAsciiDigits() {
        withLocale(Locale.forLanguageTag("ar-EG")) {
            assertEquals("00:00", PrivateStorageManager.formatDurationMs(0L))
            assertEquals("00:00", PrivateStorageManager.formatDurationMs(-1L))
            assertEquals("00:00", PrivateStorageManager.formatDurationMs(-60_000L))
            assertEquals("01:05", PrivateStorageManager.formatDurationMs(65_000L))
            assertEquals("01:01:01", PrivateStorageManager.formatDurationMs(3_661_000L))
        }
    }

    @Test
    fun galleryExporter_validateExportPreconditions_acceptsValidClipAndSufficientSpace() {
        val headroom = GalleryExporter.EXPORT_MIN_HEADROOM_BYTES
        assertTrue(
            "EXPORT_MIN_HEADROOM_BYTES should be ~100 MB, was $headroom",
            headroom in 100_000_000L..(100L * 1024L * 1024L),
        )

        val fileSize = 25L * 1024L * 1024L
        val exactBoundarySpace = fileSize + headroom

        assertNull(
            GalleryExporter.validateExportPreconditions(
                true,
                fileSize,
                10_000L,
                exactBoundarySpace,
            ),
        )
        assertNull(
            GalleryExporter.validateExportPreconditions(
                true,
                fileSize,
                10_000L,
                exactBoundarySpace + 50_000_000L,
            ),
        )
    }

    @Test
    fun galleryExporter_validateExportPreconditions_rejectsInvalidClipsAndLowSpace() {
        val fileSize = 25L * 1024L * 1024L
        val sufficientSpace = fileSize + GalleryExporter.EXPORT_MIN_HEADROOM_BYTES

        val missingFileErr = GalleryExporter.validateExportPreconditions(
            false,
            fileSize,
            10_000L,
            sufficientSpace,
        )
        assertNotNull("Missing file must fail validation", missingFileErr)
        assertTrue(missingFileErr!!.isNotBlank())

        val zeroSizeErr = GalleryExporter.validateExportPreconditions(
            true,
            0L,
            10_000L,
            sufficientSpace,
        )
        assertNotNull("Zero-byte file must fail validation", zeroSizeErr)
        assertTrue(zeroSizeErr!!.isNotBlank())

        val negativeSizeErr = GalleryExporter.validateExportPreconditions(
            true,
            -512L,
            10_000L,
            sufficientSpace,
        )
        assertNotNull("Negative file size must fail validation", negativeSizeErr)
        assertTrue(negativeSizeErr!!.isNotBlank())

        val zeroDurationErr = GalleryExporter.validateExportPreconditions(
            true,
            fileSize,
            0L,
            sufficientSpace,
        )
        assertNotNull("Zero-duration clip must fail validation", zeroDurationErr)
        assertTrue(zeroDurationErr!!.isNotBlank())

        val negativeDurationErr = GalleryExporter.validateExportPreconditions(
            true,
            fileSize,
            -100L,
            sufficientSpace,
        )
        assertNotNull("Negative-duration clip must fail validation", negativeDurationErr)
        assertTrue(negativeDurationErr!!.isNotBlank())

        val lowSpaceErr = GalleryExporter.validateExportPreconditions(
            true,
            fileSize,
            10_000L,
            sufficientSpace - 1L,
        )
        assertNotNull("Insufficient available space must fail validation", lowSpaceErr)
        assertTrue(lowSpaceErr!!.isNotBlank())

        val zeroSpaceErr = GalleryExporter.validateExportPreconditions(
            true,
            fileSize,
            10_000L,
            0L,
        )
        assertNotNull("Zero available space must fail validation", zeroSpaceErr)
        assertTrue(zeroSpaceErr!!.isNotBlank())
    }

    @Test
    fun galleryExporter_verifyExportIntegrity_requiresPositiveExactByteMatch() {
        assertTrue(GalleryExporter.verifyExportIntegrity(1L, 1L))
        assertTrue(GalleryExporter.verifyExportIntegrity(50_000_000L, 50_000_000L))

        assertFalse(GalleryExporter.verifyExportIntegrity(0L, 0L))
        assertFalse(GalleryExporter.verifyExportIntegrity(-10L, -10L))
        assertFalse(GalleryExporter.verifyExportIntegrity(10_000L, 9_999L))
        assertFalse(GalleryExporter.verifyExportIntegrity(10_000L, 0L))
        assertFalse(GalleryExporter.verifyExportIntegrity(10_000L, 10_001L))
    }

    // =========================================================================
    // 6. Recording State Machine & Elapsed Formatting
    // =========================================================================

    @Test
    fun recordingStateHolder_resetIdle_resetsActiveFieldsAndStoresOptionalMessage() {
        try {
            mutateRecordingState(
                mapOf(
                    "isRecording" to true,
                    "isStarting" to true,
                    "isTorchOn" to true,
                    "elapsedSeconds" to 125L,
                    "currentFileBytes" to 4_194_304L,
                    "activeFilePath" to "/data/user/0/com.acecam.app/files/ACE_test.mp4",
                    "lastMessage" to "Active recording",
                ),
            )

            RecordingStateHolder.resetIdle("Recording stopped safely")

            val afterWithMsg = readCurrentRecordingState()
            assertEquals(false, readProperty(afterWithMsg, "isRecording"))
            assertEquals(false, readProperty(afterWithMsg, "isStarting"))
            assertEquals(false, readProperty(afterWithMsg, "isTorchOn"))
            assertEquals(0L, (readProperty(afterWithMsg, "elapsedSeconds") as Number).toLong())
            assertEquals(0L, (readProperty(afterWithMsg, "currentFileBytes") as Number).toLong())
            assertNull(readProperty(afterWithMsg, "activeFilePath"))
            assertEquals("Recording stopped safely", readProperty(afterWithMsg, "lastMessage"))

            RecordingStateHolder.resetIdle()

            val afterDefault = readCurrentRecordingState()
            assertEquals(false, readProperty(afterDefault, "isRecording"))
            assertEquals(false, readProperty(afterDefault, "isStarting"))
            assertEquals(false, readProperty(afterDefault, "isTorchOn"))
            assertEquals(0L, (readProperty(afterDefault, "elapsedSeconds") as Number).toLong())
            assertEquals(0L, (readProperty(afterDefault, "currentFileBytes") as Number).toLong())
            assertNull(readProperty(afterDefault, "activeFilePath"))
            assertNull(readProperty(afterDefault, "lastMessage"))
        } finally {
            RecordingStateHolder.resetIdle()
        }
    }

    @Test
    fun recordingStateHolder_clearMessage_clearsMessageWithoutDisturbingIsRecording() {
        try {
            mutateRecordingState(
                mapOf(
                    "isRecording" to true,
                    "lastMessage" to "Segment rolled over",
                ),
            )

            RecordingStateHolder.clearMessage()

            val state = readCurrentRecordingState()
            assertEquals(true, readProperty(state, "isRecording"))
            assertNull(readProperty(state, "lastMessage"))
        } finally {
            RecordingStateHolder.resetIdle()
        }
    }

    @Test
    fun recordingService_formatElapsed_formatsSecondsWithAsciiDigits() {
        withLocale(Locale.forLanguageTag("ar-EG")) {
            assertEquals("00:00", RecordingService.formatElapsed(0))
            assertEquals("00:59", RecordingService.formatElapsed(59))
            assertEquals("01:00", RecordingService.formatElapsed(60))
            assertEquals("01:00:00", RecordingService.formatElapsed(3600))
        }
    }

    // =========================================================================
    // 7. Static Security, Privacy & Widget XML Invariants
    // =========================================================================

    @Test
    fun manifest_neverGrantsInternetAndStripsAccessNetworkState() {
        val doc = parseXml(resolveAppMainFile("AndroidManifest.xml"))
        val usesPermissions = doc.elementsByTag("uses-permission") +
            doc.elementsByTag("uses-permission-sdk-23")

        val grantedInternet = usesPermissions.filter {
            it.androidAttr("name") == "android.permission.INTERNET" &&
                it.toolsAttr("node") != "remove"
        }
        assertTrue(
            "AndroidManifest.xml must NEVER grant android.permission.INTERNET",
            grantedInternet.isEmpty(),
        )

        val networkStateEntries = usesPermissions.filter {
            it.androidAttr("name") == "android.permission.ACCESS_NETWORK_STATE"
        }
        assertTrue(
            "AndroidManifest.xml must explicitly declare ACCESS_NETWORK_STATE with tools:node=\"remove\"",
            networkStateEntries.isNotEmpty() &&
                networkStateEntries.all { it.toolsAttr("node") == "remove" },
        )
    }

    @Test
    fun manifest_disablesCloudAndFullBackupsExplicitly() {
        val doc = parseXml(resolveAppMainFile("AndroidManifest.xml"))
        val app = doc.elementsByTag("application").single()

        assertEquals("false", app.androidAttr("allowBackup"))
        assertFalse(
            "android:dataExtractionRules must be configured",
            app.androidAttr("dataExtractionRules").isNullOrBlank(),
        )
        assertFalse(
            "android:fullBackupContent must be configured",
            app.androidAttr("fullBackupContent").isNullOrBlank(),
        )
    }

    @Test
    fun manifest_recordingServiceSecurityAndForegroundConfiguration() {
        val doc = parseXml(resolveAppMainFile("AndroidManifest.xml"))
        val services = doc.elementsByTag("service").filter {
            val name = it.androidAttr("name").orEmpty()
            name == "RecordingService" || name.endsWith(".RecordingService")
        }
        assertEquals("Expected exactly one RecordingService declaration", 1, services.size)
        val service = services.single()

        assertEquals("false", service.androidAttr("exported"))
        assertEquals("false", service.androidAttr("stopWithTask"))

        val fgTypes = service.androidAttr("foregroundServiceType")
            .orEmpty()
            .split('|')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        assertEquals(setOf("camera", "microphone"), fgTypes)
    }

    @Test
    fun manifest_widgetTrampolineIsNotExportedAndMainActivityNotPortraitLocked() {
        val doc = parseXml(resolveAppMainFile("AndroidManifest.xml"))
        val activities = doc.elementsByTag("activity")

        val trampolines = activities.filter {
            val name = it.androidAttr("name").orEmpty()
            name == "WidgetTrampolineActivity" || name.endsWith(".WidgetTrampolineActivity")
        }
        assertEquals("Expected exactly one WidgetTrampolineActivity declaration", 1, trampolines.size)
        assertEquals("false", trampolines.single().androidAttr("exported"))

        val mainActivities = activities.filter {
            val name = it.androidAttr("name").orEmpty()
            name == "MainActivity" || name.endsWith(".MainActivity")
        }
        assertEquals("Expected exactly one MainActivity declaration", 1, mainActivities.size)
        val orientation = mainActivities.single().androidAttr("screenOrientation")?.lowercase(Locale.US)
        assertFalse(
            "MainActivity must not hard-lock screenOrientation=\"portrait\" (was $orientation)",
            orientation == "portrait" || orientation == "locked",
        )
    }

    @Test
    fun widgetInfoXml_disablesPeriodicPolling() {
        val doc = parseXml(resolveAppMainFile("res/xml/acecam_widget_info.xml"))
        val root = doc.documentElement
        assertEquals("0", root.androidAttr("updatePeriodMillis"))
    }

    @Test
    fun widgetLayoutXml_centersWidgetAndDoesNotPinTop() {
        val doc = parseXml(resolveAppMainFile("res/layout/widget_acecam_1x1.xml"))
        val allElements = doc.elementsByTag("*")
        val gravities = allElements.mapNotNull { it.androidAttr("layout_gravity") }

        assertTrue(
            "widget_acecam_1x1.xml must contain android:layout_gravity=\"center\" (found: $gravities)",
            gravities.any { it.trim() == "center" },
        )
        assertFalse(
            "widget_acecam_1x1.xml must not use layout_gravity=\"center_horizontal|top\" (found: $gravities)",
            gravities.any {
                val tokens = it.split('|').map { token -> token.trim() }.toSet()
                tokens == setOf("center_horizontal", "top")
            },
        )
    }

    // =========================================================================
    // Test Helpers
    // =========================================================================

    private fun assertAsciiOnly(message: String, text: String) {
        assertTrue(message, text.all { it.code in 0x20..0x7E })
    }

    private fun withLocale(locale: Locale, block: () -> Unit) {
        val previous = Locale.getDefault()
        Locale.setDefault(locale)
        try {
            block()
        } finally {
            Locale.setDefault(previous)
        }
    }

    private fun resolveAppMainFile(relativePath: String): File {
        val direct = File("src/main/$relativePath")
        if (direct.exists()) return direct
        val fromProjectRoot = File("app/src/main/$relativePath")
        if (fromProjectRoot.exists()) return fromProjectRoot
        throw AssertionError("Unable to locate $relativePath from working dir ${File(".").absolutePath}")
    }

    private fun parseXml(file: File): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        return factory.newDocumentBuilder().parse(file)
    }

    private fun Document.elementsByTag(tagName: String): List<Element> {
        val nodes = getElementsByTagName(tagName)
        return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
    }

    private fun Element.androidAttr(name: String): String? =
        if (hasAttributeNS(ANDROID_NS, name)) getAttributeNS(ANDROID_NS, name) else null

    private fun Element.toolsAttr(name: String): String? =
        if (hasAttributeNS(TOOLS_NS, name)) getAttributeNS(TOOLS_NS, name) else null

    private fun readCurrentRecordingState(): Any {
        val holderClass = RecordingStateHolder::class.java
        val holderGetter = holderClass.methods.firstOrNull { m ->
            m.parameterCount == 0 &&
                m.name.startsWith("get") &&
                (m.returnType.name.endsWith("StateFlow") || m.returnType.name.endsWith("State"))
        }
        if (holderGetter != null) {
            val stateContainer = holderGetter.invoke(RecordingStateHolder)
                ?: throw AssertionError("State container returned null")
            val getValue = stateContainer.javaClass.methods.first {
                it.name == "getValue" && it.parameterCount == 0
            }
            getValue.isAccessible = true
            return getValue.invoke(stateContainer)
                ?: throw AssertionError("State value was null")
        }
        return RecordingStateHolder
    }

    private fun readProperty(target: Any, propName: String): Any? {
        val cap = propName.replaceFirstChar { it.uppercase(Locale.US) }
        val candidates = if (propName.startsWith("is")) {
            listOf(propName, "get$cap")
        } else {
            listOf("get$cap", propName)
        }
        val getter = candidates.firstNotNullOfOrNull { name ->
            target.javaClass.methods.firstOrNull { it.name == name && it.parameterCount == 0 }
        }
        val raw = if (getter != null) {
            getter.isAccessible = true
            getter.invoke(target)
        } else {
            val field = target.javaClass.declaredFields.firstOrNull { it.name == propName }
                ?: throw AssertionError("Property '$propName' not found on ${target.javaClass.name}")
            field.isAccessible = true
            field.get(target)
        }
        if (raw != null && (raw.javaClass.name.endsWith("StateFlow") || raw.javaClass.name.endsWith("State"))) {
            val getValue = raw.javaClass.methods.firstOrNull {
                it.name == "getValue" && it.parameterCount == 0
            }
            if (getValue != null) {
                getValue.isAccessible = true
                return getValue.invoke(raw)
            }
        }
        return raw
    }

    private fun mutateRecordingState(overrides: Map<String, Any?>) {
        val currentState = readCurrentRecordingState()
        if (currentState === RecordingStateHolder) {
            for ((key, value) in overrides) {
                val field = RecordingStateHolder::class.java.declaredFields.first { it.name == key }
                field.isAccessible = true
                field.set(RecordingStateHolder, coerceValue(value, field.type))
            }
            return
        }

        val stateClass = currentState.javaClass
        val instanceFields = stateClass.declaredFields.filter {
            !Modifier.isStatic(it.modifiers) && !it.isSynthetic
        }
        val primaryCtor = stateClass.declaredConstructors.firstOrNull { ctor ->
            ctor.parameterCount == instanceFields.size &&
                ctor.parameterTypes.zip(instanceFields.map { it.type }).all { (p, f) -> p == f }
        } ?: throw AssertionError("Could not locate primary constructor for ${stateClass.name}")

        val args = instanceFields.map { field ->
            if (overrides.containsKey(field.name)) {
                coerceValue(overrides[field.name], field.type)
            } else {
                field.isAccessible = true
                field.get(currentState)
            }
        }.toTypedArray()

        primaryCtor.isAccessible = true
        val updatedState = primaryCtor.newInstance(*args)

        val holderClass = RecordingStateHolder::class.java
        val updateMethod = holderClass.methods.firstOrNull { m ->
            m.name == "update" &&
                m.parameterCount == 1 &&
                Function1::class.java.isAssignableFrom(m.parameterTypes[0])
        }
        if (updateMethod != null) {
            val updater: (Any?) -> Any? = { updatedState }
            updateMethod.invoke(RecordingStateHolder, updater)
            return
        }

        val mutableContainerField = holderClass.declaredFields.firstOrNull { f ->
            f.type.name.contains("MutableStateFlow") || f.type.name.contains("MutableState")
        } ?: throw AssertionError("Could not locate update() or MutableStateFlow field on RecordingStateHolder")
        mutableContainerField.isAccessible = true
        val container = mutableContainerField.get(RecordingStateHolder)
            ?: throw AssertionError("Mutable state container was null")
        val setValue = container.javaClass.methods.first {
            it.name == "setValue" && it.parameterCount == 1
        }
        setValue.isAccessible = true
        setValue.invoke(container, updatedState)
    }

    private fun coerceValue(value: Any?, targetType: Class<*>): Any? {
        if (value == null) return null
        if (value is Number) {
            return when (targetType) {
                Long::class.java, java.lang.Long::class.java -> value.toLong()
                Int::class.java, java.lang.Integer::class.java -> value.toInt()
                else -> value
            }
        }
        return value
    }

    companion object {
        private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        private const val TOOLS_NS = "http://schemas.android.com/tools"
    }
}
