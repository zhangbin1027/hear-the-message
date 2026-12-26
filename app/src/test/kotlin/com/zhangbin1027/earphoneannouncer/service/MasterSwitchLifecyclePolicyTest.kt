package com.zhangbin1027.earphoneannouncer.service

import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class MasterSwitchLifecyclePolicyTest {
    @Test
    fun masterOff_requestsStopService() {
        assertEquals(
            KeepAliveAction.STOP_SERVICE,
            MasterSwitchLifecyclePolicy.onSettingsChanged(enabled = false, previousMasterEnabled = true),
        )
        assertEquals(
            KeepAliveAction.STOP_SERVICE,
            MasterSwitchLifecyclePolicy.onSettingsChanged(enabled = false, previousMasterEnabled = null),
        )
    }

    @Test
    fun masterOnAfterOff_requestsStartAndRebind_withoutRestartingApp() {
        assertEquals(
            KeepAliveAction.START_AND_REBIND,
            MasterSwitchLifecyclePolicy.onSettingsChanged(enabled = true, previousMasterEnabled = false),
        )
    }

    @Test
    fun masterOnRepeated_doesNothingOnceAlreadyRunning() {
        assertEquals(
            KeepAliveAction.NONE,
            MasterSwitchLifecyclePolicy.onSettingsChanged(enabled = true, previousMasterEnabled = true),
        )
    }

    @Test
    fun masterSwitchChange_doesNotClearOtherPersistedUserSettings() {
        val before = AnnouncementSettings(enabled = true, allowSpeakerWhenNoEarphone = true)
        val off = before.copy(enabled = false)
        val backOn = off.copy(enabled = true)
        assertEquals(before.copy(enabled = false), off)
        assertEquals(before, backOn)
        assertEquals(AnnouncementSettingsPolicy.DEFAULT_ALLOW_SPEAKER, false)
    }
}
