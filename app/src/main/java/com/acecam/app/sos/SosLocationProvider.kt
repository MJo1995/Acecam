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
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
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
        val best = candidates.firstOrNull { SosLocationEvaluator.isImmediatelyUsable(it) }
            ?: candidates.minByOrNull { it.ageMs + (it.accuracyMeters.toLong() * 500L) }
        if (best != null) {
            saveCachedLocation(best)
        }
        return best
    }

    /**
     * Returns the freshest OS last-known fix if accessible, or falls back to the app's private
     * cached location (captured while foreground/recording/SOS) when Android blocks background GPS.
     */
    fun getBestAvailableOrCached(): SosLocationSnapshot? {
        return getBestLastKnown() ?: readCachedLocation()
    }

    /**
     * Lightweight foreground cache refresh so background low-battery / charger SMS always has a
     * recent real coordinate fallback even if Android restricts background GPS queries.
     */
    suspend fun refreshCachedLocationSilently() {
        if (!hasLocationPermission()) return
        val lastKnown = getBestLastKnown()
        if (lastKnown != null && SosLocationEvaluator.isImmediatelyUsable(lastKnown)) {
            return
        }
        if (isLocationEnabled()) {
            requestSingleFix(timeoutMs = 2_500L)?.let { saveCachedLocation(it) }
        }
    }

    /**
     * Stage 1: Fast yet accurate location fetch capped at [timeoutMs] (default 5s).
     * Returns immediately (0ms) if a fresh accurate fix (<=60s & <=20m) is already available,
     * or returns the instant an accurate fix arrives from Fused/GPS/Network within [timeoutMs].
     */
    suspend fun fetchQuickLocation(timeoutMs: Long = 5_000L): QuickLocationResult {
        if (!hasLocationPermission()) {
            return QuickLocationResult(
                snapshot = null,
                isLocationDisabled = false,
                needsAccurateFollowUp = false
            )
        }
        if (!isLocationEnabled()) {
            val cached = getBestAvailableOrCached()
            return QuickLocationResult(
                snapshot = cached,
                isLocationDisabled = true,
                needsAccurateFollowUp = false
            )
        }

        val cached = getBestAvailableOrCached()
        if (cached != null && SosLocationEvaluator.isImmediatelyUsable(cached)) {
            return QuickLocationResult(
                snapshot = cached,
                isLocationDisabled = false,
                needsAccurateFollowUp = false
            )
        }

        val live = requestBestFixWithin(timeoutMs) ?: requestSingleFix(minOf(timeoutMs, 2_000L))
        val best = when {
            live != null && (cached == null || SosLocationEvaluator.isBetterFollowUp(cached, live)) -> live
            live != null && SosLocationEvaluator.isImmediatelyUsable(live) -> live
            live != null && cached != null && live.ageMs <= SosLocationEvaluator.FRESH_LOCATION_MAX_AGE_MS &&
                live.accuracyMeters <= cached.accuracyMeters -> live
            else -> cached
        }
        if (best != null) {
            saveCachedLocation(best)
        }
        val needsFollowUp = best == null || !SosLocationEvaluator.isImmediatelyUsable(best)
        return QuickLocationResult(
            snapshot = best,
            isLocationDisabled = false,
            needsAccurateFollowUp = needsFollowUp
        )
    }

    /**
     * Listens briefly across active providers (Fused/GPS/Network) for up to [timeoutMs] and
     * completes immediately as soon as an accurate fix (<=50m) arrives; otherwise returns the
     * most accurate fresh fix observed before timeout.
     */
    @SuppressLint("MissingPermission")
    private suspend fun requestBestFixWithin(timeoutMs: Long): SosLocationSnapshot? {
        val activeProviders = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                isProviderEnabledSafe(LocationManager.FUSED_PROVIDER)
            ) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (isProviderEnabledSafe(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            if (isProviderEnabledSafe(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
        }
        if (activeProviders.isEmpty()) return null

        var bestCandidate: SosLocationSnapshot? = null
        val accurateDeferred = CompletableDeferred<SosLocationSnapshot>()

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val snap = toSnapshot(location)
                if (snap.accuracyMeters <= 0f) return
                val prev = bestCandidate
                if (prev == null || snap.accuracyMeters < prev.accuracyMeters) {
                    bestCandidate = snap
                }
                if (SosLocationEvaluator.isImmediatelyUsable(snap) && !accurateDeferred.isCompleted) {
                    accurateDeferred.complete(snap)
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
                            500L,
                            0f,
                            listener,
                            Looper.getMainLooper()
                        )
                    }
                }
            }
            withTimeoutOrNull(timeoutMs) { accurateDeferred.await() } ?: bestCandidate
        } finally {
            withContext(Dispatchers.Main.immediate) {
                runCatching { locationManager.removeUpdates(listener) }
            }
        }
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                isProviderEnabledSafe(LocationManager.FUSED_PROVIDER)
            ) {
                add(LocationManager.FUSED_PROVIDER)
            }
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
                saveCachedLocation(chosen)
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

    /**
     * Streams live multi-provider location fixes (`Fused + GPS + Network`) while an SOS session
     * stays active. Immediately unregisters all OS listeners upon cancellation (e.g., Stop SOS).
     */
    @SuppressLint("MissingPermission")
    fun streamLocationUpdates(minTimeMs: Long = 2_000L): Flow<SosLocationSnapshot> = callbackFlow {
        if (!hasLocationPermission() || !isLocationEnabled()) {
            close()
            return@callbackFlow
        }
        val activeProviders = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                isProviderEnabledSafe(LocationManager.FUSED_PROVIDER)
            ) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (isProviderEnabledSafe(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            if (isProviderEnabledSafe(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
        }
        if (activeProviders.isEmpty()) {
            close()
            return@callbackFlow
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val snap = toSnapshot(location)
                if (snap.accuracyMeters > 0f) {
                    saveCachedLocation(snap)
                    trySend(snap)
                }
            }

            @Deprecated("Deprecated in Android API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }

        withContext(Dispatchers.Main.immediate) {
            for (provider in activeProviders) {
                runCatching {
                    locationManager.requestLocationUpdates(
                        provider,
                        minTimeMs,
                        0f,
                        listener,
                        Looper.getMainLooper()
                    )
                }
            }
        }

        awaitClose {
            runCatching { locationManager.removeUpdates(listener) }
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

    private fun saveCachedLocation(snapshot: SosLocationSnapshot) {
        if (!SosLocationEvaluator.isUsableFallback(snapshot)) return
        val fixWallTimeMs = (System.currentTimeMillis() - snapshot.ageMs).coerceAtLeast(1L)
        runCatching {
            context.applicationContext
                .getSharedPreferences(CACHE_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_LAT_BITS, snapshot.latitude.toBits())
                .putLong(KEY_LON_BITS, snapshot.longitude.toBits())
                .putFloat(KEY_ACCURACY, snapshot.accuracyMeters)
                .putLong(KEY_FIX_WALL_MS, fixWallTimeMs)
                .apply()
        }
    }

    private fun readCachedLocation(): SosLocationSnapshot? {
        return runCatching {
            val prefs = context.applicationContext
                .getSharedPreferences(CACHE_PREFS_NAME, Context.MODE_PRIVATE)
            if (!prefs.contains(KEY_LAT_BITS) || !prefs.contains(KEY_LON_BITS)) return@runCatching null
            val savedWallMs = prefs.getLong(KEY_FIX_WALL_MS, 0L)
            if (savedWallMs <= 0L) return@runCatching null
            val ageMs = (System.currentTimeMillis() - savedWallMs).coerceAtLeast(0L)
            if (ageMs > MAX_CACHED_AGE_MS) return@runCatching null
            val lat = Double.fromBits(prefs.getLong(KEY_LAT_BITS, 0L))
            val lon = Double.fromBits(prefs.getLong(KEY_LON_BITS, 0L))
            val acc = prefs.getFloat(KEY_ACCURACY, 100f)
            if (!lat.isFinite() || !lon.isFinite()) return@runCatching null
            val snapshot = SosLocationSnapshot(
                latitude = lat,
                longitude = lon,
                accuracyMeters = acc,
                ageMs = ageMs
            )
            snapshot.takeIf { SosLocationEvaluator.isUsableFallback(it) }
        }.getOrNull()
    }

    companion object {
        private const val CACHE_PREFS_NAME = "acecam_last_location_cache"
        private const val KEY_LAT_BITS = "lat_bits"
        private const val KEY_LON_BITS = "lon_bits"
        private const val KEY_ACCURACY = "accuracy"
        private const val KEY_FIX_WALL_MS = "fix_wall_ms"
        private const val MAX_CACHED_AGE_MS = 24L * 60L * 60L * 1000L // 24h fallback cap
    }
}
