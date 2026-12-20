package com.zhangbin1027.earphoneannouncer.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenerRebindPolicyTest {
    @Test
    fun shouldRebind_onlyWhenAccessGrantedAndNotConnected() {
        assertTrue(ListenerRebindPolicy.shouldRebind(accessGranted = true, connected = false))
        assertFalse(ListenerRebindPolicy.shouldRebind(accessGranted = true, connected = true))
        assertFalse(ListenerRebindPolicy.shouldRebind(accessGranted = false, connected = false))
        assertFalse(ListenerRebindPolicy.shouldRebind(accessGranted = false, connected = true))
    }

    @Test
    fun retryDelayBacksOffToSixtySeconds() {
        assertEquals(2_000L, ListenerRebindPolicy.retryDelayMs(0))
        assertEquals(4_000L, ListenerRebindPolicy.retryDelayMs(1))
        assertEquals(8_000L, ListenerRebindPolicy.retryDelayMs(2))
        assertEquals(16_000L, ListenerRebindPolicy.retryDelayMs(3))
        assertEquals(32_000L, ListenerRebindPolicy.retryDelayMs(4))
        assertEquals(60_000L, ListenerRebindPolicy.retryDelayMs(5))
        assertEquals(60_000L, ListenerRebindPolicy.retryDelayMs(99))
    }
}
