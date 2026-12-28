package com.acecam.app.sos

import android.content.Intent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SosRuntimeState(
    val isCountdownActive: Boolean = false,
    val countdownRemainingSec: Int = 0,
    val isDispatching: Boolean = false,
    val keepOverlayVisible: Boolean = false,
    val isLiveTrackingActive: Boolean = false,
    val liveUpdatesSent: Int = 0,
    val liveEndsAtMs: Long = 0L,
    val lastStatusMessage: String? = null
)

object SosStateHolder {
    private val _state = MutableStateFlow(SosRuntimeState())
    val state: StateFlow<SosRuntimeState> = _state.asStateFlow()

    /**
     * Emits a WhatsApp launch Intent to any currently visible SOS foreground Activity
     * (SosCountdownActivity) so Android 14–16 BAL never blocks opening WhatsApp.
     */
    private val _whatsAppLaunchIntent = MutableSharedFlow<Intent>(extraBufferCapacity = 2)
    val whatsAppLaunchIntent: SharedFlow<Intent> = _whatsAppLaunchIntent.asSharedFlow()

    /**
     * Emits a local-only auto-record trigger to the currently visible SosCountdownActivity
     * at dispatch confirmation so Android 14–16 legally permits starting FOREGROUND_SERVICE_TYPE_CAMERA.
     */
    private val _autoRecordStartEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    val autoRecordStartEvent: SharedFlow<Unit> = _autoRecordStartEvent.asSharedFlow()

    private val _isForegroundActivityVisible = MutableStateFlow(false)
    val isForegroundActivityVisibleFlow: StateFlow<Boolean> = _isForegroundActivityVisible.asStateFlow()

    var isForegroundSosActivityVisible: Boolean
        get() = _isForegroundActivityVisible.value
        set(value) {
            _isForegroundActivityVisible.value = value
        }

    fun emitWhatsAppLaunch(intent: Intent): Boolean {
        return isForegroundSosActivityVisible && _whatsAppLaunchIntent.tryEmit(intent)
    }

    fun emitAutoRecordStart(): Boolean {
        return isForegroundSosActivityVisible && _autoRecordStartEvent.tryEmit(Unit)
    }

    fun update(transform: (SosRuntimeState) -> SosRuntimeState) {
        _state.update(transform)
    }

    fun clearMessage() {
        _state.update { it.copy(lastStatusMessage = null) }
    }

    fun resetIdle(message: String? = null) {
        _state.update { SosRuntimeState(lastStatusMessage = message) }
    }
}
