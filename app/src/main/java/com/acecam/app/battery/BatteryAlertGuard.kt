package com.acecam.app.battery

data class BatteryAlertState(
    val alertedInCurrentCycle: Boolean = false
)

/**
 * Pure hysteresis guard ensuring the Low-Battery alert fires ONCE per discharge cycle
 * and automatically re-arms once the device charges past (threshold + REARM_MARGIN_PERCENT).
 */
object BatteryAlertGuard {
    const val REARM_MARGIN_PERCENT = 10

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
            return state.copy(alertedInCurrentCycle = false) to false
        }

        if (!isCharging && percent <= thresholdPercent && !state.alertedInCurrentCycle) {
            return state.copy(alertedInCurrentCycle = true) to true
        }

        return state to false
    }
}
