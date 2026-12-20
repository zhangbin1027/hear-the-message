package com.zhangbin1027.earphoneannouncer.announcement

import android.content.Context
import android.media.AudioManager
import com.zhangbin1027.earphoneannouncer.audio.EarphoneStateMonitor
import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import com.zhangbin1027.earphoneannouncer.service.ForegroundServiceLifecyclePolicy
import com.zhangbin1027.earphoneannouncer.service.ServiceLeaseState
import com.zhangbin1027.earphoneannouncer.tts.TtsSpeechEngine

/** Process-local owner of the single monitor/TTS/coordinator graph. */
object AnnouncementRuntime {
    private var leaseState = ServiceLeaseState()
    private var monitor: EarphoneStateMonitor? = null
    private var coordinator: AnnouncementCoordinator? = null

    @Synchronized
    fun acquire(context: Context) {
        if (ForegroundServiceLifecyclePolicy.shouldCreateResources(leaseState)) {
            val audioManager = context.applicationContext
                .getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val createdMonitor = EarphoneStateMonitor(audioManager)
            createdMonitor.start()
            var createdCoordinator: AnnouncementCoordinator? = null
            val tts = TtsSpeechEngine(
                context = context.applicationContext,
                earphoneState = createdMonitor.state,
                onSpeechStarted = { request, timestampMs ->
                    createdCoordinator?.recordSpeechStarted(request.sender, timestampMs)
                },
            )
            createdCoordinator = AnnouncementCoordinator(createdMonitor.state, tts)
            monitor = createdMonitor
            coordinator = createdCoordinator
        }
        leaseState = ForegroundServiceLifecyclePolicy.acquire(leaseState)
    }

    @Synchronized
    fun release() {
        if (leaseState.references == 0) return
        if (ForegroundServiceLifecyclePolicy.shouldCloseResources(leaseState)) {
            coordinator?.close()
            coordinator = null
            monitor?.stop()
            monitor = null
        }
        leaseState = ForegroundServiceLifecyclePolicy.release(leaseState)
    }

    @Synchronized
    fun onNotification(notification: ParsedNotification) {
        coordinator?.onNotification(notification)
    }

    @Synchronized
    fun activeLeaseCount(): Int = leaseState.references
}
