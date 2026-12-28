package com.acecam.app.sos

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.acecam.app.AceCamApp
import com.acecam.app.MainActivity
import com.acecam.app.TrampolineWindowHelper
import com.acecam.app.data.SettingsRepository
import com.acecam.app.service.RecordingService
import com.acecam.app.service.RecordingToggleHelper
import com.acecam.app.ui.i18n.stringsFor
import com.acecam.app.widget.AceCamSosWidgetProvider

/**
 * 1x1 transparent, non-exported, excluded-from-recents trampoline Activity used by:
 * 1. [ACTION_CONFIRM_SOS]: Tap 3/3 of the SOS 1x1 widget.
 * 2. [ACTION_POWER_SOS_BRIDGE]: 4-press Power Button SOS when SYSTEM_ALERT_WINDOW is granted.
 *
 * Uses [setShowWhenLocked] WITHOUT turnScreenOn so silent background SOS (Countdown OFF +
 * WhatsApp OFF) legally promotes FOREGROUND_SERVICE_TYPE_LOCATION (enabling SOS Live) and
 * FOREGROUND_SERVICE_TYPE_CAMERA (enabling auto-record) with zero Compose popup lag and without
 * waking the lockscreen.
 */
class SosTrampolineActivity : Activity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val deferredFinish = Runnable {
        if (!isFinishing && !isDestroyed) {
            TrampolineWindowHelper.finishWithoutAnimation(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        TrampolineWindowHelper.disableWindowTransitions(this)
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        TrampolineWindowHelper.configureOneByOneWindow(this)

        when (intent?.action) {
            ACTION_CONFIRM_SOS -> handleWidgetSosTap()
            ACTION_POWER_SOS_BRIDGE -> handlePowerSosBridge()
            else -> TrampolineWindowHelper.finishWithoutAnimation(this)
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(deferredFinish)
        super.onDestroy()
    }

    private fun handleWidgetSosTap() {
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
                TrampolineWindowHelper.finishWithoutAnimation(this)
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
                TrampolineWindowHelper.finishWithoutAnimation(this)
            }

            TapGuardOutcome.Triggered -> {
                val settings = AceCamApp.settingsRepository(applicationContext)
                if (!settings.hasAnyEmergencyPhoneSync()) {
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

                if (!settings.hasAnySosChannelEnabledSync()) {
                    // Guard against orphan recording or misleading vibration when all channels are OFF
                    val isArabic = settings.isArabicSync()
                    SosTapGuard.clearArmedTaps(applicationContext)
                    SosStateHolder.resetIdle(
                        if (isArabic) "يرجى تفعيل واتساب أو SMS من إعدادات الطوارئ أولاً"
                        else "Enable WhatsApp or SMS in Emergency Settings first"
                    )
                    AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
                    TrampolineWindowHelper.finishWithoutAnimation(this)
                    return
                }

                SosVibrationPatterns.vibrate(applicationContext, SosVibrationPatterns.SOS_TRIGGERED_MS)
                // Always clear armed taps without burning cooldown yet; SosDispatchService marks cooldown
                // ONLY after validating phone & enabled channels.
                SosTapGuard.clearArmedTaps(applicationContext)

                dispatchFromVisibleBridge(settings)
            }
        }
    }

    private fun handlePowerSosBridge() {
        SosDispatchService.selfHealIfDead(applicationContext)
        val st = SosStateHolder.state.value
        if (SosDispatchService.isServiceAlive &&
            (st.isCountdownActive || st.isDispatching || st.isLiveTrackingActive)
        ) {
            TrampolineWindowHelper.finishWithoutAnimation(this)
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        if (SosTapGuard.isInCooldown(SosTapGuard.readState(applicationContext), nowElapsed)) {
            TrampolineWindowHelper.finishWithoutAnimation(this)
            return
        }

        val settings = AceCamApp.settingsRepository(applicationContext)
        val isArabic = settings.isArabicSync()
        if (!settings.hasAnyEmergencyPhoneSync()) {
            SosStateHolder.resetIdle(
                if (isArabic) "أضف رقم طوارئ أولاً لتفعيل الاستغاثة بزر الباور"
                else "Add an emergency contact first to use Power Button SOS"
            )
            AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
            TrampolineWindowHelper.finishWithoutAnimation(this)
            return
        }

        if (!settings.hasAnySosChannelEnabledSync()) {
            SosStateHolder.resetIdle(
                if (isArabic) "يرجى تفعيل واتساب أو SMS من إعدادات الطوارئ أولاً"
                else "Enable WhatsApp or SMS in Emergency Settings first"
            )
            AceCamSosWidgetProvider.updateAllWidgets(applicationContext)
            TrampolineWindowHelper.finishWithoutAnimation(this)
            return
        }

        dispatchFromVisibleBridge(settings)
    }

    private fun dispatchFromVisibleBridge(settings: SettingsRepository) {
        val useCountdown = settings.isSosCountdownEnabledSync()
        val whatsAppEnabled = settings.isWhatsAppEnabledSync()

        if (!useCountdown && !whatsAppEnabled) {
            // Silent zero-lag path: never open Compose SosCountdownActivity; promote Camera +
            // Location FGS directly from this invisible 1x1 window, then finish after handoff.
            SosStateHolder.update {
                it.copy(
                    isCountdownActive = false,
                    countdownRemainingSec = 0,
                    isDispatching = true,
                    keepOverlayVisible = false,
                    lastStatusMessage = null
                )
            }
            AceCamSosWidgetProvider.updateAllWidgets(applicationContext)

            var startedRec = false
            if (settings.isAutoRecordOnSosEnabledSync()) {
                RecordingToggleHelper.selfHealIfDead(this)
                val hasCameraPerm = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                if (hasCameraPerm && !RecordingToggleHelper.isActivelyRecordingOrStarting()) {
                    startedRec = runCatching { RecordingService.start(this) }.getOrDefault(false)
                }
            }

            SosDispatchService.dispatchNow(
                context = applicationContext,
                activityAlreadyLaunched = false,
                autoRecordAlreadyHandled = startedRec
            )
            mainHandler.postDelayed(deferredFinish, FINISH_HANDOFF_DELAY_MS)
            return
        }

        if (useCountdown) {
            SosStateHolder.update {
                it.copy(
                    isCountdownActive = true,
                    countdownRemainingSec = 5,
                    isDispatching = false,
                    keepOverlayVisible = whatsAppEnabled,
                    lastStatusMessage = null
                )
            }
        } else {
            SosStateHolder.update {
                it.copy(
                    isCountdownActive = false,
                    countdownRemainingSec = 0,
                    isDispatching = true,
                    keepOverlayVisible = true,
                    lastStatusMessage = null
                )
            }
        }
        AceCamSosWidgetProvider.updateAllWidgets(applicationContext)

        // Foreground-to-foreground launch of SosCountdownActivity when cancel UI or WhatsApp BAL is needed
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
                activityAlreadyLaunched = true,
                autoRecordAlreadyHandled = false
            )
        }

        TrampolineWindowHelper.finishWithoutAnimation(this)
    }

    companion object {
        const val ACTION_CONFIRM_SOS = "com.acecam.app.sos.CONFIRM_SOS_TAP"
        const val ACTION_POWER_SOS_BRIDGE = "com.acecam.app.sos.POWER_SOS_BRIDGE"
        internal const val FINISH_HANDOFF_DELAY_MS = 150L
    }
}
