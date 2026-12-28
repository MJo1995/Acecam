package com.acecam.app

import android.content.pm.ServiceInfo
import android.os.Build
import com.acecam.app.battery.BatteryAlertMonitor
import com.acecam.app.service.PowerButtonTriggerService
import com.acecam.app.service.RecordingService
import com.acecam.app.sos.SosDispatchService
import com.acecam.app.sos.SosNotificationFactory
import com.acecam.app.sos.SosTrampolineActivity
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerTriggerHardeningTest {

    @Test
    fun android14Plus_withLocationPermission_fallsBackToShortService() {
        val candidates34 = SosDispatchService.resolveForegroundServiceTypeCandidates(
            hasLocationPermission = true,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        )
        assertEquals(
            listOf(
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
            ),
            candidates34
        )

        val candidates36 = SosDispatchService.resolveForegroundServiceTypeCandidates(
            hasLocationPermission = true,
            sdkInt = 36
        )
        assertEquals(
            listOf(
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
            ),
            candidates36
        )
    }

    @Test
    fun android14Plus_withoutLocationPermission_usesShortServiceOnly() {
        val candidates = SosDispatchService.resolveForegroundServiceTypeCandidates(
            hasLocationPermission = false,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        )
        assertEquals(listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE), candidates)
    }

    @Test
    fun android10To13_usesLocationWhenPermittedElseZero() {
        val withPerm = SosDispatchService.resolveForegroundServiceTypeCandidates(
            hasLocationPermission = true,
            sdkInt = Build.VERSION_CODES.Q
        )
        assertEquals(listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION), withPerm)

        val withoutPerm = SosDispatchService.resolveForegroundServiceTypeCandidates(
            hasLocationPermission = false,
            sdkInt = Build.VERSION_CODES.TIRAMISU
        )
        assertEquals(listOf(0), withoutPerm)
    }

    @Test
    fun trampolineFinishHandoffDelay_isBoundedAndNonZero() {
        assertTrue(WidgetTrampolineActivity.FINISH_HANDOFF_DELAY_MS in 100L..300L)
    }

    @Test
    fun allAppNotificationIds_areGloballyUnique() {
        val ids = listOf(
            RecordingService.NOTIFICATION_ID,
            SosNotificationFactory.NOTIFICATION_ID,
            PowerButtonTriggerService.NOTIFICATION_ID,
            SosNotificationFactory.NOTIFICATION_ID_WA_FALLBACK,
            BatteryAlertMonitor.NOTIFICATION_ID
        )
        assertEquals("Every notification channel/service must have a unique NOTIFICATION_ID", ids.size, ids.toSet().size)
    }

    @Test
    fun sosCountdownActivity_manifestEnablesLockscreenCancelUi() {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        )
        val manifest = candidates.firstOrNull { it.exists() }
            ?: error("AndroidManifest.xml not found")
        val xml = manifest.readText()
        val activityBlock = xml.substringAfter("android:name=\".sos.SosCountdownActivity\"")
            .substringBefore("/>")
        assertTrue("SosCountdownActivity must declare showWhenLocked=true", activityBlock.contains("android:showWhenLocked=\"true\""))
        assertTrue("SosCountdownActivity must declare turnScreenOn=true", activityBlock.contains("android:turnScreenOn=\"true\""))
    }

    @Test
    fun ciWorkflow_enforcesKeystoreVerificationAndMainOnlyPublicRelease() {
        val candidates = listOf(
            File("../.github/workflows/android-build.yml"),
            File(".github/workflows/android-build.yml")
        )
        val workflow = candidates.firstOrNull { it.exists() }
            ?: error("android-build.yml not found")
        val yml = workflow.readText()
        assertTrue("CI must verify release APK via apksigner", yml.contains("apksigner") && yml.contains("verify"))
        assertTrue("CI must extract APP_VERSION from Gradle", yml.contains("versionName") && !yml.contains("APP_VERSION: \"1."))
        assertTrue("CI must not publish public release on release/* workflow_dispatch", !yml.contains("github.event_name == 'workflow_dispatch'"))
    }

    @Test
    fun sosTrampolineFinishHandoffDelay_isBoundedAndNonZero() {
        assertTrue(SosTrampolineActivity.FINISH_HANDOFF_DELAY_MS in 100L..300L)
        assertTrue(PowerButtonTriggerService.POWER_SOS_LOCAL_DEBOUNCE_MS in 1_500L..5_000L)
    }

    @Test
    fun stage1GpsTimeout_isTenSecondsForHigherInitialAccuracy() {
        assertEquals(10_000L, SosDispatchService.STAGE1_GPS_TIMEOUT_MS)
    }

    @Test
    fun shortServiceRestriction_isDetectedOnAndroid14PlusOnly() {
        assertTrue(
            SosDispatchService.isShortServiceRestricted(
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE,
                Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            )
        )
        assertFalse(
            SosDispatchService.isShortServiceRestricted(
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
                Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            )
        )
        assertFalse(
            SosDispatchService.isShortServiceRestricted(
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE,
                Build.VERSION_CODES.TIRAMISU
            )
        )
    }

    @Test
    fun sosTrampolineActivity_manifestEnablesSilentLockscreenBridgeWithoutWakingScreen() {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        )
        val manifest = candidates.firstOrNull { it.exists() }
            ?: error("AndroidManifest.xml not found")
        val xml = manifest.readText()
        val trampolineBlock = xml.substringAfter("android:name=\".sos.SosTrampolineActivity\"")
            .substringBefore("/>")
        assertTrue(
            "SosTrampolineActivity must declare showWhenLocked=true",
            trampolineBlock.contains("android:showWhenLocked=\"true\"")
        )
        assertFalse(
            "SosTrampolineActivity must NOT declare turnScreenOn=true so silent SOS never wakes screen",
            trampolineBlock.contains("android:turnScreenOn=\"true\"")
        )
    }

    @Test
    fun powerButtonTriggerService_doesNotBurnCooldownEarlyAndValidatesChannels() {
        val candidates = listOf(
            File("src/main/java/com/acecam/app/service/PowerButtonTriggerService.kt"),
            File("app/src/main/java/com/acecam/app/service/PowerButtonTriggerService.kt")
        )
        val src = candidates.firstOrNull { it.exists() }
            ?: error("PowerButtonTriggerService.kt not found")
        val text = src.readText()
        assertFalse(
            "PowerButtonTriggerService must not burn SosTapGuard cooldown before SosDispatchService validates channels",
            text.contains("SosTapGuard.markDispatched(")
        )
        assertTrue(
            "PowerButtonTriggerService must verify hasAnySosChannelEnabledSync() before dispatching",
            text.contains("hasAnySosChannelEnabledSync()")
        )
    }
}
