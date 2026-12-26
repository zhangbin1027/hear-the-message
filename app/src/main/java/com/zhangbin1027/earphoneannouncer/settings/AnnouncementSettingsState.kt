package com.zhangbin1027.earphoneannouncer.settings

/**
 * Process-wide single source of truth for the latest persisted announcement settings.
 *
 * Before UI-quality-A the same values were mirrored in several places (runtime master switch +
 * speaker flag, coordinator copies, TTS engine setter copies), so a settings emission could be
 * observed half-applied. Now the DataStore flow updates this one holder atomically and every
 * reader (runtime gating, coordinator decision layer, TTS engine providers) reads from it.
 *
 * The initial value keeps the pre-load behaviour of the old coordinator: announcements stay
 * disabled until the first persisted settings snapshot arrives, while [isMasterEnabled] stays
 * fail-open (true) so boot/listener reconnects can start the keep-alive service before load.
 */
class AnnouncementSettingsState {

    @Volatile
    private var current: AnnouncementSettings = INITIAL

    @Volatile
    private var loaded: Boolean = false

    /** Latest sanitized settings (never null). */
    val value: AnnouncementSettings
        get() = current

    /** True once the first DataStore snapshot has been applied. */
    val isLoaded: Boolean
        get() = loaded

    /** Fail-open master switch used to gate foreground-service starts until settings load. */
    val isMasterEnabled: Boolean
        get() = !loaded || current.enabled

    val allowSpeakerWhenNoEarphone: Boolean
        get() = current.allowSpeakerWhenNoEarphone

    /** Atomically replaces the snapshot with a sanitized copy. */
    fun update(settings: AnnouncementSettings) {
        current = AnnouncementSettingsPolicy.sanitize(settings)
        loaded = true
    }

    private companion object {
        val INITIAL = AnnouncementSettings(
            enabled = false,
            quietHours = com.zhangbin1027.earphoneannouncer.announcement.QuietHours(
                startMinute = AnnouncementSettingsPolicy.DEFAULT_QUIET_START_MINUTE,
                endMinute = AnnouncementSettingsPolicy.DEFAULT_QUIET_END_MINUTE,
            ),
        )
    }
}
