package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.audio.AudioRoute
import com.zhangbin1027.earphoneannouncer.audio.AudioRouteKind
import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.notification.NotificationParser
import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementMode
import com.zhangbin1027.earphoneannouncer.tts.SpeechRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnouncementDecisionPolicyTest {
    private val wechat = ParsedNotification(
        packageName = NotificationParser.WECHAT_PACKAGE,
        sender = "联系人甲",
        groupName = null,
        content = "你好",
        isGroup = false,
        isSummary = false,
    )
    private val generic = wechat.copy(packageName = "com.example.mail")
    private val quiet = QuietHours(enabled = true, startMinute = 23 * 60, endMinute = 7 * 60)

    @Test
    fun earphoneAndNormalTime_producesWechatAnnouncement() {
        assertEquals(
            AnnouncementDecision.Speak(
                SpeechRequest("联系人甲", "联系人甲 发来微信消息"),
            ),
            decide(wechat, EarphoneConnection.BLUETOOTH),
        )
    }

    @Test
    fun genericApp_usesGenericAnnouncementText() {
        val decision = decide(generic, EarphoneConnection.WIRED)
        assertEquals(
            AnnouncementDecision.Speak(
                SpeechRequest("联系人甲", "联系人甲 发来消息"),
            ),
            decision,
        )
    }

    @Test
    fun noEarphone_isSkipped() {
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.NO_EARPHONE),
            decide(wechat, EarphoneConnection.NONE),
        )
    }

    @Test
    fun disabled_isSkipped() {
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.DISABLED),
            decide(wechat, EarphoneConnection.BLUETOOTH, enabled = false),
        )
    }

    @Test
    fun quietHours_supportOvernightInterval() {
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.QUIET_HOURS),
            decide(wechat, EarphoneConnection.BLUETOOTH, nowMinute = 23 * 60 + 30),
        )
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.QUIET_HOURS),
            decide(wechat, EarphoneConnection.BLUETOOTH, nowMinute = 6 * 60 + 59),
        )
        assertEquals(
            AnnouncementDecision.Speak(
                SpeechRequest("联系人甲", "联系人甲 发来微信消息"),
            ),
            decide(wechat, EarphoneConnection.BLUETOOTH, nowMinute = 12 * 60),
        )
    }

    @Test
    fun sameSenderWithinCooldown_isSkipped() {
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.COOLDOWN),
            decide(wechat, EarphoneConnection.BLUETOOTH, nowMs = 30_000L, lastSpokenAtMs = 1_000L),
        )
    }

    @Test
    fun sourceAndContentMode_readsContentInMemory() {
        assertEquals(
            AnnouncementDecision.Speak(
                SpeechRequest("联系人甲", "联系人甲 发来微信消息，明天下午开会"),
            ),
            decide(
                wechat.copy(content = "明天下午开会"),
                EarphoneConnection.BLUETOOTH,
                mode = AppAnnouncementMode.SOURCE_AND_CONTENT,
            ),
        )
    }

    @Test
    fun sourceAndContentMode_withoutContent_fallsBackToSourceOnly() {
        assertEquals(
            AnnouncementDecision.Speak(
                SpeechRequest("联系人甲", "联系人甲 发来微信消息"),
            ),
            decide(
                wechat.copy(content = null),
                EarphoneConnection.BLUETOOTH,
                mode = AppAnnouncementMode.SOURCE_AND_CONTENT,
            ),
        )
    }

    @Test
    fun sourceAndContentMode_truncatesLongContent() {
        val decision = decide(
            wechat.copy(content = "字".repeat(200)),
            EarphoneConnection.BLUETOOTH,
            mode = AppAnnouncementMode.SOURCE_AND_CONTENT,
        ) as AnnouncementDecision.Speak

        assertEquals(
            "联系人甲 发来微信消息，${"字".repeat(MAX_SPOKEN_CONTENT_CHARS)}",
            decision.request.utterance,
        )
        assertTrue(decision.request.utterance.length <= "联系人甲 发来微信消息，".length + MAX_SPOKEN_CONTENT_CHARS)
    }

    @Test
    fun wechatSummaryWithDetailContent_sourceAndContentMode_speaksSenderAndContent() {
        val parsed = NotificationParser.parse(
            com.zhangbin1027.earphoneannouncer.notification.NotificationSnapshot(
                packageName = NotificationParser.WECHAT_PACKAGE,
                title = "微信",
                text = "张三[表情]发来2条消息",
                bigText = "张三: 明天下午开会",
            ),
        )
        requireNotNull(parsed)
        assertEquals(
            AnnouncementDecision.Speak(
                SpeechRequest("张三", "张三 发来微信消息，明天下午开会"),
            ),
            decide(
                parsed,
                EarphoneConnection.BLUETOOTH,
                mode = AppAnnouncementMode.SOURCE_AND_CONTENT,
            ),
        )
        assertEquals(
            AnnouncementDecision.Speak(
                SpeechRequest("张三", "张三 发来微信消息"),
            ),
            decide(parsed, EarphoneConnection.BLUETOOTH, mode = AppAnnouncementMode.SOURCE_ONLY),
        )
    }

    @Test
    fun wechatFallback_speaksGenericPromptWithoutReadingBody() {
        val fallback = wechat.copy(
            sender = "微信",
            content = "敏感正文",
            sourceField = com.zhangbin1027.earphoneannouncer.notification.ParseSource.WECHAT_FALLBACK,
            isFallback = true,
        )
        assertEquals(
            AnnouncementDecision.Speak(
                SpeechRequest("微信", "微信发来消息"),
            ),
            decide(fallback, EarphoneConnection.BLUETOOTH, mode = AppAnnouncementMode.SOURCE_ONLY),
        )
        assertEquals(
            AnnouncementDecision.Speak(
                SpeechRequest("微信", "微信发来消息"),
            ),
            decide(
                fallback,
                EarphoneConnection.BLUETOOTH,
                mode = AppAnnouncementMode.SOURCE_AND_CONTENT,
            ),
        )
    }

    @Test
    fun wechatFallback_soundOnlyModeUsesChime() {
        val fallback = wechat.copy(sender = "微信", isFallback = true)
        assertEquals(
            AnnouncementDecision.Chime("微信"),
            decide(fallback, EarphoneConnection.BLUETOOTH, mode = AppAnnouncementMode.SOUND_ONLY),
        )
    }

    @Test
    fun wechatFallback_stillHonorsDisabledAndCooldown() {
        val fallback = wechat.copy(sender = "微信", isFallback = true)
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.DISABLED),
            decide(fallback, EarphoneConnection.BLUETOOTH, enabled = false),
        )
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.COOLDOWN),
            decide(fallback, EarphoneConnection.BLUETOOTH, nowMs = 30_000L, lastSpokenAtMs = 1_000L),
        )
    }

    @Test
    fun soundOnlyMode_emitsChimeWithoutUtterance() {
        assertEquals(
            AnnouncementDecision.Chime("联系人甲"),
            decide(
                wechat.copy(content = "敏感正文"),
                EarphoneConnection.BLUETOOTH,
                mode = AppAnnouncementMode.SOUND_ONLY,
            ),
        )
    }

    @Test
    fun soundOnlyMode_stillHonorsCooldownAndQuietHours() {
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.COOLDOWN),
            decide(
                wechat,
                EarphoneConnection.BLUETOOTH,
                nowMs = 30_000L,
                lastSpokenAtMs = 1_000L,
                mode = AppAnnouncementMode.SOUND_ONLY,
            ),
        )
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.QUIET_HOURS),
            decide(
                wechat,
                EarphoneConnection.BLUETOOTH,
                nowMinute = 23 * 60 + 30,
                mode = AppAnnouncementMode.SOUND_ONLY,
            ),
        )
    }

    @Test
    fun correctionTruthTable_sevenRowsInOrder() {
        val headsetRoute = AudioRoute(AudioRouteKind.HEADSET, EarphoneConnection.BLUETOOTH)
        val speakerRoute = AudioRoute(AudioRouteKind.SPEAKER, EarphoneConnection.NONE)
        val senderOnly = SpeechRequest("联系人甲", "联系人甲 发来微信消息")

        // 1) 关 + 耳机 → 播（耳机）
        assertEquals(
            AnnouncementDecision.Speak(senderOnly, viaSpeaker = false),
            decide(wechat, EarphoneConnection.BLUETOOTH, allowSpeaker = false, audioRoute = headsetRoute),
        )
        // 2) 关 + 扬声器无耳机 → 不播
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.NO_EARPHONE),
            decide(wechat, EarphoneConnection.NONE, allowSpeaker = false, audioRoute = speakerRoute),
        )
        // 3) 关 + 扬声器路由错（耳机连着）→ 不播
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.NO_EARPHONE),
            decide(wechat, EarphoneConnection.BLUETOOTH, allowSpeaker = false, audioRoute = speakerRoute),
        )
        // 4) 开 + 扬声器 → 播（仅发送人，来源+内容降级）
        assertEquals(
            AnnouncementDecision.Speak(senderOnly, viaSpeaker = true),
            decide(
                wechat,
                EarphoneConnection.NONE,
                allowSpeaker = true,
                audioRoute = speakerRoute,
                mode = AppAnnouncementMode.SOURCE_AND_CONTENT,
            ),
        )
        // 5) 开 + 扬声器 + 免打扰（应用时段或系统勿扰）→ 不播
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.QUIET_HOURS),
            decide(
                wechat,
                EarphoneConnection.NONE,
                nowMinute = 23 * 60 + 30,
                allowSpeaker = true,
                audioRoute = speakerRoute,
            ),
        )
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.SYSTEM_DND),
            decide(
                wechat,
                EarphoneConnection.NONE,
                allowSpeaker = true,
                audioRoute = speakerRoute,
                systemDnd = true,
            ),
        )
        // 6) 开 + 总开关关 → 不播
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.DISABLED),
            decide(
                wechat,
                EarphoneConnection.NONE,
                enabled = false,
                allowSpeaker = true,
                audioRoute = speakerRoute,
            ),
        )
        // 7) 开 + 耳机 → 走耳机播（保留内容模式）
        assertEquals(
            AnnouncementDecision.Speak(
                SpeechRequest("联系人甲", "联系人甲 发来微信消息，你好"),
                viaSpeaker = false,
            ),
            decide(
                wechat,
                EarphoneConnection.BLUETOOTH,
                allowSpeaker = true,
                audioRoute = headsetRoute,
                mode = AppAnnouncementMode.SOURCE_AND_CONTENT,
            ),
        )
    }

    @Test
    fun truthTableRow1_speakerOff_headsetRoute_speaksOnHeadset() {
        val route = AudioRoute(AudioRouteKind.HEADSET, EarphoneConnection.BLUETOOTH)
        assertEquals(
            AnnouncementDecision.Speak(
                SpeechRequest("联系人甲", "联系人甲 发来微信消息，你好"),
                viaSpeaker = false,
            ),
            decide(
                wechat,
                EarphoneConnection.BLUETOOTH,
                allowSpeaker = false,
                audioRoute = route,
                mode = AppAnnouncementMode.SOURCE_AND_CONTENT,
            ),
        )
    }

    @Test
    fun truthTableRow2_speakerOff_speakerRoute_noEarphone_blocksWithReason() {
        val route = AudioRoute(AudioRouteKind.SPEAKER, EarphoneConnection.NONE)
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.NO_EARPHONE),
            decide(wechat, EarphoneConnection.NONE, allowSpeaker = false, audioRoute = route),
        )
    }

    @Test
    fun truthTableRow3_speakerOff_headsetConnectedButWrongSpeakerRoute_blocksWithReason() {
        val route = AudioRoute(AudioRouteKind.SPEAKER, EarphoneConnection.NONE)
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.NO_EARPHONE),
            decide(wechat, EarphoneConnection.BLUETOOTH, allowSpeaker = false, audioRoute = route),
        )
    }

    @Test
    fun truthTableRow4_speakerOn_headsetRoute_prefersHeadsetAndKeepsMode() {
        val route = AudioRoute(AudioRouteKind.HEADSET, EarphoneConnection.WIRED)
        assertEquals(
            AnnouncementDecision.Speak(
                SpeechRequest("联系人甲", "联系人甲 发来微信消息，你好"),
                viaSpeaker = false,
            ),
            decide(
                wechat,
                EarphoneConnection.WIRED,
                allowSpeaker = true,
                audioRoute = route,
                mode = AppAnnouncementMode.SOURCE_AND_CONTENT,
            ),
        )
    }

    @Test
    fun truthTableRow5_speakerOn_speakerRoute_noEarphone_speaksSenderOnly() {
        val route = AudioRoute(AudioRouteKind.SPEAKER, EarphoneConnection.NONE)
        assertEquals(
            AnnouncementDecision.Speak(
                SpeechRequest("联系人甲", "联系人甲 发来微信消息"),
                viaSpeaker = true,
            ),
            decide(
                wechat,
                EarphoneConnection.NONE,
                allowSpeaker = true,
                audioRoute = route,
                mode = AppAnnouncementMode.SOURCE_AND_CONTENT,
            ),
        )
    }

    @Test
    fun truthTableRow6_speakerOn_headsetConnectedButWrongSpeakerRoute_speaksSenderOnly() {
        val route = AudioRoute(AudioRouteKind.SPEAKER, EarphoneConnection.NONE)
        assertEquals(
            AnnouncementDecision.Speak(
                SpeechRequest("联系人甲", "联系人甲 发来微信消息"),
                viaSpeaker = true,
            ),
            decide(
                wechat,
                EarphoneConnection.BLUETOOTH,
                allowSpeaker = true,
                audioRoute = route,
                mode = AppAnnouncementMode.SOURCE_AND_CONTENT,
            ),
        )
    }

    @Test
    fun truthTableRow7_speakerOn_unknownRoute_blocksInsteadOfGuessing() {
        val route = AudioRoute(AudioRouteKind.UNKNOWN, EarphoneConnection.NONE)
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.UNKNOWN_ROUTE),
            decide(wechat, EarphoneConnection.NONE, allowSpeaker = true, audioRoute = route),
        )
    }

    @Test
    fun speakerOn_stillHonorsQuietHoursDisabledAndCooldown() {
        val route = AudioRoute(AudioRouteKind.SPEAKER, EarphoneConnection.NONE)
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.QUIET_HOURS),
            decide(
                wechat,
                EarphoneConnection.NONE,
                enabled = true,
                nowMinute = 23 * 60 + 30,
                allowSpeaker = true,
                audioRoute = route,
            ),
        )
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.DISABLED),
            decide(
                wechat,
                EarphoneConnection.NONE,
                enabled = false,
                allowSpeaker = true,
                audioRoute = route,
            ),
        )
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.COOLDOWN),
            decide(
                wechat,
                EarphoneConnection.NONE,
                nowMs = 30_000L,
                lastSpokenAtMs = 1_000L,
                allowSpeaker = true,
                audioRoute = route,
            ),
        )
    }

    @Test
    fun speakerOn_soundOnlyModeUsesChimeWithoutUtterance() {
        val route = AudioRoute(AudioRouteKind.SPEAKER, EarphoneConnection.NONE)
        assertEquals(
            AnnouncementDecision.Chime("联系人甲", viaSpeaker = true),
            decide(
                wechat,
                EarphoneConnection.NONE,
                allowSpeaker = true,
                audioRoute = route,
                mode = AppAnnouncementMode.SOUND_ONLY,
            ),
        )
    }

    @Test
    fun systemDnd_blocksHeadsetAndChimeModes() {
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.SYSTEM_DND),
            decide(
                wechat,
                EarphoneConnection.BLUETOOTH,
                audioRoute = AudioRoute(AudioRouteKind.HEADSET, EarphoneConnection.BLUETOOTH),
                systemDnd = true,
            ),
        )
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.SYSTEM_DND),
            decide(
                wechat,
                EarphoneConnection.BLUETOOTH,
                mode = AppAnnouncementMode.SOUND_ONLY,
                systemDnd = true,
            ),
        )
    }

    private fun decide(
        notification: ParsedNotification,
        connection: EarphoneConnection,
        enabled: Boolean = true,
        nowMinute: Int = 12 * 60,
        nowMs: Long = 31_000L,
        lastSpokenAtMs: Long? = null,
        mode: AppAnnouncementMode = AppAnnouncementMode.SOURCE_ONLY,
        allowSpeaker: Boolean = false,
        audioRoute: AudioRoute? = null,
        systemDnd: Boolean = false,
    ): AnnouncementDecision {
        return AnnouncementDecisionPolicy.decide(
            notification = notification,
            earphoneConnection = connection,
            enabled = enabled,
            nowMinute = nowMinute,
            quietHours = quiet,
            nowMs = nowMs,
            lastSpokenAtMs = lastSpokenAtMs,
            mode = mode,
            allowSpeakerWhenNoEarphone = allowSpeaker,
            audioRoute = audioRoute,
            systemDndActive = systemDnd,
        )
    }
}
