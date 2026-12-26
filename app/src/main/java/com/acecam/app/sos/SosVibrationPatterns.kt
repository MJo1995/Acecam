package com.acecam.app.sos

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Distinct haptic vibration patterns so the user can tell SOS taps, SOS confirmation,
 * and Low-Battery local alerts apart without even looking at the screen.
 */
object SosVibrationPatterns {
    /** Tap 1/3 on SOS widget: subtle brief pulse. */
    val SOS_TAP_1_MS: LongArray = longArrayOf(0L, 35L)

    /** Tap 2/3 on SOS widget: slightly firmer pulse. */
    val SOS_TAP_2_MS: LongArray = longArrayOf(0L, 65L)

    /** Tap 3/3 SOS triggered: crisp double pulse. */
    val SOS_TRIGGERED_MS: LongArray = longArrayOf(0L, 80L, 60L, 120L)

    /** Cooldown-blocked tap feedback: distinct short double-tick buzz so widget never feels frozen. */
    val SOS_COOLDOWN_BLOCKED_MS: LongArray = longArrayOf(0L, 45L, 50L, 45L)

    /** Low-battery local phone alert: 3 slow, unmistakable long pulses. */
    val BATTERY_LOW_ALERT_MS: LongArray = longArrayOf(0L, 300L, 160L, 300L, 160L, 450L)

    fun vibrate(context: Context, pattern: LongArray) {
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                val effect = VibrationEffect.createWaveform(pattern, -1)
                vibrator.vibrate(effect)
            }
        }
    }
}
