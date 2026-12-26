package com.zhangbin1027.earphoneannouncer.tts

/**
 * Pure session policy for AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK.
 *
 * One focus request covers a continuous speech session so consecutive announcements do not
 * repeatedly duck/unduck music. Focus is released when the queue empties or on error,
 * interrupt, timeout or block. A denied focus never blocks speech: the message is still spoken.
 */
data class AudioFocusSessionState(
    val held: Boolean = false,
    val requestCount: Int = 0,
    val releaseCount: Int = 0,
)

object AudioFocusPolicy {
    /**
     * Requests focus only when the user kept "duck music while speaking" on and no focus is
     * held for the current session. With ducking off the engine speaks without touching music.
     */
    fun shouldRequest(state: AudioFocusSessionState, duckEnabled: Boolean = true): Boolean =
        duckEnabled && !state.held

    fun onRequest(state: AudioFocusSessionState, granted: Boolean): AudioFocusSessionState =
        state.copy(
            held = granted,
            requestCount = state.requestCount + 1,
        )

    fun shouldReleaseAfterUtterance(state: AudioFocusSessionState, hasPending: Boolean): Boolean =
        state.held && !hasPending

    fun onRelease(state: AudioFocusSessionState): AudioFocusSessionState =
        if (state.held) {
            state.copy(held = false, releaseCount = state.releaseCount + 1)
        } else {
            state
        }
}
