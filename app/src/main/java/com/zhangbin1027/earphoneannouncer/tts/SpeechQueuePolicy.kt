package com.zhangbin1027.earphoneannouncer.tts

const val DEFAULT_SAME_SENDER_COOLDOWN_MS = 30_000L
const val DEFAULT_MAX_PENDING_SPEECHES = 32
const val DEFAULT_PENDING_SPEECH_TTL_MS = 15_000L
const val DIRECT_SPEAK_THRESHOLD_MS = 1_000L
const val DEFAULT_BYPASS_MAX_WAIT_MS = 60_000L
const val DEFAULT_BYPASS_MAX_RETRIES = 20

data class SpeechRequest(
    val sender: String,
    val utterance: String,
)

enum class SpeechAdmission {
    ACCEPT,
    DISABLED,
    COOLDOWN,
    INVALID,
}

/** Pure admission policy; it does not inspect Android state or persist notification content. */
object SpeechQueuePolicy {
    /**
     * After a background freeze, a notification may reach the decision layer late.
     * Once the decision delay exceeds this threshold, speak immediately instead of joining
     * the pending queue (and without the short pending TTL dropping it).
     */
    fun shouldBypassQueue(
        decisionDelayMs: Long,
        thresholdMs: Long = DIRECT_SPEAK_THRESHOLD_MS,
    ): Boolean = decisionDelayMs >= thresholdMs

    fun isExpired(
        enqueuedAtMs: Long,
        nowMs: Long,
        ttlMs: Long = DEFAULT_PENDING_SPEECH_TTL_MS,
    ): Boolean = nowMs - enqueuedAtMs >= ttlMs

    /**
     * A queue-bypassing (late) notification must not retry forever at the head of the queue.
     * It is abandoned once it has waited [maxWaitMs] since arrival (falling back to enqueue time
     * when arrival is unknown) or after [maxRetries] failed attempts.
     */
    fun isBypassExpired(
        arrivedAtMs: Long,
        enqueuedAtMs: Long,
        nowMs: Long,
        retryCount: Int,
        maxWaitMs: Long = DEFAULT_BYPASS_MAX_WAIT_MS,
        maxRetries: Int = DEFAULT_BYPASS_MAX_RETRIES,
    ): Boolean {
        val baselineMs = if (arrivedAtMs > 0L) arrivedAtMs else enqueuedAtMs
        return nowMs - baselineMs >= maxWaitMs || retryCount >= maxRetries
    }

    fun admit(
        request: SpeechRequest,
        enabled: Boolean,
        nowMs: Long,
        lastSpokenAtMs: Long?,
        cooldownMs: Long = DEFAULT_SAME_SENDER_COOLDOWN_MS,
    ): SpeechAdmission {
        if (request.sender.isBlank() || request.utterance.isBlank()) return SpeechAdmission.INVALID
        if (!enabled) return SpeechAdmission.DISABLED
        if (lastSpokenAtMs != null && nowMs - lastSpokenAtMs < cooldownMs) {
            return SpeechAdmission.COOLDOWN
        }
        return SpeechAdmission.ACCEPT
    }
}

/** Pure FIFO reducer. When full, the oldest pending request is dropped. */
object SpeechQueueReducer {
    fun enqueue(
        current: List<SpeechRequest>,
        request: SpeechRequest,
        maxSize: Int = DEFAULT_MAX_PENDING_SPEECHES,
    ): List<SpeechRequest> {
        if (maxSize <= 0) return emptyList()
        return (current + request).takeLast(maxSize)
    }
}
