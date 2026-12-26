package com.zhangbin1027.earphoneannouncer.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfCheckRebindPolicyTest {
    private val interval = SelfCheckPolicy.DENSE_INTERVAL_MS

    @Test
    fun noAccessOrConnected_neverRebinds() {
        assertEquals(
            RebindCheckAction.NO_ACTION,
            SelfCheckRebindPolicy.decide(
                accessGranted = false,
                listenerConnected = false,
                nowMs = 10_000L,
                lastRequestAtMs = null,
            ),
        )
        assertEquals(
            RebindCheckAction.NO_ACTION,
            SelfCheckRebindPolicy.decide(
                accessGranted = true,
                listenerConnected = true,
                nowMs = 10_000L,
                lastRequestAtMs = null,
            ),
        )
        // Even with an old request on record, a connected listener means nothing to do.
        assertEquals(
            RebindCheckAction.NO_ACTION,
            SelfCheckRebindPolicy.decide(
                accessGranted = true,
                listenerConnected = true,
                nowMs = 100_000L,
                lastRequestAtMs = 10_000L,
            ),
        )
    }

    @Test
    fun disconnectedWithAccess_requestsRebindImmediatelyOnFirstCheck() {
        assertEquals(
            RebindCheckAction.REQUEST_REBIND,
            SelfCheckRebindPolicy.decide(
                accessGranted = true,
                listenerConnected = false,
                nowMs = 5_000L,
                lastRequestAtMs = null,
            ),
        )
    }

    @Test
    fun afterRequest_waitsOneRetryIntervalThenRequestsAgain() {
        val requestedAt = 5_000L
        assertEquals(
            RebindCheckAction.WAIT_FOR_RETRY,
            SelfCheckRebindPolicy.decide(true, false, requestedAt + 1L, requestedAt, interval),
        )
        assertEquals(
            RebindCheckAction.WAIT_FOR_RETRY,
            SelfCheckRebindPolicy.decide(true, false, requestedAt + interval - 1L, requestedAt, interval),
        )
        assertEquals(
            RebindCheckAction.REQUEST_REBIND,
            SelfCheckRebindPolicy.decide(true, false, requestedAt + interval, requestedAt, interval),
        )
    }

    @Test
    fun previousRequest_isIneffectiveOnlyAfterFullIntervalWhileStillDisconnected() {
        val requestedAt = 5_000L
        assertFalse(SelfCheckRebindPolicy.isPreviousRequestIneffective(null, false, 99_000L, interval))
        assertFalse(SelfCheckRebindPolicy.isPreviousRequestIneffective(requestedAt, true, 99_000L, interval))
        assertFalse(SelfCheckRebindPolicy.isPreviousRequestIneffective(requestedAt, false, requestedAt + interval - 1L, interval))
        assertTrue(SelfCheckRebindPolicy.isPreviousRequestIneffective(requestedAt, false, requestedAt + interval, interval))
        assertTrue(SelfCheckRebindPolicy.isPreviousRequestIneffective(requestedAt, false, requestedAt + interval * 3, interval))
    }

    @Test
    fun clockGoingBackwards_isTreatedAsNoElapsedTime() {
        assertEquals(
            RebindCheckAction.WAIT_FOR_RETRY,
            SelfCheckRebindPolicy.decide(true, false, nowMs = 4_000L, lastRequestAtMs = 5_000L, retryIntervalMs = interval),
        )
        assertFalse(SelfCheckRebindPolicy.isPreviousRequestIneffective(5_000L, false, 4_000L, interval))
    }

    @Test
    fun listenerRecovery_clearsPendingFailureAndStopsRebinding() {
        val requestedAt = 5_000L
        val recoveredAt = requestedAt + interval + 500L
        // Recovered: no request, and the old request is no longer "ineffective".
        assertEquals(
            RebindCheckAction.NO_ACTION,
            SelfCheckRebindPolicy.decide(true, true, recoveredAt, requestedAt, interval),
        )
        assertFalse(SelfCheckRebindPolicy.isPreviousRequestIneffective(requestedAt, true, recoveredAt, interval))
        // If it drops again later, a fresh request is issued after the interval from the old one.
        assertEquals(
            RebindCheckAction.REQUEST_REBIND,
            SelfCheckRebindPolicy.decide(true, false, recoveredAt + interval, requestedAt, interval),
        )
    }

    @Test
    fun pairsWithSelfCheckPolicy_disconnectedKeepsDenseHeartbeatSoRebindIsRetriedQuickly() {
        val disconnected = SelfCheckState(listenerConnected = false, ttsReady = true)
        assertEquals(SelfCheckMode.DENSE, SelfCheckPolicy.mode(disconnected))
        assertEquals(interval, SelfCheckPolicy.intervalMs(disconnected))
        assertEquals(interval, SelfCheckPolicy.DENSE_INTERVAL_MS)

        val healthy = SelfCheckState(listenerConnected = true, ttsReady = true)
        assertEquals(SelfCheckMode.NORMAL, SelfCheckPolicy.mode(healthy))
        assertTrue(SelfCheckPolicy.intervalMs(healthy) > interval)

        // Simulate the self-check loop over several dense ticks while the system ignores rebinds:
        // request on the first tick, report failure once an interval elapsed, then request again.
        var lastRequestAt: Long? = null
        val failures = mutableListOf<Long>()
        val requests = mutableListOf<Long>()
        var now = 0L
        repeat(3) {
            if (SelfCheckRebindPolicy.isPreviousRequestIneffective(lastRequestAt, false, now, interval)) {
                failures += now - lastRequestAt!!
            }
            when (SelfCheckRebindPolicy.decide(true, false, now, lastRequestAt, interval)) {
                RebindCheckAction.REQUEST_REBIND -> {
                    lastRequestAt = now
                    requests += now
                }
                RebindCheckAction.WAIT_FOR_RETRY -> Unit
                RebindCheckAction.NO_ACTION -> error("listener is still disconnected")
            }
            now += SelfCheckPolicy.intervalMs(disconnected)
        }
        assertEquals(listOf(0L, interval, interval * 2), requests)
        assertEquals(listOf(interval, interval), failures)
    }
}
