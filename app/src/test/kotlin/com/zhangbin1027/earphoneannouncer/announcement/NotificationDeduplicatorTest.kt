package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.audio.AudioRoute
import com.zhangbin1027.earphoneannouncer.audio.AudioRouteKind
import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.notification.NotificationParser
import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationDeduplicatorTest {
    private val headsetRoute = AudioRoute(AudioRouteKind.HEADSET, EarphoneConnection.BLUETOOTH)

    private fun notification(
        sender: String? = "张三",
        groupName: String? = null,
        key: String? = "key-1",
        postTimeMs: Long = 10_000L,
        title: String? = "微信",
        isSummary: Boolean = false,
    ) = ParsedNotification(
        packageName = NotificationParser.WECHAT_PACKAGE,
        sender = sender,
        groupName = groupName,
        content = "你好",
        isGroup = groupName != null,
        isSummary = isSummary,
        notificationKey = key,
        postTimeMs = postTimeMs,
        title = title,
    )

    @Test
    fun sameSenderDuplicateWithinWindow_isSuppressed() {
        val dedup = NotificationDeduplicator()
        val first = dedup.check(notification(), nowMs = 10_000L)
        assertTrue(first.shouldAnnounce)
        assertEquals(DedupReason.UNIQUE, first.reason)

        val repost = dedup.check(notification(), nowMs = 11_000L)
        assertFalse(repost.shouldAnnounce)
        assertEquals(DedupReason.DUPLICATE, repost.reason)
    }

    @Test
    fun sameAppDifferentSenders_areBothAnnounced() {
        val dedup = NotificationDeduplicator()
        val first = dedup.check(notification(sender = "张三", key = "key-1"), nowMs = 10_000L)
        val second = dedup.check(notification(sender = "李四", key = "key-2"), nowMs = 10_000L)
        assertTrue(first.shouldAnnounce)
        assertTrue(second.shouldAnnounce)
        assertNotEquals(
            NotificationDedupPolicy.cooldownKey(notification(sender = "张三")),
            NotificationDedupPolicy.cooldownKey(notification(sender = "李四")),
        )
    }

    @Test
    fun updatedNotification_newPostTime_isNotDedupedButStillHonorsCooldownThenExpires() {
        val dedup = NotificationDeduplicator()
        val original = notification(key = "key-1", postTimeMs = 10_000L)
        assertTrue(dedup.check(original, nowMs = 10_000L).shouldAnnounce)

        val updated = notification(key = "key-1", postTimeMs = 14_000L)
        // New postTime window → new dedup key → dedup allows it through.
        assertNotEquals(
            NotificationDedupPolicy.dedupKey(original),
            NotificationDedupPolicy.dedupKey(updated),
        )
        assertTrue(dedup.check(updated, nowMs = 15_000L).shouldAnnounce)

        val cooldownKey = NotificationDedupPolicy.cooldownKey(original)
        assertEquals(cooldownKey, NotificationDedupPolicy.cooldownKey(updated))
        val firstSpokenAt = 10_000L
        // Within 30s cooldown: skipped by cooldown (same app + conversation + sender).
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.COOLDOWN),
            decide(updated, nowMs = 15_000L, lastSpokenAtMs = firstSpokenAt),
        )
        // Cooldown expired: announced.
        assertEquals(
            AnnouncementDecision.Speak(
                com.zhangbin1027.earphoneannouncer.tts.SpeechRequest("张三", "张三 发来微信消息"),
            ),
            decide(updated, nowMs = 41_000L, lastSpokenAtMs = firstSpokenAt),
        )
    }

    @Test
    fun differentGroupsWithSameSenderName_haveIndependentCooldownKeys() {
        val groupA = notification(sender = "张三", groupName = "家人群", key = "key-a", postTimeMs = 10_000L)
        val groupB = notification(sender = "张三", groupName = "工作群", key = "key-b", postTimeMs = 10_000L)
        assertNotEquals(
            NotificationDedupPolicy.cooldownKey(groupA),
            NotificationDedupPolicy.cooldownKey(groupB),
        )
        // Same group same sender → same cooldown key (cooldown applies inside that group only).
        assertEquals(
            NotificationDedupPolicy.cooldownKey(groupA),
            NotificationDedupPolicy.cooldownKey(groupA.copy(content = "另一条")),
        )
        // Speaking in group A must not cool down the same sender name in group B.
        val spoken = mutableMapOf<String, Long>()
        spoken[NotificationDedupPolicy.cooldownKey(groupA)] = 10_000L
        assertEquals(
            AnnouncementDecision.Speak(
                com.zhangbin1027.earphoneannouncer.tts.SpeechRequest("张三", "张三 发来微信消息"),
            ),
            decide(
                groupB,
                nowMs = 15_000L,
                lastSpokenAtMs = spoken[NotificationDedupPolicy.cooldownKey(groupB)],
            ),
        )
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.COOLDOWN),
            decide(
                groupA,
                nowMs = 15_000L,
                lastSpokenAtMs = spoken[NotificationDedupPolicy.cooldownKey(groupA)],
            ),
        )
    }

    @Test
    fun summaryNeverAnnounces_andChildAfterSummaryAnnouncesOnce() {
        val dedup = NotificationDeduplicator()
        val summary = notification(isSummary = true, key = "summary", postTimeMs = 10_000L)
        val summaryResult = dedup.check(summary, nowMs = 10_000L)
        assertFalse(summaryResult.shouldAnnounce)
        assertEquals(DedupReason.SUMMARY, summaryResult.reason)

        val child = notification(key = "child-1", postTimeMs = 10_000L)
        assertTrue(dedup.check(child, nowMs = 10_000L).shouldAnnounce)
        assertFalse("same child repost must not announce twice", dedup.check(child, nowMs = 10_500L).shouldAnnounce)
    }

    @Test
    fun postTimeWindow_bucketsByWindowMs() {
        val a = notification(postTimeMs = 10_000L)
        val b = notification(postTimeMs = 11_999L)
        val c = notification(postTimeMs = 12_000L)
        assertEquals(NotificationDedupPolicy.dedupKey(a), NotificationDedupPolicy.dedupKey(b))
        assertNotEquals(NotificationDedupPolicy.dedupKey(a), NotificationDedupPolicy.dedupKey(c))
    }

    @Test
    fun dedupTtlExpiry_allowsSameKeyAgain() {
        val dedup = NotificationDeduplicator(ttlMs = 60_000L)
        assertTrue(dedup.check(notification(), nowMs = 10_000L).shouldAnnounce)
        assertFalse(dedup.check(notification(), nowMs = 69_999L).shouldAnnounce)
        assertTrue(dedup.check(notification(), nowMs = 70_000L).shouldAnnounce)
    }

    @Test
    fun titleIsUsedAsHashFallbackWhenSenderAndGroupAreAbsent() {
        val a = notification(sender = null, groupName = null, key = "k", title = "标题A")
        val b = notification(sender = null, groupName = null, key = "k", title = "标题B")
        assertNotEquals(
            NotificationDedupPolicy.dedupKey(a),
            NotificationDedupPolicy.dedupKey(b),
        )
    }

    private fun decide(
        notification: ParsedNotification,
        nowMs: Long,
        lastSpokenAtMs: Long?,
    ): AnnouncementDecision {
        return AnnouncementDecisionPolicy.decide(
            notification = notification,
            earphoneConnection = EarphoneConnection.BLUETOOTH,
            enabled = true,
            nowMinute = 12 * 60,
            quietHours = QuietHours(),
            nowMs = nowMs,
            lastSpokenAtMs = lastSpokenAtMs,
            mode = AppAnnouncementMode.SOURCE_ONLY,
            allowSpeakerWhenNoEarphone = false,
            audioRoute = headsetRoute,
        )
    }
}
