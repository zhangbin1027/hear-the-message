package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.notification.NotificationParser
import com.zhangbin1027.earphoneannouncer.tts.SpeechRequest

/** Merge window: notifications arriving in this window (from the first one) merge into one sentence. */
const val MERGE_WINDOW_MS = 5_000L

/** A lone notification is spoken after this short grace period instead of waiting the full window. */
const val MERGE_FIRST_WAIT_MS = 1_200L

/** Hard cap on notifications per merged sentence; reaching it flushes immediately. */
const val MAX_MERGE_ITEMS = 5

const val MERGE_COOLDOWN_KEY_PREFIX = "merge|"

/** One already-approved SPEAK decision waiting in the merge window. */
data class MergeItem(
    val packageName: String,
    val request: SpeechRequest,
    val cooldownKey: String,
    val viaSpeaker: Boolean = false,
)

/** What the merge window emits: either the original single request or one merged sentence. */
data class MergedAnnouncement(
    val packageName: String,
    val request: SpeechRequest,
    val cooldownKey: String,
    val extraCooldownKeys: List<String>,
    val merged: Boolean,
    val count: Int,
    val viaSpeaker: Boolean,
)

sealed interface MergeAction {
    /** Keep collecting; the caller should wake up again at [flushAtMs]. */
    data class Wait(val flushAtMs: Long) : MergeAction

    /** Window closed or cap reached: emit these announcements now. */
    data class Flush(val announcements: List<MergedAnnouncement>) : MergeAction
}

/**
 * Pure utterance builder for merged announcements. A merged sentence only ever contains the app
 * label, the count and sender display names — never message content, so speaker fallback and
 * SOURCE_AND_CONTENT can never leak body text through a merge.
 */
object MergeAnnouncementPolicy {
    fun isWechat(packageName: String): Boolean = packageName == NotificationParser.WECHAT_PACKAGE

    fun appLabel(packageName: String): String = if (isWechat(packageName)) "微信" else "应用"

    fun utteranceFor(packageName: String, count: Int, senders: List<String>): String {
        val names = senders.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val joined = names.joinToString("、")
        return if (isWechat(packageName)) {
            if (joined.isEmpty()) "微信${count}条新消息" else "微信${count}条新消息来自$joined"
        } else {
            if (joined.isEmpty()) "收到${count}条新消息" else "${joined}发来${count}条新消息"
        }
    }

    /**
     * Turns a closed window into announcements. A single item is emitted as its original
     * request (normal announcement, content rules unchanged). Multiple items are grouped by
     * package (first-appearance order); a package with only one item keeps its original
     * request, a package with 2+ items becomes one merged sender-only sentence.
     */
    fun build(entries: List<MergeItem>, windowStartMs: Long): List<MergedAnnouncement> {
        if (entries.isEmpty()) return emptyList()
        val groups = LinkedHashMap<String, MutableList<MergeItem>>()
        entries.forEach { groups.getOrPut(it.packageName) { mutableListOf() }.add(it) }
        return groups.map { (packageName, items) ->
            if (items.size == 1) {
                val only = items.first()
                MergedAnnouncement(
                    packageName = packageName,
                    request = only.request,
                    cooldownKey = only.cooldownKey,
                    extraCooldownKeys = emptyList(),
                    merged = false,
                    count = 1,
                    viaSpeaker = only.viaSpeaker,
                )
            } else {
                val senders = items.map { it.request.sender }
                val utterance = utteranceFor(packageName, items.size, senders)
                val mergedSender = if (isWechat(packageName)) {
                    appLabel(packageName)
                } else {
                    senders.map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: appLabel(packageName)
                }
                MergedAnnouncement(
                    packageName = packageName,
                    request = SpeechRequest(sender = mergedSender, utterance = utterance),
                    cooldownKey = "$MERGE_COOLDOWN_KEY_PREFIX$packageName|$windowStartMs",
                    extraCooldownKeys = items.map { it.cooldownKey }.distinct(),
                    merged = true,
                    count = items.size,
                    viaSpeaker = items.any { it.viaSpeaker },
                )
            }
        }
    }
}

/**
 * Pure merge window state machine.
 *
 * - First item opens the window and waits [firstWaitMs] (1.2s): if nothing else arrives the
 *   single notification is spoken normally without sitting out the full window.
 * - Once a second item arrives, the window extends to [windowMs] (5s) from the first item so a
 *   burst is collected into one merged sentence.
 * - Reaching [maxItems] (5) flushes immediately.
 * - If a notification arrives after the window already elapsed (tick delayed), the old batch is
 *   flushed and a fresh window opens for the newcomer, so nothing is ever dropped.
 */
class MergeAnnouncementBuffer(
    private val windowMs: Long = MERGE_WINDOW_MS,
    private val firstWaitMs: Long = MERGE_FIRST_WAIT_MS,
    private val maxItems: Int = MAX_MERGE_ITEMS,
) {
    private val entries = mutableListOf<MergeItem>()
    private var windowStartMs = 0L
    private var flushAtMs = 0L

    init {
        require(windowMs > 0L)
        require(firstWaitMs > 0L)
        require(maxItems >= 2)
    }

    val pendingCount: Int
        get() = entries.size

    fun nextFlushAtMs(): Long? = if (entries.isEmpty()) null else flushAtMs

    fun add(item: MergeItem, nowMs: Long): MergeAction {
        if (entries.isNotEmpty() && nowMs >= windowStartMs + windowMs) {
            val flushed = drain()
            entries.add(item)
            windowStartMs = nowMs
            flushAtMs = nowMs + firstWaitMs
            return MergeAction.Flush(flushed)
        }
        if (entries.isEmpty()) {
            entries.add(item)
            windowStartMs = nowMs
            flushAtMs = nowMs + firstWaitMs
            return MergeAction.Wait(flushAtMs)
        }
        entries.add(item)
        if (entries.size >= maxItems) {
            return MergeAction.Flush(drain())
        }
        flushAtMs = windowStartMs + windowMs
        return MergeAction.Wait(flushAtMs)
    }

    /** Returns null when nothing is pending, Wait while still collecting, Flush when due. */
    fun onTick(nowMs: Long): MergeAction? {
        if (entries.isEmpty()) return null
        if (nowMs < flushAtMs) return MergeAction.Wait(flushAtMs)
        return MergeAction.Flush(drain())
    }

    fun clear() {
        entries.clear()
        windowStartMs = 0L
        flushAtMs = 0L
    }

    /** Flushes and returns whatever is pending right now (e.g. merge was switched off mid-window). */
    fun drainNow(): List<MergedAnnouncement> = if (entries.isEmpty()) emptyList() else drain()

    private fun drain(): List<MergedAnnouncement> {
        val snapshot = entries.toList()
        val start = windowStartMs
        entries.clear()
        windowStartMs = 0L
        flushAtMs = 0L
        return MergeAnnouncementPolicy.build(snapshot, start)
    }
}
