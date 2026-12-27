package com.acecam.app

import com.acecam.app.sos.SosDispatchService
import com.acecam.app.sos.SosLiveLoopRunner
import com.acecam.app.ui.SystemStatusChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests for Phase 2 architectural extractions (SystemStatusChecker & SosLiveLoopRunner).
 */
class Phase2ArchitectureTest {

    @Test
    fun systemStatusChecker_requiresRuntimeNotificationPermissionOnlyOnAndroid13Plus() {
        assertFalse(SystemStatusChecker.requiresRuntimeNotificationPermission(29))
        assertFalse(SystemStatusChecker.requiresRuntimeNotificationPermission(32))
        assertTrue(SystemStatusChecker.requiresRuntimeNotificationPermission(33))
        assertTrue(SystemStatusChecker.requiresRuntimeNotificationPermission(36))
    }

    @Test
    fun systemStatusChecker_evaluatesNotificationChannelVisibilityCorrectly() {
        assertFalse(SystemStatusChecker.isNotificationChannelVisible(areNotificationsEnabled = false, channelImportance = 3))
        assertFalse(SystemStatusChecker.isNotificationChannelVisible(areNotificationsEnabled = true, channelImportance = SystemStatusChecker.IMPORTANCE_NONE))
        assertTrue(SystemStatusChecker.isNotificationChannelVisible(areNotificationsEnabled = true, channelImportance = null))
        assertTrue(SystemStatusChecker.isNotificationChannelVisible(areNotificationsEnabled = true, channelImportance = 2))
    }

    @Test
    fun sosLiveLoopRunner_formatLiveIntervalTextMatchesServiceDelegate() {
        assertEquals(
            SosLiveLoopRunner.formatLiveIntervalText(60, isArabic = true),
            SosDispatchService.formatLiveIntervalText(60, isArabic = true)
        )
        assertEquals(
            SosLiveLoopRunner.formatLiveIntervalText(60, isArabic = false),
            SosDispatchService.formatLiveIntervalText(60, isArabic = false)
        )
        assertEquals(
            SosLiveLoopRunner.formatLiveIntervalText(10, isArabic = true),
            SosDispatchService.formatLiveIntervalText(10, isArabic = true)
        )
    }
}
