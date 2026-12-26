package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification

/** One notification held while the listener/settings/TTS pipeline is still warming up. */
data class BufferedNotification(
    val notification: ParsedNotification,
    val arrivedAtMs: Long,
)

enum class StartupBufferOutcome { DELIVER_NOW, BUFFERED, DROPPED_EXPIRED, DROPPED_CAP }

data class StartupBufferEnqueueResult(
    val entries: List<BufferedNotification>,
    val outcome: StartupBufferOutcome,
    val expiredDropped: Int = 0,
    val capDropped: Int = 0,
)

data class StartupBufferDrainResult(
    val toDeliver: List<BufferedNotification>,
    val expiredCount: Int,
)

/**
 * Pure cold-start / reconnect buffer policy. Notifications arriving before settings and TTS
 * are ready are held in FIFO order and drained in order once ready. Expired entries
 * (older than [DEFAULT_TTL_MS]) are never replayed to avoid a burst of stale announcements,
 * and the buffer is capped at [DEFAULT_MAX_BUFFERED] to bound memory.
 */
object StartupBufferPolicy {
    const val DEFAULT_MAX_BUFFERED = 16
    const val DEFAULT_TTL_MS = 60_000L

    fun enqueue(
        current: List<BufferedNotification>,
        arrival: BufferedNotification,
        ready: Boolean,
        nowMs: Long,
        maxSize: Int = DEFAULT_MAX_BUFFERED,
        ttlMs: Long = DEFAULT_TTL_MS,
    ): StartupBufferEnqueueResult {
        if (ready) {
            return StartupBufferEnqueueResult(entries = current, outcome = StartupBufferOutcome.DELIVER_NOW)
        }
        val (fresh, expiredCount) = partition(current, nowMs, ttlMs)
        if (isExpired(arrival.arrivedAtMs, nowMs, ttlMs)) {
            return StartupBufferEnqueueResult(
                entries = fresh,
                outcome = StartupBufferOutcome.DROPPED_EXPIRED,
                expiredDropped = expiredCount + 1,
            )
        }
        val limit = maxSize.coerceAtLeast(1)
        var next = fresh + arrival
        var capDropped = 0
        if (next.size > limit) {
            capDropped = next.size - limit
            next = next.takeLast(limit)
        }
        return StartupBufferEnqueueResult(
            entries = next,
            outcome = if (capDropped > 0) StartupBufferOutcome.DROPPED_CAP else StartupBufferOutcome.BUFFERED,
            expiredDropped = expiredCount,
            capDropped = capDropped,
        )
    }

    /** When ready, returns non-expired entries in original FIFO order; never returns expired ones. */
    fun drain(
        current: List<BufferedNotification>,
        ready: Boolean,
        nowMs: Long,
        ttlMs: Long = DEFAULT_TTL_MS,
    ): StartupBufferDrainResult {
        if (!ready) return StartupBufferDrainResult(toDeliver = emptyList(), expiredCount = 0)
        val (fresh, expiredCount) = partition(current, nowMs, ttlMs)
        return StartupBufferDrainResult(toDeliver = fresh, expiredCount = expiredCount)
    }

    fun isExpired(arrivedAtMs: Long, nowMs: Long, ttlMs: Long = DEFAULT_TTL_MS): Boolean =
        nowMs - arrivedAtMs >= ttlMs

    private fun partition(
        entries: List<BufferedNotification>,
        nowMs: Long,
        ttlMs: Long,
    ): Pair<List<BufferedNotification>, Int> {
        val fresh = ArrayList<BufferedNotification>(entries.size)
        var expired = 0
        entries.forEach { entry ->
            if (isExpired(entry.arrivedAtMs, nowMs, ttlMs)) expired += 1 else fresh += entry
        }
        return fresh to expired
    }
}
