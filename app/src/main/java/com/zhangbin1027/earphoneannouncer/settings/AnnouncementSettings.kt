package com.zhangbin1027.earphoneannouncer.settings

import com.zhangbin1027.earphoneannouncer.announcement.QuietHours

/** Sender name-list mode. OFF keeps every sender; the other two filter by display name. */
enum class SenderRuleMode { OFF, BLACKLIST, WHITELIST }

/**
 * How announcement playback treats music that is currently playing.
 * PAUSE requests AUDIOFOCUS_GAIN_TRANSIENT (music pauses, resumes on abandon); DUCK keeps the
 * previous AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK behaviour.
 */
enum class MusicHandlingMode { PAUSE, DUCK }

/** Group-chat rules; defaults preserve the pre-UI-2 behaviour (group messages announced normally). */
data class GroupChatRule(
    /** Master switch for group messages. Off = group messages are never announced. */
    val announceGroupMessages: Boolean = true,
    /** Only announce group messages whose text contains an @我 marker (best effort, see policy). */
    val mentionOnly: Boolean = false,
    /** Announce group messages as sender-only, never reading message content. */
    val senderOnly: Boolean = false,
)

/** Persistable user settings; notification text is intentionally absent. */
data class AnnouncementSettings(
    val enabled: Boolean = AnnouncementSettingsPolicy.DEFAULT_ENABLED,
    val speechRate: Float = AnnouncementSettingsPolicy.DEFAULT_SPEECH_RATE,
    val cooldownMs: Long = AnnouncementSettingsPolicy.DEFAULT_COOLDOWN_MS,
    val quietHours: QuietHours = QuietHours(
        startMinute = AnnouncementSettingsPolicy.DEFAULT_QUIET_START_MINUTE,
        endMinute = AnnouncementSettingsPolicy.DEFAULT_QUIET_END_MINUTE,
    ),
    /** Off by default: no speaker playback unless the user explicitly confirms the warning. */
    val allowSpeakerWhenNoEarphone: Boolean = AnnouncementSettingsPolicy.DEFAULT_ALLOW_SPEAKER,
    /** Pause music (default) or duck it while speaking; persisted, replaced the old duck toggle. */
    val musicHandling: MusicHandlingMode = AnnouncementSettingsPolicy.DEFAULT_MUSIC_HANDLING,
    /** Sender black/white list; off by default. Names are user-entered settings stored locally only. */
    val senderRuleMode: SenderRuleMode = AnnouncementSettingsPolicy.DEFAULT_SENDER_RULE_MODE,
    val senderList: Set<String> = emptySet(),
    val groupChatRule: GroupChatRule = GroupChatRule(),
    /** Merge a short burst of notifications into one sentence; off by default. */
    val mergeAnnouncements: Boolean = AnnouncementSettingsPolicy.DEFAULT_MERGE_ANNOUNCEMENTS,
)

object AnnouncementSettingsPolicy {
    const val DEFAULT_ENABLED = true
    const val DEFAULT_ALLOW_SPEAKER = false
    val DEFAULT_MUSIC_HANDLING: MusicHandlingMode = MusicHandlingMode.PAUSE
    val DEFAULT_SENDER_RULE_MODE: SenderRuleMode = SenderRuleMode.OFF
    const val DEFAULT_GROUP_ANNOUNCE = true
    const val DEFAULT_GROUP_MENTION_ONLY = false
    const val DEFAULT_GROUP_SENDER_ONLY = false
    const val DEFAULT_MERGE_ANNOUNCEMENTS = false
    const val DEFAULT_SPEECH_RATE = 1.0f
    const val DEFAULT_COOLDOWN_MS = 30_000L
    const val DEFAULT_QUIET_START_MINUTE = 23 * 60
    const val DEFAULT_QUIET_END_MINUTE = 7 * 60
    const val MIN_SPEECH_RATE = 0.5f
    const val MAX_SPEECH_RATE = 2.0f
    const val MIN_COOLDOWN_MS = 0L
    const val MAX_COOLDOWN_MS = 300_000L
    const val MAX_SENDER_NAMES = 200
    const val MAX_SENDER_NAME_CHARS = 40

    fun sanitizeSpeechRate(value: Float): Float =
        value.coerceIn(MIN_SPEECH_RATE, MAX_SPEECH_RATE)

    fun sanitizeCooldownMs(value: Long): Long =
        value.coerceIn(MIN_COOLDOWN_MS, MAX_COOLDOWN_MS)

    fun sanitizeMinute(value: Int): Int =
        value.coerceIn(0, QuietHours.MINUTES_PER_DAY - 1)

    /** Trims, collapses inner whitespace and caps the length of a user-entered sender name. */
    fun sanitizeSenderName(raw: String): String =
        raw.trim().replace(WHITESPACE, " ").take(MAX_SENDER_NAME_CHARS).trim()

    /** Drops blanks, normalises each name and caps the number of stored names. */
    fun sanitizeSenderList(raw: Collection<String>): Set<String> =
        raw.asSequence()
            .map(::sanitizeSenderName)
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_SENDER_NAMES)
            .toSet()

    fun sanitize(settings: AnnouncementSettings): AnnouncementSettings {
        return settings.copy(
            speechRate = sanitizeSpeechRate(settings.speechRate),
            cooldownMs = sanitizeCooldownMs(settings.cooldownMs),
            quietHours = settings.quietHours.copy(
                startMinute = sanitizeMinute(settings.quietHours.startMinute),
                endMinute = sanitizeMinute(settings.quietHours.endMinute),
            ),
            senderList = sanitizeSenderList(settings.senderList),
        )
    }

    fun isAllDayQuiet(quietHours: QuietHours): Boolean =
        quietHours.enabled && quietHours.startMinute == quietHours.endMinute

    private val WHITESPACE = Regex("\\s+")
}
