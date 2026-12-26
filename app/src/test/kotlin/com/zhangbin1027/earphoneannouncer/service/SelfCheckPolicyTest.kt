package com.zhangbin1027.earphoneannouncer.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfCheckPolicyTest {
    @Test
    fun healthyState_usesSixtySecondNormalHeartbeat() {
        val state = SelfCheckState(listenerConnected = true, ttsReady = true, recentRecovery = false)
        assertEquals(SelfCheckMode.NORMAL, SelfCheckPolicy.mode(state))
        assertEquals(60_000L, SelfCheckPolicy.intervalMs(state))
        assertEquals(95_000L, SelfCheckPolicy.gapThresholdMs(60_000L))
    }

    @Test
    fun listenerDisconnected_usesDenseTenSecondHeartbeat_evenIfTtsReady() {
        val state = SelfCheckState(listenerConnected = false, ttsReady = true)
        assertFalse(SelfCheckPolicy.isHealthy(state))
        assertEquals(SelfCheckMode.DENSE, SelfCheckPolicy.mode(state))
        assertEquals(10_000L, SelfCheckPolicy.intervalMs(state))
        assertEquals(20_000L, SelfCheckPolicy.gapThresholdMs(10_000L))
    }

    @Test
    fun ttsNotReady_usesDenseHeartbeat() {
        val state = SelfCheckState(listenerConnected = true, ttsReady = false)
        assertEquals(SelfCheckMode.DENSE, SelfCheckPolicy.mode(state))
        assertEquals(10_000L, SelfCheckPolicy.intervalMs(state))
    }

    @Test
    fun justRecovered_staysDenseDuringRecoveryWindowThenReturnsToNormal() {
        var recoveryUntil = SelfCheckPolicy.nextRecoveryUntilMs(
            previousRecoveryUntilMs = 0L,
            wasHealthy = false,
            isHealthyNow = true,
            nowMs = 10_000L,
        )
        assertEquals(10_000L + SelfCheckPolicy.RECOVERY_DENSE_WINDOW_MS, recoveryUntil)
        assertEquals(
            SelfCheckMode.DENSE,
            SelfCheckPolicy.mode(
                SelfCheckState(listenerConnected = true, ttsReady = true, recentRecovery = 20_000L < recoveryUntil),
            ),
        )

        // Recovery window elapsed -> back to normal 60s heartbeat.
        val afterWindow = recoveryUntil + 1L
        assertEquals(false, afterWindow < recoveryUntil)
        assertEquals(
            SelfCheckMode.NORMAL,
            SelfCheckPolicy.mode(
                SelfCheckState(listenerConnected = true, ttsReady = true, recentRecovery = afterWindow < recoveryUntil),
            ),
        )
        // Re-anomaly clears the recovery deadline.
        recoveryUntil = SelfCheckPolicy.nextRecoveryUntilMs(recoveryUntil, true, false, afterWindow)
        assertEquals(0L, recoveryUntil)
    }

    @Test
    fun gapSuspicious_thresholdScalesWithInterval() {
        assertFalse(SelfCheckPolicy.isGapSuspicious(gapMs = 94_000L, intervalMs = 60_000L))
        assertTrue(SelfCheckPolicy.isGapSuspicious(gapMs = 95_000L, intervalMs = 60_000L))
        assertTrue(SelfCheckPolicy.isGapSuspicious(gapMs = 20_000L, intervalMs = 10_000L))
    }
}
