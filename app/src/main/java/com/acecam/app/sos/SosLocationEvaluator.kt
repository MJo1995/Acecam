package com.acecam.app.sos

import java.util.Locale

data class SosLocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val ageMs: Long
)

/**
 * Pure freshness & accuracy evaluator for 2-stage emergency GPS.
 * Rejects locations older than 60s as "immediate" to protect users in moving vehicles.
 */
object SosLocationEvaluator {
    const val FRESH_LOCATION_MAX_AGE_MS = 60_000L
    const val STALE_FALLBACK_MAX_AGE_MS = 24L * 60L * 60L * 1000L
    const val ACCURATE_THRESHOLD_METERS = 50f

    fun isImmediatelyUsable(snapshot: SosLocationSnapshot): Boolean {
        return snapshot.ageMs in 0L..FRESH_LOCATION_MAX_AGE_MS &&
            snapshot.accuracyMeters > 0f &&
            snapshot.accuracyMeters <= ACCURATE_THRESHOLD_METERS
    }

    fun isUsableFallback(snapshot: SosLocationSnapshot): Boolean {
        return snapshot.ageMs in 0L..STALE_FALLBACK_MAX_AGE_MS &&
            snapshot.accuracyMeters > 0f
    }

    fun isBetterFollowUp(previous: SosLocationSnapshot?, candidate: SosLocationSnapshot): Boolean {
        if (candidate.accuracyMeters <= 0f || candidate.ageMs < 0L) return false
        if (previous == null) return true
        // Candidate is much fresher (e.g. live fix replacing stale cached fix)
        val muchFresher = previous.ageMs > FRESH_LOCATION_MAX_AGE_MS &&
            candidate.ageMs <= FRESH_LOCATION_MAX_AGE_MS &&
            candidate.accuracyMeters <= 150f
        if (muchFresher) return true
        // Candidate is significantly more accurate and at least as fresh
        return candidate.accuracyMeters < previous.accuracyMeters * 0.7f &&
            candidate.ageMs <= previous.ageMs + 5_000L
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
