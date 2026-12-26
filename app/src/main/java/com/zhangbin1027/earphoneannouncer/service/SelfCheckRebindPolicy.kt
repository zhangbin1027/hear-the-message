package com.zhangbin1027.earphoneannouncer.service

/** What the foreground self-check should do about the notification listener binding. */
enum class RebindCheckAction {
    /** Listener connected, or notification access not granted (nothing we can do). */
    NO_ACTION,

    /** Access granted but listener unbound: ask the system to rebind now. */
    REQUEST_REBIND,

    /** A rebind request was made recently; wait one retry interval before asking again. */
    WAIT_FOR_RETRY,
}

/**
 * Pure policy for the foreground self-check's listener rebind handling.
 *
 * The self-check runs on the dense 10s heartbeat while the listener is disconnected (see
 * [SelfCheckPolicy]), so a dropped listener is noticed and rebound quickly. A request that is
 * still not effective after a full retry interval is reported as a failure (honest diagnostics,
 * never a faked recovery); the listener itself records LISTENER_CONNECTED only when the system
 * really binds it again.
 */
object SelfCheckRebindPolicy {
    fun decide(
        accessGranted: Boolean,
        listenerConnected: Boolean,
        nowMs: Long,
        lastRequestAtMs: Long?,
        retryIntervalMs: Long = SelfCheckPolicy.DENSE_INTERVAL_MS,
    ): RebindCheckAction {
        if (!accessGranted || listenerConnected) return RebindCheckAction.NO_ACTION
        if (lastRequestAtMs == null) return RebindCheckAction.REQUEST_REBIND
        val elapsed = (nowMs - lastRequestAtMs).coerceAtLeast(0L)
        return if (elapsed >= retryIntervalMs.coerceAtLeast(1L)) {
            RebindCheckAction.REQUEST_REBIND
        } else {
            RebindCheckAction.WAIT_FOR_RETRY
        }
    }

    /**
     * True when a previous request should already have taken effect (a full retry interval
     * passed) yet the listener is still not connected: the rebind failed, report it.
     */
    fun isPreviousRequestIneffective(
        lastRequestAtMs: Long?,
        listenerConnected: Boolean,
        nowMs: Long,
        retryIntervalMs: Long = SelfCheckPolicy.DENSE_INTERVAL_MS,
    ): Boolean {
        if (lastRequestAtMs == null || listenerConnected) return false
        val elapsed = (nowMs - lastRequestAtMs).coerceAtLeast(0L)
        return elapsed >= retryIntervalMs.coerceAtLeast(1L)
    }
}
