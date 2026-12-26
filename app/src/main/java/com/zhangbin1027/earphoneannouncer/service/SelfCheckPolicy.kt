package com.zhangbin1027.earphoneannouncer.service

enum class SelfCheckMode { NORMAL, DENSE }

data class SelfCheckState(
    val listenerConnected: Boolean,
    val ttsReady: Boolean,
    val recentRecovery: Boolean = false,
)

/**
 * Pure heartbeat policy for the foreground keep-alive service.
 *
 * Healthy state (listener connected + TTS ready + no recent recovery): 60s heartbeat to save
 * battery. Anomaly (listener disconnected or TTS not ready) or the recovery window after an
 * anomaly (120s) uses a dense 10s heartbeat. Listener disconnect still triggers the existing
 * immediate rebind path in ListenerRebindPolicy; this policy only changes how often the
 * background self-check runs, never whether a disconnect is handled.
 *
 * Gap threshold scales with the current interval: threshold = interval * 3 / 2 + 5s
 * (60s interval → 95s; 10s interval → 20s), so a reconnect gap can be judged against the
 * heartbeat cadence actually in effect.
 */
object SelfCheckPolicy {
    const val HEALTHY_INTERVAL_MS = 60_000L
    const val DENSE_INTERVAL_MS = 10_000L
    const val RECOVERY_DENSE_WINDOW_MS = 120_000L

    fun isHealthy(state: SelfCheckState): Boolean =
        state.listenerConnected && state.ttsReady

    fun mode(state: SelfCheckState): SelfCheckMode =
        if (isHealthy(state) && !state.recentRecovery) SelfCheckMode.NORMAL else SelfCheckMode.DENSE

    fun intervalMs(state: SelfCheckState): Long =
        if (mode(state) == SelfCheckMode.NORMAL) HEALTHY_INTERVAL_MS else DENSE_INTERVAL_MS

    /** Gap threshold for reconnect classification, scaled from the active heartbeat interval. */
    fun gapThresholdMs(intervalMs: Long): Long =
        (intervalMs.coerceAtLeast(1_000L) * 3L) / 2L + 5_000L

    fun isGapSuspicious(gapMs: Long, intervalMs: Long): Boolean =
        gapMs >= gapThresholdMs(intervalMs)

    /**
     * Returns the recovery deadline: dense heartbeat stays active until this timestamp after
     * an anomaly has cleared; 0 when not in recovery.
     */
    fun nextRecoveryUntilMs(
        previousRecoveryUntilMs: Long,
        wasHealthy: Boolean,
        isHealthyNow: Boolean,
        nowMs: Long,
    ): Long = when {
        !isHealthyNow -> 0L
        !wasHealthy -> nowMs + RECOVERY_DENSE_WINDOW_MS
        else -> previousRecoveryUntilMs
    }
}
