package com.acecam.app.sos

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class QuickLocationResult(
    val snapshot: SosLocationSnapshot?,
    val isLocationDisabled: Boolean,
    val needsAccurateFollowUp: Boolean
)

/**
 * Pure Android LocationManager provider (zero Google Play Services, zero INTERNET permission).
 * Designed for 2-stage emergency GPS:
 *  1) Fast 3.5s fetch (or instant if fresh accurate fix <=60s & <=50m is cached).
 *  2) Optional 20s background accurate follow-up for SMS #2 if indoor/cold-start delayed the fix.
 */
class SosLocationProvider(private val context: Context) {

    private val locationManager =
        context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun isLocationEnabled(): Boolean = runCatching {
        locationManager.isLocationEnabled
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun getBestLastKnown(): SosLocationSnapshot? {
        if (!hasLocationPermission()) return null
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }
        val candidates = providers.mapNotNull { provider ->
            runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
        }.map { toSnapshot(it) }
            .filter { SosLocationEvaluator.isUsableFallback(it) }

        if (candidates.isEmpty()) return null
        return candidates.firstOrNull { SosLocationEvaluator.isImmediatelyUsable(it) }
            ?: candidates.minByOrNull { it.ageMs + (it.accuracyMeters.toLong() * 500L) }
    }

    /**
     * Stage 1: Fast location fetch capped at [timeoutMs] (default 3.5s) so SOS never stalls.
     */
    suspend fun fetchQuickLocation(timeoutMs: Long = 3_500L): QuickLocationResult {
        if (!hasLocationPermission()) {
            return QuickLocationResult(
                snapshot = null,
                isLocationDisabled = false,
                needsAccurateFollowUp = false
            )
        }
        if (!isLocationEnabled()) {
            val cached = getBestLastKnown()
            return QuickLocationResult(
                snapshot = cached,
                isLocationDisabled = true,
                needsAccurateFollowUp = false
            )
        }

        val cached = getBestLastKnown()
        if (cached != null && SosLocationEvaluator.isImmediatelyUsable(cached)) {
            return QuickLocationResult(
                snapshot = cached,
                isLocationDisabled = false,
                needsAccurateFollowUp = false
            )
        }

        val live = requestSingleFix(timeoutMs)
        val best = when {
            live != null && (cached == null || SosLocationEvaluator.isBetterFollowUp(cached, live)) -> live
            live != null && SosLocationEvaluator.isImmediatelyUsable(live) -> live
            else -> cached
        }
        val needsFollowUp = best == null || !SosLocationEvaluator.isImmediatelyUsable(best)
        return QuickLocationResult(
            snapshot = best,
            isLocationDisabled = false,
            needsAccurateFollowUp = needsFollowUp
        )
    }

    /**
     * Stage 2: Waits up to [timeoutMs] (default 20s) for an accurate GPS fix (<=50m)
     * or returns the best improved fix over [baseline], then immediately stops GPS updates.
     */
    @SuppressLint("MissingPermission")
    suspend fun fetchAccurateFollowUp(
        baseline: SosLocationSnapshot?,
        timeoutMs: Long = 20_000L
    ): SosLocationSnapshot? {
        if (!hasLocationPermission() || !isLocationEnabled()) return null

        val activeProviders = buildList {
            if (isProviderEnabledSafe(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            if (isProviderEnabledSafe(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
        }
        if (activeProviders.isEmpty()) return null

        var bestCandidate: SosLocationSnapshot? = null
        val accurateFixDeferred = CompletableDeferred<SosLocationSnapshot>()

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val snap = toSnapshot(location)
                if (SosLocationEvaluator.isImmediatelyUsable(snap)) {
                    bestCandidate = snap
                    if (!accurateFixDeferred.isCompleted) {
                        accurateFixDeferred.complete(snap)
                    }
                } else if (SosLocationEvaluator.isBetterFollowUp(bestCandidate ?: baseline, snap)) {
                    bestCandidate = snap
                }
            }

            @Deprecated("Deprecated in Android API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }

        return try {
            withContext(Dispatchers.Main.immediate) {
                for (provider in activeProviders) {
                    runCatching {
                        locationManager.requestLocationUpdates(
                            provider,
                            1_000L,
                            0f,
                            listener,
                            Looper.getMainLooper()
                        )
                    }
                }
            }

            val immediateAccurate = withTimeoutOrNull(timeoutMs) {
                accurateFixDeferred.await()
            }
            val chosen = immediateAccurate ?: bestCandidate
            if (chosen != null && SosLocationEvaluator.isBetterFollowUp(baseline, chosen)) {
                chosen
            } else {
                null
            }
        } finally {
            withContext(Dispatchers.Main.immediate) {
                runCatching { locationManager.removeUpdates(listener) }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleFix(timeoutMs: Long): SosLocationSnapshot? {
        val provider = pickBestActiveProvider() ?: return null

        return withTimeoutOrNull(timeoutMs) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                suspendCancellableCoroutine { cont ->
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    try {
                        locationManager.getCurrentLocation(
                            provider,
                            signal,
                            context.mainExecutor
                        ) { loc ->
                            if (cont.isActive) {
                                cont.resume(loc?.let { toSnapshot(it) })
                            }
                        }
                    } catch (_: Exception) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            } else {
                withContext(Dispatchers.Main.immediate) {
                    suspendCancellableCoroutine { cont ->
                        val listener = object : LocationListener {
                            override fun onLocationChanged(location: Location) {
                                runCatching { locationManager.removeUpdates(this) }
                                if (cont.isActive) cont.resume(toSnapshot(location))
                            }

                            @Deprecated("Deprecated in Android API 29")
                            override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
                            override fun onProviderEnabled(p: String) {}
                            override fun onProviderDisabled(p: String) {}
                        }
                        cont.invokeOnCancellation {
                            runCatching { locationManager.removeUpdates(listener) }
                        }
                        try {
                            @Suppress("DEPRECATION")
                            locationManager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                        } catch (_: Exception) {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                }
            }
        }
    }

    private fun pickBestActiveProvider(): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            isProviderEnabledSafe(LocationManager.FUSED_PROVIDER)
        ) {
            return LocationManager.FUSED_PROVIDER
        }
        if (isProviderEnabledSafe(LocationManager.GPS_PROVIDER)) {
            return LocationManager.GPS_PROVIDER
        }
        if (isProviderEnabledSafe(LocationManager.NETWORK_PROVIDER)) {
            return LocationManager.NETWORK_PROVIDER
        }
        return null
    }

    private fun isProviderEnabledSafe(provider: String): Boolean = runCatching {
        locationManager.isProviderEnabled(provider)
    }.getOrDefault(false)

    private fun toSnapshot(location: Location): SosLocationSnapshot {
        val nowNanos = SystemClock.elapsedRealtimeNanos()
        val ageMs = ((nowNanos - location.elapsedRealtimeNanos) / 1_000_000L).coerceAtLeast(0L)
        return SosLocationSnapshot(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy else 100f,
            ageMs = ageMs
        )
    }
}
