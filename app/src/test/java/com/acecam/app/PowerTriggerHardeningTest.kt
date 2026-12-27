package com.acecam.app

import android.content.pm.ServiceInfo
import android.os.Build
import com.acecam.app.sos.SosDispatchService
import org.junit.Assert.assertEquals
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
}
