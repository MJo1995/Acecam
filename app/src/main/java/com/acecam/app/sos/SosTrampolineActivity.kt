package com.acecam.app.sos

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import com.acecam.app.AceCamApp
import com.acecam.app.MainActivity
import com.acecam.app.TrampolineWindowHelper
import com.acecam.app.ui.i18n.stringsFor
import com.acecam.app.widget.AceCamSosWidgetProvider

/**
 * 1x1 transparent, non-exported, excluded-from-recents trampoline Activity launched ONLY
 * on Tap 3/3 of the SOS 1x1 widget so Android 14–16 allows foreground-to-foreground launch
 * of SosCountdownActivity (for both countdown and immediate-dispatch modes), WhatsApp,
 * FOREGROUND_SERVICE_TYPE_LOCATION / SHORT_SERVICE, and optional local-only camera FGS.
 */
class SosTrampolineActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        TrampolineWindowHelper.disableWindowTransitions(this)
        super.onCreate(savedInstanceState)
        TrampolineWindowHelper.configureOneByOneWindow(this)

        if (intent?.action != ACTION_CONFIRM_SOS) {
            TrampolineWindowHelper.finishWithoutAnimation(this)
            return
        }

        // Self-heal stale SOS runtime flags if OS killed SosDispatchService earlier
        SosDispatchService.selfHealIfDead(applicationContext)

        // If SOS Live is genuinely active, open app cleanly so user can inspect/stop it
        if (SosDispatchService.isServiceAlive && SosStateHolder.state.value.isLiveTrackingActive) {
            runCatching {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                )
            }
            TrampolineWindowHelper.finishWithoutAnimation(this)
            return
        }

        val now = SystemClock.elapsedRealtime()
        val current = SosTapGuard.readState(applicationContext)
        val (nextState, outcome) = SosTapGuard.onTap(current, now)

        when (outcome) {
            is TapGuardOutcome.Armed -> {
                // Window expired before 3rd tap -> safely treat as Tap 1/3 and NEVER trigger!
                SosTapGuard.writeState(applicationContext, nextState)
                SosVibrationPatterns.vibrate(
                    applicationContext,
                    if (outcome.tapCount == 1) SosVibrationPatterns.SOS_TAP_1_MS
                    else SosVibrationPatterns.SOS_TAP_2_MS
                )
                AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
                AceCamSosWidgetProvider.scheduleArmedReset(applicationContext)
            }

            is TapGuardOutcome.CooldownBlocked -> {
                SosVibrationPatterns.vibrate(
                    applicationContext,
                    SosVibrationPatterns.SOS_COOLDOWN_BLOCKED_MS
                )
                val settings = AceCamApp.settingsRepository(applicationContext)
                val msg = stringsFor(settings.resolveAppLanguageSync())
                    .sosCooldownWaitToast(outcome.remainingSeconds)
                runCatching { Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show() }
                AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
            }

            TapGuardOutcome.Triggered -> {
                val settings = AceCamApp.settingsRepository(applicationContext)
                val emergencyPhone = settings.getEmergencyPhoneSync()
                if (!SosPhoneFormatter.isValidPhone(emergencyPhone)) {
                    // Don't burn cooldown if not configured yet; guide user to Settings
                    SosTapGuard.clearArmedTaps(applicationContext)
                    AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
                    runCatching {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                action = MainActivity.ACTION_OPEN_SOS_SETTINGS
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            }
                        )
                    }
                    TrampolineWindowHelper.finishWithoutAnimation(this)
                    return
                }

                SosVibrationPatterns.vibrate(applicationContext, SosVibrationPatterns.SOS_TRIGGERED_MS)
                // Always clear armed taps without burning cooldown yet; SosDispatchService marks cooldown
                // ONLY after validating phone & enabled channels.
                SosTapGuard.clearArmedTaps(applicationContext)

                val useCountdown = settings.isSosCountdownEnabledSync()
                if (useCountdown) {
                    SosStateHolder.update {
                        it.copy(
                            isCountdownActive = true,
                            countdownRemainingSec = 5,
                            isDispatching = false,
                            lastStatusMessage = null
                        )
                    }
                } else {
                    SosStateHolder.update {
                        it.copy(
                            isCountdownActive = false,
                            countdownRemainingSec = 0,
                            isDispatching = true,
                            lastStatusMessage = null
                        )
                    }
                }
                AceCamSosWidgetProvider.updateAllWidgets(applicationContext)

                // Foreground-to-foreground launch of SosCountdownActivity for BOTH countdown and
                // immediate-dispatch modes so Android 14–16 BAL / Camera FGS never fail silently.
                runCatching {
                    startActivity(
                        Intent(this, SosCountdownActivity::class.java).apply {
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                    Intent.FLAG_ACTIVITY_NO_ANIMATION
                            )
                        }
                    )
                }

                if (useCountdown) {
                    SosDispatchService.startCountdown(
                        context = applicationContext,
                        activityAlreadyLaunched = true
                    )
                } else {
                    SosDispatchService.dispatchNow(
                        context = applicationContext,
                        activityAlreadyLaunched = true
                    )
                }
            }
        }

        TrampolineWindowHelper.finishWithoutAnimation(this)
    }

    companion object {
        const val ACTION_CONFIRM_SOS = "com.acecam.app.sos.CONFIRM_SOS_TAP"
    }
}
