package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.notification.NotificationParser
import com.zhangbin1027.earphoneannouncer.tts.SpeechRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MergeAnnouncementBufferTest {
    private val wechat = NotificationParser.WECHAT_PACKAGE

    private fun item(
        sender: String,
        packageName: String = wechat,
        utterance: String = "$sender 发来微信消息",
        viaSpeaker: Boolean = false,
    ) = MergeItem(
        packageName = packageName,
        request = SpeechRequest(sender, utterance),
        cooldownKey = "cooldown|$packageName|$sender",
        viaSpeaker = viaSpeaker,
    )

    @Test
    fun singleItem_waitsShortGraceThenSpeaksNormally() {
        val buffer = MergeAnnouncementBuffer()
        val first = item("张三")
        assertEquals(MergeAction.Wait(1_000L + MERGE_FIRST_WAIT_MS), buffer.add(first, 1_000L))
        assertEquals(1, buffer.pendingCount)

        assertEquals(MergeAction.Wait(1_000L + MERGE_FIRST_WAIT_MS), buffer.onTick(1_000L + MERGE_FIRST_WAIT_MS - 1))
        val action = buffer.onTick(1_000L + MERGE_FIRST_WAIT_MS) as MergeAction.Flush
        val only = action.announcements.single()
        assertFalse(only.merged)
        assertEquals(1, only.count)
        assertEquals(first.request, only.request)
        assertEquals(first.cooldownKey, only.cooldownKey)
        assertTrue(only.extraCooldownKeys.isEmpty())
        assertEquals(0, buffer.pendingCount)
        assertNull(buffer.onTick(99_999L))
    }

    @Test
    fun twoItemsWithinGrace_extendToFullWindowAndMergeIntoOneSentence() {
        val buffer = MergeAnnouncementBuffer()
        assertEquals(MergeAction.Wait(1_000L + MERGE_FIRST_WAIT_MS), buffer.add(item("张三"), 1_000L))
        assertEquals(MergeAction.Wait(1_000L + MERGE_WINDOW_MS), buffer.add(item("李四"), 1_800L))

        // Still waiting at 4.9s; flushes when the 5s window closes.
        assertEquals(MergeAction.Wait(1_000L + MERGE_WINDOW_MS), buffer.onTick(5_999L))
        val action = buffer.onTick(1_000L + MERGE_WINDOW_MS) as MergeAction.Flush
        val merged = action.announcements.single()
        assertTrue(merged.merged)
        assertEquals(2, merged.count)
        assertEquals("微信2条新消息来自张三、李四", merged.request.utterance)
        assertEquals("微信", merged.request.sender)
        assertEquals(listOf("cooldown|$wechat|张三", "cooldown|$wechat|李四"), merged.extraCooldownKeys)
        assertTrue(merged.cooldownKey.startsWith(MERGE_COOLDOWN_KEY_PREFIX))
    }

    @Test
    fun burstFromSameSender_countsEveryMessageButListsNameOnce() {
        val buffer = MergeAnnouncementBuffer()
        buffer.add(item("张三"), 0L)
        buffer.add(item("张三"), 300L)
        buffer.add(item("李四"), 600L)
        val action = buffer.onTick(MERGE_WINDOW_MS) as MergeAction.Flush
        val merged = action.announcements.single()
        assertEquals(3, merged.count)
        assertEquals("微信3条新消息来自张三、李四", merged.request.utterance)
        assertEquals(2, merged.extraCooldownKeys.size)
    }

    @Test
    fun reachingMaxItems_flushesImmediately() {
        val buffer = MergeAnnouncementBuffer()
        buffer.add(item("甲"), 0L)
        buffer.add(item("乙"), 100L)
        buffer.add(item("丙"), 200L)
        buffer.add(item("丁"), 300L)
        val action = buffer.add(item("戊"), 400L) as MergeAction.Flush
        val merged = action.announcements.single()
        assertEquals(MAX_MERGE_ITEMS, merged.count)
        assertEquals("微信5条新消息来自甲、乙、丙、丁、戊", merged.request.utterance)
        assertEquals(0, buffer.pendingCount)
    }

    @Test
    fun secondItemAfterSingleFlushed_startsNewWindowInsteadOfMerging() {
        val buffer = MergeAnnouncementBuffer()
        buffer.add(item("张三"), 0L)
        val first = buffer.onTick(MERGE_FIRST_WAIT_MS) as MergeAction.Flush
        assertFalse(first.announcements.single().merged)

        val next = buffer.add(item("李四"), 1_500L)
        assertEquals(MergeAction.Wait(1_500L + MERGE_FIRST_WAIT_MS), next)
        val second = buffer.onTick(1_500L + MERGE_FIRST_WAIT_MS) as MergeAction.Flush
        assertEquals("李四 发来微信消息", second.announcements.single().request.utterance)
        assertFalse(second.announcements.single().merged)
    }

    @Test
    fun itemArrivingAfterElapsedWindow_flushesOldBatchAndOpensNewWindow() {
        val buffer = MergeAnnouncementBuffer()
        buffer.add(item("张三"), 0L)
        buffer.add(item("李四"), 800L)
        // Tick was delayed; 王五 arrives after the 5s window has already elapsed.
        val action = buffer.add(item("王五"), 5_100L) as MergeAction.Flush
        val old = action.announcements.single()
        assertEquals("微信2条新消息来自张三、李四", old.request.utterance)
        assertEquals("newcomer opens a fresh window", 1, buffer.pendingCount)
        assertEquals(MergeAction.Wait(5_100L + MERGE_FIRST_WAIT_MS), buffer.nextFlushAtMs()?.let { MergeAction.Wait(it) })

        val fresh = buffer.onTick(5_100L + MERGE_FIRST_WAIT_MS) as MergeAction.Flush
        assertEquals("王五 发来微信消息", fresh.announcements.single().request.utterance)
    }

    @Test
    fun differentPackages_splitIntoPerPackageAnnouncements() {
        val buffer = MergeAnnouncementBuffer()
        buffer.add(item("张三"), 0L)
        buffer.add(item("王五", packageName = "com.example.mail", utterance = "王五 发来消息"), 300L)
        buffer.add(item("李四"), 600L)
        val action = buffer.onTick(MERGE_WINDOW_MS) as MergeAction.Flush
        assertEquals(2, action.announcements.size)
        val wechatAnnouncement = action.announcements[0]
        assertEquals(wechat, wechatAnnouncement.packageName)
        assertTrue(wechatAnnouncement.merged)
        assertEquals("微信2条新消息来自张三、李四", wechatAnnouncement.request.utterance)
        val mailAnnouncement = action.announcements[1]
        assertEquals("com.example.mail", mailAnnouncement.packageName)
        assertFalse("single item in its package keeps the original request", mailAnnouncement.merged)
        assertEquals("王五 发来消息", mailAnnouncement.request.utterance)
    }

    @Test
    fun mergedUtterance_neverContainsMessageContentEvenIfOriginalDid() {
        val buffer = MergeAnnouncementBuffer()
        buffer.add(item("张三", utterance = "张三 发来微信消息，这是秘密内容"), 0L)
        buffer.add(item("李四", utterance = "李四 发来微信消息，另一段正文"), 400L)
        val action = buffer.onTick(MERGE_WINDOW_MS) as MergeAction.Flush
        val merged = action.announcements.single()
        assertEquals("微信2条新消息来自张三、李四", merged.request.utterance)
        assertFalse(merged.request.utterance.contains("秘密"))
        assertFalse(merged.request.utterance.contains("正文"))
    }

    @Test
    fun genericPackage_mergedUtteranceUsesSenderNames() {
        val buffer = MergeAnnouncementBuffer()
        buffer.add(item("王五", packageName = "com.example.mail", utterance = "王五 发来消息"), 0L)
        buffer.add(item("赵六", packageName = "com.example.mail", utterance = "赵六 发来消息"), 200L)
        val action = buffer.onTick(MERGE_WINDOW_MS) as MergeAction.Flush
        val merged = action.announcements.single()
        assertEquals("王五、赵六发来2条新消息", merged.request.utterance)
        assertEquals("王五", merged.request.sender)
    }

    @Test
    fun speakerFlagIsCarriedOnMergedAnnouncement() {
        val buffer = MergeAnnouncementBuffer()
        buffer.add(item("张三", viaSpeaker = false), 0L)
        buffer.add(item("李四", viaSpeaker = true), 300L)
        val action = buffer.onTick(MERGE_WINDOW_MS) as MergeAction.Flush
        assertTrue(action.announcements.single().viaSpeaker)
    }

    @Test
    fun separateWindows_produceDistinctMergedCooldownKeys() {
        val buffer = MergeAnnouncementBuffer()
        buffer.add(item("张三"), 0L)
        buffer.add(item("李四"), 300L)
        val first = (buffer.onTick(MERGE_WINDOW_MS) as MergeAction.Flush).announcements.single()

        buffer.add(item("张三"), 10_000L)
        buffer.add(item("李四"), 10_300L)
        val second = (buffer.onTick(10_000L + MERGE_WINDOW_MS) as MergeAction.Flush).announcements.single()
        assertNotEquals(first.cooldownKey, second.cooldownKey)
    }

    @Test
    fun clear_dropsPendingItems() {
        val buffer = MergeAnnouncementBuffer()
        buffer.add(item("张三"), 0L)
        buffer.clear()
        assertEquals(0, buffer.pendingCount)
        assertNull(buffer.onTick(99_999L))
        assertNull(buffer.nextFlushAtMs())
    }

    @Test
    fun drainNow_emitsPendingBatchImmediately() {
        val buffer = MergeAnnouncementBuffer()
        buffer.add(item("张三"), 0L)
        buffer.add(item("李四"), 200L)
        val drained = buffer.drainNow()
        assertEquals("微信2条新消息来自张三、李四", drained.single().request.utterance)
        assertEquals(0, buffer.pendingCount)
        assertTrue(buffer.drainNow().isEmpty())
    }
}
