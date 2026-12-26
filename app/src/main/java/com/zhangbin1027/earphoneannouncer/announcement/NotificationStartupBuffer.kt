package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification

/** Thread-safe holder around [StartupBufferPolicy]; drain clears atomically to avoid duplicates. */
class NotificationStartupBuffer(
    private val maxSize: Int = StartupBufferPolicy.DEFAULT_MAX_BUFFERED,
    private val ttlMs: Long = StartupBufferPolicy.DEFAULT_TTL_MS,
) {
    private val lock = Any()
    private var entries: List<BufferedNotification> = emptyList()

    fun enqueue(
        notification: ParsedNotification,
        arrivedAtMs: Long,
        ready: Boolean,
        nowMs: Long,
    ): StartupBufferEnqueueResult = synchronized(lock) {
        val result = StartupBufferPolicy.enqueue(
            current = entries,
            arrival = BufferedNotification(notification, arrivedAtMs),
            ready = ready,
            nowMs = nowMs,
            maxSize = maxSize,
            ttlMs = ttlMs,
        )
        if (result.outcome != StartupBufferOutcome.DELIVER_NOW) {
            entries = result.entries
        }
        result
    }

    fun drain(ready: Boolean, nowMs: Long): StartupBufferDrainResult = synchronized(lock) {
        val result = StartupBufferPolicy.drain(
            current = entries,
            ready = ready,
            nowMs = nowMs,
            ttlMs = ttlMs,
        )
        if (ready) entries = emptyList()
        result
    }

    fun size(): Int = synchronized(lock) { entries.size }

    fun clear() = synchronized(lock) { entries = emptyList() }
}
