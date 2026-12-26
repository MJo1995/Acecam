package com.acecam.app

import android.view.Surface
import com.acecam.app.camera.BitrateTier
import com.acecam.app.camera.CameraCapabilitiesHelper
import com.acecam.app.camera.CameraLens
import com.acecam.app.camera.RecordingConfig
import com.acecam.app.camera.VideoCodec
import com.acecam.app.camera.VideoFps
import com.acecam.app.camera.VideoResolution
import com.acecam.app.service.RecordingService
import com.acecam.app.storage.PrivateStorageManager
import com.acecam.app.ui.AceCamViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingConfigTest {

    @Test
    fun defaultsPrioritizeBatteryAndThermalEfficiency() {
        val defaultConfig = RecordingConfig()
        assertEquals(VideoResolution.HD_720P, defaultConfig.resolution)
        assertEquals(VideoFps.FPS_30, defaultConfig.fps)
        assertEquals(BitrateTier.BALANCED, defaultConfig.bitrateTier)
    }

    @Test
    fun hevcBitrateIsLowerThanH264ForSameProfile() {
        val h264 = RecordingConfig.computeVideoBitrate(
            VideoResolution.FHD_1080P,
            VideoFps.FPS_30,
            VideoCodec.H264,
            BitrateTier.HIGH
        )
        val hevc = RecordingConfig.computeVideoBitrate(
            VideoResolution.FHD_1080P,
            VideoFps.FPS_30,
            VideoCodec.HEVC,
            BitrateTier.HIGH
        )
        assertTrue(hevc < h264)
        assertTrue(hevc > 10_000_000)
    }

    @Test
    fun fourK60BitrateExceeds1080p30() {
        val fhd30 = RecordingConfig.computeVideoBitrate(
            VideoResolution.FHD_1080P,
            VideoFps.FPS_30,
            VideoCodec.H264,
            BitrateTier.BALANCED
        )
        val uhd60 = RecordingConfig.computeVideoBitrate(
            VideoResolution.UHD_4K,
            VideoFps.FPS_60,
            VideoCodec.H264,
            BitrateTier.BALANCED
        )
        assertTrue(uhd60 > fhd30 * 3)
    }

    @Test
    fun audioToggleChangesEstimatedStorageRate() {
        val withAudio = RecordingConfig(recordAudio = true).estimateBytesPerMinute()
        val muted = RecordingConfig(recordAudio = false).estimateBytesPerMinute()
        assertTrue(withAudio > muted)
    }

    @Test
    fun orientationHintHandlesPortraitAndLandscapeForBothLenses() {
        // Back camera (sensor 90 deg)
        assertEquals(
            90,
            CameraCapabilitiesHelper.computeOrientationHint(90, CameraLens.BACK, Surface.ROTATION_0)
        )
        assertEquals(
            0,
            CameraCapabilitiesHelper.computeOrientationHint(90, CameraLens.BACK, Surface.ROTATION_90)
        )
        assertEquals(
            180,
            CameraCapabilitiesHelper.computeOrientationHint(90, CameraLens.BACK, Surface.ROTATION_270)
        )

        // Front camera (sensor 270 deg)
        assertEquals(
            270,
            CameraCapabilitiesHelper.computeOrientationHint(270, CameraLens.FRONT, Surface.ROTATION_0)
        )
        assertEquals(
            0,
            CameraCapabilitiesHelper.computeOrientationHint(270, CameraLens.FRONT, Surface.ROTATION_90)
        )
        assertEquals(
            180,
            CameraCapabilitiesHelper.computeOrientationHint(270, CameraLens.FRONT, Surface.ROTATION_270)
        )
    }

    @Test
    fun segmentFileNamingFormatsPartsCleanly() {
        assertEquals(
            "ACE_20261225_010000_BACK.mp4",
            PrivateStorageManager.buildSegmentFileName("ACE_20261225_010000_BACK", 1)
        )
        assertEquals(
            "ACE_20261225_010000_BACK_part02.mp4",
            PrivateStorageManager.buildSegmentFileName("ACE_20261225_010000_BACK", 2)
        )
        assertEquals(
            "ACE_20261225_010000_BACK_part12.mp4",
            PrivateStorageManager.buildSegmentFileName("ACE_20261225_010000_BACK", 12)
        )
    }

    @Test
    fun formatHelpersProduceCleanStrings() {
        assertEquals("00:09", RecordingService.formatElapsed(9))
        assertEquals("02:05", RecordingService.formatElapsed(125))
        assertEquals("01:01:01", RecordingService.formatElapsed(3661))
        assertEquals("500.0 MB", PrivateStorageManager.formatBytes(500L * 1024L * 1024L))
        assertEquals("01:30", PrivateStorageManager.formatDurationMs(90_000L))
    }

    @Test
    fun initialPermissionPromptFiresOnlyOnceWhenPermissionsMissing() {
        assertFalse(AceCamViewModel.shouldPromptInitialPermissions(alreadyPrompted = null, missingPermissionsCount = 2))
        assertFalse(AceCamViewModel.shouldPromptInitialPermissions(alreadyPrompted = true, missingPermissionsCount = 2))
        assertFalse(AceCamViewModel.shouldPromptInitialPermissions(alreadyPrompted = false, missingPermissionsCount = 0))
        assertTrue(AceCamViewModel.shouldPromptInitialPermissions(alreadyPrompted = false, missingPermissionsCount = 1))
        assertTrue(AceCamViewModel.shouldPromptInitialPermissions(alreadyPrompted = false, missingPermissionsCount = 3))
    }

    @Test
    fun widgetSuggestionBannerRespectsPinnedDismissedSupportAndBusyState() {
        assertTrue(
            AceCamViewModel.shouldShowWidgetBanner(
                hasPinnedWidget = false,
                hintDismissed = false,
                canPinWidget = true,
                isBusy = false
            )
        )
        assertFalse(
            AceCamViewModel.shouldShowWidgetBanner(
                hasPinnedWidget = true,
                hintDismissed = false,
                canPinWidget = true,
                isBusy = false
            )
        )
        assertFalse(
            AceCamViewModel.shouldShowWidgetBanner(
                hasPinnedWidget = false,
                hintDismissed = true,
                canPinWidget = true,
                isBusy = false
            )
        )
        assertFalse(
            AceCamViewModel.shouldShowWidgetBanner(
                hasPinnedWidget = false,
                hintDismissed = false,
                canPinWidget = false,
                isBusy = false
            )
        )
        assertFalse(
            AceCamViewModel.shouldShowWidgetBanner(
                hasPinnedWidget = false,
                hintDismissed = false,
                canPinWidget = true,
                isBusy = true
            )
        )
    }

    @Test
    fun recentsExclusionMatchesActiveOrStartingState() {
        assertFalse(AceCamViewModel.shouldExcludeFromRecents(isRecording = false, isStarting = false))
        assertTrue(AceCamViewModel.shouldExcludeFromRecents(isRecording = true, isStarting = false))
        assertTrue(AceCamViewModel.shouldExcludeFromRecents(isRecording = false, isStarting = true))
        assertTrue(AceCamViewModel.shouldExcludeFromRecents(isRecording = true, isStarting = true))
    }

    @Test
    fun appLanguageAndBilingualStringsAreComplete() {
        assertEquals(
            com.acecam.app.ui.i18n.AppLanguage.ARABIC,
            com.acecam.app.ui.i18n.AppLanguage.defaultForLocale(java.util.Locale.forLanguageTag("ar-EG"))
        )
        assertEquals(
            com.acecam.app.ui.i18n.AppLanguage.ENGLISH,
            com.acecam.app.ui.i18n.AppLanguage.defaultForLocale(java.util.Locale.US)
        )
        assertEquals(
            com.acecam.app.ui.i18n.AppLanguage.ARABIC,
            com.acecam.app.ui.i18n.AppLanguage.fromCode("ar")
        )
        assertEquals(
            com.acecam.app.ui.i18n.AppLanguage.ENGLISH,
            com.acecam.app.ui.i18n.AppLanguage.fromCode("en")
        )

        val en = com.acecam.app.ui.i18n.stringsFor(com.acecam.app.ui.i18n.AppLanguage.ENGLISH)
        val ar = com.acecam.app.ui.i18n.stringsFor(com.acecam.app.ui.i18n.AppLanguage.ARABIC)
        assertTrue(en.onboardingTitle.isNotBlank() && ar.onboardingTitle.isNotBlank())
        assertTrue(en.onboardingPurpose.isNotBlank() && ar.onboardingPurpose.isNotBlank())
        assertTrue(en.notificationOpenSettings.isNotBlank() && ar.notificationOpenSettings.isNotBlank())
        assertTrue(en.tabRecord != ar.tabRecord)

        for (brand in listOf("OnePlus", "Xiaomi", "Samsung", "Vivo", "Huawei", "Google")) {
            val base = com.acecam.app.data.OemBatteryGuide.resolve(brand, brand)
            val localizedAr = com.acecam.app.data.OemBatteryGuide.localized(base, isArabic = true)
            assertEquals(base.family, localizedAr.family)
            assertTrue(localizedAr.title.isNotBlank())
            assertTrue(localizedAr.steps.size >= 2)
            assertTrue(localizedAr.steps.all { it.isNotBlank() })
        }
    }
}
