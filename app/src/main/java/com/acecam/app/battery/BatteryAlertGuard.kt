package com.acecam.app.battery

data class BatteryAlertState(
    val alertedInCurrentCycle: Boolean = false,
    val alertCountInCycle: Int = 0,
    val lastAlertElapsedMs: Long = 0L,
    val lastAlertedPercent: Int = 0,
    val chargerNotifiedInCurrentCycle: Boolean = false
)

enum class BatteryAlertDecision {
    NONE,
    SEND_LOW_BATTERY_ALERT,
    SEND_CHARGER_CONNECTED_ALERT
}

/**
 * Pure hysteresis & cadence guard ensuring:
 * - Low-Battery alert fires immediately when battery <= threshold while discharging,
 * - Repeats gently at most every [REPEAT_INTERVAL_MS] (5 min) up to [MAX_ALERTS_PER_CYCLE] (4 total)
 *   so it never spams or drains SMS credit,
 * - Sends ONE reassuring charger-connected / recovery alert if the charger is plugged in (or
 *   battery rises by +2%) after a low-battery alert was sent,
 * - Re-arms automatically once charged past (threshold + [REARM_MARGIN_PERCENT]).
 */
object BatteryAlertGuard {
    const val REARM_MARGIN_PERCENT = 10
    const val REPEAT_INTERVAL_MS = 5L * 60_000L
    const val MAX_ALERTS_PER_CYCLE = 4
    const val RECOVERY_RISE_PERCENT = 2

    const val INTERVAL_IMMINENT_MS = 2L * 60_000L
    const val INTERVAL_APPROACHING_MS = 5L * 60_000L
    const val INTERVAL_FAR_MS = 15L * 60_000L

    fun evaluate(
        percent: Int,
        isCharging: Boolean,
        thresholdPercent: Int,
        state: BatteryAlertState
    ): Pair<BatteryAlertState, Boolean> {
        if (percent !in 1..100 || thresholdPercent !in 5..50) {
            return state to false
        }

        val rearmLevel = (thresholdPercent + REARM_MARGIN_PERCENT).coerceAtMost(100)
        if (percent >= rearmLevel) {
            return BatteryAlertState() to false
        }

        if (!isCharging && percent <= thresholdPercent && !state.alertedInCurrentCycle) {
            return state.copy(
                alertedInCurrentCycle = true,
                alertCountInCycle = 1,
                lastAlertedPercent = percent,
                chargerNotifiedInCurrentCycle = false
            ) to true
        }

        return state to false
    }

    fun evaluateCycle(
        percent: Int,
        isCharging: Boolean,
        thresholdPercent: Int,
        nowElapsedMs: Long,
        state: BatteryAlertState
    ): Pair<BatteryAlertState, BatteryAlertDecision> {
        if (percent !in 1..100 || thresholdPercent !in 5..50) {
            return state to BatteryAlertDecision.NONE
        }

        val sanitized = if (state.lastAlertElapsedMs > nowElapsedMs) {
            state.copy(lastAlertElapsedMs = 0L)
        } else {
            state
        }

        val rearmLevel = (thresholdPercent + REARM_MARGIN_PERCENT).coerceAtMost(100)

        // 1) Charger connected or battery rose >= +2% after a prior low-battery alert -> send 1 reassuring notice
        val recoveredOrCharging = isCharging ||
            (sanitized.lastAlertedPercent > 0 && percent >= sanitized.lastAlertedPercent + RECOVERY_RISE_PERCENT)
        if (sanitized.alertedInCurrentCycle && !sanitized.chargerNotifiedInCurrentCycle && recoveredOrCharging) {
            val nextState = if (percent >= rearmLevel) {
                BatteryAlertState()
            } else {
                sanitized.copy(chargerNotifiedInCurrentCycle = true)
            }
            return nextState to BatteryAlertDecision.SEND_CHARGER_CONNECTED_ALERT
        }

        // 2) Charged past threshold + rearm margin -> fully reset for next discharge cycle
        if (percent >= rearmLevel) {
            return BatteryAlertState() to BatteryAlertDecision.NONE
        }

        // 3) Discharging at/below threshold -> initial alert or gentle 5-min capped reminder
        if (!isCharging && percent <= thresholdPercent) {
            if (!sanitized.alertedInCurrentCycle) {
                val nextState = sanitized.copy(
                    alertedInCurrentCycle = true,
                    alertCountInCycle = 1,
                    lastAlertElapsedMs = nowElapsedMs,
                    lastAlertedPercent = percent,
                    chargerNotifiedInCurrentCycle = false
                )
                return nextState to BatteryAlertDecision.SEND_LOW_BATTERY_ALERT
            }

            if (!sanitized.chargerNotifiedInCurrentCycle) {
                val effectiveCount = sanitized.alertCountInCycle.coerceAtLeast(1)
                val elapsedSinceLast = if (sanitized.lastAlertElapsedMs > 0L) {
                    (nowElapsedMs - sanitized.lastAlertElapsedMs).coerceAtLeast(0L)
                } else {
                    REPEAT_INTERVAL_MS
                }
                if (effectiveCount < MAX_ALERTS_PER_CYCLE && elapsedSinceLast >= REPEAT_INTERVAL_MS) {
                    val nextState = sanitized.copy(
                        alertedInCurrentCycle = true,
                        alertCountInCycle = effectiveCount + 1,
                        lastAlertElapsedMs = nowElapsedMs,
                        lastAlertedPercent = percent
                    )
                    return nextState to BatteryAlertDecision.SEND_LOW_BATTERY_ALERT
                }
            }
        }

        return sanitized to BatteryAlertDecision.NONE
    }

    /**
     * Pure adaptive background polling cadence for AlarmManager fallback when the app process
     * may be killed by the OS. Tightens to 2 minutes when battery is within 5% of threshold,
     * 5 minutes within 15% (or while waiting for the next 5-minute reminder), and relaxes to
     * 15 minutes when high, charging, charger-notified, or after reaching [MAX_ALERTS_PER_CYCLE].
     */
    fun nextCheckIntervalMs(
        percent: Int,
        isCharging: Boolean,
        thresholdPercent: Int,
        alertedInCurrentCycle: Boolean,
        alertCountInCycle: Int = if (alertedInCurrentCycle) MAX_ALERTS_PER_CYCLE else 0,
        chargerNotifiedInCurrentCycle: Boolean = false
    ): Long {
        if (isCharging || percent !in 1..100 || thresholdPercent !in 5..50) {
            return INTERVAL_FAR_MS
        }
        if (alertedInCurrentCycle) {
            val effectiveCount = alertCountInCycle.coerceAtLeast(1)
            return if (!chargerNotifiedInCurrentCycle && effectiveCount < MAX_ALERTS_PER_CYCLE) {
                REPEAT_INTERVAL_MS
            } else {
                INTERVAL_FAR_MS
            }
        }
        return when {
            percent <= thresholdPercent + 5 -> INTERVAL_IMMINENT_MS
            percent <= thresholdPercent + 15 -> INTERVAL_APPROACHING_MS
            else -> INTERVAL_FAR_MS
        }
    }
}
