package com.zhangbin1027.earphoneannouncer.notification

import com.zhangbin1027.earphoneannouncer.util.RetryBackoff

/** Pure policy deciding when the app should ask the system to rebind its listener service. */
object ListenerRebindPolicy {
    const val BASE_DELAY_MS = 2_000L
    const val MAX_DELAY_MS = 60_000L
    const val MIN_REQUEST_INTERVAL_MS = 2_000L
    const val WATCHDOG_INTERVAL_MS = 20_000L
    const val BACKGROUND_SELF_CHECK_INTERVAL_MS = 10_000L

    /** Only ask for a rebind when access is granted but our listener is not connected. */
    fun shouldRebind(accessGranted: Boolean, connected: Boolean): Boolean =
        accessGranted && !connected

    fun retryDelayMs(attempt: Int): Long =
        RetryBackoff.delayMs(attempt, BASE_DELAY_MS, MAX_DELAY_MS)
}
