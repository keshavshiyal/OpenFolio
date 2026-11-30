package com.openfolio.core.utils

import kotlin.coroutines.cancellation.CancellationException

/**
 * Executes [block] and wraps non-cancellation throwables in [Result.failure].
 * [CancellationException] is always rethrown so coroutine cancellation propagates cleanly.
 */
inline fun <T> runSuspendCatching(block: () -> T): Result<T> {
    return try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }
}
