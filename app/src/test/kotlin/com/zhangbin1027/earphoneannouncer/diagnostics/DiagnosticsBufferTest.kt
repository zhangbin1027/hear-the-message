package com.zhangbin1027.earphoneannouncer.diagnostics

import com.zhangbin1027.earphoneannouncer.announcement.AnnouncementDecision
import com.zhangbin1027.earphoneannouncer.tts.SpeechAdmission
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsBufferTest {
    private var now = 1_000L
    private val buffer = DiagnosticsBuffer(capacity = 3, clock = { now })

    @Test
    fun eventsAreNewestFirstAndCappedAtCapacity() {
        buffer.append(DiagnosticCode.LISTENER_CONNECTED, "pkg")
        now += 10
        buffer.append(DiagnosticCode.NOTIFICATION_PARSED, "com.tencent.mm")
        now += 10
        buffer.append(DiagnosticCode.SPEAK_QUEUED, "com.tencent.mm")
        now += 10
        buffer.append(DiagnosticCode.TTS_SPEAK_ACCEPTED, "result=SUCCESS")

        val events = buffer.state.events
        assertEquals(3, events.size)
        assertEquals(DiagnosticCode.TTS_SPEAK_ACCEPTED, events.first().code)
        assertEquals(DiagnosticCode.SPEAK_QUEUED, events[1].code)
        assertEquals(DiagnosticCode.NOTIFICATION_PARSED, events[2].code)
        assertEquals(now, events.first().atMs)
    }

    @Test
    fun detailSanitizesNewlinesAndTruncates() {
        buffer.append(
            DiagnosticCode.TTS_INIT_RETRY,
            "line1\nline2\r" + "x".repeat(DiagnosticsBuffer.MAX_DETAIL_CHARS + 20),
        )
        val detail = buffer.state.events.single().detail
        assertFalse(detail.contains('\n'))
        assertFalse(detail.contains('\r'))
        assertEquals(DiagnosticsBuffer.MAX_DETAIL_CHARS, detail.length)
    }

    @Test
    fun tracksListenerServiceGateAndIncomingCounters() {
        buffer.setListenerConnected(true)
        buffer.setForegroundServiceRunning(true)
        buffer.setGate(ready = true, selectedCount = 2)
        buffer.onIncoming("com.tencent.mm")
        now += 5
        buffer.onIncoming("com.example.chat")
        buffer.noteIgnored("com.android.systemui")
        now += 5
        buffer.noteIgnored("com.example.other")

        val state = buffer.state
        assertTrue(state.listenerConnected)
        assertTrue(state.foregroundServiceRunning)
        assertTrue(state.gateReady)
        assertEquals(2, state.selectedCount)
        assertEquals(2, state.incomingCount)
        assertEquals("com.example.chat", state.lastIncomingPackage)
        assertEquals(now - 5, state.lastIncomingAtMs)
        assertEquals(2, state.ignoredCount)
        assertEquals("com.example.other", state.lastIgnoredPackage)
    }

    @Test
    fun tracksTtsAndAudioResults() {
        buffer.setTtsState(ready = false, languageOk = false, attempts = 3)
        buffer.setLastSpeakResult(-1)
        buffer.setLastAudioFocusResult(0)
        buffer.setLastUtteranceStage("error:3")
        buffer.setLastChimeResult(false)
        buffer.setAudioRoute("扬声器（未连接耳机）")
        buffer.setAudioFocusHeld(true)

        val state = buffer.state
        assertEquals("扬声器（未连接耳机）", state.audioRoute)
        assertTrue(state.audioFocusHeld)
        assertFalse(state.ttsReady)
        assertFalse(state.ttsLanguageOk)
        assertEquals(3, state.ttsInitAttempts)
        assertEquals(-1, state.lastSpeakResult)
        assertEquals(0, state.lastAudioFocusResult)
        assertEquals("error:3", state.lastUtteranceStage)
        assertEquals(false, state.lastChimeResult)
    }

    @Test
    fun mapsDecisionSkipReasonsToDiagnosticCodes() {
        assertEquals(
            DiagnosticCode.SKIPPED_DISABLED,
            AnnouncementDecision.SkipReason.DISABLED.toDiagnosticCode(),
        )
        assertEquals(
            DiagnosticCode.SKIPPED_NO_EARPHONE,
            AnnouncementDecision.SkipReason.NO_EARPHONE.toDiagnosticCode(),
        )
        assertEquals(
            DiagnosticCode.SKIPPED_QUIET_HOURS,
            AnnouncementDecision.SkipReason.QUIET_HOURS.toDiagnosticCode(),
        )
        assertEquals(
            DiagnosticCode.SKIPPED_SYSTEM_DND,
            AnnouncementDecision.SkipReason.SYSTEM_DND.toDiagnosticCode(),
        )
        assertEquals(
            DiagnosticCode.SKIPPED_COOLDOWN,
            AnnouncementDecision.SkipReason.COOLDOWN.toDiagnosticCode(),
        )
        assertEquals(
            DiagnosticCode.SKIPPED_INVALID,
            AnnouncementDecision.SkipReason.INVALID_NOTIFICATION.toDiagnosticCode(),
        )
        assertEquals(
            DiagnosticCode.SKIPPED_SENDER_BLACKLIST,
            AnnouncementDecision.SkipReason.SENDER_BLACKLISTED.toDiagnosticCode(),
        )
        assertEquals(
            DiagnosticCode.SKIPPED_SENDER_NOT_WHITELIST,
            AnnouncementDecision.SkipReason.SENDER_NOT_WHITELISTED.toDiagnosticCode(),
        )
        assertEquals(
            DiagnosticCode.SKIPPED_GROUP_MUTED,
            AnnouncementDecision.SkipReason.GROUP_MUTED.toDiagnosticCode(),
        )
        assertEquals(
            DiagnosticCode.SKIPPED_GROUP_NOT_MENTIONED,
            AnnouncementDecision.SkipReason.GROUP_NOT_MENTIONED.toDiagnosticCode(),
        )
    }

    @Test
    fun mapsSpeechAdmissionsToDiagnosticCodes() {
        assertEquals(DiagnosticCode.SPEAK_QUEUED, SpeechAdmission.ACCEPT.toDiagnosticCode())
        assertEquals(DiagnosticCode.SPEAK_REJECTED, SpeechAdmission.COOLDOWN.toDiagnosticCode())
        assertEquals(DiagnosticCode.SPEAK_REJECTED, SpeechAdmission.DISABLED.toDiagnosticCode())
        assertEquals(DiagnosticCode.SPEAK_REJECTED, SpeechAdmission.INVALID.toDiagnosticCode())
    }

    @Test
    fun summaryCarriesTechnicalStateWithoutEventContent() {
        buffer.setListenerConnected(false)
        buffer.setForegroundServiceRunning(true)
        buffer.setGate(ready = true, selectedCount = 1)
        buffer.setTtsState(ready = false, languageOk = false, attempts = 2)
        buffer.setLastSpeakResult(-1)
        buffer.setLastAudioFocusResult(0)
        buffer.append(DiagnosticCode.AUDIO_FOCUS_DENIED, "result=0")
        buffer.append(DiagnosticCode.LISTENER_DISCONNECTED, "com.zhangbin1027.earphoneannouncer")

        val summary = buildDiagnosticsSummary(buffer.state, listenerAccessGranted = true)
        assertTrue(summary.contains("通知使用权: 已授权"))
        assertTrue(summary.contains("监听连接: 未连接"))
        assertTrue(summary.contains("保活服务: 运行中"))
        assertTrue(summary.contains("包过滤首帧: 已就绪（已勾选 1 个应用）"))
        assertTrue(summary.contains("TTS: 未就绪"))
        assertTrue(summary.contains("初始化尝试=2"))
        assertTrue(summary.contains("音频焦点被拒"))
        assertTrue(summary.contains("通知监听已断开"))
        assertTrue(summary.contains("当前输出路由"))
        buffer.setSelfCheckIntervalMs(60_000L)
        assertTrue(buildDiagnosticsSummary(buffer.state, true).contains("自检心跳间隔: 60 秒"))
        assertFalse(summary.contains("com.example.secret"))
    }

    @Test
    fun clearEventsKeepsStatus() {
        buffer.setListenerConnected(true)
        buffer.append(DiagnosticCode.LISTENER_CONNECTED)
        buffer.clearEvents()
        assertTrue(buffer.state.events.isEmpty())
        assertTrue(buffer.state.listenerConnected)
    }

    @Test
    fun defaultRingBufferKeepsLatest200Events() {
        val ring = DiagnosticsBuffer()
        repeat(205) { index ->
            ring.append(DiagnosticCode.SPEAK_QUEUED, "seq=$index")
        }
        assertEquals(200, ring.state.events.size)
        assertEquals("seq=204", ring.state.events.first().detail)
        assertEquals("seq=5", ring.state.events.last().detail)
    }

    @Test
    fun copyableLogIncludesAllEventsNotJustFirstTwelve() {
        val ring = DiagnosticsBuffer()
        ring.append(DiagnosticCode.NOTIFICATION_META, "com.tencent.mm extras=2")
        repeat(30) { index ->
            ring.append(DiagnosticCode.DECISION_RESULT, "com.tencent.mm seq=$index")
        }
        val summary = buildDiagnosticsSummary(ring.state, listenerAccessGranted = true)
        assertTrue(summary.contains("全部事件（新→旧，最多 200 条）"))
        assertTrue(summary.contains("seq=0"))
        assertTrue(summary.contains("seq=29"))
        assertTrue(summary.contains("extras=2"))
        assertEquals(31, ring.state.events.size)
    }
}
