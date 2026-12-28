package com.zhangbin1027.earphoneannouncer.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnouncementSettingsStateTest {
    @Test
    fun initialState_isFailOpenForGatingButDisabledForAnnouncements() {
        val state = AnnouncementSettingsState()
        assertFalse(state.isLoaded)
        assertTrue("boot/listener reconnect may start keep-alive before settings load", state.isMasterEnabled)
        assertFalse("coordinator must not announce before the first persisted snapshot", state.value.enabled)
        assertFalse(state.allowSpeakerWhenNoEarphone)
        assertFalse(state.value.mergeAnnouncements)
        assertEquals(SenderRuleMode.OFF, state.value.senderRuleMode)
    }

    @Test
    fun update_masterOff_isReflectedImmediatelyAndRetained() {
        val state = AnnouncementSettingsState()
        state.update(AnnouncementSettings(enabled = false))
        assertTrue(state.isLoaded)
        assertFalse(state.isMasterEnabled)
        assertFalse(state.value.enabled)
    }

    @Test
    fun update_exposesEverySettingFromTheSameSnapshot() {
        val state = AnnouncementSettingsState()
        val settings = AnnouncementSettings(
            enabled = true,
            allowSpeakerWhenNoEarphone = true,
            speechRate = 1.4f,
            cooldownMs = 12_000L,
            musicHandling = MusicHandlingMode.DUCK,
            senderRuleMode = SenderRuleMode.WHITELIST,
            senderList = setOf("张三"),
            groupChatRule = GroupChatRule(announceGroupMessages = true, mentionOnly = true, senderOnly = true),
            mergeAnnouncements = true,
        )
        state.update(settings)
        val snapshot = state.value
        assertTrue(snapshot.enabled)
        assertTrue(state.isMasterEnabled)
        assertTrue(state.allowSpeakerWhenNoEarphone)
        assertEquals(1.4f, snapshot.speechRate)
        assertEquals(12_000L, snapshot.cooldownMs)
        assertEquals(MusicHandlingMode.DUCK, snapshot.musicHandling)
        assertEquals(SenderRuleMode.WHITELIST, snapshot.senderRuleMode)
        assertEquals(setOf("张三"), snapshot.senderList)
        assertTrue(snapshot.groupChatRule.mentionOnly)
        assertTrue(snapshot.groupChatRule.senderOnly)
        assertTrue(snapshot.mergeAnnouncements)
    }

    @Test
    fun update_sanitizesBeforePublishing() {
        val state = AnnouncementSettingsState()
        state.update(
            AnnouncementSettings(
                speechRate = 99f,
                cooldownMs = -5L,
                senderList = setOf(" 张三 ", "", "李四"),
            ),
        )
        val snapshot = state.value
        assertEquals(AnnouncementSettingsPolicy.MAX_SPEECH_RATE, snapshot.speechRate)
        assertEquals(0L, snapshot.cooldownMs)
        assertEquals(setOf("张三", "李四"), snapshot.senderList)
    }

    @Test
    fun update_replacesSnapshotAtomicallySoOldReferencesStayConsistent() {
        val state = AnnouncementSettingsState()
        state.update(AnnouncementSettings(enabled = true, allowSpeakerWhenNoEarphone = false))
        val before = state.value
        state.update(AnnouncementSettings(enabled = true, allowSpeakerWhenNoEarphone = true))
        val after = state.value
        assertNotSame(before, after)
        assertFalse("previous snapshot must not be mutated in place", before.allowSpeakerWhenNoEarphone)
        assertTrue(after.allowSpeakerWhenNoEarphone)
        assertTrue(before.enabled && after.enabled)
    }
}
