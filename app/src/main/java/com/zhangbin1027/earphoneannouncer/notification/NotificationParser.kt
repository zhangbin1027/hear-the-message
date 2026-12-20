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
    val titleBig: String? = null,
    val text: String? = null,
    val bigText: String? = null,
    val subText: String? = null,
    val conversationTitle: String? = null,
    val isGroupSummary: Boolean = false,
    val templateClassName: String? = null,
    val messages: List<SnapshotMessage> = emptyList(),
    val people: List<String> = emptyList(),
)

/** Which notification field supplied the announced sender/source. Field names only, never content. */
enum class ParseSource(val fieldName: String) {
    EXTRA_TITLE("EXTRA_TITLE"),
    EXTRA_TITLE_BIG("EXTRA_TITLE_BIG"),
    EXTRA_SUB_TEXT("EXTRA_SUB_TEXT"),
    EXTRA_CONVERSATION_TITLE("EXTRA_CONVERSATION_TITLE"),
    MESSAGING_STYLE_SENDER("MessagingStyle.senderPerson.name"),
    EXTRA_PEOPLE_LIST("EXTRA_PEOPLE_LIST"),
    EXTRA_TEXT_PREFIX("EXTRA_TEXT_PREFIX"),
    WECHAT_FALLBACK("WECHAT_FALLBACK"),
}

data class ParsedNotification(
    val packageName: String,
    val sender: String?,
    val groupName: String?,
    val content: String?,
    val isGroup: Boolean,
    val isSummary: Boolean,
    val sourceField: ParseSource? = null,
    val isFallback: Boolean = false,
) {
    val hasSource: Boolean
        get() = !sender.isNullOrBlank() || !groupName.isNullOrBlank() || isFallback
}

object NotificationParser {
    const val WECHAT_PACKAGE = "com.tencent.mm"
    const val WECHAT_FALLBACK_SENDER = "微信"

    private val mergedCountPattern = Regex("^\\s*(?:\\[)?(\\d{1,4})\\s*条(?:\\])?")
    private val senderContentPattern = Regex("^\\s*([^:：]{1,80})\\s*[:：]\\s*(.+)$", RegexOption.DOT_MATCHES_ALL)

    private data class Candidate(val value: String, val source: ParseSource)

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
        val titleBig = snapshot.titleBig.clean()
        val subText = snapshot.subText.clean()
        val conversationTitle = snapshot.conversationTitle.clean()
        val latestMessage = snapshot.messages.lastOrNull()
        val messageSender = latestMessage?.sender.clean()
        val peopleSender = snapshot.people.firstSenderName()
        val text = firstNonBlank(snapshot.bigText, snapshot.text, latestMessage?.text).clean()
        val summary = snapshot.isGroupSummary ||
            isMergedSummary(title, titleBig, text, snapshot.templateClassName)
        if (summary) {
            return ParsedNotification(
                packageName = snapshot.packageName,
                sender = null,
                groupName = null,
                content = text.takeIf { it.isNotBlank() },
                isGroup = false,
                isSummary = true,
            )
        }

        // In a group, conversationTitle/subText identify the group; the title is the group name.
        // If the title is only the app name ("微信"), conversationTitle may be the contact name.
        val explicitGroup = isExplicitGroupSubText(subText) ||
            (conversationTitle.isNotBlank() && title.isNotBlank() && !isWechatAppTitle(title))

        if (explicitGroup) {
            val groupName = firstNonBlank(
                conversationTitle,
                title.takeIf { !isWechatAppTitle(it) },
                subText.takeIf { !isExplicitGroupSubText(it) && !isWechatAppTitle(it) },
            )
            val prefix = senderContentPattern.find(text)
            val prefixSender = prefix?.groupValues?.getOrNull(1).clean()
            val content = if (prefix != null) {
                prefix.groupValues.getOrNull(2).clean()
            } else {
                text
            }
            val senderCandidate = listOfNotNull(
                senderCandidateOrNull(prefixSender, ParseSource.EXTRA_TEXT_PREFIX),
                senderCandidateOrNull(messageSender, ParseSource.MESSAGING_STYLE_SENDER),
                senderCandidateOrNull(peopleSender, ParseSource.EXTRA_PEOPLE_LIST),
            ).firstOrNull()
            if (senderCandidate == null && groupName.isBlank()) {
                return wechatFallback(snapshot.packageName)
            }
            val sourceField = senderCandidate?.source ?: when {
                conversationTitle.isNotBlank() -> ParseSource.EXTRA_CONVERSATION_TITLE
                title.isNotBlank() && !isWechatAppTitle(title) -> ParseSource.EXTRA_TITLE
                subText.isNotBlank() -> ParseSource.EXTRA_SUB_TEXT
                else -> null
            }
            return ParsedNotification(
                packageName = snapshot.packageName,
                sender = senderCandidate?.value,
                groupName = groupName.takeIf { it.isNotBlank() },
                content = content.takeIf { it.isNotBlank() },
                isGroup = true,
                isSummary = false,
                sourceField = sourceField,
            )
        }

        val senderCandidate = listOfNotNull(
            senderCandidateOrNull(title, ParseSource.EXTRA_TITLE),
            senderCandidateOrNull(titleBig, ParseSource.EXTRA_TITLE_BIG),
            senderCandidateOrNull(subText, ParseSource.EXTRA_SUB_TEXT),
            senderCandidateOrNull(conversationTitle, ParseSource.EXTRA_CONVERSATION_TITLE),
            senderCandidateOrNull(messageSender, ParseSource.MESSAGING_STYLE_SENDER),
            senderCandidateOrNull(peopleSender, ParseSource.EXTRA_PEOPLE_LIST),
        ).firstOrNull()
            ?: return wechatFallback(snapshot.packageName)

        return ParsedNotification(
            packageName = snapshot.packageName,
            sender = senderCandidate.value,
            groupName = null,
            content = text.takeIf { it.isNotBlank() },
            isGroup = false,
            isSummary = false,
            sourceField = senderCandidate.source,
        )
    }

    private fun wechatFallback(packageName: String): ParsedNotification = ParsedNotification(
        packageName = packageName,
        sender = WECHAT_FALLBACK_SENDER,
        groupName = null,
        content = null,
        isGroup = false,
        isSummary = false,
        sourceField = ParseSource.WECHAT_FALLBACK,
        isFallback = true,
    )

    private fun parseGeneric(snapshot: NotificationSnapshot): ParsedNotification? {
        val title = snapshot.title.clean()
        val titleBig = snapshot.titleBig.clean()
        val subText = snapshot.subText.clean()
        val latestMessage = snapshot.messages.lastOrNull()
        val messageSender = latestMessage?.sender.clean()
        val peopleSender = snapshot.people.firstSenderName()
        val text = firstNonBlank(snapshot.bigText, snapshot.text, latestMessage?.text).clean()
        val summary = snapshot.isGroupSummary ||
            isMergedSummary(title, titleBig, text, snapshot.templateClassName)
        val candidate = listOfNotNull(
            senderCandidateOrNull(title, ParseSource.EXTRA_TITLE),
            senderCandidateOrNull(titleBig, ParseSource.EXTRA_TITLE_BIG),
            senderCandidateOrNull(subText, ParseSource.EXTRA_SUB_TEXT),
            senderCandidateOrNull(messageSender, ParseSource.MESSAGING_STYLE_SENDER),
            senderCandidateOrNull(peopleSender, ParseSource.EXTRA_PEOPLE_LIST),
        ).firstOrNull()
        return ParsedNotification(
            packageName = snapshot.packageName,
            sender = candidate?.value,
            groupName = null,
            content = text.takeIf { it.isNotBlank() },
            isGroup = false,
            isSummary = summary,
            sourceField = candidate?.source,
        )
    }

    private fun senderCandidateOrNull(value: String?, source: ParseSource): Candidate? {
        val cleaned = value.clean()
        if (cleaned.isBlank()) return null
        if (isWechatAppTitle(cleaned)) return null
        if (isExplicitGroupSubText(cleaned)) return null
        return Candidate(cleaned, source)
    }

    private fun isMergedSummary(
        title: String,
        titleBig: String,
        text: String,
        templateClassName: String?,
    ): Boolean {
        return mergedCountPattern.containsMatchIn(title) ||
            mergedCountPattern.containsMatchIn(titleBig) ||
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

    private fun List<String>.firstSenderName(): String =
        firstOrNull { it.isNotBlank() }?.trim().orEmpty()

    private fun firstNonBlank(vararg values: String?): String {
        return values.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
    }

    private fun String?.clean(): String = this?.trim().orEmpty()
}
