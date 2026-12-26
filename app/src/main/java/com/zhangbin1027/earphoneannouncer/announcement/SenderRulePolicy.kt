package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsPolicy
import com.zhangbin1027.earphoneannouncer.settings.SenderRuleMode

enum class SenderRuleOutcome {
    ALLOW,
    BLOCKED_BLACKLIST,
    BLOCKED_NOT_WHITELISTED,
}

/**
 * Pure sender name-list policy. Matches the displayed sender name (the same string that is
 * announced): the parsed sender, or the group name when a group notification carries no sender.
 * Names are user-entered settings stored locally; callers must never log them, only the outcome.
 */
object SenderRulePolicy {
    /** The display name a rule is matched against; null when nothing could be parsed. */
    fun matchName(notification: ParsedNotification): String? =
        notification.sender?.trim()?.takeIf { it.isNotEmpty() }
            ?: notification.groupName?.trim()?.takeIf { it.isNotEmpty() }

    fun evaluate(
        notification: ParsedNotification,
        mode: SenderRuleMode,
        senderList: Set<String>,
    ): SenderRuleOutcome {
        if (mode == SenderRuleMode.OFF) return SenderRuleOutcome.ALLOW
        val name = matchName(notification)
        val normalized = name?.let(AnnouncementSettingsPolicy::sanitizeSenderName).orEmpty()
        val entries = senderList.asSequence()
            .map(AnnouncementSettingsPolicy::sanitizeSenderName)
            .filter { it.isNotEmpty() }
            .toSet()
        val hit = normalized.isNotEmpty() && normalized in entries
        return when (mode) {
            SenderRuleMode.OFF -> SenderRuleOutcome.ALLOW
            SenderRuleMode.BLACKLIST ->
                if (hit) SenderRuleOutcome.BLOCKED_BLACKLIST else SenderRuleOutcome.ALLOW
            SenderRuleMode.WHITELIST ->
                // Fail closed: with an empty list (or no parsed name) nobody is on the whitelist.
                if (hit) SenderRuleOutcome.ALLOW else SenderRuleOutcome.BLOCKED_NOT_WHITELISTED
        }
    }
}
