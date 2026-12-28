package com.acecam.app.sos

import java.util.Locale

data class SosLocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val ageMs: Long,
    val provider: String = PROVIDER_UNKNOWN
) {
    companion object {
        const val PROVIDER_GPS = "gps"
        const val PROVIDER_FUSED = "fused"
        const val PROVIDER_NETWORK = "network"
        const val PROVIDER_PASSIVE = "passive"
        const val PROVIDER_UNKNOWN = "unknown"
    }
}

/**
 * Pure freshness, provider-trust, and accuracy evaluator for emergency GPS.
 * Rejects locations older than 60s as "immediate" to protect users in moving vehicles,
 * and refuses to let optimistic Wi-Fi/network fixes abort real GNSS acquisition.
 */
object SosLocationEvaluator {
    const val FRESH_LOCATION_MAX_AGE_MS = 60_000L
    const val STALE_FALLBACK_MAX_AGE_MS = 24L * 60L * 60L * 1000L
    const val ACCURATE_THRESHOLD_METERS = 20f
    const val PINPOINT_THRESHOLD_METERS = 12f
    const val MAX_USABLE_FALLBACK_ACCURACY_METERS = 500f
    const val CACHE_PROTECTION_WINDOW_MS = 5L * 60L * 1000L
    const val MIN_FOLLOW_UP_DISTANCE_METERS = 50.0
    const val PROGRESSIVE_MIN_SHIFT_METERS = 25.0
    const val PROGRESSIVE_MIN_SPACING_MS = 30_000L
    const val MAX_PROGRESSIVE_REFINEMENTS_PER_WINDOW = 3

    fun isNetworkOrPassive(snapshot: SosLocationSnapshot): Boolean {
        val p = snapshot.provider.lowercase(Locale.US)
        return p == SosLocationSnapshot.PROVIDER_NETWORK || p == SosLocationSnapshot.PROVIDER_PASSIVE
    }

    fun isGpsProvider(snapshot: SosLocationSnapshot): Boolean {
        return snapshot.provider.equals(SosLocationSnapshot.PROVIDER_GPS, ignoreCase = true)
    }

    fun isImmediatelyUsable(snapshot: SosLocationSnapshot): Boolean {
        return !isNetworkOrPassive(snapshot) &&
            snapshot.ageMs in 0L..FRESH_LOCATION_MAX_AGE_MS &&
            snapshot.accuracyMeters > 0f &&
            snapshot.accuracyMeters <= ACCURATE_THRESHOLD_METERS
    }

    fun isPinpoint(snapshot: SosLocationSnapshot): Boolean {
        return !isNetworkOrPassive(snapshot) &&
            snapshot.ageMs in 0L..FRESH_LOCATION_MAX_AGE_MS &&
            snapshot.accuracyMeters > 0f &&
            snapshot.accuracyMeters <= PINPOINT_THRESHOLD_METERS
    }

    fun isUsableFallback(snapshot: SosLocationSnapshot): Boolean {
        return snapshot.ageMs in 0L..STALE_FALLBACK_MAX_AGE_MS &&
            snapshot.accuracyMeters > 0f &&
            snapshot.accuracyMeters <= MAX_USABLE_FALLBACK_ACCURACY_METERS
    }

    /**
     * Compares two candidate fixes and returns true if [incoming] is preferable over [current].
     * Fresh GNSS/high-accuracy fixes take precedence over optimistic network/passive fixes.
     */
    fun isBetterCandidate(
        current: SosLocationSnapshot?,
        incoming: SosLocationSnapshot
    ): Boolean {
        if (incoming.accuracyMeters <= 0f || incoming.ageMs < 0L) return false
        if (current == null) return true

        val currentNetwork = isNetworkOrPassive(current)
        val incomingNetwork = isNetworkOrPassive(incoming)
        val currentFresh = current.ageMs in 0L..FRESH_LOCATION_MAX_AGE_MS
        val incomingFresh = incoming.ageMs in 0L..FRESH_LOCATION_MAX_AGE_MS

        if (currentNetwork && !incomingNetwork && incomingFresh && incoming.accuracyMeters <= 50f) {
            return true
        }
        if (!currentNetwork && incomingNetwork && currentFresh && current.accuracyMeters <= 50f) {
            return false
        }

        if (isGpsProvider(incoming) && !isGpsProvider(current) && incomingFresh &&
            incoming.accuracyMeters <= ACCURATE_THRESHOLD_METERS
        ) {
            return true
        }

        val currentScore = current.ageMs + (current.accuracyMeters.toLong() * 500L)
        val incomingScore = incoming.ageMs + (incoming.accuracyMeters.toLong() * 500L)
        return incomingScore < currentScore
    }

    /**
     * Prevents a coarse or network-only fix from overwriting a recent accurate GNSS cached fix.
     */
    fun shouldReplaceCachedLocation(
        existing: SosLocationSnapshot?,
        incoming: SosLocationSnapshot
    ): Boolean {
        if (!isUsableFallback(incoming)) return false
        if (existing == null || !isUsableFallback(existing)) return true

        val existingRecent = existing.ageMs in 0L..CACHE_PROTECTION_WINDOW_MS
        val existingAccurateGnss = existingRecent &&
            !isNetworkOrPassive(existing) &&
            existing.accuracyMeters <= 30f

        if (existingAccurateGnss) {
            if (isNetworkOrPassive(incoming)) return false
            if (incoming.accuracyMeters > existing.accuracyMeters * 2.5f &&
                incoming.accuracyMeters > ACCURATE_THRESHOLD_METERS
            ) {
                return false
            }
        }
        return true
    }

    fun isBetterFollowUp(previous: SosLocationSnapshot?, candidate: SosLocationSnapshot): Boolean {
        if (candidate.accuracyMeters <= 0f || candidate.ageMs < 0L) return false
        if (previous == null) return true

        // Fresh GNSS/fused fix upgrading a network/passive baseline
        if (isNetworkOrPassive(previous) && !isNetworkOrPassive(candidate) &&
            candidate.ageMs <= FRESH_LOCATION_MAX_AGE_MS &&
            candidate.accuracyMeters <= 50f
        ) {
            return true
        }

        // Candidate is much fresher (e.g. live fix replacing stale cached fix)
        val muchFresher = previous.ageMs > FRESH_LOCATION_MAX_AGE_MS &&
            candidate.ageMs <= FRESH_LOCATION_MAX_AGE_MS &&
            candidate.accuracyMeters <= 150f
        if (muchFresher) return true

        // Candidate is significantly more accurate and at least as fresh
        return candidate.accuracyMeters < previous.accuracyMeters * 0.7f &&
            candidate.ageMs <= previous.ageMs + 5_000L
    }

    /**
     * Returns true if [candidate] is worth buffering while waiting for [PROGRESSIVE_MIN_SPACING_MS]
     * to elapse, so a sharp GNSS lock arriving early in the window is not lost.
     */
    fun canBufferForProgressiveRefinement(
        lastSent: SosLocationSnapshot?,
        candidate: SosLocationSnapshot,
        refinementsSentInWindow: Int
    ): Boolean {
        return shouldSendProgressiveImprovement(
            lastSent = lastSent,
            candidate = candidate,
            nowElapsedMs = PROGRESSIVE_MIN_SPACING_MS,
            lastSentElapsedMs = 0L,
            refinementsSentInWindow = refinementsSentInWindow
        )
    }

    /**
     * Continuous progressive GPS refinement gate used while an SOS session remains active
     * (and has not been stopped by the user). Allows the app to keep tightening coordinates
     * whenever a genuinely sharper fix or real movement arrives, while strictly preventing SMS spam.
     */
    fun shouldSendProgressiveImprovement(
        lastSent: SosLocationSnapshot?,
        candidate: SosLocationSnapshot,
        nowElapsedMs: Long,
        lastSentElapsedMs: Long,
        refinementsSentInWindow: Int
    ): Boolean {
        if (candidate.accuracyMeters <= 0f || candidate.ageMs !in 0L..FRESH_LOCATION_MAX_AGE_MS) {
            return false
        }
        // If dispatch had NO location at all, send the first usable live fix immediately
        if (lastSent == null) {
            return candidate.accuracyMeters <= 120f
        }
        // If previous fix was stale (>60s cached), immediately upgrade to a fresh live fix
        if (lastSent.ageMs > FRESH_LOCATION_MAX_AGE_MS && candidate.accuracyMeters <= 100f) {
            return true
        }
        if (refinementsSentInWindow >= MAX_PROGRESSIVE_REFINEMENTS_PER_WINDOW) {
            return false
        }
        val elapsedSinceLast = if (lastSentElapsedMs in 1L..nowElapsedMs) {
            nowElapsedMs - lastSentElapsedMs
        } else {
            PROGRESSIVE_MIN_SPACING_MS
        }
        if (elapsedSinceLast < PROGRESSIVE_MIN_SPACING_MS) {
            return false
        }

        // Never let a network/passive fix replace a fresh GNSS/fused fix
        if (!isNetworkOrPassive(lastSent) && isNetworkOrPassive(candidate)) {
            return false
        }

        val movedMeters = distanceMeters(
            lastSent.latitude,
            lastSent.longitude,
            candidate.latitude,
            candidate.longitude
        )

        // Real movement while SOS is active -> send updated accurate location
        if (movedMeters >= MIN_FOLLOW_UP_DISTANCE_METERS &&
            candidate.accuracyMeters <= 30f &&
            !isNetworkOrPassive(candidate)
        ) {
            return true
        }

        // Already sent a pinpoint (<=12m GNSS/fused) fix at this same spot -> no need to repeat
        if (isPinpoint(lastSent)) {
            return false
        }

        // Upgrading a network/passive fix to a true GNSS/fused fix
        if (isNetworkOrPassive(lastSent) && !isNetworkOrPassive(candidate) &&
            candidate.accuracyMeters <= 30f
        ) {
            return true
        }

        // Sharp precision upgrade (e.g. 80m indoor -> 15m GPS lock, or 45m -> 10m pinpoint)
        val reachedHighAccuracy = candidate.accuracyMeters <= ACCURATE_THRESHOLD_METERS &&
            lastSent.accuracyMeters > ACCURATE_THRESHOLD_METERS + 5f
        val muchSharperAccuracy = candidate.accuracyMeters <= lastSent.accuracyMeters * 0.6f
        val meaningfulUpgrade = movedMeters >= PROGRESSIVE_MIN_SHIFT_METERS ||
            lastSent.accuracyMeters > 50f

        return (reachedHighAccuracy || muchSharperAccuracy) && meaningfulUpgrade
    }

    /**
     * Prevents scheduled SOS Live ticks from repeatedly texting an identical stale cached coordinate
     * when live GNSS failed; fresh fixes (<=60s) or genuinely shifted coordinates are allowed.
     */
    fun shouldSendScheduledLiveTick(
        lastSent: SosLocationSnapshot?,
        candidate: SosLocationSnapshot?
    ): Boolean {
        if (candidate == null || !isUsableFallback(candidate)) return false
        if (lastSent == null) return true
        if (candidate.ageMs <= FRESH_LOCATION_MAX_AGE_MS) return true
        val movedMeters = distanceMeters(
            lastSent.latitude,
            lastSent.longitude,
            candidate.latitude,
            candidate.longitude
        )
        return movedMeters >= PROGRESSIVE_MIN_SHIFT_METERS
    }

    /**
     * Pure Haversine distance in meters between two WGS84 coordinates (no Android dependency).
     */
    fun distanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val earthRadiusMeters = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val sinHalfLat = kotlin.math.sin(dLat / 2.0)
        val sinHalfLon = kotlin.math.sin(dLon / 2.0)
        val a = (sinHalfLat * sinHalfLat) +
            kotlin.math.cos(rLat1) * kotlin.math.cos(rLat2) * (sinHalfLon * sinHalfLon)
        val c = 2.0 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt((1.0 - a).coerceAtLeast(0.0)))
        return earthRadiusMeters * c
    }

    fun formatAgeMinutes(ageMs: Long, isArabic: Boolean): String {
        val totalMinutes = (ageMs / 60_000L).coerceAtLeast(1L)
        return if (totalMinutes < 60L) {
            if (isArabic) {
                String.format(Locale.US, "قبل %d د", totalMinutes)
            } else {
                String.format(Locale.US, "%dm ago", totalMinutes)
            }
        } else {
            val hours = totalMinutes / 60L
            if (isArabic) {
                String.format(Locale.US, "قبل %d س", hours)
            } else {
                String.format(Locale.US, "%dh ago", hours)
            }
        }
    }
}
