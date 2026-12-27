package com.acecam.app.sos

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.CombinedVibration
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Distinct haptic vibration patterns so the user can tell SOS taps, SOS confirmation,
 * and Low-Battery local alerts apart without even looking at the screen.
 *
 * Uses attentional `USAGE_ALARM` attributes across API 29–36 because Android 10–16 silently
 * drops background vibrations (including AppWidget BroadcastReceivers, finishing trampoline
 * Activities, and background battery checks) when no background-allowed usage is specified.
 */
object SosVibrationPatterns {
    /** Tap 1/3 on SOS widget: crisp perceptible pulse. */
    val SOS_TAP_1_MS: LongArray = longArrayOf(0L, 55L)

    /** Tap 2/3 on SOS widget: distinctly firmer pulse. */
    val SOS_TAP_2_MS: LongArray = longArrayOf(0L, 95L)

    /** Tap 3/3 SOS triggered: unmistakable double pulse. */
    val SOS_TRIGGERED_MS: LongArray = longArrayOf(0L, 100L, 60L, 160L)

    /** Cooldown-blocked tap feedback: distinct short double-tick buzz so widget never feels frozen. */
    val SOS_COOLDOWN_BLOCKED_MS: LongArray = longArrayOf(0L, 60L, 50L, 60L)

    /** Low-battery local phone alert: 3 slow, unmistakable long pulses. */
    val BATTERY_LOW_ALERT_MS: LongArray = longArrayOf(0L, 300L, 160L, 300L, 160L, 450L)

    /** 4-press power button shortcut confirmed: crisp distinct double pulse. */
    val POWER_TRIGGER_CONFIRMED_MS: LongArray = longArrayOf(0L, 80L, 50L, 120L)

    internal const val MAX_AMPLITUDE = 255

    internal fun buildWaveformAmplitudes(pattern: LongArray): IntArray =
        IntArray(pattern.size) { index ->
            if (index % 2 == 1 && pattern[index] > 0L) MAX_AMPLITUDE else 0
        }

    internal fun isSingleImmediatePulse(pattern: LongArray): Boolean =
        pattern.size == 2 && pattern[0] == 0L && pattern[1] > 0L

    fun vibrate(context: Context, pattern: LongArray) {
        if (pattern.isEmpty() || pattern.sum() <= 0L) return
        runCatching {
            val vibratorManager: VibratorManager? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            } else {
                null
            }
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                vibratorManager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() != true) return@runCatching

            val hasAmplitude = vibrator.hasAmplitudeControl()
            val effect = createEffect(pattern, hasAmplitude)

            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                    val attrs = VibrationAttributes.Builder()
                        .setUsage(VibrationAttributes.USAGE_ALARM)
                        .build()
                    vibrator.vibrate(effect, attrs)
                }

                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                    val attrs = VibrationAttributes.Builder()
                        .setUsage(VibrationAttributes.USAGE_ALARM)
                        .build()
                    if (vibratorManager != null) {
                        vibratorManager.vibrate(CombinedVibration.createParallel(effect), attrs)
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(effect, buildLegacyAlarmAudioAttributes())
                    }
                }

                else -> {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(effect, buildLegacyAlarmAudioAttributes())
                }
            }
        }
    }

    private fun createEffect(pattern: LongArray, hasAmplitudeControl: Boolean): VibrationEffect {
        val amplitude = if (hasAmplitudeControl) MAX_AMPLITUDE else VibrationEffect.DEFAULT_AMPLITUDE
        return if (isSingleImmediatePulse(pattern)) {
            VibrationEffect.createOneShot(pattern[1], amplitude)
        } else if (hasAmplitudeControl) {
            VibrationEffect.createWaveform(pattern, buildWaveformAmplitudes(pattern), -1)
        } else {
            VibrationEffect.createWaveform(pattern, -1)
        }
    }

    private fun buildLegacyAlarmAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_ALARM)
            .build()
}
