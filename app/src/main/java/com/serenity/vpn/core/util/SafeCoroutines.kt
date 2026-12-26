package com.serenity.vpn.core.util

import kotlinx.coroutines.CancellationException

/**
 * Like [runCatching], but never swallows coroutine [CancellationException]
 * so structured concurrency cancellation propagates cleanly.
 */
inline fun <T> runCatchingNonCancelable(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (ce: CancellationException) {
    throw ce
} catch (t: Throwable) {
    if (t is Error) throw t
    Result.failure(t)
}
