package com.acecam.app

import com.acecam.app.data.UpdateReminderPolicy
import com.acecam.app.data.UpdateReminderState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the 100% offline mandatory 30-day update check policy.
 */
class UpdateReminderPolicyTest {

    @Test
    fun firstLaunch_resetsBaselineAndDoesNotPromptImmediately() {
        val fresh = UpdateReminderState()
        val now = 1_700_000_000_000L

        assertTrue(UpdateReminderPolicy.shouldResetBaseline(fresh, currentVersionCode = 10))
        assertFalse(
            UpdateReminderPolicy.shouldShowMandatoryUpdatePrompt(
                state = fresh,
                currentVersionCode = 10,
                nowMs = now,
                isRecordingOrStarting = false,
                isSosActive = false
            )
        )
    }

    @Test
    fun mandatoryPrompt_staysHiddenBefore30DaysAndShowsAtOrAfter30Days() {
        val t0 = 1_700_000_000_000L
        val state = UpdateReminderState(
            lastCheckedAtMs = t0,
            lastSeenVersionCode = 10
        )

        // 29 days, 23 hours, 59 minutes -> hidden
        assertFalse(
            UpdateReminderPolicy.shouldShowMandatoryUpdatePrompt(
                state = state,
                currentVersionCode = 10,
                nowMs = t0 + UpdateReminderPolicy.REMINDER_INTERVAL_MS - 1_000L,
                isRecordingOrStarting = false,
                isSosActive = false
            )
        )

        // Exactly 30 days -> mandatory popup shown
        assertTrue(
            UpdateReminderPolicy.shouldShowMandatoryUpdatePrompt(
                state = state,
                currentVersionCode = 10,
                nowMs = t0 + UpdateReminderPolicy.REMINDER_INTERVAL_MS,
                isRecordingOrStarting = false,
                isSosActive = false
            )
        )
    }

    @Test
    fun mandatoryPrompt_resetsBaselineOnAppUpgradeSoNewVersionNeverPromptsImmediately() {
        val t0 = 1_700_000_000_000L
        val oldState = UpdateReminderState(
            lastCheckedAtMs = t0,
            lastSeenVersionCode = 9
        )
        val after40Days = t0 + (40L * 24L * 60L * 60L * 1000L)

        assertTrue(UpdateReminderPolicy.shouldResetBaseline(oldState, currentVersionCode = 10))
        assertFalse(
            UpdateReminderPolicy.shouldShowMandatoryUpdatePrompt(
                state = oldState,
                currentVersionCode = 10,
                nowMs = after40Days,
                isRecordingOrStarting = false,
                isSosActive = false
            )
        )
    }

    @Test
    fun mandatoryPrompt_neverInterruptsActiveRecordingOrSos() {
        val t0 = 1_700_000_000_000L
        val after35Days = t0 + (35L * 24L * 60L * 60L * 1000L)
        val dueState = UpdateReminderState(
            lastCheckedAtMs = t0,
            lastSeenVersionCode = 10
        )

        // Recording active -> suppressed so emergency/recording is never blocked
        assertFalse(
            UpdateReminderPolicy.shouldShowMandatoryUpdatePrompt(
                state = dueState,
                currentVersionCode = 10,
                nowMs = after35Days,
                isRecordingOrStarting = true,
                isSosActive = false
            )
        )

        // SOS active -> suppressed
        assertFalse(
            UpdateReminderPolicy.shouldShowMandatoryUpdatePrompt(
                state = dueState,
                currentVersionCode = 10,
                nowMs = after35Days,
                isRecordingOrStarting = false,
                isSosActive = true
            )
        )
    }

    @Test
    fun mandatoryPrompt_handlesClockSkewBackwardsSafely() {
        val t0 = 1_700_000_000_000L
        val state = UpdateReminderState(
            lastCheckedAtMs = t0,
            lastSeenVersionCode = 10
        )
        assertFalse(
            UpdateReminderPolicy.shouldShowMandatoryUpdatePrompt(
                state = state,
                currentVersionCode = 10,
                nowMs = t0 - 60_000L,
                isRecordingOrStarting = false,
                isSosActive = false
            )
        )
    }
}
