package com.acecam.app

import com.acecam.app.sos.EmergencyRecordingCoordinator
import com.acecam.app.sos.RecordingWidgetAction
import com.acecam.app.sos.SosAutoRecordDecision
import com.acecam.app.ui.AceCamViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Full interaction matrix unit tests for 2-widget coordination (Recording Widget W1 / QS Tile
 * and SOS Widget W2) and Recents exclusion rules.
 */
class EmergencyRecordingCoordinatorTest {

    // =========================================================================
    // 1. Recording Widget (W1) / Quick Settings Tile Policy
    // =========================================================================

    @Test
    fun w1Tap_whileIdleWithCameraPermission_startsRecordingOnly() {
        val action = EmergencyRecordingCoordinator.onRecordingWidgetTap(
            isRecordingServiceAlive = false,
            isRecording = false,
            isStarting = false,
            hasCameraPermission = true
        )
        assertEquals(RecordingWidgetAction.START_RECORDING, action)
    }

    @Test
    fun w1Tap_whileIdleWithoutCameraPermission_requestsCameraPermission() {
        val action = EmergencyRecordingCoordinator.onRecordingWidgetTap(
            isRecordingServiceAlive = false,
            isRecording = false,
            isStarting = false,
            hasCameraPermission = false
        )
        assertEquals(RecordingWidgetAction.REQUEST_CAMERA_PERMISSION, action)
    }

    @Test
    fun w1Tap_whileActivelyRecording_stopsRecordingWithoutTouchingSosLive() {
        val action = EmergencyRecordingCoordinator.onRecordingWidgetTap(
            isRecordingServiceAlive = true,
            isRecording = true,
            isStarting = false,
            hasCameraPermission = true
        )
        assertEquals(RecordingWidgetAction.STOP_RECORDING, action)
        assertFalse(EmergencyRecordingCoordinator.shouldStopSosWhenRecordingStopped())
    }

    @Test
    fun w1Tap_whileCameraStarting_stopsCleanly() {
        val action = EmergencyRecordingCoordinator.onRecordingWidgetTap(
            isRecordingServiceAlive = true,
            isRecording = false,
            isStarting = true,
            hasCameraPermission = true
        )
        assertEquals(RecordingWidgetAction.STOP_RECORDING, action)
    }

    @Test
    fun w1Tap_withStaleStateAfterOsKill_startsFreshInsteadOfGettingStuckOnStop() {
        val action = EmergencyRecordingCoordinator.onRecordingWidgetTap(
            isRecordingServiceAlive = false,
            isRecording = true,
            isStarting = false,
            hasCameraPermission = true
        )
        assertEquals(RecordingWidgetAction.START_RECORDING, action)
    }

    // =========================================================================
    // 2. SOS Widget (W2) Dispatch Confirmation Policy
    // =========================================================================

    @Test
    fun w2Confirmed_whileIdleAndAutoRecordOnWithCameraPerm_startsLocalRecording() {
        val decision = EmergencyRecordingCoordinator.onSosDispatchConfirmed(
            autoRecordOnSos = true,
            isRecordingServiceAlive = false,
            isRecording = false,
            isStarting = false,
            hasCameraPermission = true
        )
        assertEquals(SosAutoRecordDecision.START_LOCAL_RECORDING, decision)
    }

    @Test
    fun w2Confirmed_whileIdleAndAutoRecordOff_neverTouchesCamera() {
        val decision = EmergencyRecordingCoordinator.onSosDispatchConfirmed(
            autoRecordOnSos = false,
            isRecordingServiceAlive = false,
            isRecording = false,
            isStarting = false,
            hasCameraPermission = true
        )
        assertEquals(SosAutoRecordDecision.SKIP_DISABLED, decision)
    }

    @Test
    fun w2Confirmed_whileAlreadyRecording_keepsExistingRecordingUntouched() {
        val decision = EmergencyRecordingCoordinator.onSosDispatchConfirmed(
            autoRecordOnSos = true,
            isRecordingServiceAlive = true,
            isRecording = true,
            isStarting = false,
            hasCameraPermission = true
        )
        assertEquals(SosAutoRecordDecision.KEEP_EXISTING_RECORDING, decision)
    }

    @Test
    fun w2Confirmed_whileRecordingIsStarting_keepsExistingStartupUntouched() {
        val decision = EmergencyRecordingCoordinator.onSosDispatchConfirmed(
            autoRecordOnSos = true,
            isRecordingServiceAlive = true,
            isRecording = false,
            isStarting = true,
            hasCameraPermission = true
        )
        assertEquals(SosAutoRecordDecision.KEEP_EXISTING_RECORDING, decision)
    }

    @Test
    fun w2Confirmed_withMissingCameraPermission_skipsCameraSoSosStillDispatches() {
        val decision = EmergencyRecordingCoordinator.onSosDispatchConfirmed(
            autoRecordOnSos = true,
            isRecordingServiceAlive = false,
            isRecording = false,
            isStarting = false,
            hasCameraPermission = false
        )
        assertEquals(SosAutoRecordDecision.SKIP_NO_CAMERA_PERMISSION, decision)
    }

    @Test
    fun w2Confirmed_withStaleDeadRecordingStateAndAutoRecordOn_startsFreshLocalRecording() {
        val decision = EmergencyRecordingCoordinator.onSosDispatchConfirmed(
            autoRecordOnSos = true,
            isRecordingServiceAlive = false,
            isRecording = true,
            isStarting = false,
            hasCameraPermission = true
        )
        assertEquals(SosAutoRecordDecision.START_LOCAL_RECORDING, decision)
    }

    @Test
    fun stopSosLive_whileRecordingIsRunning_neverStopsLocalRecording() {
        assertFalse(EmergencyRecordingCoordinator.shouldStopRecordingWhenSosStopped())
    }

    // =========================================================================
    // 3. Recents Exclusion (Recording OR SOS Active)
    // =========================================================================

    @Test
    fun shouldExcludeFromRecents_returnsTrueForAnyRecordingOrSosActiveState() {
        assertFalse(
            AceCamViewModel.shouldExcludeFromRecents(
                isRecording = false,
                isStarting = false,
                isCountdownActive = false,
                isDispatching = false,
                isLiveTrackingActive = false
            )
        )
        assertTrue(
            AceCamViewModel.shouldExcludeFromRecents(
                isRecording = true,
                isStarting = false
            )
        )
        assertTrue(
            AceCamViewModel.shouldExcludeFromRecents(
                isRecording = false,
                isStarting = true
            )
        )
        assertTrue(
            AceCamViewModel.shouldExcludeFromRecents(
                isRecording = false,
                isStarting = false,
                isCountdownActive = true
            )
        )
        assertTrue(
            AceCamViewModel.shouldExcludeFromRecents(
                isRecording = false,
                isStarting = false,
                isDispatching = true
            )
        )
        assertTrue(
            AceCamViewModel.shouldExcludeFromRecents(
                isRecording = false,
                isStarting = false,
                isLiveTrackingActive = true
            )
        )
    }
}
