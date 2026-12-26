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
    /** StatusBarNotification.key, used only in memory for dedup; never persisted or logged. */
    val notificationKey: String? = null,
    /** StatusBarNotification.postTime (epoch ms), used only for the dedup postTime window. */
    val postTimeMs: Long = 0L,
    /** Notification title (in memory only), used as the last-resort hash source for dedup. */
    val title: String? = null,
) {
    val hasSource: Boolean
        get() = !sender.isNullOrBlank() || !groupName.isNullOrBlank() || isFallback
}

object NotificationParser {
    const val WECHAT_PACKAGE = "com.tencent.mm"
    const val WECHAT_FALLBACK_SENDER = "微信"

    /** Hard cap per notification text field before any regex runs (guards against pathological input). */
    const val MAX_FIELD_CHARS = 4_096

    /** Display names (sender / group) are capped so a malformed huge title can never be spoken whole. */
    const val MAX_SENDER_CHARS = 64

    /** In-memory content cap; spoken content is further limited to 40 chars by the decision layer. */
    const val MAX_CONTENT_CHARS = 2_000

    /** Detail lines inspected when recovering summary content. */
    const val MAX_DETAIL_LINES = 20

    private val CONTROL_CHARS = Regex("[\\u0000-\\u001F\\u007F\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2064]")
    private val WHITESPACE_RUN = Regex("\\s+")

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

    private const val SUMMARY_MARKER = "发来"

    private data class Candidate(val value: String, val source: ParseSource)

    private data class BodySender(
        val sender: String,
        val content: String?,
        val source: ParseSource,
        val format: String,
    )

    /**
     * Robust entry point: malformed or hostile fields never throw out of the parser and never
     * produce an unbounded sender/content. Unexpected failures degrade to null (the caller
     * records EXTRAS_MISSING and skips), never a crash of the listener service.
     */
    fun parse(snapshot: NotificationSnapshot): ParsedNotification? =
        runCatching { parseInternal(snapshot)?.hardened() }.getOrNull()

    private fun parseInternal(snapshot: NotificationSnapshot): ParsedNotification? {
        if (snapshot.packageName.isBlank()) return null
        return if (snapshot.packageName == WECHAT_PACKAGE) {
            parseWechat(snapshot)
        } else {
            parseGeneric(snapshot)
        }
    }

    /** Bounds and normalises every parsed field so downstream code only sees sane values. */
    private fun ParsedNotification.hardened(): ParsedNotification = copy(
        sender = sender?.let(::normalizeName)?.takeIf { it.isNotBlank() },
        groupName = groupName?.let(::normalizeName)?.takeIf { it.isNotBlank() },
        content = content?.take(MAX_CONTENT_CHARS)?.takeIf { it.isNotBlank() },
        title = title?.take(MAX_FIELD_CHARS),
    )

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
            val groupName = normalizeName(
                firstNonBlank(
                    conversationTitle,
                    title.takeIf { !isWechatAppTitle(it) },
                    subText.takeIf { !isExplicitGroupSubText(it) && !isWechatAppTitle(it) },
                ),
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

            // Prefix "发送人：内容" is a single-line format. When EXTRA_BIG_TEXT holds multi-line
            // details, let parseWechatBody handle the summary/colon lines instead of letting
            // the greedy prefix capture following lines as content.
            val prefixText = snapshot.text.clean().ifBlank { snapshot.bigText.clean() }
            val prefix = if ('\n' !in prefixText && '\r' !in prefixText) {
                senderContentPattern.find(prefixText)
            } else {
                null
            }
            val prefixSender = prefix?.groupValues?.getOrNull(1).clean()
            var senderCandidate = evaluateSenderField(
                raw = prefixSender,
                source = ParseSource.EXTRA_TEXT_PREFIX,
                attempts = attempts,
            )
            val bodyMatch = if (prefix == null) {
                parseWechatBody(snapshot, attempts)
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
        // Summary format is tried across bigText/text/ticker first so a summary sender is not
        // shadowed by a colon-formatted detail line in EXTRA_BIG_TEXT.
        parseWechatBody(snapshot, attempts)?.let { parsed ->
            return wechatBodyResult(snapshot.packageName, parsed, attempts)
        }

        // 4) Degrade: still announce a generic prompt, never skip and never read the body.
        return wechatFallback(snapshot.packageName, attempts)
    }

    /**
     * 2a) Summary format "发送人[表情]发来N条消息" in bigText/text/ticker.
     * 2b) Colon format "发送人: 内容" in bigText/text/ticker.
     * Summary bodies carry no real message text, so [extractSummaryContent] fills content
     * from EXTRA_BIG_TEXT detail lines, tickerText or MessagingStyle messages when available.
     */
    private fun parseWechatBody(
        snapshot: NotificationSnapshot,
        attempts: MutableList<ParseAttempt>,
    ): BodySender? {
        val fields = listOf(
            snapshot.bigText to ParseSource.EXTRA_BIG_TEXT,
            snapshot.text to ParseSource.EXTRA_TEXT,
            snapshot.tickerText to ParseSource.EXTRA_TICKER_TEXT,
        )
        fields.forEach { (raw, source) ->
            trySummaryFormat(raw, source, attempts)?.let { parsed ->
                return parsed.copy(content = extractSummaryContent(snapshot, parsed.sender))
            }
        }
        fields.forEach { (raw, source) ->
            tryColonFormat(raw, source, attempts)?.let { return it }
        }
        return null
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

    private fun trySummaryFormat(
        raw: String?,
        source: ParseSource,
        attempts: MutableList<ParseAttempt>,
    ): BodySender? {
        val text = raw.clean()
        if (text.isBlank()) {
            attempts += ParseAttempt(source.fieldName, "miss=empty")
            return null
        }
        // Cheap guard before the summary regex: no marker word, no match. Also keeps
        // pathological bracket/space runs from ever reaching the backtracking pattern.
        if (!text.contains(SUMMARY_MARKER)) return null
        val parsed = parseSummaryBody(text, source) ?: return null
        attempts += ParseAttempt(source.fieldName, "hit(${parsed.format})")
        return parsed
    }

    private fun tryColonFormat(
        raw: String?,
        source: ParseSource,
        attempts: MutableList<ParseAttempt>,
    ): BodySender? {
        val text = raw.clean()
        // Blank fields were already logged as miss=empty by trySummaryFormat.
        if (text.isBlank()) return null
        val parsed = parseColonBody(text, source)
        if (parsed == null) {
            attempts += ParseAttempt(source.fieldName, "miss=no_format")
            return null
        }
        attempts += ParseAttempt(source.fieldName, "hit(${parsed.format})")
        return parsed
    }

    private fun parseSummaryBody(raw: String, source: ParseSource): BodySender? {
        val firstLine = raw.clean().lines().map { it.trim() }.firstOrNull { it.isNotEmpty() }
            ?: return null
        val match = bodySummarySenderPattern.find(firstLine) ?: return null
        val sender = sanitizeSender(match.groupValues.getOrNull(1)) ?: return null
        return BodySender(sender = sender, content = null, source = source, format = "summary_body")
    }

    private data class ColonLine(val sender: String, val content: String?)

    private fun parseColonLine(text: String): ColonLine? {
        val match = bodyColonSenderPattern.find(text) ?: return null
        val sender = sanitizeSender(match.groupValues.getOrNull(1)) ?: return null
        val content = match.groupValues.getOrNull(2).clean().takeIf { it.isNotBlank() }
        return ColonLine(sender = sender, content = content)
    }

    private fun parseColonBody(raw: String, source: ParseSource): BodySender? {
        val lines = raw.clean().lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        val first = parseColonLine(lines.first()) ?: return null
        val content = if (lines.size > 1) {
            extractContentFromDetailText(lines.joinToString("\n"), first.sender) ?: first.content
        } else {
            first.content
        }
        return BodySender(
            sender = first.sender,
            content = content,
            source = source,
            format = "colon_body",
        )
    }

    /**
     * Summary notifications ("张三[表情]发来2条消息") carry no message body. Recover the
     * actual message text in memory from EXTRA_BIG_TEXT detail lines, then tickerText, then
     * the latest MessagingStyle message. Never used by source-only mode or written to logs.
     */
    private fun extractSummaryContent(snapshot: NotificationSnapshot, senderHint: String): String? {
        extractContentFromDetailText(snapshot.bigText, senderHint)?.let { return it }
        extractContentFromDetailText(snapshot.tickerText, senderHint)?.let { return it }
        val message = snapshot.messages.lastOrNull()?.text.clean()
        if (message.isNotBlank() &&
            message != senderHint &&
            !isWechatAppTitle(message) &&
            (!message.contains(SUMMARY_MARKER) || bodySummarySenderPattern.find(message) == null) &&
            !isExplicitGroupSubText(message)
        ) {
            return message
        }
        return null
    }

    private fun extractContentFromDetailText(raw: String?, senderHint: String?): String? {
        val text = raw.clean()
        if (text.isBlank()) return null
        val pieces = mutableListOf<String>()
        text.split('\n', '\r').take(MAX_DETAIL_LINES).forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            if (bodySummarySenderPattern.find(line) != null) return@forEach
            if (mergedCountPattern.containsMatchIn(line) && line.length <= 12) return@forEach
            if (isWechatAppTitle(line)) return@forEach
            if (isExplicitGroupSubText(line)) return@forEach
            if (!senderHint.isNullOrBlank() && line == senderHint) return@forEach
            val colon = parseColonLine(line)
            val piece = if (colon != null) colon.content.orEmpty() else line
            if (piece.isNotBlank()) pieces += piece
        }
        return pieces.joinToString("；").take(MAX_CONTENT_CHARS).takeIf { it.isNotBlank() }
    }

    private fun sanitizeSender(raw: String?): String? {
        // Bound before the trailing-marker regex; the final name is capped far below this.
        val cleaned = raw.clean().take(MAX_SENDER_CHARS * 4).replace(trailingMarkerPattern, "").trim()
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

    private fun String?.clean(): String = this?.trim().orEmpty().take(MAX_FIELD_CHARS)

    /** Collapses control/zero-width characters and whitespace runs, then caps the display name. */
    private fun normalizeName(raw: String): String {
        val cleaned = raw.replace(CONTROL_CHARS, " ").replace(WHITESPACE_RUN, " ").trim()
        return cleaned.take(MAX_SENDER_CHARS).trim()
    }
}
