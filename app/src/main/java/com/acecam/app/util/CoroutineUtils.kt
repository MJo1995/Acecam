package com.acecam.app.util

import kotlinx.coroutines.CancellationException

/**
 * Cancellation-safe replacement for Kotlin's [runCatching] inside coroutines.
 * Always rethrows [CancellationException] so structured concurrency is never broken.
 */
inline fun <R> runCatchingCancellable(block: () -> R): Result<R> {
    return try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }
}
