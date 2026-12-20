package com.zhangbin1027.earphoneannouncer.announcement

import android.content.Context
import android.media.AudioManager
import com.zhangbin1027.earphoneannouncer.audio.EarphoneStateMonitor
import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import com.zhangbin1027.earphoneannouncer.service.ForegroundServiceLifecyclePolicy
import com.zhangbin1027.earphoneannouncer.service.ServiceLeaseState
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettings
import com.zhangbin1027.earphoneannouncer.tts.TtsSpeechEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Process-local owner of the single monitor/TTS/coordinator graph. */
object AnnouncementRuntime {
    private var leaseState = ServiceLeaseState()
    private var monitor: EarphoneStateMonitor? = null
    private var coordinator: AnnouncementCoordinator? = null
    private var settingsScope: CoroutineScope? = null
    private var settingsJob: Job? = null
    private var appSettings = AppAnnouncementSettings()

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
            createdCoordinator.applyAppAnnouncementSettings(appSettings)
            monitor = createdMonitor
            coordinator = createdCoordinator
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            settingsScope = scope
            settingsJob = scope.launch {
                AnnouncementSettingsRepository(context).settings.collectLatest { settings ->
                    coordinator?.applySettings(settings)
                }
            }
        }
        leaseState = ForegroundServiceLifecyclePolicy.acquire(leaseState)
    }

    @Synchronized
    fun release() {
        if (leaseState.references == 0) return
        if (ForegroundServiceLifecyclePolicy.shouldCloseResources(leaseState)) {
            settingsJob?.cancel()
            settingsJob = null
            settingsScope?.cancel()
            settingsScope = null
            coordinator?.close()
            coordinator = null
            monitor?.stop()
            monitor = null
        }
        leaseState = ForegroundServiceLifecyclePolicy.release(leaseState)
    }

    /** Kept across leases so a re-created coordinator starts with the persisted modes. */
    @Synchronized
    fun applyAppSettings(settings: AppAnnouncementSettings) {
        appSettings = settings
        coordinator?.applyAppAnnouncementSettings(settings)
    }

    @Synchronized
    fun onNotification(notification: ParsedNotification) {
        coordinator?.onNotification(notification)
    }

    @Synchronized
    fun activeLeaseCount(): Int = leaseState.references
}
