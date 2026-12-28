package com.zhangbin1027.earphoneannouncer.tts

import com.zhangbin1027.earphoneannouncer.settings.MusicHandlingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFocusPolicyTest {
    @Test
    fun pauseMode_usesTransientGain_duckModeUsesMayDuck() {
        assertEquals(
            FocusGainKind.TRANSIENT_PAUSE,
            AudioFocusPolicy.gainKind(MusicHandlingMode.PAUSE),
        )
        assertEquals(
            FocusGainKind.TRANSIENT_MAY_DUCK,
            AudioFocusPolicy.gainKind(MusicHandlingMode.DUCK),
        )
    }

    @Test
    fun firstUtterance_requestsFocusAndHoldsTheModeThatAcquiredIt() {
        val initial = AudioFocusSessionState()
        assertTrue(AudioFocusPolicy.shouldRequest(initial))

        val pause = AudioFocusPolicy.onRequest(initial, granted = true, mode = MusicHandlingMode.PAUSE)
        assertTrue(pause.held)
        assertEquals(MusicHandlingMode.PAUSE, pause.heldMode)
        assertEquals(1, pause.requestCount)
        assertEquals(0, pause.releaseCount)
        assertFalse("already held, do not re-request per utterance", AudioFocusPolicy.shouldRequest(pause))

        val duck = AudioFocusPolicy.onRequest(initial, granted = true, mode = MusicHandlingMode.DUCK)
        assertTrue(duck.held)
        assertEquals(MusicHandlingMode.DUCK, duck.heldMode)
    }

    @Test
    fun continuousUtterances_keepFocusUntilQueueIsEmpty() {
        listOf(MusicHandlingMode.PAUSE, MusicHandlingMode.DUCK).forEach { mode ->
            val held = AudioFocusPolicy.onRequest(AudioFocusSessionState(), granted = true, mode = mode)
            assertFalse(
                "${mode.name}: pending utterances must keep focus (no pause/resume flutter)",
                AudioFocusPolicy.shouldReleaseAfterUtterance(held, hasPending = true),
            )
            assertTrue(
                "${mode.name}: empty queue releases focus",
                AudioFocusPolicy.shouldReleaseAfterUtterance(held, hasPending = false),
            )

            val released = AudioFocusPolicy.onRelease(held)
            assertFalse(released.held)
            assertNull(released.heldMode)
            assertEquals(1, released.requestCount)
            assertEquals(1, released.releaseCount)
            assertTrue("next session must request again", AudioFocusPolicy.shouldRequest(released))
        }
    }

    @Test
    fun deniedFocus_doesNotBlockSpeechAndNeedsNoRelease() {
        listOf(MusicHandlingMode.PAUSE, MusicHandlingMode.DUCK).forEach { mode ->
            val denied = AudioFocusPolicy.onRequest(AudioFocusSessionState(), granted = false, mode = mode)
            assertFalse(denied.held)
            assertNull("denied request holds no mode", denied.heldMode)
            assertEquals(1, denied.requestCount)
            FocusReleaseTrigger.entries.forEach { trigger ->
                assertFalse(
                    "${mode.name}: nothing held, ${trigger.reason} must not release",
                    AudioFocusPolicy.shouldRelease(denied, trigger, hasPending = false),
                )
            }
            assertEquals(denied, AudioFocusPolicy.onRelease(denied))
        }
    }

    @Test
    fun everyFailurePath_releasesHeldFocusInBothModes() {
        val failurePaths = listOf(
            FocusReleaseTrigger.SPEAK_FAILED,
            FocusReleaseTrigger.FOCUS_LOSS,
            FocusReleaseTrigger.TIMEOUT,
            FocusReleaseTrigger.STOP,
            FocusReleaseTrigger.ROUTE_LOST,
            FocusReleaseTrigger.ENGINE_RELEASED,
        )
        listOf(MusicHandlingMode.PAUSE, MusicHandlingMode.DUCK).forEach { mode ->
            failurePaths.forEach { trigger ->
                val held = AudioFocusPolicy.onRequest(AudioFocusSessionState(), granted = true, mode = mode)
                assertTrue(
                    "${mode.name}/${trigger.reason} must release even with pending items",
                    AudioFocusPolicy.shouldRelease(held, trigger, hasPending = true),
                )
                val released = AudioFocusPolicy.onRelease(held)
                assertFalse(released.held)
                assertNull(released.heldMode)
                assertEquals(1, released.releaseCount)
            }
        }
    }

    @Test
    fun release_isIdempotentAndDoesNotDoubleCount() {
        val held = AudioFocusPolicy.onRequest(AudioFocusSessionState(), granted = true, mode = MusicHandlingMode.PAUSE)
        val released = AudioFocusPolicy.onRelease(held)
        assertFalse(released.held)
        assertEquals(1, released.releaseCount)
        assertEquals(released, AudioFocusPolicy.onRelease(released))
    }

    @Test
    fun newSessionAfterRelease_requestsOnceAgainWithNewMode() {
        var state = AudioFocusPolicy.onRequest(AudioFocusSessionState(), granted = true, mode = MusicHandlingMode.PAUSE)
        state = AudioFocusPolicy.onRelease(state)
        state = AudioFocusPolicy.onRequest(state, granted = true, mode = MusicHandlingMode.DUCK)
        assertEquals(2, state.requestCount)
        assertEquals(1, state.releaseCount)
        assertTrue(state.held)
        assertEquals(MusicHandlingMode.DUCK, state.heldMode)
    }
}
