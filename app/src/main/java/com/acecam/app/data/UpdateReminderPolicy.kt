package com.acecam.app.data

data class UpdateReminderState(
    val lastCheckedAtMs: Long = 0L,
    val lastSeenVersionCode: Int = 0
)

/**
 * Pure, 100% offline mandatory 30-day update check policy.
 *
 * - Uses zero network permissions, zero background jobs, and zero battery while idle.
 * - Always active (cannot be disabled) and evaluated strictly when the user opens AceCam.
 * - Resets its 30-day baseline on first launch, whenever the app is updated to a newer versionCode,
 *   and whenever the user opens the GitHub Releases link to verify updates.
 * - Strictly suppressed while recording, starting, or during an active SOS so emergencies are never blocked.
 */
object UpdateReminderPolicy {
    const val LATEST_RELEASE_URL = "https://github.com/MJo1995/Acecam/releases/latest"
    const val REMINDER_INTERVAL_DAYS = 30L
    const val REMINDER_INTERVAL_MS = REMINDER_INTERVAL_DAYS * 24L * 60L * 60L * 1000L

    fun shouldResetBaseline(
        state: UpdateReminderState,
        currentVersionCode: Int
    ): Boolean {
        return state.lastCheckedAtMs <= 0L || currentVersionCode > state.lastSeenVersionCode
    }

    fun shouldShowMandatoryUpdatePrompt(
        state: UpdateReminderState,
        currentVersionCode: Int,
        nowMs: Long,
        isRecordingOrStarting: Boolean,
        isSosActive: Boolean
    ): Boolean {
        if (isRecordingOrStarting || isSosActive) return false
        if (shouldResetBaseline(state, currentVersionCode)) return false
        if (nowMs < state.lastCheckedAtMs) return false
        return (nowMs - state.lastCheckedAtMs) >= REMINDER_INTERVAL_MS
    }
}
