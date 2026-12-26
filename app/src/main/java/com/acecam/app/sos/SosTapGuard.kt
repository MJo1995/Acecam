package com.acecam.app.sos

import android.content.Context
import android.os.SystemClock

data class TapGuardState(
    val tapCount: Int = 0,
    val lastTapElapsedMs: Long = 0L,
    val lastDispatchedElapsedMs: Long = 0L
)

sealed class TapGuardOutcome {
    data class Armed(val tapCount: Int, val requiredTaps: Int) : TapGuardOutcome()
    data object Triggered : TapGuardOutcome()
    data class CooldownBlocked(val remainingSeconds: Long) : TapGuardOutcome()
}

/**
 * Pure, reboot-safe 3-tap accidental-press guard with a 3.5s tap window and 60s dispatch cooldown.
 */
object SosTapGuard {
    const val REQUIRED_TAPS = 3
    const val TAP_WINDOW_MS = 3_500L
    const val COOLDOWN_MS = 60_000L

    private const val PREFS_NAME = "acecam_sos_sync_prefs"
    private const val KEY_TAP_COUNT = "tap_count"
    private const val KEY_LAST_TAP_MS = "last_tap_elapsed_ms"
    private const val KEY_LAST_DISPATCH_MS = "last_dispatch_elapsed_ms"

    fun onTap(state: TapGuardState, nowElapsedMs: Long): Pair<TapGuardState, TapGuardOutcome> {
        val sanitized = sanitizeForReboot(state, nowElapsedMs)

        if (isInCooldown(sanitized, nowElapsedMs)) {
            val elapsed = (nowElapsedMs - sanitized.lastDispatchedElapsedMs).coerceAtLeast(0L)
            val remainingSec = ((COOLDOWN_MS - elapsed + 999L) / 1000L).coerceAtLeast(1L)
            return sanitized to TapGuardOutcome.CooldownBlocked(remainingSec)
        }

        val withinWindow = sanitized.tapCount > 0 &&
            sanitized.lastTapElapsedMs > 0L &&
            (nowElapsedMs - sanitized.lastTapElapsedMs) in 0L..TAP_WINDOW_MS

        val nextCount = if (withinWindow) sanitized.tapCount + 1 else 1
        return if (nextCount >= REQUIRED_TAPS) {
            val triggeredState = TapGuardState(
                tapCount = 0,
                lastTapElapsedMs = 0L,
                lastDispatchedElapsedMs = nowElapsedMs
            )
            triggeredState to TapGuardOutcome.Triggered
        } else {
            val armedState = sanitized.copy(
                tapCount = nextCount,
                lastTapElapsedMs = nowElapsedMs
            )
            armedState to TapGuardOutcome.Armed(nextCount, REQUIRED_TAPS)
        }
    }

    fun isArmedAndValid(state: TapGuardState, nowElapsedMs: Long): Boolean {
        val sanitized = sanitizeForReboot(state, nowElapsedMs)
        return sanitized.tapCount in 1 until REQUIRED_TAPS &&
            sanitized.lastTapElapsedMs > 0L &&
            (nowElapsedMs - sanitized.lastTapElapsedMs) in 0L..TAP_WINDOW_MS
    }

    fun isInCooldown(state: TapGuardState, nowElapsedMs: Long): Boolean {
        val sanitized = sanitizeForReboot(state, nowElapsedMs)
        return sanitized.lastDispatchedElapsedMs > 0L &&
            (nowElapsedMs - sanitized.lastDispatchedElapsedMs) in 0L until COOLDOWN_MS
    }

    fun markDispatched(state: TapGuardState, nowElapsedMs: Long): TapGuardState {
        return TapGuardState(
            tapCount = 0,
            lastTapElapsedMs = 0L,
            lastDispatchedElapsedMs = nowElapsedMs
        )
    }

    fun clearCooldownState(): TapGuardState = TapGuardState()

    private fun sanitizeForReboot(state: TapGuardState, nowElapsedMs: Long): TapGuardState {
        val tapReset = state.lastTapElapsedMs > nowElapsedMs
        val dispatchReset = state.lastDispatchedElapsedMs > nowElapsedMs
        if (!tapReset && !dispatchReset) return state
        return TapGuardState(
            tapCount = if (tapReset) 0 else state.tapCount,
            lastTapElapsedMs = if (tapReset) 0L else state.lastTapElapsedMs,
            lastDispatchedElapsedMs = if (dispatchReset) 0L else state.lastDispatchedElapsedMs
        )
    }

    fun readState(context: Context): TapGuardState {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return TapGuardState(
            tapCount = prefs.getInt(KEY_TAP_COUNT, 0),
            lastTapElapsedMs = prefs.getLong(KEY_LAST_TAP_MS, 0L),
            lastDispatchedElapsedMs = prefs.getLong(KEY_LAST_DISPATCH_MS, 0L)
        )
    }

    fun writeState(context: Context, state: TapGuardState) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_TAP_COUNT, state.tapCount)
            .putLong(KEY_LAST_TAP_MS, state.lastTapElapsedMs)
            .putLong(KEY_LAST_DISPATCH_MS, state.lastDispatchedElapsedMs)
            .apply()
    }

    fun clearArmedTaps(context: Context) {
        val now = SystemClock.elapsedRealtime()
        val current = sanitizeForReboot(readState(context), now)
        writeState(context, current.copy(tapCount = 0, lastTapElapsedMs = 0L))
    }

    fun clearCooldown(context: Context) {
        writeState(context, TapGuardState())
    }
}
