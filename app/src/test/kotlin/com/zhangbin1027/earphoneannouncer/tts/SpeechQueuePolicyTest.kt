package com.zhangbin1027.earphoneannouncer.tts

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechQueuePolicyTest {
    private val request = SpeechRequest(sender = "联系人甲", utterance = "联系人甲发来消息")

    @Test
    fun disabled_isNotAdmitted() {
        assertEquals(
            SpeechAdmission.DISABLED,
            SpeechQueuePolicy.admit(request, enabled = false, nowMs = 1_000L, lastSpokenAtMs = null),
        )
    }

    @Test
    fun sameSenderWithinThirtySeconds_isCooldown() {
        assertEquals(
            SpeechAdmission.COOLDOWN,
            SpeechQueuePolicy.admit(request, enabled = true, nowMs = 30_000L, lastSpokenAtMs = 1_000L),
        )
    }

    @Test
    fun sameSenderAtThirtySeconds_isAdmitted() {
        assertEquals(
            SpeechAdmission.ACCEPT,
            SpeechQueuePolicy.admit(request, enabled = true, nowMs = 31_000L, lastSpokenAtMs = 1_000L),
        )
    }

    @Test
    fun blankSenderOrUtterance_isInvalid() {
        assertEquals(
            SpeechAdmission.INVALID,
            SpeechQueuePolicy.admit(
                SpeechRequest(sender = "", utterance = "不能播报"),
                enabled = true,
                nowMs = 1_000L,
                lastSpokenAtMs = null,
            ),
        )
    }

    @Test
    fun queuePreservesFifoOrder() {
        val first = SpeechRequest("甲", "甲")
        val second = SpeechRequest("乙", "乙")
        val queue = SpeechQueueReducer.enqueue(
            SpeechQueueReducer.enqueue(emptyList(), first),
            second,
        )
        assertEquals(listOf(first, second), queue)
    }

    @Test
    fun fullQueueDropsOldestRequest() {
        val first = SpeechRequest("甲", "甲")
        val second = SpeechRequest("乙", "乙")
        val third = SpeechRequest("丙", "丙")
        val queue = SpeechQueueReducer.enqueue(
            SpeechQueueReducer.enqueue(listOf(first, second), third, maxSize = 2),
            SpeechRequest("丁", "丁"),
            maxSize = 2,
        )
        assertEquals(listOf(third, SpeechRequest("丁", "丁")), queue)
    }

    @Test
    fun pendingSpeechExpiresAtTtlBoundary() {
        assertEquals(false, SpeechQueuePolicy.isExpired(1_000L, 15_999L))
        assertEquals(true, SpeechQueuePolicy.isExpired(1_000L, 16_000L))
    }

    @Test
    fun decisionDelayBeyondThresholdBypassesQueue() {
        assertEquals(false, SpeechQueuePolicy.shouldBypassQueue(999L))
        assertEquals(true, SpeechQueuePolicy.shouldBypassQueue(1_000L))
        assertEquals(true, SpeechQueuePolicy.shouldBypassQueue(5_000L))
    }
}
