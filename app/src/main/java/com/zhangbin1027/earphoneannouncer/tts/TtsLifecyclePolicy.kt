package com.zhangbin1027.earphoneannouncer.tts

/** Lifecycle events for [TtsSpeechEngine]; everything here is pure and unit-testable. */
sealed interface TtsEvent {
    data object InitRequested : TtsEvent
    data object InitSucceeded : TtsEvent
    data object InitFailed : TtsEvent
    data object RetryScheduled : TtsEvent
    data object RetryFired : TtsEvent
    data class SpeakStarted(val utteranceId: String) : TtsEvent
    data class UtteranceEnded(val utteranceId: String) : TtsEvent
    data object WatchdogTimeout : TtsEvent
    data object Stopped : TtsEvent
    data object EngineReleased : TtsEvent
    data object Closed : TtsEvent
}

/**
 * Single lifecycle snapshot for the TTS engine: init/retry state, the active utterance and the
 * closed flag. Audio focus stays in [AudioFocusSessionState]; the pending queue stays in the
 * engine. Every transition goes through [TtsLifecyclePolicy.reduce], so the state machine can be
 * unit tested without Android.
 */
data class TtsLifecycleState(
    val closed: Boolean = false,
    val initAttempts: Int = 0,
    val initPending: Boolean = false,
    val initialized: Boolean = false,
    val retryScheduled: Boolean = false,
    val activeUtteranceId: String? = null,
)

/**
 * Pure TTS lifecycle state machine.
 *
 * Invariants enforced by [reduce]:
 * - Once closed, every event is ignored (no late init callback / retry / watchdog can revive it).
 * - `initialized` and `initPending` are mutually exclusive; a successful init clears pending.
 * - A retry can only be scheduled when not closed, not already scheduled and no init is pending.
 * - Only the current utterance id can end the active utterance (stale callbacks are ignored).
 * - Engine release and stop always clear the active utterance; close also clears init/retry.
 */
object TtsLifecyclePolicy {
    fun reduce(state: TtsLifecycleState, event: TtsEvent): TtsLifecycleState {
        if (state.closed && event != TtsEvent.Closed) return state
        return when (event) {
            TtsEvent.InitRequested -> state.copy(
                initAttempts = state.initAttempts + 1,
                initPending = true,
                initialized = false,
                retryScheduled = false,
            )
            TtsEvent.InitSucceeded ->
                if (!state.initPending) state
                else state.copy(initPending = false, initialized = true)
            TtsEvent.InitFailed -> state.copy(initPending = false, initialized = false)
            TtsEvent.RetryScheduled ->
                if (state.retryScheduled || state.initPending) state
                else state.copy(retryScheduled = true)
            TtsEvent.RetryFired -> state.copy(
                retryScheduled = false,
                initPending = false,
                initialized = false,
            )
            is TtsEvent.SpeakStarted -> state.copy(activeUtteranceId = event.utteranceId)
            is TtsEvent.UtteranceEnded ->
                if (state.activeUtteranceId == event.utteranceId) {
                    state.copy(activeUtteranceId = null)
                } else {
                    state
                }
            TtsEvent.WatchdogTimeout -> state.copy(activeUtteranceId = null)
            TtsEvent.Stopped -> state.copy(activeUtteranceId = null)
            TtsEvent.EngineReleased -> state.copy(
                initPending = false,
                initialized = false,
                activeUtteranceId = null,
            )
            TtsEvent.Closed -> state.copy(
                closed = true,
                initPending = false,
                initialized = false,
                retryScheduled = false,
                activeUtteranceId = null,
            )
        }
    }

    /** Late TextToSpeech init callbacks are accepted only while an init is pending and not closed. */
    fun canAcceptInitCallback(state: TtsLifecycleState): Boolean =
        !state.closed && state.initPending

    /** Retry scheduling guard: never when closed, already scheduled, or an init is in flight. */
    fun shouldScheduleInitRetry(state: TtsLifecycleState): Boolean =
        !state.closed && !state.retryScheduled && !state.initPending

    /**
     * Self-check rebuild guard: rebuild only when not closed, no retry is already scheduled,
     * and the engine is missing or wedged (not initialized and no init in flight).
     */
    fun shouldRebuildOnSelfCheck(state: TtsLifecycleState, missingEngine: Boolean): Boolean =
        !state.closed && !state.retryScheduled && (missingEngine || (!state.initialized && !state.initPending))

    /** The utterance watchdog only fires for an active utterance while the engine is open. */
    fun shouldFireWatchdog(state: TtsLifecycleState): Boolean =
        !state.closed && state.activeUtteranceId != null

    /** A new utterance may start only when open, initialized and nothing is speaking. */
    fun canStartUtterance(state: TtsLifecycleState): Boolean =
        !state.closed && state.initialized && state.activeUtteranceId == null
}
