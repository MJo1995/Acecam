package com.acecam.app.service

/**
 * User-selectable action triggered by 4 rapid power-button presses (screen ON/OFF toggles).
 * Disabled ([OFF]) by default so zero background monitoring runs unless explicitly opted in.
 */
enum class PowerButtonTriggerMode {
    OFF,
    SOS,
    RECORD
}

/**
 * Discrete screen state broadcast events used to infer physical power-button presses
 * without AccessibilityService or root privileges.
 */
enum class ScreenToggleEvent {
    SCREEN_ON,
    SCREEN_OFF
}

/**
 * Pure JVM, framework-independent state machine that detects [requiredTaps] rapid alternating
 * screen ON/OFF toggles within [windowMs] using an injectable monotonic clock.
 *
 * Works identically whether the phone starts unlocked (OFF -> ON -> OFF -> ON) or locked
 * (ON -> OFF -> ON -> OFF), while guarding against:
 * - Accidental slow toggles via [windowMs] and [maxGapMs] auto-reset.
 * - Duplicate identical OEM broadcasts via [duplicateDebounceMs].
 * - Double-firing via post-trigger [cooldownMs].
 */
class PowerButtonTapDetector(
    private val requiredTaps: Int = DEFAULT_REQUIRED_TAPS,
    private val windowMs: Long = DEFAULT_WINDOW_MS,
    private val maxGapMs: Long = DEFAULT_MAX_GAP_MS,
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
    private val duplicateDebounceMs: Long = DEFAULT_DUPLICATE_DEBOUNCE_MS,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    init {
        require(requiredTaps >= 2) { "requiredTaps must be >= 2" }
        require(windowMs > 0L) { "windowMs must be > 0" }
        require(maxGapMs > 0L) { "maxGapMs must be > 0" }
        require(cooldownMs >= 0L) { "cooldownMs must be >= 0" }
        require(duplicateDebounceMs >= 0L) { "duplicateDebounceMs must be >= 0" }
    }

    private var tapCount: Int = 0
    private var firstTapAtMs: Long = NO_TIMESTAMP
    private var lastEventAtMs: Long = NO_TIMESTAMP
    private var lastEvent: ScreenToggleEvent? = null
    private var lastTriggeredAtMs: Long = NO_TIMESTAMP

    /**
     * Feeds a screen toggle event into the detector.
     *
     * @return `true` if the [requiredTaps] threshold was just reached and the action should fire.
     */
    fun onScreenEvent(event: ScreenToggleEvent, nowMs: Long = clockMs()): Boolean {
        // 1. Ignore events during post-trigger cooldown window
        if (lastTriggeredAtMs != NO_TIMESTAMP) {
            val sinceTrigger = nowMs - lastTriggeredAtMs
            if (sinceTrigger in 0L until cooldownMs) {
                return false
            }
        }

        // 2. Debounce consecutive duplicate broadcasts (e.g., OEM firing SCREEN_OFF twice)
        if (lastEvent == event && lastEventAtMs != NO_TIMESTAMP) {
            val sinceLast = nowMs - lastEventAtMs
            if (sinceLast in 0L..duplicateDebounceMs) {
                return false
            }
            // Non-alternating event outside debounce cannot continue a power-toggle streak; restart at 1
            startFreshStreak(event, nowMs)
            return false
        }

        // 3. Start a new streak if none active, clock moved backward, or window/gap expired
        val expired = tapCount == 0 ||
            firstTapAtMs == NO_TIMESTAMP ||
            lastEventAtMs == NO_TIMESTAMP ||
            nowMs < lastEventAtMs ||
            (nowMs - firstTapAtMs) > windowMs ||
            (nowMs - lastEventAtMs) > maxGapMs

        if (expired) {
            startFreshStreak(event, nowMs)
            return false
        }

        // 4. Advance alternating toggle streak
        tapCount += 1
        lastEvent = event
        lastEventAtMs = nowMs

        if (tapCount >= requiredTaps) {
            clearStreak()
            lastTriggeredAtMs = nowMs
            return true
        }
        return false
    }

    fun reset() {
        clearStreak()
        lastTriggeredAtMs = NO_TIMESTAMP
    }

    private fun startFreshStreak(event: ScreenToggleEvent, nowMs: Long) {
        tapCount = 1
        firstTapAtMs = nowMs
        lastEventAtMs = nowMs
        lastEvent = event
    }

    private fun clearStreak() {
        tapCount = 0
        firstTapAtMs = NO_TIMESTAMP
        lastEventAtMs = NO_TIMESTAMP
        lastEvent = null
    }

    companion object {
        const val DEFAULT_REQUIRED_TAPS = 4
        const val DEFAULT_WINDOW_MS = 5_000L
        const val DEFAULT_MAX_GAP_MS = 1_800L
        const val DEFAULT_COOLDOWN_MS = 4_000L
        const val DEFAULT_DUPLICATE_DEBOUNCE_MS = 180L
        private const val NO_TIMESTAMP = Long.MIN_VALUE
    }
}
