package com.zhangbin1027.earphoneannouncer.announcement

import android.app.NotificationManager

/**
 * Pure policy for Android system Do Not Disturb (勿扰模式).
 * INTERRUPTION_FILTER_NONE / PRIORITY / ALARMS all mean the user silenced notifications,
 * so announcement playback must be blocked regardless of app quiet hours or audio route.
 */
object SystemDndPolicy {
    fun isDndActive(interruptionFilter: Int): Boolean = when (interruptionFilter) {
        NotificationManager.INTERRUPTION_FILTER_NONE,
        NotificationManager.INTERRUPTION_FILTER_PRIORITY,
        NotificationManager.INTERRUPTION_FILTER_ALARMS,
        -> true
        else -> false
    }
}
