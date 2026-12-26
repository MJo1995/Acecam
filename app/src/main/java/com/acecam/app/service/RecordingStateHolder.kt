package com.acecam.app.service

import com.acecam.app.camera.CameraLens
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class RecordingRuntimeState(
    val isRecording: Boolean = false,
    val isStarting: Boolean = false,
    val elapsedSeconds: Long = 0L,
    val currentFileBytes: Long = 0L,
    val segmentIndex: Int = 1,
    val activeLens: CameraLens = CameraLens.BACK,
    val activeQualitySummary: String = "",
    val isTorchOn: Boolean = false,
    val isTorchAvailable: Boolean = false,
    val isAudioEnabled: Boolean = true,
    val activeFilePath: String? = null,
    val lastMessage: String? = null
)

object RecordingStateHolder {
    private val _state = MutableStateFlow(RecordingRuntimeState())
    val state: StateFlow<RecordingRuntimeState> = _state.asStateFlow()

    fun update(transform: (RecordingRuntimeState) -> RecordingRuntimeState) {
        _state.update(transform)
    }

    fun clearMessage() {
        _state.update { it.copy(lastMessage = null) }
    }

    fun resetIdle(message: String? = null) {
        _state.update {
            RecordingRuntimeState(lastMessage = message)
        }
    }
}
