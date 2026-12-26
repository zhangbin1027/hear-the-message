package com.zhangbin1027.earphoneannouncer.settings

import com.zhangbin1027.earphoneannouncer.announcement.QuietHours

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
    /** On by default: duck music while speaking (AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK). */
    val duckMusicWhileSpeaking: Boolean = AnnouncementSettingsPolicy.DEFAULT_DUCK_MUSIC,
)

object AnnouncementSettingsPolicy {
    const val DEFAULT_ENABLED = true
    const val DEFAULT_ALLOW_SPEAKER = false
    const val DEFAULT_DUCK_MUSIC = true
    const val DEFAULT_SPEECH_RATE = 1.0f
    const val DEFAULT_COOLDOWN_MS = 30_000L
    const val DEFAULT_QUIET_START_MINUTE = 23 * 60
    const val DEFAULT_QUIET_END_MINUTE = 7 * 60
    const val MIN_SPEECH_RATE = 0.5f
    const val MAX_SPEECH_RATE = 2.0f
    const val MIN_COOLDOWN_MS = 0L
    const val MAX_COOLDOWN_MS = 300_000L

    fun sanitizeSpeechRate(value: Float): Float =
        value.coerceIn(MIN_SPEECH_RATE, MAX_SPEECH_RATE)

    fun sanitizeCooldownMs(value: Long): Long =
        value.coerceIn(MIN_COOLDOWN_MS, MAX_COOLDOWN_MS)

    fun sanitizeMinute(value: Int): Int =
        value.coerceIn(0, QuietHours.MINUTES_PER_DAY - 1)

    fun sanitize(settings: AnnouncementSettings): AnnouncementSettings {
        return settings.copy(
            speechRate = sanitizeSpeechRate(settings.speechRate),
            cooldownMs = sanitizeCooldownMs(settings.cooldownMs),
            quietHours = settings.quietHours.copy(
                startMinute = sanitizeMinute(settings.quietHours.startMinute),
                endMinute = sanitizeMinute(settings.quietHours.endMinute),
            ),
        )
    }

    fun isAllDayQuiet(quietHours: QuietHours): Boolean =
        quietHours.enabled && quietHours.startMinute == quietHours.endMinute
}
