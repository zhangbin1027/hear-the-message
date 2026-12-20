package com.zhangbin1027.earphoneannouncer.notification

/**
 * An in-memory snapshot of notification fields needed by the parser.
 * Notification text is deliberately not persisted or logged.
 */
data class SnapshotMessage(
    val sender: String? = null,
    val text: String? = null,
)

data class NotificationSnapshot(
    val packageName: String,
    val title: String? = null,
    val text: String? = null,
    val bigText: String? = null,
    val subText: String? = null,
    val conversationTitle: String? = null,
    val isGroupSummary: Boolean = false,
    val templateClassName: String? = null,
    val messages: List<SnapshotMessage> = emptyList(),
)

data class ParsedNotification(
    val packageName: String,
    val sender: String?,
    val groupName: String?,
    val content: String?,
    val isGroup: Boolean,
    val isSummary: Boolean,
) {
    val hasSource: Boolean
        get() = !sender.isNullOrBlank() || !groupName.isNullOrBlank()
}

object NotificationParser {
    const val WECHAT_PACKAGE = "com.tencent.mm"

    private val mergedCountPattern = Regex("^\\s*(?:\\[)?(\\d{1,4})\\s*条(?:\\])?")
    private val senderContentPattern = Regex("^\\s*([^:：]{1,80})\\s*[:：]\\s*(.+)$", RegexOption.DOT_MATCHES_ALL)

    fun parse(snapshot: NotificationSnapshot): ParsedNotification? {
        if (snapshot.packageName.isBlank()) return null
        return if (snapshot.packageName == WECHAT_PACKAGE) {
            parseWechat(snapshot)
        } else {
            parseGeneric(snapshot)
        }
    }

    private fun parseWechat(snapshot: NotificationSnapshot): ParsedNotification? {
        val title = snapshot.title.clean()
        val latestMessage = snapshot.messages.lastOrNull()
        val messageSender = latestMessage?.sender.clean()
        val text = firstNonBlank(snapshot.bigText, snapshot.text, latestMessage?.text).clean()
        val conversationTitle = snapshot.conversationTitle.clean()
        val subText = snapshot.subText.clean()
        val summary = snapshot.isGroupSummary || isMergedSummary(title, text, snapshot.templateClassName)
        val explicitGroup = conversationTitle.isNotBlank() || isExplicitGroupSubText(subText)
        val prefix = if (explicitGroup) senderContentPattern.find(text) else null
        val prefixSender = prefix?.groupValues?.getOrNull(1).clean()
        val content = if (prefix != null) {
            prefix.groupValues.getOrNull(2).clean()
        } else {
            text
        }
        val groupName = when {
            conversationTitle.isNotBlank() -> conversationTitle
            explicitGroup -> firstNonBlank(title, subText)
            else -> null
        }
        val isGroup = !groupName.isNullOrBlank()
        val sender = when {
            summary -> null
            isGroup -> prefixSender.takeIf { it.isNotBlank() }
                ?: messageSender.takeIf { it.isNotBlank() }
            title.isNotBlank() && !isWechatAppTitle(title) -> title
            // MessagingStyle fallback: only when the title is empty or the app name itself,
            // so message bodies are never promoted to a sender name.
            messageSender.isNotBlank() -> messageSender
            else -> prefixSender.takeIf { it.isNotBlank() }
        }

        return ParsedNotification(
            packageName = snapshot.packageName,
            sender = sender,
            groupName = groupName,
            content = content.takeIf { it.isNotBlank() },
            isGroup = isGroup,
            isSummary = summary,
        )
    }

    private fun parseGeneric(snapshot: NotificationSnapshot): ParsedNotification? {
        val title = snapshot.title.clean()
        val subText = snapshot.subText.clean()
        val latestMessage = snapshot.messages.lastOrNull()
        val text = firstNonBlank(snapshot.bigText, snapshot.text, latestMessage?.text).clean()
        val summary = snapshot.isGroupSummary || isMergedSummary(title, text, snapshot.templateClassName)
        val source = firstNonBlank(title, subText, latestMessage?.sender)
        return ParsedNotification(
            packageName = snapshot.packageName,
            sender = source.takeIf { it.isNotBlank() },
            groupName = null,
            content = text.takeIf { it.isNotBlank() },
            isGroup = false,
            isSummary = summary,
        )
    }

    private fun isMergedSummary(title: String, text: String, templateClassName: String?): Boolean {
        return mergedCountPattern.containsMatchIn(title) ||
            mergedCountPattern.containsMatchIn(text) ||
            templateClassName?.contains("InboxStyle", ignoreCase = true) == true
    }

    private fun isExplicitGroupSubText(subText: String): Boolean {
        return subText.contains("群聊") ||
            subText.contains("群组") ||
            subText.contains("group chat", ignoreCase = true)
    }

    private fun isWechatAppTitle(value: String): Boolean {
        return value.equals("微信", ignoreCase = true) || value.equals("WeChat", ignoreCase = true)
    }

    private fun firstNonBlank(vararg values: String?): String {
        return values.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
    }

    private fun String?.clean(): String = this?.trim().orEmpty()
}
