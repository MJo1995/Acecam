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
    const val MIN_FOLLOW_UP_DISTANCE_METERS = 100.0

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

    /**
     * Only send a 2nd follow-up correction SMS if Stage 1 had no location at all OR the refined
     * fix moved materially (>= [MIN_FOLLOW_UP_DISTANCE_METERS]) from the initial coordinates.
     * Prevents confusing duplicate SMS messages when the phone is stationary (~20-60m GPS jitter).
     */
    fun shouldSendFollowUpSms(
        baseline: SosLocationSnapshot?,
        candidate: SosLocationSnapshot
    ): Boolean {
        if (!isBetterFollowUp(baseline, candidate)) return false
        if (baseline == null) return true
        val movedMeters = distanceMeters(
            baseline.latitude,
            baseline.longitude,
            candidate.latitude,
            candidate.longitude
        )
        return movedMeters >= MIN_FOLLOW_UP_DISTANCE_METERS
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
