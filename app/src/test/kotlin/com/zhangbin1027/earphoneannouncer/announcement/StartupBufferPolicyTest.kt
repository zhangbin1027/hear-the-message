package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupBufferPolicyTest {
    private fun notification(sender: String) = ParsedNotification(
        packageName = "com.tencent.mm",
        sender = sender,
        groupName = null,
        content = "hi",
        isGroup = false,
        isSummary = false,
    )

    private fun arrival(sender: String, arrivedAtMs: Long) =
        BufferedNotification(notification(sender), arrivedAtMs)

    @Test
    fun notReady_enqueuesInOrderAndDrainsInOrderOnceReady() {
        var result = StartupBufferPolicy.enqueue(
            current = emptyList(),
            arrival = arrival("甲", 1_000L),
            ready = false,
            nowMs = 1_000L,
        )
        assertEquals(StartupBufferOutcome.BUFFERED, result.outcome)
        result = StartupBufferPolicy.enqueue(
            current = result.entries,
            arrival = arrival("乙", 1_100L),
            ready = false,
            nowMs = 1_100L,
        )
        assertEquals(listOf("甲", "乙"), result.entries.map { it.notification.sender })

        // Not ready yet: drain returns nothing and must not drop entries.
        val notReady = StartupBufferPolicy.drain(result.entries, ready = false, nowMs = 2_000L)
        assertTrue(notReady.toDeliver.isEmpty())

        val drained = StartupBufferPolicy.drain(result.entries, ready = true, nowMs = 2_000L)
        assertEquals(listOf("甲", "乙"), drained.toDeliver.map { it.notification.sender })
        assertEquals(0, drained.expiredCount)
    }

    @Test
    fun ready_deliversImmediatelyWithoutBuffering() {
        val result = StartupBufferPolicy.enqueue(
            current = emptyList(),
            arrival = arrival("甲", 1_000L),
            ready = true,
            nowMs = 1_000L,
        )
        assertEquals(StartupBufferOutcome.DELIVER_NOW, result.outcome)
        assertTrue(result.entries.isEmpty())
    }

    @Test
    fun expiredEntry_isNotReplayedOnDrain() {
        val entries = listOf(
            arrival("旧", arrivedAtMs = 1_000L),
            arrival("新", arrivedAtMs = 55_000L),
        )
        val drained = StartupBufferPolicy.drain(entries, ready = true, nowMs = 61_000L)
        assertEquals(listOf("新"), drained.toDeliver.map { it.notification.sender })
        assertEquals(1, drained.expiredCount)
    }

    @Test
    fun arrivalAlreadyExpired_isDroppedNotBuffered() {
        val result = StartupBufferPolicy.enqueue(
            current = emptyList(),
            arrival = arrival("迟到", arrivedAtMs = 1_000L),
            ready = false,
            nowMs = 61_000L,
        )
        assertEquals(StartupBufferOutcome.DROPPED_EXPIRED, result.outcome)
        assertTrue(result.entries.isEmpty())
        assertEquals(1, result.expiredDropped)
    }

    @Test
    fun ttlBoundary_isExpiredAtSixtySeconds() {
        assertEquals(false, StartupBufferPolicy.isExpired(1_000L, 60_999L))
        assertTrue(StartupBufferPolicy.isExpired(1_000L, 61_000L))
    }

    @Test
    fun capDropsOldestEntriesToBoundBuffer() {
        var entries = emptyList<BufferedNotification>()
        for (index in 0 until 4) {
            val result = StartupBufferPolicy.enqueue(
                current = entries,
                arrival = arrival("发送人$index", 1_000L + index),
                ready = false,
                nowMs = 1_000L + index,
                maxSize = 3,
            )
            entries = result.entries
        }
        assertEquals(listOf("发送人1", "发送人2", "发送人3"), entries.map { it.notification.sender })
    }

    @Test
    fun capOutcomeReportsDroppedCount() {
        val current = listOf(arrival("甲", 1_000L), arrival("乙", 1_100L))
        val result = StartupBufferPolicy.enqueue(
            current = current,
            arrival = arrival("丙", 1_200L),
            ready = false,
            nowMs = 1_200L,
            maxSize = 2,
        )
        assertEquals(StartupBufferOutcome.DROPPED_CAP, result.outcome)
        assertEquals(1, result.capDropped)
        assertEquals(listOf("乙", "丙"), result.entries.map { it.notification.sender })
    }

    @Test
    fun holderDrainClearsAtomicallySoNoDuplicateDelivery() {
        val holder = NotificationStartupBuffer(maxSize = 4, ttlMs = 60_000L)
        holder.enqueue(notification("甲"), arrivedAtMs = 1_000L, ready = false, nowMs = 1_000L)
        holder.enqueue(notification("乙"), arrivedAtMs = 1_100L, ready = false, nowMs = 1_100L)
        assertEquals(2, holder.size())

        val first = holder.drain(ready = true, nowMs = 2_000L)
        assertEquals(listOf("甲", "乙"), first.toDeliver.map { it.notification.sender })
        assertEquals(0, holder.size())

        val second = holder.drain(ready = true, nowMs = 2_100L)
        assertTrue(second.toDeliver.isEmpty())
    }
}
