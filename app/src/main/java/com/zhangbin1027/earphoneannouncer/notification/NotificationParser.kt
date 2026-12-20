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
    val tickerText: String? = null,
    val conversationTitle: String? = null,
    val isGroupSummary: Boolean = false,
    val templateClassName: String? = null,
    val messages: List<SnapshotMessage> = emptyList(),
    val people: List<String> = emptyList(),
)

/** One source field attempted during parsing. Only field name + technical outcome, never content. */
data class ParseAttempt(
    val source: String,
    val outcome: String,
)

/** Which notification field supplied the announced sender/source. Field names only, never content. */
enum class ParseSource(val fieldName: String) {
    EXTRA_TITLE("EXTRA_TITLE"),
    EXTRA_TITLE_BIG("EXTRA_TITLE_BIG"),
    EXTRA_SUB_TEXT("EXTRA_SUB_TEXT"),
    EXTRA_CONVERSATION_TITLE("EXTRA_CONVERSATION_TITLE"),
    MESSAGING_STYLE_SENDER("MessagingStyle.senderPerson.name"),
    EXTRA_PEOPLE_LIST("EXTRA_PEOPLE_LIST"),
    EXTRA_BIG_TEXT("EXTRA_BIG_TEXT"),
    EXTRA_TEXT("EXTRA_TEXT"),
    EXTRA_TICKER_TEXT("EXTRA_TICKER_TEXT"),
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
    val attempts: List<ParseAttempt> = emptyList(),
) {
    val hasSource: Boolean
        get() = !sender.isNullOrBlank() || !groupName.isNullOrBlank() || isFallback
}

object NotificationParser {
    const val WECHAT_PACKAGE = "com.tencent.mm"
    const val WECHAT_FALLBACK_SENDER = "微信"

    private val mergedCountPattern = Regex("^\\s*(?:\\[)?(\\d{1,4})\\s*条(?:\\])?")
    private val senderContentPattern = Regex("^\\s*([^:：\\r\\n]{1,80})\\s*[:：]\\s*(.+)$", RegexOption.DOT_MATCHES_ALL)

    // WeChat merged-summary body: "发送人[表情]发来2条消息" / "发送人[图片][表情]发来 12 条消息".
    private val bodySummarySenderPattern = Regex(
        "^\\s*([^\\r\\n]+?)(?:\\s*\\[[^\\]\\r\\n]{1,20}\\])*\\s*发来\\s*\\d{1,4}\\s*条消息\\s*$",
    )

    // WeChat body: "发送人: 内容" (half-width colon needs whitespace to avoid matching times like 10:30).
    private val bodyColonSenderPattern = Regex(
        "^\\s*([^:：\\r\\n]{1,80}?)\\s*(?:：\\s*|:\\s+)([\\s\\S]+?)\\s*$",
    )
    private val trailingMarkerPattern = Regex("(?:\\s*\\[[^\\]\\r\\n]{1,20}\\])+\\s*$")

    private data class Candidate(val value: String, val source: ParseSource)

    private data class BodySender(
        val sender: String,
        val content: String?,
        val source: ParseSource,
        val format: String,
    )

    fun parse(snapshot: NotificationSnapshot): ParsedNotification? {
        if (snapshot.packageName.isBlank()) return null
        return if (snapshot.packageName == WECHAT_PACKAGE) {
            parseWechat(snapshot)
        } else {
            parseGeneric(snapshot)
        }
    }

    private fun parseWechat(snapshot: NotificationSnapshot): ParsedNotification? {
        val attempts = mutableListOf<ParseAttempt>()
        val title = snapshot.title.clean()
        val titleBig = snapshot.titleBig.clean()
        val subText = snapshot.subText.clean()
        val conversationTitle = snapshot.conversationTitle.clean()
        val latestMessage = snapshot.messages.lastOrNull()
        val messageSender = latestMessage?.sender.clean()
        val peopleSender = snapshot.people.firstSenderName()
        val text = firstNonBlank(snapshot.bigText, snapshot.text, latestMessage?.text).clean()

        // WeChat merged/summary notifications still carry a sender in EXTRA_TEXT/BIG_TEXT
        // (or tickerText). They must not be skipped just because they are summaries.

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
            val groupNameSource = when {
                conversationTitle.isNotBlank() -> ParseSource.EXTRA_CONVERSATION_TITLE
                title.isNotBlank() && !isWechatAppTitle(title) -> ParseSource.EXTRA_TITLE
                subText.isNotBlank() -> ParseSource.EXTRA_SUB_TEXT
                else -> null
            }
            if (groupName.isNotBlank()) {
                attempts += ParseAttempt(groupNameSource?.fieldName ?: "GROUP_NAME", "hit(group_name)")
            } else {
                attempts += ParseAttempt("GROUP_NAME", "miss=empty")
                attempts += ParseAttempt("EXTRA_SUB_TEXT", "miss=group_marker")
            }

            val prefix = senderContentPattern.find(text)
            val prefixSender = prefix?.groupValues?.getOrNull(1).clean()
            var senderCandidate = evaluateSenderField(
                raw = prefixSender,
                source = ParseSource.EXTRA_TEXT_PREFIX,
                attempts = attempts,
            )
            val bodyMatch = if (prefix == null) {
                tryBodyFormat(snapshot.bigText, ParseSource.EXTRA_BIG_TEXT, attempts)
                    ?: tryBodyFormat(snapshot.text, ParseSource.EXTRA_TEXT, attempts)
            } else {
                null
            }
            if (senderCandidate == null && bodyMatch != null) {
                senderCandidate = senderCandidateOrNull(bodyMatch.sender, bodyMatch.source)
            }
            if (senderCandidate == null) {
                senderCandidate = evaluateSenderField(
                    raw = messageSender,
                    source = ParseSource.MESSAGING_STYLE_SENDER,
                    attempts = attempts,
                )
            }
            if (senderCandidate == null) {
                senderCandidate = evaluateSenderField(
                    raw = peopleSender,
                    source = ParseSource.EXTRA_PEOPLE_LIST,
                    attempts = attempts,
                )
            }

            if (senderCandidate != null || groupName.isNotBlank()) {
                val content = when {
                    prefix != null -> prefix.groupValues.getOrNull(2).clean()
                    bodyMatch != null -> bodyMatch.content
                    else -> text
                }
                val sourceField = senderCandidate?.source ?: groupNameSource
                return ParsedNotification(
                    packageName = snapshot.packageName,
                    sender = senderCandidate?.value,
                    groupName = groupName.takeIf { it.isNotBlank() },
                    content = content?.takeIf { it.isNotBlank() },
                    isGroup = true,
                    isSummary = false,
                    sourceField = sourceField,
                    attempts = attempts.toList(),
                )
            }
        }

        // 1) Original all-field resolution.
        val senderCandidate = listOf(
            title to ParseSource.EXTRA_TITLE,
            titleBig to ParseSource.EXTRA_TITLE_BIG,
            subText to ParseSource.EXTRA_SUB_TEXT,
            conversationTitle to ParseSource.EXTRA_CONVERSATION_TITLE,
            messageSender to ParseSource.MESSAGING_STYLE_SENDER,
            peopleSender to ParseSource.EXTRA_PEOPLE_LIST,
        ).firstNotNullOfOrNull { (raw, source) ->
            evaluateSenderField(raw, source, attempts)
        }
        if (senderCandidate != null) {
            return ParsedNotification(
                packageName = snapshot.packageName,
                sender = senderCandidate.value,
                groupName = null,
                content = text.takeIf { it.isNotBlank() },
                isGroup = false,
                isSummary = false,
                sourceField = senderCandidate.source,
                attempts = attempts.toList(),
            )
        }

        // 2) Sender hidden in body: "发送人[表情]发来N条消息" or "发送人: 内容".
        tryBodyFormat(snapshot.bigText, ParseSource.EXTRA_BIG_TEXT, attempts)?.let { parsed ->
            return wechatBodyResult(snapshot.packageName, parsed, attempts)
        }
        tryBodyFormat(snapshot.text, ParseSource.EXTRA_TEXT, attempts)?.let { parsed ->
            return wechatBodyResult(snapshot.packageName, parsed, attempts)
        }

        // 3) Same formats in tickerText as the last real source before fallback.
        tryBodyFormat(snapshot.tickerText, ParseSource.EXTRA_TICKER_TEXT, attempts)?.let { parsed ->
            return wechatBodyResult(snapshot.packageName, parsed, attempts)
        }

        // 4) Degrade: still announce a generic prompt, never skip and never read the body.
        return wechatFallback(snapshot.packageName, attempts)
    }

    private fun evaluateSenderField(
        raw: String?,
        source: ParseSource,
        attempts: MutableList<ParseAttempt>,
    ): Candidate? {
        val cleaned = raw.clean()
        val candidate = when {
            cleaned.isBlank() -> {
                attempts += ParseAttempt(source.fieldName, "miss=empty")
                null
            }
            isWechatAppTitle(cleaned) -> {
                attempts += ParseAttempt(source.fieldName, "miss=app_name")
                null
            }
            isExplicitGroupSubText(cleaned) -> {
                attempts += ParseAttempt(source.fieldName, "miss=group_marker")
                null
            }
            else -> {
                attempts += ParseAttempt(source.fieldName, "hit")
                Candidate(cleaned, source)
            }
        }
        return candidate
    }

    private fun wechatBodyResult(
        packageName: String,
        body: BodySender,
        attempts: List<ParseAttempt>,
    ): ParsedNotification = ParsedNotification(
        packageName = packageName,
        sender = body.sender,
        groupName = null,
        content = body.content,
        isGroup = false,
        isSummary = false,
        sourceField = body.source,
        attempts = attempts.toList(),
    )

    private fun tryBodyFormat(
        raw: String?,
        source: ParseSource,
        attempts: MutableList<ParseAttempt>,
    ): BodySender? {
        val text = raw.clean()
        if (text.isBlank()) {
            attempts += ParseAttempt(source.fieldName, "miss=empty")
            return null
        }
        val parsed = parseBodyFormat(text, source)
        if (parsed == null) {
            attempts += ParseAttempt(source.fieldName, "miss=no_format")
            return null
        }
        attempts += ParseAttempt(source.fieldName, "hit(${parsed.format})")
        return parsed
    }

    private fun parseBodyFormat(raw: String?, source: ParseSource): BodySender? {
        val text = raw.clean()
        if (text.isBlank()) return null

        bodySummarySenderPattern.find(text)?.let { match ->
            val sender = sanitizeSender(match.groupValues.getOrNull(1))
            if (sender != null) {
                return BodySender(sender = sender, content = null, source = source, format = "summary_body")
            }
        }
        bodyColonSenderPattern.find(text)?.let { match ->
            val sender = sanitizeSender(match.groupValues.getOrNull(1))
            val content = match.groupValues.getOrNull(2).clean().takeIf { it.isNotBlank() }
            if (sender != null) {
                return BodySender(sender = sender, content = content, source = source, format = "colon_body")
            }
        }
        return null
    }

    private fun sanitizeSender(raw: String?): String? {
        val cleaned = raw.clean().replace(trailingMarkerPattern, "").trim()
        if (cleaned.isBlank()) return null
        if (isWechatAppTitle(cleaned)) return null
        if (isExplicitGroupSubText(cleaned)) return null
        return cleaned
    }

    private fun wechatFallback(
        packageName: String,
        attempts: List<ParseAttempt>,
    ): ParsedNotification = ParsedNotification(
        packageName = packageName,
        sender = WECHAT_FALLBACK_SENDER,
        groupName = null,
        content = null,
        isGroup = false,
        isSummary = false,
        sourceField = ParseSource.WECHAT_FALLBACK,
        isFallback = true,
        attempts = attempts.toList(),
    )

    private fun parseGeneric(snapshot: NotificationSnapshot): ParsedNotification? {
        val attempts = mutableListOf<ParseAttempt>()
        val title = snapshot.title.clean()
        val titleBig = snapshot.titleBig.clean()
        val subText = snapshot.subText.clean()
        val latestMessage = snapshot.messages.lastOrNull()
        val messageSender = latestMessage?.sender.clean()
        val peopleSender = snapshot.people.firstSenderName()
        val text = firstNonBlank(snapshot.bigText, snapshot.text, latestMessage?.text).clean()
        val summary = snapshot.isGroupSummary ||
            isMergedSummary(title, titleBig, text, snapshot.templateClassName)
        val candidate = listOf(
            title to ParseSource.EXTRA_TITLE,
            titleBig to ParseSource.EXTRA_TITLE_BIG,
            subText to ParseSource.EXTRA_SUB_TEXT,
            messageSender to ParseSource.MESSAGING_STYLE_SENDER,
            peopleSender to ParseSource.EXTRA_PEOPLE_LIST,
        ).firstNotNullOfOrNull { (raw, source) ->
            evaluateSenderField(raw, source, attempts)
        }
        return ParsedNotification(
            packageName = snapshot.packageName,
            sender = candidate?.value,
            groupName = null,
            content = text.takeIf { it.isNotBlank() },
            isGroup = false,
            isSummary = summary,
            sourceField = candidate?.source,
            attempts = attempts.toList(),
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
