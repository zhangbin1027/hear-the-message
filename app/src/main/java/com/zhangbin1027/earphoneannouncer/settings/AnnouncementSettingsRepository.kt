package com.zhangbin1027.earphoneannouncer.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.zhangbin1027.earphoneannouncer.announcement.QuietHours
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.announcementSettingsDataStore by preferencesDataStore(
    name = "announcement_settings",
)

class AnnouncementSettingsRepository(context: Context) {
    private val appContext = context.applicationContext

    val settings: Flow<AnnouncementSettings> = appContext.announcementSettingsDataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences ->
            AnnouncementSettingsPolicy.sanitize(
                AnnouncementSettings(
                    enabled = preferences[Keys.ENABLED] ?: AnnouncementSettingsPolicy.DEFAULT_ENABLED,
                    speechRate = preferences[Keys.SPEECH_RATE]
                        ?: AnnouncementSettingsPolicy.DEFAULT_SPEECH_RATE,
                    cooldownMs = preferences[Keys.COOLDOWN_MS]
                        ?: AnnouncementSettingsPolicy.DEFAULT_COOLDOWN_MS,
                    quietHours = QuietHours(
                        enabled = preferences[Keys.QUIET_ENABLED] ?: false,
                        startMinute = AnnouncementSettingsPolicy.sanitizeMinute(
                            preferences[Keys.QUIET_START]
                                ?: AnnouncementSettingsPolicy.DEFAULT_QUIET_START_MINUTE,
                        ),
                        endMinute = AnnouncementSettingsPolicy.sanitizeMinute(
                            preferences[Keys.QUIET_END]
                                ?: AnnouncementSettingsPolicy.DEFAULT_QUIET_END_MINUTE,
                        ),
                    ),
                    allowSpeakerWhenNoEarphone = preferences[Keys.ALLOW_SPEAKER_NO_EARPHONE]
                        ?: AnnouncementSettingsPolicy.DEFAULT_ALLOW_SPEAKER,
                    musicHandling = parseMusicHandling(preferences[Keys.MUSIC_HANDLING]),
                    senderRuleMode = parseSenderRuleMode(preferences[Keys.SENDER_RULE_MODE]),
                    senderList = AnnouncementSettingsPolicy.sanitizeSenderList(
                        preferences[Keys.SENDER_LIST].orEmpty(),
                    ),
                    groupChatRule = GroupChatRule(
                        announceGroupMessages = preferences[Keys.GROUP_ANNOUNCE]
                            ?: AnnouncementSettingsPolicy.DEFAULT_GROUP_ANNOUNCE,
                        mentionOnly = preferences[Keys.GROUP_MENTION_ONLY]
                            ?: AnnouncementSettingsPolicy.DEFAULT_GROUP_MENTION_ONLY,
                        senderOnly = preferences[Keys.GROUP_SENDER_ONLY]
                            ?: AnnouncementSettingsPolicy.DEFAULT_GROUP_SENDER_ONLY,
                    ),
                    mergeAnnouncements = preferences[Keys.MERGE_ANNOUNCEMENTS]
                        ?: AnnouncementSettingsPolicy.DEFAULT_MERGE_ANNOUNCEMENTS,
                ),
            )
        }

    suspend fun setEnabled(value: Boolean) {
        appContext.announcementSettingsDataStore.edit { preferences ->
            preferences[Keys.ENABLED] = value
        }
    }

    suspend fun setSpeechRate(value: Float) {
        appContext.announcementSettingsDataStore.edit { preferences ->
            preferences[Keys.SPEECH_RATE] = AnnouncementSettingsPolicy.sanitizeSpeechRate(value)
        }
    }

    suspend fun setCooldownMs(value: Long) {
        appContext.announcementSettingsDataStore.edit { preferences ->
            preferences[Keys.COOLDOWN_MS] = AnnouncementSettingsPolicy.sanitizeCooldownMs(value)
        }
    }

    suspend fun setQuietEnabled(value: Boolean) {
        appContext.announcementSettingsDataStore.edit { preferences ->
            preferences[Keys.QUIET_ENABLED] = value
        }
    }

    suspend fun setQuietStartMinute(value: Int) {
        appContext.announcementSettingsDataStore.edit { preferences ->
            preferences[Keys.QUIET_START] = AnnouncementSettingsPolicy.sanitizeMinute(value)
        }
    }

    suspend fun setQuietEndMinute(value: Int) {
        appContext.announcementSettingsDataStore.edit { preferences ->
            preferences[Keys.QUIET_END] = AnnouncementSettingsPolicy.sanitizeMinute(value)
        }
    }

    suspend fun setAllowSpeakerWhenNoEarphone(value: Boolean) {
        appContext.announcementSettingsDataStore.edit { preferences ->
            preferences[Keys.ALLOW_SPEAKER_NO_EARPHONE] = value
        }
    }

    suspend fun setMusicHandling(mode: MusicHandlingMode) {
        appContext.announcementSettingsDataStore.edit { preferences ->
            preferences[Keys.MUSIC_HANDLING] = mode.name
        }
    }

    suspend fun setSenderRuleMode(mode: SenderRuleMode) {
        appContext.announcementSettingsDataStore.edit { preferences ->
            preferences[Keys.SENDER_RULE_MODE] = mode.name
        }
    }

    /** Adds one trimmed sender display name to the persisted list (no-op when blank). */
    suspend fun addSenderName(raw: String) {
        val name = AnnouncementSettingsPolicy.sanitizeSenderName(raw)
        if (name.isEmpty()) return
        appContext.announcementSettingsDataStore.edit { preferences ->
            val current = AnnouncementSettingsPolicy.sanitizeSenderList(
                preferences[Keys.SENDER_LIST].orEmpty(),
            )
            preferences[Keys.SENDER_LIST] =
                AnnouncementSettingsPolicy.sanitizeSenderList(current + name)
        }
    }

    suspend fun removeSenderName(raw: String) {
        val name = AnnouncementSettingsPolicy.sanitizeSenderName(raw)
        appContext.announcementSettingsDataStore.edit { preferences ->
            val current = AnnouncementSettingsPolicy.sanitizeSenderList(
                preferences[Keys.SENDER_LIST].orEmpty(),
            )
            preferences[Keys.SENDER_LIST] = current - name
        }
    }

    suspend fun setGroupAnnounceEnabled(value: Boolean) {
        appContext.announcementSettingsDataStore.edit { preferences ->
            preferences[Keys.GROUP_ANNOUNCE] = value
        }
    }

    suspend fun setGroupMentionOnly(value: Boolean) {
        appContext.announcementSettingsDataStore.edit { preferences ->
            preferences[Keys.GROUP_MENTION_ONLY] = value
        }
    }

    suspend fun setGroupSenderOnly(value: Boolean) {
        appContext.announcementSettingsDataStore.edit { preferences ->
            preferences[Keys.GROUP_SENDER_ONLY] = value
        }
    }

    suspend fun setMergeAnnouncements(value: Boolean) {
        appContext.announcementSettingsDataStore.edit { preferences ->
            preferences[Keys.MERGE_ANNOUNCEMENTS] = value
        }
    }

    private fun parseSenderRuleMode(raw: String?): SenderRuleMode =
        SenderRuleMode.entries.firstOrNull { it.name == raw }
            ?: AnnouncementSettingsPolicy.DEFAULT_SENDER_RULE_MODE

    private fun parseMusicHandling(raw: String?): MusicHandlingMode =
        MusicHandlingMode.entries.firstOrNull { it.name == raw }
            ?: AnnouncementSettingsPolicy.DEFAULT_MUSIC_HANDLING

    private object Keys {
        val ENABLED = booleanPreferencesKey("enabled")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val COOLDOWN_MS = longPreferencesKey("cooldown_ms")
        val QUIET_ENABLED = booleanPreferencesKey("quiet_enabled")
        val QUIET_START = intPreferencesKey("quiet_start_minute")
        val QUIET_END = intPreferencesKey("quiet_end_minute")
        val ALLOW_SPEAKER_NO_EARPHONE = booleanPreferencesKey("allow_speaker_no_earphone")
        val MUSIC_HANDLING = stringPreferencesKey("music_handling_mode")
        val SENDER_RULE_MODE = stringPreferencesKey("sender_rule_mode")
        val SENDER_LIST = stringSetPreferencesKey("sender_list")
        val GROUP_ANNOUNCE = booleanPreferencesKey("group_announce_enabled")
        val GROUP_MENTION_ONLY = booleanPreferencesKey("group_mention_only")
        val GROUP_SENDER_ONLY = booleanPreferencesKey("group_sender_only")
        val MERGE_ANNOUNCEMENTS = booleanPreferencesKey("merge_announcements")
    }
}
