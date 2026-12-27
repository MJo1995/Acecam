package com.acecam.app

import com.acecam.app.service.PowerButtonTapDetector
import com.acecam.app.service.ScreenToggleEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerButtonTapDetectorTest {

    @Test
    fun fourRapidTogglesFromUnlockedScreenTriggers() {
        var now = 1_000L
        val detector = PowerButtonTapDetector(clockMs = { now })

        // Screen starts ON: OFF -> ON -> OFF -> ON
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 400L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))
        now += 400L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 400L
        assertTrue(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))
    }

    @Test
    fun fourRapidTogglesFromLockedScreenTriggers() {
        var now = 5_000L
        val detector = PowerButtonTapDetector(clockMs = { now })

        // Screen starts OFF: ON -> OFF -> ON -> OFF
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))
        now += 450L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 450L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))
        now += 450L
        assertTrue(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
    }

    @Test
    fun twoOrThreeTogglesNeverTrigger() {
        var now = 10_000L
        val detector = PowerButtonTapDetector(clockMs = { now })

        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 350L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))
        now += 350L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
    }

    @Test
    fun slowTogglesOutside2500msWindowResetCounter() {
        var now = 20_000L
        val detector = PowerButtonTapDetector(clockMs = { now })

        // 3 taps at t=0, 900, 1800ms
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 900L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))
        now += 900L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))

        // 4th tap at t=2600ms exceeds 2500ms window -> must reset to count=1 (no trigger)
        now += 800L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))

        // 3 more rapid taps from this reset point complete a valid 4-tap burst
        now += 400L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 400L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))
        now += 400L
        assertTrue(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
    }

    @Test
    fun consecutiveDuplicateScreenOffEventsAreDebouncedAndNeverFalseTrigger() {
        var now = 30_000L
        val detector = PowerButtonTapDetector(clockMs = { now })

        // 4 duplicate SCREEN_OFF broadcasts in rapid succession must NEVER trigger
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 40L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 40L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 40L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))

        // Continuing with alternating ON -> OFF -> ON completes the genuine 4-tap sequence
        now += 300L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))
        now += 350L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 350L
        assertTrue(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))
    }

    @Test
    fun cooldownBlocksDoubleTriggerUntilWindowExpires() {
        var now = 50_000L
        val detector = PowerButtonTapDetector(clockMs = { now })

        // Trigger #1 at t = 51_200ms
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 400L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))
        now += 400L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 400L
        assertTrue(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))

        // Immediate second 4-tap burst during 4000ms cooldown must be ignored
        now += 500L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 400L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))
        now += 400L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 400L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))

        // After cooldown (>= 4000ms since 51_200ms -> 55_300ms), 4 taps trigger again
        now = 55_300L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 350L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))
        now += 350L
        assertFalse(detector.onScreenEvent(ScreenToggleEvent.SCREEN_OFF, now))
        now += 350L
        assertTrue(detector.onScreenEvent(ScreenToggleEvent.SCREEN_ON, now))
    }
}
