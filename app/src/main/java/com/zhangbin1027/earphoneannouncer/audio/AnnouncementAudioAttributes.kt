package com.zhangbin1027.earphoneannouncer.audio

import android.media.AudioAttributes

/**
 * Single source of truth for announcement audio attributes, shared by:
 * - TTS playback and audio focus requests;
 * - EarphoneStateMonitor's getDevicesForAttributes() real-route query.
 * Keeping one definition prevents route detection and playback from drifting apart.
 */
object AnnouncementAudioAttributes {
    val SPEECH: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
}
