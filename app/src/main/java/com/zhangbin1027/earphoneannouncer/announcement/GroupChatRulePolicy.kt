package com.zhangbin1027.earphoneannouncer.announcement

import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import com.zhangbin1027.earphoneannouncer.settings.GroupChatRule

/** Result of the best-effort "@我" detection on a group notification's text. */
enum class GroupMentionState {
    MENTIONED,
    NOT_MENTIONED,

    /** No text to inspect (content missing / hidden): the mention cannot be judged. */
    UNKNOWN,
}

/**
 * Honest, best-effort mention detection. We can only read what the notification exposes and we
 * do NOT know the user's WeChat nickname, so only the literal markers "@我" / "有人@我" can be
 * recognised. An "@昵称" mention may be missed; when the text is unavailable the state is
 * [GroupMentionState.UNKNOWN] and callers degrade to announcing normally instead of pretending.
 */
object GroupMentionPolicy {
    fun detect(content: String?): GroupMentionState {
        val text = content?.trim().orEmpty()
        if (text.isEmpty()) return GroupMentionState.UNKNOWN
        return if (text.contains("@我") || text.contains("有人@我")) {
            GroupMentionState.MENTIONED
        } else {
            GroupMentionState.NOT_MENTIONED
        }
    }
}

enum class GroupRuleOutcome {
    ALLOW,
    SKIP_MUTED,
    SKIP_NOT_MENTIONED,
}

data class GroupRuleResult(
    val outcome: GroupRuleOutcome,
    /** Non-null only when the mention filter ran (group message + mentionOnly enabled). */
    val mention: GroupMentionState? = null,
)

/**
 * Pure group-chat rule policy. Group detection itself is done by the parser (conversation
 * title / group marker in sub-text); when a notification is not recognised as a group message
 * it is treated as a normal message and none of these rules apply.
 */
object GroupChatRulePolicy {
    fun evaluate(notification: ParsedNotification, rule: GroupChatRule): GroupRuleResult {
        if (!notification.isGroup) return GroupRuleResult(GroupRuleOutcome.ALLOW)
        if (!rule.announceGroupMessages) {
            return GroupRuleResult(GroupRuleOutcome.SKIP_MUTED)
        }
        if (rule.mentionOnly) {
            val state = GroupMentionPolicy.detect(notification.content)
            return when (state) {
                GroupMentionState.MENTIONED -> GroupRuleResult(GroupRuleOutcome.ALLOW, state)
                GroupMentionState.NOT_MENTIONED ->
                    GroupRuleResult(GroupRuleOutcome.SKIP_NOT_MENTIONED, state)
                // Cannot judge without text: degrade to normal group handling, never fake a filter.
                GroupMentionState.UNKNOWN -> GroupRuleResult(GroupRuleOutcome.ALLOW, state)
            }
        }
        return GroupRuleResult(GroupRuleOutcome.ALLOW)
    }
}
