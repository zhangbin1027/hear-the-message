package com.zhangbin1027.earphoneannouncer.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TtsLifecyclePolicyTest {
    private fun step(vararg events: TtsEvent): TtsLifecycleState =
        events.fold(TtsLifecycleState()) { state, event -> TtsLifecyclePolicy.reduce(state, event) }

    @Test
    fun initialState_isOpenIdleAndNotInitialized() {
        val state = TtsLifecycleState()
        assertFalse(state.closed)
        assertFalse(state.initialized)
        assertFalse(state.initPending)
        assertFalse(state.retryScheduled)
        assertEquals(0, state.initAttempts)
        assertNull(state.activeUtteranceId)
        assertFalse(TtsLifecyclePolicy.canStartUtterance(state))
        assertFalse(TtsLifecyclePolicy.shouldFireWatchdog(state))
    }

    @Test
    fun initRequested_thenSucceeded_setsInitializedAndClearsPending() {
        val requested = step(TtsEvent.InitRequested)
        assertTrue(requested.initPending)
        assertFalse(requested.initialized)
        assertEquals(1, requested.initAttempts)
        assertTrue(TtsLifecyclePolicy.canAcceptInitCallback(requested))

        val ready = TtsLifecyclePolicy.reduce(requested, TtsEvent.InitSucceeded)
        assertFalse(ready.initPending)
        assertTrue(ready.initialized)
        assertTrue(TtsLifecyclePolicy.canStartUtterance(ready))
        assertFalse(TtsLifecyclePolicy.canAcceptInitCallback(ready))
    }

    @Test
    fun initFailure_clearsPendingAndAllowsRetrySchedule() {
        val failed = step(TtsEvent.InitRequested, TtsEvent.InitFailed)
        assertFalse(failed.initialized)
        assertFalse(failed.initPending)
        assertTrue(TtsLifecyclePolicy.shouldScheduleInitRetry(failed))
        val scheduled = TtsLifecyclePolicy.reduce(failed, TtsEvent.RetryScheduled)
        assertTrue(scheduled.retryScheduled)
        assertFalse("only one retry may be scheduled at a time", TtsLifecyclePolicy.shouldScheduleInitRetry(scheduled))
    }

    @Test
    fun retryFired_thenNewInitAttemptIncrementsAttempts() {
        val afterRetry = step(
            TtsEvent.InitRequested,
            TtsEvent.InitFailed,
            TtsEvent.RetryScheduled,
            TtsEvent.RetryFired,
        )
        assertFalse(afterRetry.retryScheduled)
        assertFalse(afterRetry.initialized)
        assertTrue(TtsLifecyclePolicy.shouldScheduleInitRetry(afterRetry))

        val second = TtsLifecyclePolicy.reduce(afterRetry, TtsEvent.InitRequested)
        assertEquals(2, second.initAttempts)
        assertTrue(second.initPending)
        assertFalse(second.retryScheduled)
        assertFalse("pending init must not schedule another retry", TtsLifecyclePolicy.shouldScheduleInitRetry(second))
    }

    @Test
    fun initSucceededWithoutPendingInit_isIgnored() {
        val stale = step(TtsEvent.InitRequested, TtsEvent.InitFailed, TtsEvent.InitSucceeded)
        assertFalse("a late success after failure/timeout must not mark the engine ready", stale.initialized)
        assertEquals(1, stale.initAttempts)
    }

    @Test
    fun selfCheckRebuild_onlyWhenMissingOrWedgedAndNoRetryPending() {
        val idle = TtsLifecycleState()
        assertTrue("missing engine always rebuilds", TtsLifecyclePolicy.shouldRebuildOnSelfCheck(idle, missingEngine = true))
        assertTrue("not initialized and no init pending = wedged", TtsLifecyclePolicy.shouldRebuildOnSelfCheck(idle, missingEngine = false))

        val pending = step(TtsEvent.InitRequested)
        assertFalse("init in flight is not wedged", TtsLifecyclePolicy.shouldRebuildOnSelfCheck(pending, missingEngine = false))
        assertTrue("missing engine rebuilds even if init pending", TtsLifecyclePolicy.shouldRebuildOnSelfCheck(pending, missingEngine = true))

        val retryScheduled = step(TtsEvent.InitRequested, TtsEvent.InitFailed, TtsEvent.RetryScheduled)
        assertFalse(TtsLifecyclePolicy.shouldRebuildOnSelfCheck(retryScheduled, missingEngine = false))
        assertFalse(TtsLifecyclePolicy.shouldRebuildOnSelfCheck(retryScheduled, missingEngine = true))

        val ready = step(TtsEvent.InitRequested, TtsEvent.InitSucceeded)
        assertFalse(TtsLifecyclePolicy.shouldRebuildOnSelfCheck(ready, missingEngine = false))
        assertTrue("engine object gone even though initialized", TtsLifecyclePolicy.shouldRebuildOnSelfCheck(ready, missingEngine = true))
    }

    @Test
    fun watchdog_firesOnlyForActiveUtteranceWhileOpen() {
        val ready = step(TtsEvent.InitRequested, TtsEvent.InitSucceeded)
        assertFalse(TtsLifecyclePolicy.shouldFireWatchdog(ready))

        val speaking = TtsLifecyclePolicy.reduce(ready, TtsEvent.SpeakStarted("u1"))
        assertEquals("u1", speaking.activeUtteranceId)
        assertTrue(TtsLifecyclePolicy.shouldFireWatchdog(speaking))
        assertFalse(TtsLifecyclePolicy.canStartUtterance(speaking))

        val timedOut = TtsLifecyclePolicy.reduce(speaking, TtsEvent.WatchdogTimeout)
        assertNull(timedOut.activeUtteranceId)
        assertTrue("engine stays initialized after a watchdog timeout", timedOut.initialized)
        assertFalse("watchdog must not fire twice for the same utterance", TtsLifecyclePolicy.shouldFireWatchdog(timedOut))
        assertTrue(TtsLifecyclePolicy.canStartUtterance(timedOut))
    }

    @Test
    fun staleUtteranceEnd_isIgnoredOnlyMatchingIdClears() {
        val ready = step(TtsEvent.InitRequested, TtsEvent.InitSucceeded, TtsEvent.SpeakStarted("u1"))
        val stale = TtsLifecyclePolicy.reduce(ready, TtsEvent.UtteranceEnded("old"))
        assertEquals("u1", stale.activeUtteranceId)
        val finished = TtsLifecyclePolicy.reduce(ready, TtsEvent.UtteranceEnded("u1"))
        assertNull(finished.activeUtteranceId)
        assertTrue(finished.initialized)
    }

    @Test
    fun stopClearsActiveUtteranceButKeepsInitialized() {
        val stopped = step(
            TtsEvent.InitRequested,
            TtsEvent.InitSucceeded,
            TtsEvent.SpeakStarted("u1"),
            TtsEvent.Stopped,
        )
        assertNull(stopped.activeUtteranceId)
        assertTrue(stopped.initialized)
        assertTrue(TtsLifecyclePolicy.canStartUtterance(stopped))
    }

    @Test
    fun engineRelease_midUtterance_clearsActiveAndInitializedThenRebuildsCleanly() {
        val released = step(
            TtsEvent.InitRequested,
            TtsEvent.InitSucceeded,
            TtsEvent.SpeakStarted("u1"),
            TtsEvent.EngineReleased,
        )
        assertNull("engine switch must drop the active utterance", released.activeUtteranceId)
        assertFalse(released.initialized)
        assertFalse(released.initPending)
        assertFalse(TtsLifecyclePolicy.shouldFireWatchdog(released))

        val rebuilt = step(
            TtsEvent.InitRequested,
            TtsEvent.InitSucceeded,
            TtsEvent.SpeakStarted("u1"),
            TtsEvent.EngineReleased,
            TtsEvent.InitRequested,
            TtsEvent.InitSucceeded,
        )
        assertTrue(rebuilt.initialized)
        assertEquals(2, rebuilt.initAttempts)
        assertTrue(TtsLifecyclePolicy.canStartUtterance(rebuilt))
    }

    @Test
    fun close_clearsEverythingAndBlocksEveryLaterEvent() {
        val speaking = step(
            TtsEvent.InitRequested,
            TtsEvent.InitSucceeded,
            TtsEvent.SpeakStarted("u1"),
        )
        val closed = TtsLifecyclePolicy.reduce(speaking, TtsEvent.Closed)
        assertTrue(closed.closed)
        assertFalse(closed.initialized)
        assertFalse(closed.initPending)
        assertFalse(closed.retryScheduled)
        assertNull(closed.activeUtteranceId)
        assertFalse(TtsLifecyclePolicy.canAcceptInitCallback(closed))
        assertFalse(TtsLifecyclePolicy.shouldScheduleInitRetry(closed))
        assertFalse(TtsLifecyclePolicy.shouldRebuildOnSelfCheck(closed, missingEngine = true))
        assertFalse(TtsLifecyclePolicy.shouldFireWatchdog(closed))
        assertFalse(TtsLifecyclePolicy.canStartUtterance(closed))

        val lateEvents = listOf<TtsEvent>(
            TtsEvent.InitRequested,
            TtsEvent.InitSucceeded,
            TtsEvent.InitFailed,
            TtsEvent.RetryScheduled,
            TtsEvent.RetryFired,
            TtsEvent.SpeakStarted("u2"),
            TtsEvent.UtteranceEnded("u1"),
            TtsEvent.WatchdogTimeout,
            TtsEvent.Stopped,
            TtsEvent.EngineReleased,
        )
        lateEvents.forEach { event ->
            assertEquals("closed engine must ignore $event", closed, TtsLifecyclePolicy.reduce(closed, event))
        }
    }

    @Test
    fun close_isIdempotent() {
        val once = step(TtsEvent.Closed)
        assertEquals(once, TtsLifecyclePolicy.reduce(once, TtsEvent.Closed))
    }

    @Test
    fun fullLifecycleScenario_initTimeoutRetrySuccessSpeakTimeoutDrainClose() {
        var state = TtsLifecycleState()
        fun apply(event: TtsEvent) {
            state = TtsLifecyclePolicy.reduce(state, event)
            // Invariants that must hold after every transition.
            assertFalse("initialized and initPending are mutually exclusive", state.initialized && state.initPending)
            if (state.closed) {
                assertFalse(state.initialized)
                assertFalse(state.initPending)
                assertFalse(state.retryScheduled)
                assertNull(state.activeUtteranceId)
            }
        }

        apply(TtsEvent.InitRequested)
        apply(TtsEvent.InitFailed) // init timeout
        assertTrue(TtsLifecyclePolicy.shouldScheduleInitRetry(state))
        apply(TtsEvent.RetryScheduled)
        apply(TtsEvent.RetryFired)
        apply(TtsEvent.InitRequested)
        assertEquals(2, state.initAttempts)
        apply(TtsEvent.InitSucceeded)
        assertTrue(TtsLifecyclePolicy.canStartUtterance(state))

        apply(TtsEvent.SpeakStarted("u1"))
        apply(TtsEvent.WatchdogTimeout) // utterance stuck -> watchdog
        assertNull(state.activeUtteranceId)
        assertTrue("watchdog must leave the engine ready for the next utterance", TtsLifecyclePolicy.canStartUtterance(state))

        apply(TtsEvent.SpeakStarted("u2"))
        apply(TtsEvent.UtteranceEnded("u2"))
        assertTrue(TtsLifecyclePolicy.canStartUtterance(state))

        apply(TtsEvent.Closed)
        assertTrue(state.closed)
        assertFalse(TtsLifecyclePolicy.shouldFireWatchdog(state))
    }

    @Test
    fun randomEventSequences_neverViolateLifecycleInvariants() {
        val random = Random(20261226)
        val utteranceIds = listOf("u1", "u2", "u3")
        repeat(300) {
            var state = TtsLifecycleState()
            repeat(40) {
                val event: TtsEvent = when (random.nextInt(12)) {
                    0 -> TtsEvent.InitRequested
                    1 -> TtsEvent.InitSucceeded
                    2 -> TtsEvent.InitFailed
                    3 -> TtsEvent.RetryScheduled
                    4 -> TtsEvent.RetryFired
                    5 -> TtsEvent.SpeakStarted(utteranceIds[random.nextInt(utteranceIds.size)])
                    6 -> TtsEvent.UtteranceEnded(utteranceIds[random.nextInt(utteranceIds.size)])
                    7 -> TtsEvent.WatchdogTimeout
                    8 -> TtsEvent.Stopped
                    9 -> TtsEvent.EngineReleased
                    10 -> TtsEvent.Closed
                    else -> TtsEvent.InitRequested
                }
                val before = state
                state = TtsLifecyclePolicy.reduce(state, event)
                assertFalse("initialized && initPending", state.initialized && state.initPending)
                assertTrue("init attempts never decrease", state.initAttempts >= before.initAttempts)
                if (before.closed) {
                    assertEquals("closed state is terminal", before, state)
                }
                if (state.closed) {
                    assertFalse(state.initialized || state.initPending || state.retryScheduled)
                    assertNull(state.activeUtteranceId)
                }
                if (state.initPending) {
                    assertFalse("no retry while an init is pending", state.retryScheduled)
                }
            }
        }
    }
}
