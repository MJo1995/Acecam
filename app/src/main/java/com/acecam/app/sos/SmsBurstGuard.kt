package com.acecam.app.sos

import android.content.Context
import android.os.SystemClock

data class SmsBurstState(
    val partTimestampsElapsedMs: List<Long> = emptyList()
)

/**
 * Sliding-window guard protecting against AOSP `SmsUsageMonitor`'s 30-part / 60-second limit
 * (which otherwise pops a blocking user confirmation dialog or fails with LIMIT_EXCEEDED).
 *
 * - Keeps total outgoing SMS parts <= [MAX_PARTS_PER_WINDOW] (24) per 60s window.
 * - Reserves [SOS_RESERVED_PARTS] (6) exclusively for urgent SOS traffic so non-SOS alerts
 *   (e.g., low-battery reminders) can never starve an emergency SOS dispatch.
 * - Reboot-safe: timestamps ahead of the current monotonic clock (after device reboot) are
 *   automatically pruned.
 * - Supports releasing/refunding reserved parts when the modem confirms a send failure
 *   (e.g., airplane mode / NoService) so failed attempts never exhaust the quota.
 */
object SmsBurstGuard {
    const val WINDOW_MS = 60_000L
    const val MAX_PARTS_PER_WINDOW = 24
    const val SOS_RESERVED_PARTS = 6
    const val NON_SOS_MAX_PARTS_PER_WINDOW = MAX_PARTS_PER_WINDOW - SOS_RESERVED_PARTS

    private const val PREFS_NAME = "acecam_sms_burst_guard"
    private const val KEY_TIMESTAMPS = "part_timestamps_elapsed_ms"

    private val lock = Any()

    internal fun pruneWindow(timestamps: List<Long>, nowElapsedMs: Long): List<Long> {
        if (timestamps.isEmpty()) return emptyList()
        return timestamps.filter { ts ->
            // Prune expired entries AND future entries (which occur if elapsedRealtime reset on reboot)
            ts <= nowElapsedMs && (nowElapsedMs - ts) < WINDOW_MS
        }
    }

    internal fun limitFor(isSos: Boolean): Int {
        return if (isSos) MAX_PARTS_PER_WINDOW else NON_SOS_MAX_PARTS_PER_WINDOW
    }

    fun tryReserve(
        state: SmsBurstState,
        partsCount: Int,
        isSos: Boolean,
        nowElapsedMs: Long
    ): Pair<SmsBurstState, Boolean> {
        val active = pruneWindow(state.partTimestampsElapsedMs, nowElapsedMs)
        if (partsCount <= 0) return SmsBurstState(active) to true

        val limit = limitFor(isSos)
        if (active.size + partsCount > limit) {
            return SmsBurstState(active) to false
        }

        val updated = ArrayList<Long>(active.size + partsCount).apply {
            addAll(active)
            repeat(partsCount) { add(nowElapsedMs) }
        }
        return SmsBurstState(updated) to true
    }

    /**
     * Refunds up to [partsCount] most-recent reserved entries when the modem rejects an SMS
     * (e.g., NoService / RadioOff / GenericFailure), preventing failed retries from starving
     * subsequent attempts once cellular coverage returns.
     */
    fun releaseReservation(
        state: SmsBurstState,
        partsCount: Int,
        nowElapsedMs: Long
    ): SmsBurstState {
        val active = pruneWindow(state.partTimestampsElapsedMs, nowElapsedMs).sorted()
        if (partsCount <= 0 || active.isEmpty()) return SmsBurstState(active)
        val keepCount = (active.size - partsCount).coerceAtLeast(0)
        return SmsBurstState(active.take(keepCount))
    }

    fun remainingCapacity(
        state: SmsBurstState,
        isSos: Boolean,
        nowElapsedMs: Long
    ): Int {
        val active = pruneWindow(state.partTimestampsElapsedMs, nowElapsedMs)
        return (limitFor(isSos) - active.size).coerceAtLeast(0)
    }

    fun msUntilNextSlot(
        state: SmsBurstState,
        partsCount: Int,
        isSos: Boolean,
        nowElapsedMs: Long
    ): Long {
        if (partsCount <= 0) return 0L
        val active = pruneWindow(state.partTimestampsElapsedMs, nowElapsedMs).sorted()
        val limit = limitFor(isSos)
        val neededToExpire = (active.size + partsCount) - limit
        if (neededToExpire <= 0) return 0L
        if (partsCount > limit || neededToExpire > active.size) return WINDOW_MS
        val targetTimestamp = active[neededToExpire - 1]
        return (WINDOW_MS - (nowElapsedMs - targetTimestamp)).coerceAtLeast(1L)
    }

    fun tryAcquire(context: Context, partsCount: Int, isSos: Boolean = true): Boolean {
        val appCtx = context.applicationContext
        val nowElapsedMs = SystemClock.elapsedRealtime()
        return synchronized(lock) {
            val current = readState(appCtx)
            val (next, allowed) = tryReserve(
                state = current,
                partsCount = partsCount,
                isSos = isSos,
                nowElapsedMs = nowElapsedMs
            )
            if (next != current) {
                writeState(appCtx, next)
            }
            allowed
        }
    }

    fun release(context: Context, partsCount: Int) {
        if (partsCount <= 0) return
        val appCtx = context.applicationContext
        val nowElapsedMs = SystemClock.elapsedRealtime()
        synchronized(lock) {
            val current = readState(appCtx)
            val next = releaseReservation(current, partsCount, nowElapsedMs)
            if (next != current) {
                writeState(appCtx, next)
            }
        }
    }

    fun msUntilNextSlot(context: Context, partsCount: Int, isSos: Boolean = true): Long {
        val appCtx = context.applicationContext
        val nowElapsedMs = SystemClock.elapsedRealtime()
        return synchronized(lock) {
            val current = readState(appCtx)
            msUntilNextSlot(current, partsCount, isSos, nowElapsedMs)
        }
    }

    fun clear(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            writeState(appCtx, SmsBurstState())
        }
    }

    private fun readState(context: Context): SmsBurstState {
        val raw = runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_TIMESTAMPS, "")
                .orEmpty()
        }.getOrDefault("")
        if (raw.isBlank()) return SmsBurstState()
        val timestamps = raw.split(',').mapNotNull { it.trim().toLongOrNull() }
        return SmsBurstState(timestamps)
    }

    private fun writeState(context: Context, state: SmsBurstState) {
        runCatching {
            val encoded = state.partTimestampsElapsedMs.joinToString(",")
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_TIMESTAMPS, encoded)
                .apply()
        }
    }
}
