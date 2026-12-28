package com.zhangbin1027.earphoneannouncer.tts

import com.zhangbin1027.earphoneannouncer.settings.MusicHandlingMode

/**
 * Gain kind requested for the current music-handling mode.
 *
 * PAUSE uses AUDIOFOCUS_GAIN_TRANSIENT (public API since API 8): a short transient request
 * that makes the current owner (music player) pause and resume on abandon.
 * DUCK uses AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, which only lowers the music volume.
 */
enum class FocusGainKind {
    TRANSIENT_PAUSE,
    TRANSIENT_MAY_DUCK,
}

/** Every path that must release held focus so music resumes. */
enum class FocusReleaseTrigger(val reason: String) {
    /** Utterance finished and the pending queue is empty. */
    QUEUE_EMPTY("queue_empty"),
    /** TextToSpeech.speak returned an error. */
    SPEAK_FAILED("speak_failed"),
    /** Focus was taken away by another app (AUDIOFOCUS_LOSS / LOSS_TRANSIENT). */
    FOCUS_LOSS("focus_loss"),
    /** Utterance watchdog fired after a wedged utterance. */
    TIMEOUT("timeout"),
    /** Engine stopped: master switch off, speaker fallback off, no earphone, bypass preempt, close. */
    STOP("stop"),
    /** Output route became invalid before the next utterance. */
    ROUTE_LOST("route_lost"),
    /** TTS engine released/switched while a session still held focus. */
    ENGINE_RELEASED("tts_released"),
}

/**
 * Pure session policy for announcement audio focus (pause music / duck music).
 *
 * One focus request covers a continuous speech session so consecutive announcements do not
 * repeatedly pause/resume (or duck/unduck) music. Focus is released when the queue empties or
 * on any failure/interrupt/timeout/stop/route-loss/engine-release path. A denied focus never
 * blocks speech: the message is still spoken and the denial is recorded as a diagnostic.
 */
data class AudioFocusSessionState(
    val held: Boolean = false,
    /** Mode that actually acquired the held focus; null when nothing is held. */
    val heldMode: MusicHandlingMode? = null,
    val requestCount: Int = 0,
    val releaseCount: Int = 0,
)

object AudioFocusPolicy {
    fun gainKind(mode: MusicHandlingMode): FocusGainKind = when (mode) {
        MusicHandlingMode.PAUSE -> FocusGainKind.TRANSIENT_PAUSE
        MusicHandlingMode.DUCK -> FocusGainKind.TRANSIENT_MAY_DUCK
    }

    /** Requests focus only when no focus is held for the current speech session. */
    fun shouldRequest(state: AudioFocusSessionState): Boolean = !state.held

    fun onRequest(
        state: AudioFocusSessionState,
        granted: Boolean,
        mode: MusicHandlingMode = MusicHandlingMode.PAUSE,
    ): AudioFocusSessionState = state.copy(
        held = granted,
        heldMode = if (granted) mode else null,
        requestCount = state.requestCount + 1,
    )

    /** True when [trigger] must abandon the currently held focus. */
    fun shouldRelease(
        state: AudioFocusSessionState,
        trigger: FocusReleaseTrigger,
        hasPending: Boolean,
    ): Boolean = state.held && when (trigger) {
        FocusReleaseTrigger.QUEUE_EMPTY -> !hasPending
        else -> true
    }

    fun shouldReleaseAfterUtterance(state: AudioFocusSessionState, hasPending: Boolean): Boolean =
        shouldRelease(state, FocusReleaseTrigger.QUEUE_EMPTY, hasPending)

    fun onRelease(state: AudioFocusSessionState): AudioFocusSessionState =
        if (state.held) {
            state.copy(held = false, heldMode = null, releaseCount = state.releaseCount + 1)
        } else {
            state
        }
}
