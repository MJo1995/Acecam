package com.acecam.app.sos

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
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
import java.util.Locale
import kotlin.coroutines.resume

data class QuickLocationResult(
    val snapshot: SosLocationSnapshot?,
    val isLocationDisabled: Boolean
)

/**
 * Pure Android LocationManager provider (zero Google Play Services, zero INTERNET permission).
 * Uses QUALITY_HIGH_ACCURACY on Android 12+ (API 31+) so FUSED_PROVIDER uses real GNSS rather
 * than balanced Wi-Fi/cell triangulation, and refuses to let network fixes abort GPS acquisition.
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
            add(LocationManager.GPS_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }
        val candidates = providers.mapNotNull { provider ->
            runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
        }.mapNotNull { toSnapshot(it) }
            .filter { SosLocationEvaluator.isUsableFallback(it) }

        if (candidates.isEmpty()) return null
        var best: SosLocationSnapshot? = null
        for (candidate in candidates) {
            if (SosLocationEvaluator.isBetterCandidate(best, candidate)) {
                best = candidate
            }
        }
        if (best != null) {
            saveCachedLocation(best)
        }
        return best
    }

    /**
     * Returns the best available fix between OS last-known and the app's private cached location
     * (captured while foreground/recording/SOS) without letting a coarser OS fix override a fresh
     * accurate private cache.
     */
    fun getBestAvailableOrCached(): SosLocationSnapshot? {
        val lastKnown = getBestLastKnown()
        val cached = readCachedLocation()
        return when {
            lastKnown == null -> cached
            cached == null -> lastKnown
            SosLocationEvaluator.isBetterCandidate(cached, lastKnown) -> lastKnown
            else -> cached
        }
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
     * Stage 1: Fast yet accurate location fetch strictly capped at [timeoutMs] (default 10s).
     * Returns immediately (0ms) only if a fresh, high-confidence GNSS fix is already cached;
     * otherwise listens with QUALITY_HIGH_ACCURACY across active providers (exiting immediately
     * in 0–2s once GPS <= 20m or Fused <= 12m arrives) without letting network-only fixes abort GPS early.
     */
    suspend fun fetchQuickLocation(timeoutMs: Long = 10_000L): QuickLocationResult {
        if (!hasLocationPermission()) {
            return QuickLocationResult(
                snapshot = null,
                isLocationDisabled = false
            )
        }
        if (!isLocationEnabled()) {
            val cached = getBestAvailableOrCached()
            return QuickLocationResult(
                snapshot = cached,
                isLocationDisabled = true
            )
        }

        val cached = getBestAvailableOrCached()
        val canShortCircuitCached = cached != null &&
            SosLocationEvaluator.isImmediatelyUsable(cached) &&
            (SosLocationEvaluator.isGpsProvider(cached) ||
                (cached.ageMs <= 15_000L && SosLocationEvaluator.isPinpoint(cached)))
        if (canShortCircuitCached) {
            return QuickLocationResult(
                snapshot = cached,
                isLocationDisabled = false
            )
        }

        val startElapsed = SystemClock.elapsedRealtime()
        var live = requestBestFixWithin(timeoutMs)
        if (live == null) {
            val remainingMs = timeoutMs - (SystemClock.elapsedRealtime() - startElapsed)
            if (remainingMs >= 800L) {
                live = requestSingleFix(remainingMs)
            }
        }
        val best = when {
            live != null && (cached == null || SosLocationEvaluator.isBetterCandidate(cached, live)) -> live
            live != null && SosLocationEvaluator.isBetterFollowUp(cached, live) -> live
            else -> cached
        }
        if (best != null) {
            saveCachedLocation(best)
        }
        return QuickLocationResult(
            snapshot = best,
            isLocationDisabled = false
        )
    }

    /**
     * Listens briefly across active providers (GPS/Fused/Network) with QUALITY_HIGH_ACCURACY
     * for up to [timeoutMs]. Completes immediately on a fresh GPS fix <=20m (or Fused <=12m,
     * or Fused <=20m when GPS is unavailable); never completes early on network-only fixes.
     */
    @SuppressLint("MissingPermission")
    private suspend fun requestBestFixWithin(timeoutMs: Long): SosLocationSnapshot? {
        val activeProviders = buildActiveProviders()
        if (activeProviders.isEmpty()) return null
        val gpsEnabled = activeProviders.contains(LocationManager.GPS_PROVIDER)

        var bestCandidate: SosLocationSnapshot? = null
        val accurateDeferred = CompletableDeferred<SosLocationSnapshot>()

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val snap = toSnapshot(location) ?: return
                if (SosLocationEvaluator.isBetterCandidate(bestCandidate, snap)) {
                    bestCandidate = snap
                }
                val canCompleteEarly = when {
                    SosLocationEvaluator.isGpsProvider(snap) ->
                        SosLocationEvaluator.isImmediatelyUsable(snap)
                    !SosLocationEvaluator.isNetworkOrPassive(snap) ->
                        if (gpsEnabled) SosLocationEvaluator.isPinpoint(snap)
                        else SosLocationEvaluator.isImmediatelyUsable(snap)
                    else -> false
                }
                if (canCompleteEarly && !accurateDeferred.isCompleted) {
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
                        requestUpdatesWithHighAccuracy(
                            provider = provider,
                            intervalMs = 500L,
                            listener = listener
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
     * Streams live multi-provider location fixes (`GPS + Fused + Network`) with
     * QUALITY_HIGH_ACCURACY while an SOS session stays active.
     * Immediately unregisters all OS listeners upon cancellation (e.g., Stop SOS).
     */
    @SuppressLint("MissingPermission")
    fun streamLocationUpdates(minTimeMs: Long = 2_000L): Flow<SosLocationSnapshot> = callbackFlow {
        if (!hasLocationPermission() || !isLocationEnabled()) {
            close()
            return@callbackFlow
        }
        val activeProviders = buildActiveProviders()
        if (activeProviders.isEmpty()) {
            close()
            return@callbackFlow
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val snap = toSnapshot(location) ?: return
                saveCachedLocation(snap)
                trySend(snap)
            }

            @Deprecated("Deprecated in Android API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }

        withContext(Dispatchers.Main.immediate) {
            for (provider in activeProviders) {
                runCatching {
                    requestUpdatesWithHighAccuracy(
                        provider = provider,
                        intervalMs = minTimeMs,
                        listener = listener
                    )
                }
            }
        }

        awaitClose {
            runCatching { locationManager.removeUpdates(listener) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestUpdatesWithHighAccuracy(
        provider: String,
        intervalMs: Long,
        listener: LocationListener
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val request = LocationRequest.Builder(intervalMs.coerceAtLeast(250L))
                .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
                .setMinUpdateIntervalMillis((intervalMs / 2L).coerceAtLeast(250L))
                .setMinUpdateDistanceMeters(0f)
                .build()
            locationManager.requestLocationUpdates(
                provider,
                request,
                context.mainExecutor,
                listener
            )
        } else {
            locationManager.requestLocationUpdates(
                provider,
                intervalMs,
                0f,
                listener,
                Looper.getMainLooper()
            )
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleFix(timeoutMs: Long): SosLocationSnapshot? {
        val provider = pickBestActiveProvider() ?: return null

        return withTimeoutOrNull(timeoutMs) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                suspendCancellableCoroutine { cont ->
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    try {
                        val request = LocationRequest.Builder(0L)
                            .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
                            .setDurationMillis(timeoutMs.coerceAtLeast(1_000L))
                            .build()
                        locationManager.getCurrentLocation(
                            provider,
                            request,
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
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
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

    private fun buildActiveProviders(): List<String> = buildList {
        if (isProviderEnabledSafe(LocationManager.GPS_PROVIDER)) {
            add(LocationManager.GPS_PROVIDER)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            isProviderEnabledSafe(LocationManager.FUSED_PROVIDER)
        ) {
            add(LocationManager.FUSED_PROVIDER)
        }
        if (isProviderEnabledSafe(LocationManager.NETWORK_PROVIDER)) {
            add(LocationManager.NETWORK_PROVIDER)
        }
    }

    private fun pickBestActiveProvider(): String? {
        if (isProviderEnabledSafe(LocationManager.GPS_PROVIDER)) {
            return LocationManager.GPS_PROVIDER
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            isProviderEnabledSafe(LocationManager.FUSED_PROVIDER)
        ) {
            return LocationManager.FUSED_PROVIDER
        }
        if (isProviderEnabledSafe(LocationManager.NETWORK_PROVIDER)) {
            return LocationManager.NETWORK_PROVIDER
        }
        return null
    }

    private fun isProviderEnabledSafe(provider: String): Boolean = runCatching {
        locationManager.isProviderEnabled(provider)
    }.getOrDefault(false)

    private fun toSnapshot(location: Location): SosLocationSnapshot? {
        if (!location.hasAccuracy()) return null
        val acc = location.accuracy
        if (!acc.isFinite() || acc <= 0f) return null
        if (!location.latitude.isFinite() || !location.longitude.isFinite()) return null
        val nowNanos = SystemClock.elapsedRealtimeNanos()
        val ageMs = ((nowNanos - location.elapsedRealtimeNanos) / 1_000_000L).coerceAtLeast(0L)
        val normalizedProvider = location.provider?.lowercase(Locale.US)
            ?.takeIf { it.isNotBlank() }
            ?: SosLocationSnapshot.PROVIDER_UNKNOWN
        return SosLocationSnapshot(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = acc,
            ageMs = ageMs,
            provider = normalizedProvider
        )
    }

    private fun saveCachedLocation(snapshot: SosLocationSnapshot) {
        if (!SosLocationEvaluator.isUsableFallback(snapshot)) return
        val existing = readCachedLocation()
        if (!SosLocationEvaluator.shouldReplaceCachedLocation(existing, snapshot)) return
        val fixWallTimeMs = (System.currentTimeMillis() - snapshot.ageMs).coerceAtLeast(1L)
        runCatching {
            context.applicationContext
                .getSharedPreferences(CACHE_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_LAT_BITS, snapshot.latitude.toBits())
                .putLong(KEY_LON_BITS, snapshot.longitude.toBits())
                .putFloat(KEY_ACCURACY, snapshot.accuracyMeters)
                .putLong(KEY_FIX_WALL_MS, fixWallTimeMs)
                .putString(KEY_PROVIDER, snapshot.provider)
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
            val acc = prefs.getFloat(KEY_ACCURACY, -1f)
            if (!lat.isFinite() || !lon.isFinite() || !acc.isFinite() || acc <= 0f) return@runCatching null
            val provider = prefs.getString(KEY_PROVIDER, SosLocationSnapshot.PROVIDER_UNKNOWN)
                ?: SosLocationSnapshot.PROVIDER_UNKNOWN
            val snapshot = SosLocationSnapshot(
                latitude = lat,
                longitude = lon,
                accuracyMeters = acc,
                ageMs = ageMs,
                provider = provider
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
        private const val KEY_PROVIDER = "provider"
        private const val MAX_CACHED_AGE_MS = 24L * 60L * 60L * 1000L // 24h fallback cap
    }
}
