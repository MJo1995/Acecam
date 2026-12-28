package com.acecam.app

import com.acecam.app.battery.BatteryAlertReceiver
import com.acecam.app.battery.BatteryMonitorJobService
import com.acecam.app.service.RecordingStateHolder
import com.acecam.app.service.RecordingToggleHelper
import android.content.pm.ServiceInfo
import com.acecam.app.sos.SmsBurstGuard
import com.acecam.app.sos.SmsSendResult
import com.acecam.app.sos.SmsSequenceResult
import com.acecam.app.sos.SosLocationEvaluator
import com.acecam.app.sos.SosLocationSnapshot
import com.acecam.app.sos.SmsBurstState
import com.acecam.app.sos.SosDispatchService
import com.acecam.app.sos.SosLiveDuration
import com.acecam.app.util.runCatchingCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests for Phase 1 reliability, ANR prevention, SMS burst protection,
 * WakeLock duty-cycling, and Recents recording policy fixes.
 */
class Phase1AuditFixesTest {

    // =========================================================================
    // 1. Cancellation-safe runCatchingCancellable
    // =========================================================================

    @Test
    fun runCatchingCancellable_returnsSuccessAndWrapsRegularExceptions() {
        val ok = runCatchingCancellable { 42 }
        assertTrue(ok.isSuccess)
        assertEquals(42, ok.getOrNull())

        val err = runCatchingCancellable<Int> { throw IllegalStateException("boom") }
        assertTrue(err.isFailure)
        assertTrue(err.exceptionOrNull() is IllegalStateException)
    }

    @Test(expected = CancellationException::class)
    fun runCatchingCancellable_alwaysRethrowsCancellationException() {
        runCatchingCancellable {
            throw CancellationException("cancelled")
        }
    }

    @Test
    fun runCatchingCancellable_doesNotSwallowCoroutineCancellation() = runBlocking {
        var swallowedCancellation = false
        val job = launch {
            runCatchingCancellable {
                delay(10_000L)
            }
            swallowedCancellation = true
        }
        delay(25L)
        job.cancel()
        job.join()
        assertFalse("CancellationException must propagate instead of continuing", swallowedCancellation)
    }

    // =========================================================================
    // 2. SmsBurstGuard (AOSP 30 parts / 60s headroom + SOS reservation + reboot safety)
    // =========================================================================

    @Test
    fun smsBurstGuard_enforcesSosCapAndReservesHeadroomForSosOverBatteryAlerts() {
        var state = SmsBurstState()
        val t0 = 100_000L

        // Battery alerts (non-SOS) can consume up to MAX_PARTS_PER_WINDOW - SOS_RESERVED_PARTS (18)
        repeat(SmsBurstGuard.NON_SOS_MAX_PARTS_PER_WINDOW) { idx ->
            val (next, allowed) = SmsBurstGuard.tryReserve(state, partsCount = 1, isSos = false, nowElapsedMs = t0 + idx)
            assertTrue("Non-SOS part ${idx + 1} should be allowed", allowed)
            state = next
        }

        // 19th non-SOS part must be blocked to preserve SOS headroom
        val (afterBlockedBattery, batteryAllowed) = SmsBurstGuard.tryReserve(
            state = state,
            partsCount = 1,
            isSos = false,
            nowElapsedMs = t0 + 1_000L
        )
        assertFalse("Non-SOS must not consume SOS reserved parts", batteryAllowed)
        assertEquals(0, SmsBurstGuard.remainingCapacity(afterBlockedBattery, isSos = false, nowElapsedMs = t0 + 1_000L))
        assertEquals(
            SmsBurstGuard.SOS_RESERVED_PARTS,
            SmsBurstGuard.remainingCapacity(afterBlockedBattery, isSos = true, nowElapsedMs = t0 + 1_000L)
        )

        // Urgent SOS still has all 6 reserved parts available
        val (afterSos, sosAllowed) = SmsBurstGuard.tryReserve(
            state = afterBlockedBattery,
            partsCount = SmsBurstGuard.SOS_RESERVED_PARTS,
            isSos = true,
            nowElapsedMs = t0 + 1_000L
        )
        assertTrue("Reserved SOS parts must remain available", sosAllowed)
        assertEquals(0, SmsBurstGuard.remainingCapacity(afterSos, isSos = true, nowElapsedMs = t0 + 1_000L))

        // 25th part in the same 60s window must be rejected even for SOS (protects AOSP 30/60s limit)
        val (_, overCapAllowed) = SmsBurstGuard.tryReserve(
            state = afterSos,
            partsCount = 1,
            isSos = true,
            nowElapsedMs = t0 + 2_000L
        )
        assertFalse("SOS must not exceed MAX_PARTS_PER_WINDOW (24)", overCapAllowed)
        assertTrue(SmsBurstGuard.msUntilNextSlot(afterSos, 1, isSos = true, nowElapsedMs = t0 + 2_000L) > 0L)
    }

    @Test
    fun smsBurstGuard_slidesWindowAndRecoversSafelyAfterDeviceReboot() {
        val t0 = 500_000L
        val (saturated, allowed) = SmsBurstGuard.tryReserve(
            state = SmsBurstState(),
            partsCount = SmsBurstGuard.MAX_PARTS_PER_WINDOW,
            isSos = true,
            nowElapsedMs = t0
        )
        assertTrue(allowed)
        assertEquals(0, SmsBurstGuard.remainingCapacity(saturated, isSos = true, nowElapsedMs = t0 + 59_999L))

        // Exactly WINDOW_MS later, capacity is completely restored
        assertEquals(
            SmsBurstGuard.MAX_PARTS_PER_WINDOW,
            SmsBurstGuard.remainingCapacity(saturated, isSos = true, nowElapsedMs = t0 + SmsBurstGuard.WINDOW_MS)
        )

        // Reboot simulation: elapsedRealtime resets below persisted timestamps (e.g. 5_000L < 500_000L)
        val afterRebootNow = 5_000L
        assertEquals(
            SmsBurstGuard.MAX_PARTS_PER_WINDOW,
            SmsBurstGuard.remainingCapacity(saturated, isSos = true, nowElapsedMs = afterRebootNow)
        )
        val (rebootState, allowedAfterReboot) = SmsBurstGuard.tryReserve(
            state = saturated,
            partsCount = 3,
            isSos = true,
            nowElapsedMs = afterRebootNow
        )
        assertTrue("Guard must prune future timestamps after reboot", allowedAfterReboot)
        assertEquals(3, rebootState.partTimestampsElapsedMs.size)
    }

    // =========================================================================
    // 3. BatteryMonitorJobService Job ID Isolation
    // =========================================================================

    @Test
    fun batteryMonitorJobIds_areDistinctFromPeriodicJobAndAlarmRequestCode() {
        assertNotEquals(
            "Periodic and immediate Job IDs must never collide",
            BatteryMonitorJobService.JOB_ID,
            BatteryMonitorJobService.JOB_ID_IMMEDIATE
        )
        assertNotEquals(BatteryMonitorJobService.JOB_ID, BatteryAlertReceiver.ALARM_REQUEST_CODE)
        assertNotEquals(BatteryMonitorJobService.JOB_ID_IMMEDIATE, BatteryAlertReceiver.ALARM_REQUEST_CODE)
    }

    // =========================================================================
    // 4. SosDispatchService WakeLock Duty-Cycling & Auto-Record/WhatsApp Handoff
    // =========================================================================

    @Test
    fun sosDispatchService_enablesDutyCyclingOnlyForIntervalsTenMinutesOrLonger() {
        assertFalse(SosDispatchService.shouldDutyCycleWakeLock(SosLiveDuration.OFF))
        assertFalse(SosDispatchService.shouldDutyCycleWakeLock(SosLiveDuration.MIN_15))
        assertFalse(SosDispatchService.shouldDutyCycleWakeLock(SosLiveDuration.MIN_30))
        assertTrue(SosDispatchService.shouldDutyCycleWakeLock(SosLiveDuration.HOUR_1))
        assertTrue(SosDispatchService.shouldDutyCycleWakeLock(SosLiveDuration.HOURS_8))
    }

    @Test
    fun sosDispatchService_handoffDelayIs100msAndWakeLockTimeoutContractPreserved() {
        assertEquals(100L, SosDispatchService.AUTO_RECORD_WHATSAPP_HANDOFF_MS)
        assertEquals(70L * 60_000L, SosDispatchService.computeWakeLockTimeoutMs(SosLiveDuration.HOUR_1))
        assertEquals(490L * 60_000L, SosDispatchService.computeWakeLockTimeoutMs(SosLiveDuration.HOURS_8))
    }

    // =========================================================================
    // 5. RecordingToggleHelper unified active-recording check
    // =========================================================================

    @Test
    fun recordingToggleHelper_reportsFalseWhenServiceIsNotAliveEvenIfStateHasStaleFlags() {
        RecordingStateHolder.update { it.copy(isRecording = true, isStarting = false) }
        try {
            assertFalse(
                "Widget/helper must not report active recording when RecordingService is dead",
                RecordingToggleHelper.isActivelyRecordingOrStarting()
            )
            RecordingStateHolder.update { it.copy(isRecording = false, isStarting = true) }
            assertFalse(
                "Widget/helper must not report starting when RecordingService is dead",
                RecordingToggleHelper.isActivelyRecordingOrStarting()
            )
        } finally {
            RecordingStateHolder.resetIdle()
        }
    }

    // =========================================================================
    // 6. Wave 2 Regression Tests (AUD-06, AUD-11, AUD-12, AUD-13)
    // =========================================================================

    @Test
    fun smsBurstGuard_refundsQuotaOnConfirmedModemFailure() {
        val t0 = 500_000L
        val (reserved, allowed) = SmsBurstGuard.tryReserve(
            state = SmsBurstState(),
            partsCount = 4,
            isSos = true,
            nowElapsedMs = t0
        )
        assertTrue(allowed)
        assertEquals(4, reserved.partTimestampsElapsedMs.size)

        val refunded = SmsBurstGuard.releaseReservation(
            state = reserved,
            partsCount = 4,
            nowElapsedMs = t0 + 1_000L
        )
        assertEquals(0, refunded.partTimestampsElapsedMs.size)
        assertEquals(
            SmsBurstGuard.MAX_PARTS_PER_WINDOW,
            SmsBurstGuard.remainingCapacity(refunded, isSos = true, nowElapsedMs = t0 + 1_000L)
        )
    }

    @Test
    fun smsSequenceResult_distinguishesCompletePartialAndTimedOut() {
        val full = SmsSequenceResult(
            primaryResult = SmsSendResult.Sent,
            results = listOf(SmsSendResult.Sent, SmsSendResult.Sent),
            expectedTotal = 2
        )
        assertTrue(full.isCompleteSuccess)
        assertFalse(full.isPartialSuccess)
        assertTrue(full.anyConfirmedSent)

        val partial = SmsSequenceResult(
            primaryResult = SmsSendResult.Sent,
            results = listOf(SmsSendResult.Sent, SmsSendResult.NoService),
            expectedTotal = 2
        )
        assertFalse(partial.isCompleteSuccess)
        assertTrue(partial.isPartialSuccess)
        assertTrue(partial.anyConfirmedSent)

        val timedOutOnly = SmsSequenceResult(
            primaryResult = SmsSendResult.TimedOut,
            results = listOf(SmsSendResult.TimedOut),
            expectedTotal = 1
        )
        assertFalse(timedOutOnly.isCompleteSuccess)
        assertFalse(timedOutOnly.anyConfirmedSent)
        assertTrue(timedOutOnly.anySubmittedOrSent)
        assertEquals(1, timedOutOnly.timedOutCount)
    }

    @Test
    fun sosLocationEvaluator_preventsDuplicateStaleCachedTicksOnLiveLoop() {
        val sentFix = SosLocationSnapshot(30.04442, 31.23571, 15f, 5_000L, SosLocationSnapshot.PROVIDER_GPS)
        val sameStaleCache = SosLocationSnapshot(30.04442, 31.23571, 15f, 180_000L, SosLocationSnapshot.PROVIDER_GPS)
        val freshLiveFix = SosLocationSnapshot(30.04443, 31.23572, 12f, 2_000L, SosLocationSnapshot.PROVIDER_GPS)
        val movedStaleFix = SosLocationSnapshot(30.04500, 31.23571, 20f, 120_000L, SosLocationSnapshot.PROVIDER_GPS)

        assertFalse(SosLocationEvaluator.shouldSendScheduledLiveTick(sentFix, sameStaleCache))
        assertTrue(SosLocationEvaluator.shouldSendScheduledLiveTick(sentFix, freshLiveFix))
        assertTrue(SosLocationEvaluator.shouldSendScheduledLiveTick(sentFix, movedStaleFix))
        assertTrue(SosLocationEvaluator.shouldSendScheduledLiveTick(null, sameStaleCache))
    }

    @Test
    fun sosDispatchService_detectsShortServiceRestrictionOnAndroid14Plus() {
        assertTrue(
            SosDispatchService.isShortServiceRestricted(
                activeFgsType = ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE,
                sdkInt = 34
            )
        )
        assertFalse(
            SosDispatchService.isShortServiceRestricted(
                activeFgsType = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
                sdkInt = 36
            )
        )
        assertFalse(
            SosDispatchService.isShortServiceRestricted(
                activeFgsType = ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE,
                sdkInt = 33
            )
        )
    }
}
