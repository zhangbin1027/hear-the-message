package com.zhangbin1027.earphoneannouncer.util

/** Pure capped exponential backoff for local retries (DataStore, TTS init, listener rebind). */
object RetryBackoff {
    fun delayMs(
        attempt: Int,
        baseMs: Long = DEFAULT_BASE_MS,
        maxMs: Long = DEFAULT_MAX_MS,
    ): Long {
        require(baseMs > 0L) { "baseMs must be positive" }
        require(maxMs >= baseMs) { "maxMs must be >= baseMs" }
        var delay = baseMs
        repeat(attempt.coerceIn(0, 30)) {
            if (delay >= maxMs / 2L) return maxMs
            delay *= 2L
        }
        return delay.coerceAtMost(maxMs)
    }

    /** Overload for Flow.retryWhen, whose attempt counter is a Long. */
    fun delayMs(
        attempt: Long,
        baseMs: Long = DEFAULT_BASE_MS,
        maxMs: Long = DEFAULT_MAX_MS,
    ): Long = delayMs(attempt.coerceIn(0L, 30L).toInt(), baseMs, maxMs)

    const val DEFAULT_BASE_MS = 1_000L
    const val DEFAULT_MAX_MS = 30_000L
}
