package com.zhangbin1027.earphoneannouncer.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RetryBackoffTest {
    @Test
    fun delayDoublesAndStopsAtMax() {
        assertEquals(1_000L, RetryBackoff.delayMs(0))
        assertEquals(2_000L, RetryBackoff.delayMs(1))
        assertEquals(4_000L, RetryBackoff.delayMs(2))
        assertEquals(8_000L, RetryBackoff.delayMs(3))
        assertEquals(16_000L, RetryBackoff.delayMs(4))
        assertEquals(30_000L, RetryBackoff.delayMs(5))
        assertEquals(30_000L, RetryBackoff.delayMs(40))
    }

    @Test
    fun negativeAttemptBehavesLikeFirstAttempt() {
        assertEquals(1_000L, RetryBackoff.delayMs(-3))
    }

    @Test
    fun supportsCustomBaseAndMax() {
        assertEquals(2_000L, RetryBackoff.delayMs(0, baseMs = 2_000L, maxMs = 60_000L))
        assertEquals(60_000L, RetryBackoff.delayMs(10, baseMs = 2_000L, maxMs = 60_000L))
    }

    @Test
    fun invalidBoundsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            RetryBackoff.delayMs(0, baseMs = 0L, maxMs = 100L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            RetryBackoff.delayMs(0, baseMs = 100L, maxMs = 50L)
        }
    }
}
