package com.immichframe.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private val RETRY_DELAYS_MS = longArrayOf(5_000L, 10_000L, 20_000L, 40_000L, 60_000L)

/**
 * Runs [block] until it succeeds, waiting 5, 10, 20, 40 and then 60 seconds
 * between attempts. After a power cut the frame is often up before the Wi-Fi.
 */
suspend fun <T> retryWithBackoff(onError: (Throwable) -> Unit, block: suspend () -> T): T {
    var attempt = 0
    while (true) {
        try {
            return block()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            onError(t)
        }
        delay(RETRY_DELAYS_MS[attempt.coerceAtMost(RETRY_DELAYS_MS.lastIndex)])
        attempt++
    }
}
