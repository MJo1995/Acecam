package com.acecam.app.sos

/**
 * Pure, unit-testable coordination policy governing how Recording Widget (W1),
 * Quick Settings Tile, and SOS Widget (W2) interact across every runtime state.
 *
 * Guarantees:
 * - W1 / QS Tile only ever control RecordingService and NEVER stop or alter SOS Live.
 * - W2 only considers starting local recording AT dispatch confirmation (never on Tap 1/2
 *   or countdown start, so Cancel never leaves an orphan recording).
 * - If Recording is already active when W2 fires, W2 NEVER stops or restarts it.
 * - Stopping SOS Live NEVER stops an ongoing local recording (protects evidence).
 */
enum class RecordingWidgetAction {
    START_RECORDING,
    STOP_RECORDING,
    REQUEST_CAMERA_PERMISSION
}

enum class SosAutoRecordDecision {
    START_LOCAL_RECORDING,
    KEEP_EXISTING_RECORDING,
    SKIP_DISABLED,
    SKIP_NO_CAMERA_PERMISSION
}

object EmergencyRecordingCoordinator {

    fun onRecordingWidgetTap(
        isRecordingServiceAlive: Boolean,
        isRecording: Boolean,
        isStarting: Boolean,
        hasCameraPermission: Boolean
    ): RecordingWidgetAction {
        if (isRecordingServiceAlive && (isRecording || isStarting)) {
            return RecordingWidgetAction.STOP_RECORDING
        }
        return if (hasCameraPermission) {
            RecordingWidgetAction.START_RECORDING
        } else {
            RecordingWidgetAction.REQUEST_CAMERA_PERMISSION
        }
    }

    fun onSosDispatchConfirmed(
        autoRecordOnSos: Boolean,
        isRecordingServiceAlive: Boolean,
        isRecording: Boolean,
        isStarting: Boolean,
        hasCameraPermission: Boolean
    ): SosAutoRecordDecision {
        if (!autoRecordOnSos) return SosAutoRecordDecision.SKIP_DISABLED
        if (isRecordingServiceAlive && (isRecording || isStarting)) {
            return SosAutoRecordDecision.KEEP_EXISTING_RECORDING
        }
        if (!hasCameraPermission) return SosAutoRecordDecision.SKIP_NO_CAMERA_PERMISSION
        return SosAutoRecordDecision.START_LOCAL_RECORDING
    }

    fun shouldStopRecordingWhenSosStopped(): Boolean = false

    fun shouldStopSosWhenRecordingStopped(): Boolean = false
}
