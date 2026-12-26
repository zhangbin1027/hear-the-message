package com.zhangbin1027.earphoneannouncer.announcement

import android.app.NotificationManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemDndPolicyTest {
    @Test
    fun silenceFilters_areTreatedAsDndActive() {
        assertTrue(SystemDndPolicy.isDndActive(NotificationManager.INTERRUPTION_FILTER_NONE))
        assertTrue(SystemDndPolicy.isDndActive(NotificationManager.INTERRUPTION_FILTER_PRIORITY))
        assertTrue(SystemDndPolicy.isDndActive(NotificationManager.INTERRUPTION_FILTER_ALARMS))
    }

    @Test
    fun normalFilterAndUnknown_areNotDnd() {
        assertFalse(SystemDndPolicy.isDndActive(NotificationManager.INTERRUPTION_FILTER_ALL))
        assertFalse(SystemDndPolicy.isDndActive(NotificationManager.INTERRUPTION_FILTER_UNKNOWN))
    }
}
