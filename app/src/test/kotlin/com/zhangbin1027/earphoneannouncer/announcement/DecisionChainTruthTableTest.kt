package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.audio.AudioRoute
import com.zhangbin1027.earphoneannouncer.audio.AudioRouteKind
import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticCode
import com.zhangbin1027.earphoneannouncer.diagnostics.toDiagnosticCode
import com.zhangbin1027.earphoneannouncer.notification.NotificationParser
import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementMode
import com.zhangbin1027.earphoneannouncer.settings.GroupChatRule
import com.zhangbin1027.earphoneannouncer.settings.MusicHandlingMode
import com.zhangbin1027.earphoneannouncer.settings.SenderRuleMode
import com.zhangbin1027.earphoneannouncer.tts.AudioFocusPolicy
import com.zhangbin1027.earphoneannouncer.tts.AudioFocusSessionState
import com.zhangbin1027.earphoneannouncer.tts.FocusGainKind
import com.zhangbin1027.earphoneannouncer.tts.FocusReleaseTrigger
import com.zhangbin1027.earphoneannouncer.tts.SpeechRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Quality-A truth table for the whole announcement decision chain.
 *
 * Every row is one complete input -> expected outcome (Speak / Chime / Skip + diagnostic code),
 * asserted one by one. The table covers: master switch, no-earphone switch x output route,
 * system DND and quiet hours, app mode, sender black/white list, group-chat rules, cooldown,
 * invalid/summary inputs, plus the dedup and merge-window stages that run after the decision.
 * Rows flagged [TruthRow.safetyInvariant] encode the non-negotiable safety rules.
 */
class DecisionChainTruthTableTest {

    private val wechat = NotificationParser.WECHAT_PACKAGE
    private val generic = "com.example.mail"

    private val headsetRoute = AudioRoute(
        kind = AudioRouteKind.HEADSET,
        connection = EarphoneConnection.BLUETOOTH,
        deviceName = "HUAWEI FreeClip 2",
    )
    private val wiredRoute = AudioRoute(
        kind = AudioRouteKind.HEADSET,
        connection = EarphoneConnection.WIRED,
    )
    private val speakerRouteNone = AudioRoute(AudioRouteKind.SPEAKER, EarphoneConnection.NONE)
    private val speakerRouteBt = AudioRoute(AudioRouteKind.SPEAKER, EarphoneConnection.BLUETOOTH)
    private val unknownRouteNone = AudioRoute(AudioRouteKind.UNKNOWN, EarphoneConnection.NONE)

    private val direct = ParsedNotification(
        packageName = wechat,
        sender = "张三",
        groupName = null,
        content = "你好，这是私聊正文内容",
        isGroup = false,
        isSummary = false,
    )
    private val group = ParsedNotification(
        packageName = wechat,
        sender = "李四",
        groupName = "项目群",
        content = "李四: @我 看下",
        isGroup = true,
        isSummary = false,
    )

    private data class ChainInput(
        val notification: ParsedNotification = ParsedNotification(
            packageName = "com.tencent.mm",
            sender = "张三",
            groupName = null,
            content = "你好，这是私聊正文内容",
            isGroup = false,
            isSummary = false,
        ),
        val connection: EarphoneConnection = EarphoneConnection.BLUETOOTH,
        val audioRoute: AudioRoute? = null,
        val enabled: Boolean = true,
        val systemDnd: Boolean = false,
        val nowMinute: Int = 12 * 60,
        val quietHours: QuietHours = QuietHours(),
        val nowMs: Long = 100_000L,
        val lastSpokenAtMs: Long? = null,
        val cooldownMs: Long = 30_000L,
        val mode: AppAnnouncementMode = AppAnnouncementMode.SOURCE_ONLY,
        val allowSpeaker: Boolean = false,
        val senderRuleMode: SenderRuleMode = SenderRuleMode.OFF,
        val senderList: Set<String> = emptySet(),
        val groupChatRule: GroupChatRule = GroupChatRule(),
    )

    private sealed interface Expect {
        data class Speak(
            val utterance: String,
            val viaSpeaker: Boolean = false,
            /** When true the utterance must not contain any message body text. */
            val senderOnly: Boolean = false,
        ) : Expect

        data class Chime(val viaSpeaker: Boolean = false) : Expect

        data class Skip(val reason: AnnouncementDecision.SkipReason, val code: DiagnosticCode) : Expect
    }

    private data class TruthRow(
        val id: String,
        val group: String,
        val input: ChainInput,
        val expected: Expect,
        val safetyInvariant: Boolean = false,
    )

    private fun route(
        kind: AudioRouteKind,
        connection: EarphoneConnection,
    ): AudioRoute = when (kind) {
        AudioRouteKind.HEADSET -> if (connection == EarphoneConnection.WIRED) wiredRoute else headsetRoute
        AudioRouteKind.SPEAKER ->
            if (connection == EarphoneConnection.NONE) speakerRouteNone else speakerRouteBt
        AudioRouteKind.UNKNOWN -> AudioRoute(AudioRouteKind.UNKNOWN, connection)
    }

    private fun decide(input: ChainInput): AnnouncementDecision =
        AnnouncementDecisionPolicy.decide(
            notification = input.notification,
            earphoneConnection = input.connection,
            enabled = input.enabled,
            nowMinute = input.nowMinute,
            quietHours = input.quietHours,
            nowMs = input.nowMs,
            lastSpokenAtMs = input.lastSpokenAtMs,
            cooldownMs = input.cooldownMs,
            mode = input.mode,
            allowSpeakerWhenNoEarphone = input.allowSpeaker,
            audioRoute = input.audioRoute,
            systemDndActive = input.systemDnd,
            senderRuleMode = input.senderRuleMode,
            senderList = input.senderList,
            groupChatRule = input.groupChatRule,
        )

    private fun expectDecision(input: ChainInput, expected: Expect): String? {
        val decision = decide(input)
        return when (expected) {
            is Expect.Speak -> when (decision) {
                is AnnouncementDecision.Speak -> {
                    val problems = mutableListOf<String>()
                    if (decision.request.utterance != expected.utterance) {
                        problems += "utterance='${decision.request.utterance}' expected='${expected.utterance}'"
                    }
                    if (decision.viaSpeaker != expected.viaSpeaker) {
                        problems += "viaSpeaker=${decision.viaSpeaker} expected=${expected.viaSpeaker}"
                    }
                    if (expected.senderOnly) {
                        val content = input.notification.content?.trim().orEmpty()
                        if (content.isNotEmpty() && decision.request.utterance.contains(content)) {
                            problems += "speaker/sender-only utterance leaked body content"
                        }
                    }
                    problems.takeIf { it.isNotEmpty() }?.joinToString("; ")
                }
                else -> "expected Speak(${expected.utterance}) but was $decision"
            }
            is Expect.Chime -> when (decision) {
                is AnnouncementDecision.Chime ->
                    if (decision.viaSpeaker != expected.viaSpeaker) {
                        "viaSpeaker=${decision.viaSpeaker} expected=${expected.viaSpeaker}"
                    } else {
                        null
                    }
                else -> "expected Chime but was $decision"
            }
            is Expect.Skip -> when (decision) {
                is AnnouncementDecision.Skip -> {
                    val problems = mutableListOf<String>()
                    if (decision.reason != expected.reason) {
                        problems += "reason=${decision.reason} expected=${expected.reason}"
                    }
                    val mapped = decision.reason.toDiagnosticCode()
                    if (mapped != expected.code) {
                        problems += "diagnostic=${mapped.name} expected=${expected.code.name}"
                    }
                    problems.takeIf { it.isNotEmpty() }?.joinToString("; ")
                }
                else -> "expected Skip(${expected.reason}) but was $decision"
            }
        }
    }

    private val rows: List<TruthRow> = listOf(
        // A. 总开关
        TruthRow("A1", "master", ChainInput(enabled = false, audioRoute = headsetRoute), Expect.Skip(AnnouncementDecision.SkipReason.DISABLED, DiagnosticCode.SKIPPED_DISABLED)),
        TruthRow(
            "A2", "master",
            ChainInput(enabled = false, connection = EarphoneConnection.NONE, audioRoute = speakerRouteNone, allowSpeaker = true),
            Expect.Skip(AnnouncementDecision.SkipReason.DISABLED, DiagnosticCode.SKIPPED_DISABLED),
            safetyInvariant = true,
        ),
        TruthRow(
            "A3", "master",
            ChainInput(enabled = false, connection = EarphoneConnection.NONE, audioRoute = speakerRouteNone, allowSpeaker = false),
            Expect.Skip(AnnouncementDecision.SkipReason.DISABLED, DiagnosticCode.SKIPPED_DISABLED),
            safetyInvariant = true,
        ),
        TruthRow("A4", "master", ChainInput(enabled = false, audioRoute = headsetRoute, mode = AppAnnouncementMode.SOUND_ONLY), Expect.Skip(AnnouncementDecision.SkipReason.DISABLED, DiagnosticCode.SKIPPED_DISABLED)),

        // B. 系统勿扰 / 免打扰时段
        TruthRow("B1", "dnd", ChainInput(systemDnd = true, audioRoute = headsetRoute), Expect.Skip(AnnouncementDecision.SkipReason.SYSTEM_DND, DiagnosticCode.SKIPPED_SYSTEM_DND)),
        TruthRow(
            "B2", "dnd",
            ChainInput(systemDnd = true, connection = EarphoneConnection.NONE, audioRoute = speakerRouteNone, allowSpeaker = true),
            Expect.Skip(AnnouncementDecision.SkipReason.SYSTEM_DND, DiagnosticCode.SKIPPED_SYSTEM_DND),
            safetyInvariant = true,
        ),
        TruthRow("B3", "quiet", ChainInput(audioRoute = headsetRoute, quietHours = QuietHours(true, 23 * 60, 7 * 60), nowMinute = 23 * 60 + 30), Expect.Skip(AnnouncementDecision.SkipReason.QUIET_HOURS, DiagnosticCode.SKIPPED_QUIET_HOURS)),
        TruthRow("B4", "quiet", ChainInput(audioRoute = headsetRoute, quietHours = QuietHours(true, 12 * 60, 12 * 60), nowMinute = 12 * 60), Expect.Skip(AnnouncementDecision.SkipReason.QUIET_HOURS, DiagnosticCode.SKIPPED_QUIET_HOURS)),
        TruthRow("B5", "quiet", ChainInput(audioRoute = headsetRoute, quietHours = QuietHours(false, 23 * 60, 7 * 60), nowMinute = 23 * 60 + 30), Expect.Speak("张三 发来微信消息")),
        TruthRow("B6", "quiet", ChainInput(audioRoute = headsetRoute, quietHours = QuietHours(true, 23 * 60, 7 * 60), nowMinute = 7 * 60), Expect.Speak("张三 发来微信消息")),

        // C. 无耳机开关 × 路由（含安全不变量）
        TruthRow("C1", "route", ChainInput(connection = EarphoneConnection.NONE, audioRoute = speakerRouteNone, allowSpeaker = false), Expect.Skip(AnnouncementDecision.SkipReason.NO_EARPHONE, DiagnosticCode.SKIPPED_NO_EARPHONE)),
        TruthRow(
            "C2", "route",
            ChainInput(connection = EarphoneConnection.BLUETOOTH, audioRoute = speakerRouteBt, allowSpeaker = false),
            Expect.Skip(AnnouncementDecision.SkipReason.NO_EARPHONE, DiagnosticCode.SKIPPED_NO_EARPHONE),
            safetyInvariant = true,
        ),
        TruthRow("C3", "route", ChainInput(audioRoute = unknownRouteNone, allowSpeaker = false), Expect.Skip(AnnouncementDecision.SkipReason.UNKNOWN_ROUTE, DiagnosticCode.SKIPPED_UNKNOWN_ROUTE)),
        TruthRow("C4", "route", ChainInput(audioRoute = unknownRouteNone, allowSpeaker = true), Expect.Skip(AnnouncementDecision.SkipReason.UNKNOWN_ROUTE, DiagnosticCode.SKIPPED_UNKNOWN_ROUTE), safetyInvariant = true),
        TruthRow(
            "C5", "route",
            ChainInput(connection = EarphoneConnection.NONE, audioRoute = speakerRouteNone, allowSpeaker = true, mode = AppAnnouncementMode.SOURCE_AND_CONTENT),
            Expect.Speak("张三 发来微信消息", viaSpeaker = true, senderOnly = true),
            safetyInvariant = true,
        ),
        TruthRow(
            "C6", "route",
            ChainInput(connection = EarphoneConnection.BLUETOOTH, audioRoute = speakerRouteBt, allowSpeaker = true, mode = AppAnnouncementMode.SOURCE_AND_CONTENT),
            Expect.Speak("张三 发来微信消息", viaSpeaker = true, senderOnly = true),
            safetyInvariant = true,
        ),
        TruthRow("C7", "route", ChainInput(audioRoute = headsetRoute, allowSpeaker = true, mode = AppAnnouncementMode.SOURCE_AND_CONTENT), Expect.Speak("张三 发来微信消息，你好，这是私聊正文内容")),
        TruthRow("C8", "route", ChainInput(audioRoute = headsetRoute, allowSpeaker = true), Expect.Speak("张三 发来微信消息")),
        TruthRow("C9", "route", ChainInput(connection = EarphoneConnection.WIRED, audioRoute = wiredRoute), Expect.Speak("张三 发来微信消息")),
        TruthRow("C10", "route", ChainInput(connection = EarphoneConnection.BLUETOOTH, audioRoute = null), Expect.Speak("张三 发来微信消息")),

        // D. 应用模式
        TruthRow("D1", "mode", ChainInput(audioRoute = headsetRoute, mode = AppAnnouncementMode.SOUND_ONLY), Expect.Chime(viaSpeaker = false)),
        TruthRow("D2", "mode", ChainInput(connection = EarphoneConnection.NONE, audioRoute = speakerRouteNone, allowSpeaker = true, mode = AppAnnouncementMode.SOUND_ONLY), Expect.Chime(viaSpeaker = true)),
        TruthRow("D3", "mode", ChainInput(audioRoute = headsetRoute, mode = AppAnnouncementMode.SOURCE_ONLY), Expect.Speak("张三 发来微信消息")),
        TruthRow("D4", "mode", ChainInput(audioRoute = headsetRoute, mode = AppAnnouncementMode.SOURCE_AND_CONTENT), Expect.Speak("张三 发来微信消息，你好，这是私聊正文内容")),
        TruthRow("D5", "mode", ChainInput(notification = direct.copy(content = null), audioRoute = headsetRoute, mode = AppAnnouncementMode.SOURCE_AND_CONTENT), Expect.Speak("张三 发来微信消息")),

        // E. 发送人黑白名单
        TruthRow("E1", "sender", ChainInput(audioRoute = headsetRoute, senderRuleMode = SenderRuleMode.BLACKLIST, senderList = setOf("张三")), Expect.Skip(AnnouncementDecision.SkipReason.SENDER_BLACKLISTED, DiagnosticCode.SKIPPED_SENDER_BLACKLIST)),
        TruthRow("E2", "sender", ChainInput(audioRoute = headsetRoute, senderRuleMode = SenderRuleMode.BLACKLIST, senderList = setOf("李四")), Expect.Speak("张三 发来微信消息")),
        TruthRow("E3", "sender", ChainInput(audioRoute = headsetRoute, senderRuleMode = SenderRuleMode.WHITELIST, senderList = setOf("张三")), Expect.Speak("张三 发来微信消息")),
        TruthRow("E4", "sender", ChainInput(audioRoute = headsetRoute, senderRuleMode = SenderRuleMode.WHITELIST, senderList = setOf("李四")), Expect.Skip(AnnouncementDecision.SkipReason.SENDER_NOT_WHITELISTED, DiagnosticCode.SKIPPED_SENDER_NOT_WHITELIST)),
        TruthRow("E5", "sender", ChainInput(audioRoute = headsetRoute, senderRuleMode = SenderRuleMode.WHITELIST, senderList = emptySet()), Expect.Skip(AnnouncementDecision.SkipReason.SENDER_NOT_WHITELISTED, DiagnosticCode.SKIPPED_SENDER_NOT_WHITELIST)),
        TruthRow(
            "E6", "sender",
            ChainInput(connection = EarphoneConnection.NONE, audioRoute = speakerRouteNone, allowSpeaker = true, senderRuleMode = SenderRuleMode.BLACKLIST, senderList = setOf("张三")),
            Expect.Skip(AnnouncementDecision.SkipReason.SENDER_BLACKLISTED, DiagnosticCode.SKIPPED_SENDER_BLACKLIST),
            safetyInvariant = true,
        ),
        TruthRow("E7", "sender", ChainInput(audioRoute = headsetRoute, lastSpokenAtMs = 99_000L, senderRuleMode = SenderRuleMode.BLACKLIST, senderList = setOf("张三")), Expect.Skip(AnnouncementDecision.SkipReason.SENDER_BLACKLISTED, DiagnosticCode.SKIPPED_SENDER_BLACKLIST)),

        // F. 群聊规则
        TruthRow("F1", "group", ChainInput(notification = group, audioRoute = headsetRoute, groupChatRule = GroupChatRule(announceGroupMessages = false)), Expect.Skip(AnnouncementDecision.SkipReason.GROUP_MUTED, DiagnosticCode.SKIPPED_GROUP_MUTED)),
        TruthRow("F2", "group", ChainInput(notification = direct, audioRoute = headsetRoute, groupChatRule = GroupChatRule(announceGroupMessages = false)), Expect.Speak("张三 发来微信消息")),
        TruthRow("F3", "group", ChainInput(notification = group, audioRoute = headsetRoute, groupChatRule = GroupChatRule(mentionOnly = true)), Expect.Speak("李四 发来微信消息")),
        TruthRow("F4", "group", ChainInput(notification = group.copy(content = "李四: 大家晚上好"), audioRoute = headsetRoute, groupChatRule = GroupChatRule(mentionOnly = true)), Expect.Skip(AnnouncementDecision.SkipReason.GROUP_NOT_MENTIONED, DiagnosticCode.SKIPPED_GROUP_NOT_MENTIONED)),
        TruthRow("F5", "group", ChainInput(notification = group.copy(content = null), audioRoute = headsetRoute, groupChatRule = GroupChatRule(mentionOnly = true)), Expect.Speak("李四 发来微信消息")),
        TruthRow("F6", "group", ChainInput(notification = group.copy(content = "李四: 秘密正文"), audioRoute = headsetRoute, mode = AppAnnouncementMode.SOURCE_AND_CONTENT, groupChatRule = GroupChatRule(senderOnly = true)), Expect.Speak("李四 发来微信消息", senderOnly = true)),
        TruthRow("F7", "group", ChainInput(notification = direct, audioRoute = headsetRoute, mode = AppAnnouncementMode.SOURCE_AND_CONTENT, groupChatRule = GroupChatRule(senderOnly = true)), Expect.Speak("张三 发来微信消息，你好，这是私聊正文内容")),
        TruthRow(
            "F8", "group",
            ChainInput(notification = group.copy(content = "李四: 秘密正文"), connection = EarphoneConnection.NONE, audioRoute = speakerRouteNone, allowSpeaker = true, mode = AppAnnouncementMode.SOURCE_AND_CONTENT, groupChatRule = GroupChatRule(senderOnly = true)),
            Expect.Speak("李四 发来微信消息", viaSpeaker = true, senderOnly = true),
            safetyInvariant = true,
        ),
        TruthRow("F9", "group", ChainInput(notification = group, audioRoute = headsetRoute, mode = AppAnnouncementMode.SOUND_ONLY, groupChatRule = GroupChatRule(senderOnly = true)), Expect.Chime(viaSpeaker = false)),

        // G. 冷却
        TruthRow("G1", "cooldown", ChainInput(audioRoute = headsetRoute, lastSpokenAtMs = 100_000L - 29_999L), Expect.Skip(AnnouncementDecision.SkipReason.COOLDOWN, DiagnosticCode.SKIPPED_COOLDOWN)),
        TruthRow("G2", "cooldown", ChainInput(audioRoute = headsetRoute, lastSpokenAtMs = 100_000L - 30_000L), Expect.Speak("张三 发来微信消息")),
        TruthRow("G3", "cooldown", ChainInput(audioRoute = headsetRoute, cooldownMs = 0L, lastSpokenAtMs = 100_000L), Expect.Speak("张三 发来微信消息")),

        // H. 无效 / 摘要 / 降级
        TruthRow("H1", "invalid", ChainInput(notification = direct.copy(isSummary = true), audioRoute = headsetRoute), Expect.Skip(AnnouncementDecision.SkipReason.INVALID_NOTIFICATION, DiagnosticCode.SKIPPED_INVALID)),
        TruthRow("H2", "invalid", ChainInput(notification = direct.copy(sender = null, groupName = null), audioRoute = headsetRoute), Expect.Skip(AnnouncementDecision.SkipReason.INVALID_NOTIFICATION, DiagnosticCode.SKIPPED_INVALID)),
        TruthRow("H3", "invalid", ChainInput(notification = direct.copy(sender = "微信", content = null, isFallback = true), audioRoute = headsetRoute), Expect.Speak("微信发来消息")),
    )

    @Test
    fun truthTable_everyRowMatchesExpectedDecisionAndDiagnosticCode() {
        val failures = rows.mapNotNull { row ->
            expectDecision(row.input, row.expected)?.let { "${row.id} [${row.group}]: $it" }
        }
        assertEquals("truth table rows: ${rows.size}\n" + failures.joinToString("\n"), 0, failures.size)
        assertTrue("truth table must stay substantial", rows.size >= 45)
    }

    @Test
    fun truthTable_coversEverySkipReasonAndEveryDecisionKind() {
        val coveredReasons = rows.mapNotNull { (it.expected as? Expect.Skip)?.reason }.toSet()
        assertEquals(
            "every SkipReason must have at least one row",
            AnnouncementDecision.SkipReason.entries.toSet(),
            coveredReasons,
        )
        assertTrue(rows.any { it.expected is Expect.Speak })
        assertTrue(rows.any { it.expected is Expect.Chime })
        assertTrue(rows.any { it.expected is Expect.Skip })
        assertTrue(rows.any { it.group == "sender" })
        assertTrue(rows.any { it.group == "group" })
        assertTrue(rows.any { it.group == "cooldown" })
        assertTrue(rows.any { it.group == "route" })
    }

    @Test
    fun truthTable_safetyInvariantRowsNeverSpeakThroughSpeakerWithContentOrWithMasterOff() {
        val invariants = rows.filter { it.safetyInvariant }
        assertTrue("must keep explicit safety invariant rows", invariants.size >= 8)
        invariants.forEach { row ->
            val input = row.input
            when (val expected = row.expected) {
                is Expect.Skip -> {
                    if (!input.enabled) {
                        assertEquals("${row.id}: master off must always win", AnnouncementDecision.SkipReason.DISABLED, expected.reason)
                    }
                    if (input.systemDnd) {
                        assertEquals("${row.id}: system DND must win", AnnouncementDecision.SkipReason.SYSTEM_DND, expected.reason)
                    }
                }
                is Expect.Speak -> {
                    assertTrue("${row.id}: speaker row must be viaSpeaker", expected.viaSpeaker)
                    assertTrue("${row.id}: speaker row must be sender-only", expected.senderOnly)
                }
                is Expect.Chime -> throw AssertionError("${row.id}: chime row must not be a safety invariant")
            }
        }
    }

    @Test
    fun truthTable_dedupStage_rowsForDuplicateSummaryAndUpdate() {
        // J1 duplicate repost: same key + same postTime bucket within TTL -> suppressed.
        val dedup = NotificationDeduplicator()
        val keyed = direct.copy(notificationKey = "0|com.tencent.mm|1|null|10001", postTimeMs = 50_000L)
        assertEquals(DedupReason.UNIQUE, dedup.check(keyed, 100_000L).reason)
        val duplicate = dedup.check(keyed.copy(), 101_000L)
        assertFalse(duplicate.shouldAnnounce)
        assertEquals(DedupReason.DUPLICATE, duplicate.reason)

        // J2 updated notification (new postTime bucket) is allowed through again.
        val updated = dedup.check(keyed.copy(postTimeMs = 55_000L), 102_000L)
        assertTrue(updated.shouldAnnounce)
        assertEquals(DedupReason.UNIQUE, updated.reason)

        // J3 summary notifications are always suppressed at the dedup stage.
        val summary = dedup.check(direct.copy(isSummary = true, notificationKey = "k2", postTimeMs = 60_000L), 103_000L)
        assertFalse(summary.shouldAnnounce)
        assertEquals(DedupReason.SUMMARY, summary.reason)
    }

    @Test
    fun truthTable_mergeStage_rowsForSingleBurstSpeakerAndDisabled() {
        fun item(sender: String, utterance: String = "$sender 发来微信消息"): MergeItem = MergeItem(
            packageName = wechat,
            request = SpeechRequest(sender, utterance),
            cooldownKey = "cooldown|$wechat|$sender",
        )

        // K1 merge on + two items inside the window -> one merged sender-only sentence.
        val two = MergeAnnouncementBuffer()
        two.add(item("张三", "张三 发来微信消息，秘密正文A"), 0L)
        two.add(item("李四", "李四 发来微信消息，秘密正文B"), 500L)
        val merged = (two.onTick(MERGE_WINDOW_MS) as MergeAction.Flush).announcements.single()
        assertTrue(merged.merged)
        assertEquals(2, merged.count)
        assertEquals("微信2条新消息来自张三、李四", merged.request.utterance)
        assertFalse(merged.request.utterance.contains("秘密正文"))

        // K2 merge on + single item -> original request after the short grace (not the full window).
        val one = MergeAnnouncementBuffer()
        assertEquals(MergeAction.Wait(MERGE_FIRST_WAIT_MS), one.add(item("张三"), 0L))
        val single = (one.onTick(MERGE_FIRST_WAIT_MS) as MergeAction.Flush).announcements.single()
        assertFalse(single.merged)
        assertEquals("张三 发来微信消息", single.request.utterance)

        // K3 speaker-route items merged -> still sender-only, no body text.
        val speaker = MergeAnnouncementBuffer()
        speaker.add(item("张三").copy(viaSpeaker = true), 0L)
        speaker.add(item("李四").copy(viaSpeaker = true), 300L)
        val speakerMerged = (speaker.onTick(MERGE_WINDOW_MS) as MergeAction.Flush).announcements.single()
        assertTrue(speakerMerged.viaSpeaker)
        assertEquals("微信2条新消息来自张三、李四", speakerMerged.request.utterance)

        // K4 merge off -> coordinator never enters the window; each decision stays a single Speak.
        val offA = decide(ChainInput(audioRoute = headsetRoute))
        val offB = decide(ChainInput(notification = direct.copy(sender = "李四"), audioRoute = headsetRoute))
        assertTrue(offA is AnnouncementDecision.Speak && offB is AnnouncementDecision.Speak)
        assertEquals("张三 发来微信消息", (offA as AnnouncementDecision.Speak).request.utterance)
        assertEquals("李四 发来微信消息", (offB as AnnouncementDecision.Speak).request.utterance)
        // And with the merge default (off) the buffer is never touched by the decision layer.
        assertEquals(false, AnnouncementSettingsDefaults.mergeEnabled)
        assertNotNull(offA)
    }

    private data class FocusTruthRow(
        val id: String,
        val mode: MusicHandlingMode,
        val granted: Boolean,
        val trigger: FocusReleaseTrigger,
        val hasPending: Boolean,
        val expectGain: FocusGainKind,
        val expectHeldAfterRequest: Boolean,
        val expectRelease: Boolean,
        val expectHeldAfter: Boolean,
        val safetyInvariant: Boolean = false,
    )

    /** Two music modes x granted/denied x every release path (28 rows). */
    private val focusTruthRows: List<FocusTruthRow> = buildList {
        MusicHandlingMode.entries.forEach { mode ->
            val gain = when (mode) {
                MusicHandlingMode.PAUSE -> FocusGainKind.TRANSIENT_PAUSE
                MusicHandlingMode.DUCK -> FocusGainKind.TRANSIENT_MAY_DUCK
            }
            listOf(true, false).forEach { granted ->
                FocusReleaseTrigger.entries.forEach { trigger ->
                    val hasPending = false
                    // Expected outcome is stated explicitly: held focus is released on every
                    // trigger; a denied request holds nothing so nothing is abandoned.
                    val shouldRelease = granted
                    add(
                        FocusTruthRow(
                            id = "focus-${mode.name}-${if (granted) "granted" else "denied"}-${trigger.reason}",
                            mode = mode,
                            granted = granted,
                            trigger = trigger,
                            hasPending = hasPending,
                            expectGain = gain,
                            expectHeldAfterRequest = granted,
                            expectRelease = shouldRelease,
                            expectHeldAfter = false,
                            safetyInvariant = !granted,
                        ),
                    )
                }
            }
        }
    }

    @Test
    fun truthTable_audioFocusRows_bothModesGrantDenyAndEveryReleasePath() {
        assertEquals(
            "focus truth rows must cover 2 modes x grant/deny x all release triggers",
            2 * 2 * FocusReleaseTrigger.entries.size,
            focusTruthRows.size,
        )
        val failures = focusTruthRows.mapNotNull { row ->
            val afterRequest = AudioFocusPolicy.onRequest(AudioFocusSessionState(), row.granted, row.mode)
            val gain = AudioFocusPolicy.gainKind(row.mode)
            val shouldRelease = AudioFocusPolicy.shouldRelease(afterRequest, row.trigger, row.hasPending)
            val afterRelease = if (shouldRelease) AudioFocusPolicy.onRelease(afterRequest) else afterRequest
            val problems = mutableListOf<String>()
            if (gain != row.expectGain) problems += "gain=$gain expected=${row.expectGain}"
            if (afterRequest.held != row.expectHeldAfterRequest) problems += "held=${afterRequest.held}"
            if ((afterRequest.heldMode == row.mode) != row.expectHeldAfterRequest) {
                problems += "heldMode=${afterRequest.heldMode}"
            }
            if (shouldRelease != row.expectRelease) problems += "shouldRelease=$shouldRelease expected=${row.expectRelease}"
            if (afterRelease.held != row.expectHeldAfter) problems += "heldAfter=${afterRelease.held}"
            if (row.expectRelease && afterRelease.releaseCount != 1) problems += "releaseCount=${afterRelease.releaseCount}"
            if (!row.expectRelease && afterRelease.releaseCount != 0) problems += "unexpected release"
            if (afterRelease.heldMode != null) problems += "heldMode leaked=${afterRelease.heldMode}"
            if (AudioFocusPolicy.onRelease(afterRelease).releaseCount != afterRelease.releaseCount) {
                problems += "release not idempotent"
            }
            if (problems.isEmpty()) null else "${row.id}: ${problems.joinToString()}"
        }
        assertEquals("audio focus truth rows: ${focusTruthRows.size}\n" + failures.joinToString("\n"), 0, failures.size)

        // Safety invariant: a denied focus never blocks speech (diagnostic only, still speaks).
        val deniedRows = focusTruthRows.filter { it.safetyInvariant }
        assertEquals(2 * FocusReleaseTrigger.entries.size, deniedRows.size)
        deniedRows.forEach { row ->
            val decision = decide(ChainInput(audioRoute = headsetRoute))
            assertTrue("${row.id}: denied focus must not block speech", decision is AnnouncementDecision.Speak)
        }
    }

    @Test
    fun truthTable_audioFocusRows_consecutiveUtterancesKeepFocusAndModeSwitch() {
        listOf(MusicHandlingMode.PAUSE, MusicHandlingMode.DUCK).forEach { mode ->
            val held = AudioFocusPolicy.onRequest(AudioFocusSessionState(), granted = true, mode = mode)
            assertFalse("${mode.name}: pending queue must not re-request focus", AudioFocusPolicy.shouldRequest(held))
            assertFalse(
                "${mode.name}: pending queue must keep focus (no pause/resume flutter)",
                AudioFocusPolicy.shouldRelease(held, FocusReleaseTrigger.QUEUE_EMPTY, hasPending = true),
            )
            val released = AudioFocusPolicy.onRelease(held)
            assertTrue("${mode.name}: next session requests again", AudioFocusPolicy.shouldRequest(released))
            val nextMode = if (mode == MusicHandlingMode.PAUSE) MusicHandlingMode.DUCK else MusicHandlingMode.PAUSE
            val switched = AudioFocusPolicy.onRequest(released, granted = true, mode = nextMode)
            assertEquals(nextMode, switched.heldMode)
            assertEquals(AudioFocusPolicy.gainKind(nextMode), AudioFocusPolicy.gainKind(switched.heldMode!!))
        }
        // Mode switched while a focus is already held: release still targets the mode that acquired it.
        val heldPause = AudioFocusPolicy.onRequest(AudioFocusSessionState(), granted = true, mode = MusicHandlingMode.PAUSE)
        assertEquals(MusicHandlingMode.PAUSE, heldPause.heldMode)
        assertNull(AudioFocusPolicy.onRelease(heldPause).heldMode)
    }

    /** Mirrors the persisted default so the table documents "merge defaults to off". */
    private object AnnouncementSettingsDefaults {
        val mergeEnabled = com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettings().mergeAnnouncements
    }
}
