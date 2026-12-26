package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification

enum class DedupReason { UNIQUE, DUPLICATE, SUMMARY }

data class DedupResult(
    val shouldAnnounce: Boolean,
    val reason: DedupReason,
    val dedupKey: String,
)

/** Pure key formulas shared by dedup, cooldown and tests. Never logs sender/title content. */
object NotificationDedupPolicy {
    const val DEFAULT_POST_TIME_WINDOW_MS = 2_000L
    const val DEFAULT_TTL_MS = 60_000L
    const val DEFAULT_MAX_ENTRIES = 128

    /**
     * Dedup key = package + notification key + sender/title hash + postTime window bucket.
     * A repost within the same window is the same notification; an updated notification with
     * a newer postTime lands in a new bucket and is allowed through (subject to cooldown).
     */
    fun dedupKey(
        notification: ParsedNotification,
        postTimeWindowMs: Long = DEFAULT_POST_TIME_WINDOW_MS,
    ): String {
        val window = postTimeWindowMs.coerceAtLeast(1L)
        val bucket = notification.postTimeMs / window
        return "${notification.packageName}|${notification.notificationKey.orEmpty()}|" +
            "${sourceHash(notification)}|$bucket"
    }

    /** Stable hash of sender, falling back to group name then title; never stored or logged. */
    fun sourceHash(notification: ParsedNotification): String {
        val source = notification.sender?.trim()?.takeIf { it.isNotEmpty() }
            ?: notification.groupName?.trim()?.takeIf { it.isNotEmpty() }
            ?: notification.title?.trim().orEmpty()
        return Integer.toHexString(source.hashCode())
    }

    /** Cooldown key = package + conversation (group name) + sender. */
    fun cooldownKey(
        packageName: String,
        conversation: String?,
        sender: String,
    ): String = "$packageName|${conversation?.trim().orEmpty()}|${sender.trim()}"

    fun cooldownKey(notification: ParsedNotification): String {
        val source = notification.sender?.trim()?.takeIf { it.isNotEmpty() }
            ?: notification.groupName?.trim().orEmpty()
        return cooldownKey(
            packageName = notification.packageName,
            conversation = notification.groupName,
            sender = source,
        )
    }
}

/**
 * Pure in-memory deduplicator. Suppresses reposts of the same notification (same dedup key)
 * within [ttlMs]; summaries never announce; updates with a new postTime window are allowed
 * through. Bounded to [maxEntries] to prevent unbounded growth.
 */
class NotificationDeduplicator(
    private val postTimeWindowMs: Long = NotificationDedupPolicy.DEFAULT_POST_TIME_WINDOW_MS,
    private val ttlMs: Long = NotificationDedupPolicy.DEFAULT_TTL_MS,
    private val maxEntries: Int = NotificationDedupPolicy.DEFAULT_MAX_ENTRIES,
) {
    private val seenAtMs = LinkedHashMap<String, Long>()

    fun check(notification: ParsedNotification, nowMs: Long): DedupResult {
        val key = NotificationDedupPolicy.dedupKey(notification, postTimeWindowMs)
        if (notification.isSummary) {
            return DedupResult(shouldAnnounce = false, reason = DedupReason.SUMMARY, dedupKey = key)
        }
        cleanupExpired(nowMs)
        val seenAt = seenAtMs[key]
        if (seenAt != null && nowMs - seenAt < ttlMs) {
            return DedupResult(shouldAnnounce = false, reason = DedupReason.DUPLICATE, dedupKey = key)
        }
        seenAtMs[key] = nowMs
        while (seenAtMs.size > maxEntries.coerceAtLeast(1)) {
            val oldest = seenAtMs.entries.firstOrNull()?.key ?: break
            seenAtMs.remove(oldest)
        }
        return DedupResult(shouldAnnounce = true, reason = DedupReason.UNIQUE, dedupKey = key)
    }

    fun cleanupExpired(nowMs: Long) {
        val iterator = seenAtMs.entries.iterator()
        while (iterator.hasNext()) {
            if (nowMs - iterator.next().value >= ttlMs) iterator.remove()
        }
    }

    fun clear() = seenAtMs.clear()
}
