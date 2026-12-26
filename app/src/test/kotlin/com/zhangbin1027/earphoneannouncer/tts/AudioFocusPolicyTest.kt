package com.zhangbin1027.earphoneannouncer.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFocusPolicyTest {
    @Test
    fun firstUtterance_requestsFocusAndHoldsIt() {
        val initial = AudioFocusSessionState()
        assertTrue(AudioFocusPolicy.shouldRequest(initial))
        val granted = AudioFocusPolicy.onRequest(initial, granted = true)
        assertTrue(granted.held)
        assertEquals(1, granted.requestCount)
        assertEquals(0, granted.releaseCount)
        assertFalse("already held, do not re-request per utterance", AudioFocusPolicy.shouldRequest(granted))
    }

    @Test
    fun continuousUtterances_keepFocusUntilQueueIsEmpty() {
        val held = AudioFocusPolicy.onRequest(AudioFocusSessionState(), granted = true)
        assertFalse(
            "still pending utterances: keep focus to avoid volume flutter",
            AudioFocusPolicy.shouldReleaseAfterUtterance(held, hasPending = true),
        )
        assertTrue(AudioFocusPolicy.shouldReleaseAfterUtterance(held, hasPending = false))

        val released = AudioFocusPolicy.onRelease(held)
        assertFalse(released.held)
        assertEquals(1, released.requestCount)
        assertEquals(1, released.releaseCount)
        assertTrue("next session must request again", AudioFocusPolicy.shouldRequest(released))
    }

    @Test
    fun deniedFocus_doesNotBlockSpeechAndNeedsNoRelease() {
        val denied = AudioFocusPolicy.onRequest(AudioFocusSessionState(), granted = false)
        assertFalse(denied.held)
        assertEquals(1, denied.requestCount)
        assertFalse(
            "nothing was held, so no release/abandon is needed",
            AudioFocusPolicy.shouldReleaseAfterUtterance(denied, hasPending = false),
        )
        assertEquals(denied, AudioFocusPolicy.onRelease(denied))
    }

    @Test
    fun interruptOrBlock_releasesHeldFocus() {
        val held = AudioFocusPolicy.onRequest(AudioFocusSessionState(), granted = true)
        val released = AudioFocusPolicy.onRelease(held)
        assertFalse(released.held)
        assertEquals(1, released.releaseCount)
        // Releasing again is idempotent and must not double-count.
        assertEquals(released, AudioFocusPolicy.onRelease(released))
    }

    @Test
    fun newSessionAfterRelease_requestsExactlyOnceAgain() {
        var state = AudioFocusPolicy.onRequest(AudioFocusSessionState(), granted = true)
        state = AudioFocusPolicy.onRelease(state)
        state = AudioFocusPolicy.onRequest(state, granted = true)
        assertEquals(2, state.requestCount)
        assertEquals(1, state.releaseCount)
        assertTrue(state.held)
    }

    @Test
    fun duckingDisabled_neverRequestsFocusSoMusicIsNotLowered() {
        val initial = AudioFocusSessionState()
        assertFalse(
            "ducking off must not touch audio focus",
            AudioFocusPolicy.shouldRequest(initial, duckEnabled = false),
        )
        val held = AudioFocusPolicy.onRequest(initial, granted = true)
        assertFalse(
            "ducking off never requests even mid-session",
            AudioFocusPolicy.shouldRequest(held, duckEnabled = false),
        )
        assertTrue(AudioFocusPolicy.shouldRequest(initial, duckEnabled = true))
    }
}
