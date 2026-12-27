package com.acecam.app.sos

import android.content.Context
import android.os.SystemClock
import com.acecam.app.widget.AceCamSosWidgetProvider
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Executes progressive GPS refinement windows and periodic SOS Live tracking loops
 * on behalf of [SosDispatchService], using monotonic [SystemClock.elapsedRealtime] timing.
 */
internal class SosLiveLoopRunner(
    private val appContext: Context,
    private val locationProvider: SosLocationProvider,
    private val isActiveCheck: () -> Boolean,
    private val onUpdateNotification: (
        contentText: String,
        showCancel: Boolean,
        showStopAction: Boolean,
        isLiveMode: Boolean
    ) -> Unit,
    private val onAcquireWakeLock: (timeoutMs: Long) -> Unit,
    private val onSleepUntilNextTick: suspend (
        sleepMs: Long,
        useDutyCycling: Boolean,
        duration: SosLiveDuration
    ) -> Unit
) {

    /**
     * When SOS Live is OFF but the initial fix was missing or coarse (>20m), keeps improving GPS
     * for up to 90s (with a visible Stop button) and exits early once pinpoint accuracy is sent.
     */
    suspend fun runBoundedRefinementWindow(
        recipients: List<String>,
        initialFix: SosLocationSnapshot?,
        initialSentElapsedMs: Long,
        includeMapLink: Boolean,
        isArabic: Boolean
    ) {
        var lastSentFix = initialFix
        var lastSentElapsedMs = initialSentElapsedMs
        var refinementsSent = 0
        var bufferedBest: SosLocationSnapshot? = null
        var bufferedCapturedElapsedMs = 0L

        SosStateHolder.update {
            it.copy(
                isCountdownActive = false,
                isDispatching = false,
                isLiveTrackingActive = true,
                liveUpdatesSent = 0,
                liveEndsAtMs = System.currentTimeMillis() + STANDALONE_REFINEMENT_MS
            )
        }
        AceCamSosWidgetProvider.updateAllWidgets(appContext)

        onUpdateNotification(
            if (isArabic) {
                "جاري تحسين دقة الموقع تلقائياً — اضغط إيقاف للإنهاء"
            } else {
                "Refining exact GPS location — tap Stop to end"
            },
            false,
            true,
            false
        )

        withTimeoutOrNull(STANDALONE_REFINEMENT_MS) {
            locationProvider.streamLocationUpdates(minTimeMs = 2_000L)
                .transformWhile { candidate ->
                    emit(candidate)
                    lastSentFix?.let { !SosLocationEvaluator.isPinpoint(it) } ?: true
                }
                .collect { candidate ->
                    val nowElapsed = SystemClock.elapsedRealtime()
                    val effectiveCandidate = resolveEffectiveCandidate(
                        incoming = candidate,
                        buffered = bufferedBest,
                        bufferedCapturedElapsedMs = bufferedCapturedElapsedMs,
                        nowElapsedMs = nowElapsed
                    )
                    if (SosLocationEvaluator.shouldSendProgressiveImprovement(
                            lastSent = lastSentFix,
                            candidate = effectiveCandidate,
                            nowElapsedMs = nowElapsed,
                            lastSentElapsedMs = lastSentElapsedMs,
                            refinementsSentInWindow = refinementsSent
                        )
                    ) {
                        val followUpMessages = buildList {
                            add(
                                SosMessageBuilder.buildSmsFollowUpGpsMessage(
                                    latitude = effectiveCandidate.latitude,
                                    longitude = effectiveCandidate.longitude,
                                    isArabic = isArabic
                                )
                            )
                            if (includeMapLink) {
                                add(
                                    SosMessageBuilder.buildSmsMapLinkMessage(
                                        effectiveCandidate.latitude,
                                        effectiveCandidate.longitude
                                    )
                                )
                            }
                        }
                        val sendRes = SosSmsSender.sendSosSmsToRecipients(
                            context = appContext,
                            rawPhones = recipients,
                            messages = followUpMessages
                        )
                        if (sendRes.anyConfirmedSent) {
                            lastSentFix = effectiveCandidate
                            lastSentElapsedMs = SystemClock.elapsedRealtime()
                            refinementsSent += 1
                            bufferedBest = null
                            bufferedCapturedElapsedMs = 0L
                            SosStateHolder.update { it.copy(liveUpdatesSent = refinementsSent) }
                        } else {
                            onUpdateNotification(
                                if (isArabic) {
                                    "تعذّر إرسال تحسين الموقع (تحقق من الشبكة) — سيُعاد المحاولة"
                                } else {
                                    "Location refinement SMS failed (check signal) — will retry"
                                },
                                false,
                                true,
                                false
                            )
                        }
                    } else if (SosLocationEvaluator.canBufferForProgressiveRefinement(
                            lastSent = lastSentFix,
                            candidate = candidate,
                            refinementsSentInWindow = refinementsSent
                        ) && SosLocationEvaluator.isBetterCandidate(bufferedBest, candidate)
                    ) {
                        bufferedBest = candidate
                        bufferedCapturedElapsedMs = nowElapsed
                    }
                }
        }
        val pending = bufferedBest
        if (pending != null && isActiveCheck()) {
            val nowElapsed = SystemClock.elapsedRealtime()
            val agedPending = ageBufferedSnapshot(pending, bufferedCapturedElapsedMs, nowElapsed)
            if (SosLocationEvaluator.shouldSendProgressiveImprovement(
                    lastSent = lastSentFix,
                    candidate = agedPending,
                    nowElapsedMs = nowElapsed,
                    lastSentElapsedMs = lastSentElapsedMs,
                    refinementsSentInWindow = refinementsSent
                )
            ) {
                val followUpMessages = buildList {
                    add(
                        SosMessageBuilder.buildSmsFollowUpGpsMessage(
                            latitude = agedPending.latitude,
                            longitude = agedPending.longitude,
                            isArabic = isArabic
                        )
                    )
                    if (includeMapLink) {
                        add(SosMessageBuilder.buildSmsMapLinkMessage(agedPending.latitude, agedPending.longitude))
                    }
                }
                val sendRes = SosSmsSender.sendSosSmsToRecipients(
                    context = appContext,
                    rawPhones = recipients,
                    messages = followUpMessages
                )
                if (sendRes.anyConfirmedSent) {
                    refinementsSent += 1
                    SosStateHolder.update { it.copy(liveUpdatesSent = refinementsSent) }
                }
            }
        }
    }

    suspend fun runSosLiveLoop(
        recipients: List<String>,
        duration: SosLiveDuration,
        initialFix: SosLocationSnapshot?,
        initialSentElapsedMs: Long,
        includeMapLink: Boolean,
        isArabic: Boolean
    ) {
        onAcquireWakeLock(SosDispatchService.ACTIVE_TICK_WAKELOCK_MS)

        val intervalMs = duration.intervalMinutes * 60_000L
        val totalDurationMs = duration.minutes * 60_000L
        val endsAtElapsedMs = SystemClock.elapsedRealtime() + totalDurationMs
        val endsAtWallMs = System.currentTimeMillis() + totalDurationMs
        val useDutyCycling = SosDispatchService.shouldDutyCycleWakeLock(duration)
        var periodicUpdatesSent = 0
        var totalRefinementsSent = 0
        var lastSentFix = initialFix
        var lastSentElapsedMs = initialSentElapsedMs

        SosStateHolder.update {
            it.copy(
                isCountdownActive = false,
                isDispatching = false,
                isLiveTrackingActive = true,
                liveUpdatesSent = 0,
                liveEndsAtMs = endsAtWallMs
            )
        }
        AceCamSosWidgetProvider.updateAllWidgets(appContext)

        val intervalText = formatLiveIntervalText(duration.intervalMinutes, isArabic)
        onUpdateNotification(
            if (isArabic) {
                "SOS Live نشط ($intervalText) — اضغط إيقاف للإنهاء"
            } else {
                "SOS Live active ($intervalText) — tap Stop to end"
            },
            false,
            true,
            true
        )

        while (isActiveCheck() && SystemClock.elapsedRealtime() < endsAtElapsedMs) {
            val nextTickTargetElapsedMs = (SystemClock.elapsedRealtime() + intervalMs).coerceAtMost(endsAtElapsedMs)
            // With 2 contacts, allow up to 2 progressive refinements per window (instead of 3)
            // so total SMS stays safely below Android's 30 SMS / 30 min system rate limit.
            var refinementsInWindow = if (recipients.size > 1) 1 else 0

            // Between scheduled ticks: only open the 2-minute continuous refinement stream when the
            // last sent fix is missing or not yet <=20m GNSS/fused (avoids burning battery when already accurate).
            val needsProgressiveRefinement =
                lastSentFix == null || !SosLocationEvaluator.isImmediatelyUsable(lastSentFix)
            val windowRemainingMs = (nextTickTargetElapsedMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            if (needsProgressiveRefinement && windowRemainingMs > 10_000L) {
                val refineBudgetMs = minOf(windowRemainingMs - 5_000L, LIVE_REFINEMENT_WINDOW_MS)
                var bufferedBest: SosLocationSnapshot? = null
                var bufferedCapturedElapsedMs = 0L
                withTimeoutOrNull(refineBudgetMs) {
                    locationProvider.streamLocationUpdates(minTimeMs = 2_500L)
                        .transformWhile { candidate ->
                            emit(candidate)
                            isActiveCheck() &&
                                (lastSentFix?.let { !SosLocationEvaluator.isImmediatelyUsable(it) } ?: true)
                        }
                        .collect { candidate ->
                            val nowElapsed = SystemClock.elapsedRealtime()
                            val effectiveCandidate = resolveEffectiveCandidate(
                                incoming = candidate,
                                buffered = bufferedBest,
                                bufferedCapturedElapsedMs = bufferedCapturedElapsedMs,
                                nowElapsedMs = nowElapsed
                            )
                            if (SosLocationEvaluator.shouldSendProgressiveImprovement(
                                    lastSent = lastSentFix,
                                    candidate = effectiveCandidate,
                                    nowElapsedMs = nowElapsed,
                                    lastSentElapsedMs = lastSentElapsedMs,
                                    refinementsSentInWindow = refinementsInWindow
                                )
                            ) {
                                val refinedMessages = buildList {
                                    add(
                                        SosMessageBuilder.buildSmsFollowUpGpsMessage(
                                            latitude = effectiveCandidate.latitude,
                                            longitude = effectiveCandidate.longitude,
                                            isArabic = isArabic
                                        )
                                    )
                                    if (includeMapLink) {
                                        add(
                                            SosMessageBuilder.buildSmsMapLinkMessage(
                                                effectiveCandidate.latitude,
                                                effectiveCandidate.longitude
                                            )
                                        )
                                    }
                                }
                                val sendRes = SosSmsSender.sendSosSmsToRecipients(
                                    context = appContext,
                                    rawPhones = recipients,
                                    messages = refinedMessages
                                )
                                if (sendRes.anyConfirmedSent) {
                                    refinementsInWindow += 1
                                    totalRefinementsSent += 1
                                    lastSentFix = effectiveCandidate
                                    lastSentElapsedMs = SystemClock.elapsedRealtime()
                                    bufferedBest = null
                                    bufferedCapturedElapsedMs = 0L
                                    val totalSent = periodicUpdatesSent + totalRefinementsSent
                                    SosStateHolder.update { it.copy(liveUpdatesSent = totalSent) }
                                    onUpdateNotification(
                                        if (isArabic) {
                                            "SOS Live نشط • تم إرسال $totalSent تحديثات موقع"
                                        } else {
                                            "SOS Live active • $totalSent location updates sent"
                                        },
                                        false,
                                        true,
                                        true
                                    )
                                } else {
                                    onUpdateNotification(
                                        if (isArabic) {
                                            "SOS Live نشط • تعذّر إرسال التحديث (تحقق من الشبكة)"
                                        } else {
                                            "SOS Live active • update SMS failed (check signal)"
                                        },
                                        false,
                                        true,
                                        true
                                    )
                                }
                            } else if (SosLocationEvaluator.canBufferForProgressiveRefinement(
                                    lastSent = lastSentFix,
                                    candidate = candidate,
                                    refinementsSentInWindow = refinementsInWindow
                                ) && SosLocationEvaluator.isBetterCandidate(bufferedBest, candidate)
                            ) {
                                bufferedBest = candidate
                                bufferedCapturedElapsedMs = nowElapsed
                            }
                        }
                }
            }

            val sleepMs = (nextTickTargetElapsedMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            if (sleepMs > 0L) {
                onSleepUntilNextTick(sleepMs, useDutyCycling, duration)
            }
            if (!isActiveCheck() || SystemClock.elapsedRealtime() > endsAtElapsedMs + 5_000L) break

            onAcquireWakeLock(SosDispatchService.ACTIVE_TICK_WAKELOCK_MS)

            // Scheduled SOS Live tick: grab fresh accurate GPS (targeting <=20m, max 15s)
            val fix = locationProvider.fetchQuickLocation(timeoutMs = 15_000L).snapshot
                ?: locationProvider.getBestAvailableOrCached()
            if (SosLocationEvaluator.shouldSendScheduledLiveTick(lastSentFix, fix) && fix != null) {
                val nextUpdateNumber = periodicUpdatesSent + 1
                val liveMessages = buildList {
                    add(
                        SosMessageBuilder.buildSmsLiveUpdateMessage(
                            latitude = fix.latitude,
                            longitude = fix.longitude,
                            updateNumber = nextUpdateNumber,
                            isArabic = isArabic
                        )
                    )
                    if (includeMapLink) {
                        add(SosMessageBuilder.buildSmsMapLinkMessage(fix.latitude, fix.longitude))
                    }
                }
                val sendRes = SosSmsSender.sendSosSmsToRecipients(
                    context = appContext,
                    rawPhones = recipients,
                    messages = liveMessages
                )
                if (sendRes.anyConfirmedSent) {
                    periodicUpdatesSent = nextUpdateNumber
                    lastSentFix = fix
                    lastSentElapsedMs = SystemClock.elapsedRealtime()
                    val totalSent = periodicUpdatesSent + totalRefinementsSent
                    SosStateHolder.update { it.copy(liveUpdatesSent = totalSent) }
                    onUpdateNotification(
                        if (isArabic) {
                            "SOS Live نشط • تم إرسال $totalSent تحديثات موقع"
                        } else {
                            "SOS Live active • $totalSent location updates sent"
                        },
                        false,
                        true,
                        true
                    )
                } else {
                    onUpdateNotification(
                        if (isArabic) {
                            "SOS Live نشط • فشل إرسال التحديث #$nextUpdateNumber (لا توجد شبكة)"
                        } else {
                            "SOS Live active • update #$nextUpdateNumber failed (no signal)"
                        },
                        false,
                        true,
                        true
                    )
                }
            }
        }
    }

    private fun ageBufferedSnapshot(
        buffered: SosLocationSnapshot,
        capturedElapsedMs: Long,
        nowElapsedMs: Long
    ): SosLocationSnapshot {
        val extraAgeMs = (nowElapsedMs - capturedElapsedMs).coerceAtLeast(0L)
        return buffered.copy(ageMs = buffered.ageMs + extraAgeMs)
    }

    private fun resolveEffectiveCandidate(
        incoming: SosLocationSnapshot,
        buffered: SosLocationSnapshot?,
        bufferedCapturedElapsedMs: Long,
        nowElapsedMs: Long
    ): SosLocationSnapshot {
        if (buffered == null) return incoming
        val agedBuffered = ageBufferedSnapshot(buffered, bufferedCapturedElapsedMs, nowElapsedMs)
        return if (SosLocationEvaluator.isBetterCandidate(incoming, agedBuffered)) {
            agedBuffered
        } else {
            incoming
        }
    }

    companion object {
        private const val STANDALONE_REFINEMENT_MS = 90_000L // 90s refinement cap when SOS Live is OFF
        private const val LIVE_REFINEMENT_WINDOW_MS = 120_000L // 2m refinement cap per SOS Live interval

        internal fun formatLiveIntervalText(intervalMinutes: Int, isArabic: Boolean): String {
            if (intervalMinutes >= 60 && intervalMinutes % 60 == 0) {
                val hours = intervalMinutes / 60
                return if (isArabic) {
                    if (hours == 1) "كل ساعة" else "كل ${hours} ساعات"
                } else {
                    "every ${hours}h"
                }
            }
            return if (isArabic) "كل $intervalMinutes د" else "every ${intervalMinutes}m"
        }
    }
}
