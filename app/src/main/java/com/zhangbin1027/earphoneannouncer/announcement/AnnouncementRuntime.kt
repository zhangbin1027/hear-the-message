package com.zhangbin1027.earphoneannouncer.announcement

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import com.zhangbin1027.earphoneannouncer.audio.EarphoneStateMonitor
import com.zhangbin1027.earphoneannouncer.diagnostics.AnnouncementDiagnostics
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticCode
import com.zhangbin1027.earphoneannouncer.notification.ListenerBinding
import com.zhangbin1027.earphoneannouncer.notification.ListenerRebindPolicy
import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import com.zhangbin1027.earphoneannouncer.service.AnnouncementForegroundService
import com.zhangbin1027.earphoneannouncer.service.ForegroundServiceLifecyclePolicy
import com.zhangbin1027.earphoneannouncer.service.KeepAliveAction
import com.zhangbin1027.earphoneannouncer.service.MasterSwitchLifecyclePolicy
import com.zhangbin1027.earphoneannouncer.service.ServiceLeaseState
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsState
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettings
import com.zhangbin1027.earphoneannouncer.tts.TtsSpeechEngine
import com.zhangbin1027.earphoneannouncer.util.RetryBackoff
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch

/** Process-local owner of the single monitor/TTS/coordinator graph. */
object AnnouncementRuntime {
    private var leaseState = ServiceLeaseState()
    private var monitor: EarphoneStateMonitor? = null
    private var coordinator: AnnouncementCoordinator? = null
    private var settingsScope: CoroutineScope? = null
    private var settingsJob: Job? = null
    private var appSettings = AppAnnouncementSettings()
    @Volatile
    private var onTtsReadyCallback: (() -> Unit)? = null
    /** Single source of truth for announcement settings, shared with the coordinator and TTS. */
    private val settingsState = AnnouncementSettingsState()
    private var appContext: Context? = null
    private var previousMasterEnabled: Boolean? = null

    /** Used to gate FGS starts from UI/listener/boot until DataStore master switch is known. */
    fun isMasterEnabled(): Boolean = settingsState.isMasterEnabled

    /** Listener registers here so buffered cold-start notifications drain once TTS is ready. */
    fun setOnTtsReadyCallback(callback: (() -> Unit)?) {
        onTtsReadyCallback = callback
    }

    @Synchronized
    fun acquire(context: Context) {
        appContext = context.applicationContext
        if (ForegroundServiceLifecyclePolicy.shouldCreateResources(leaseState)) {
            val audioManager = context.applicationContext
                .getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val createdMonitor = EarphoneStateMonitor(audioManager)
            createdMonitor.start()
            var createdCoordinator: AnnouncementCoordinator? = null
            val tts = TtsSpeechEngine(
                context = context.applicationContext,
                earphoneState = createdMonitor.state,
                onSpeechStarted = { _, cooldownKey, timestampMs ->
                    createdCoordinator?.recordSpeechStarted(cooldownKey, timestampMs)
                },
                earphoneRoute = createdMonitor.route,
                allowSpeakerWhenNoEarphone = { settingsState.allowSpeakerWhenNoEarphone },
                onTtsReady = { onTtsReadyCallback?.invoke() },
            )
            val notificationManager = context.applicationContext
                .getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            createdCoordinator = AnnouncementCoordinator(
                earphoneState = createdMonitor.state,
                ttsEngine = tts,
                audioRoute = createdMonitor.route,
                systemDndActive = {
                    val filter = runCatching { notificationManager.currentInterruptionFilter }
                        .getOrDefault(NotificationManager.INTERRUPTION_FILTER_ALL)
                    SystemDndPolicy.isDndActive(filter)
                },
                settingsState = settingsState,
                appSettingsProvider = { appSettings },
            )
            monitor = createdMonitor
            coordinator = createdCoordinator
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            settingsScope = scope
            settingsJob = scope.launch {
                AnnouncementSettingsRepository(context).settings
                    .retryWhen { _, attempt ->
                        AnnouncementDiagnostics.record(
                            DiagnosticCode.SETTINGS_RETRY,
                            "main_settings#${attempt + 1}",
                        )
                        delay(RetryBackoff.delayMs(attempt))
                        true
                    }
                    .collectLatest { settings ->
                        // Update the single source first so gating (isMasterEnabled) and the
                        // coordinator always observe the same snapshot.
                        settingsState.update(settings)
                        coordinator?.applySettings(settings)
                        syncKeepAliveForMasterSwitch()
                    }
            }
            AnnouncementDiagnostics.record(DiagnosticCode.RUNTIME_READY)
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
            previousMasterEnabled = null
            AnnouncementDiagnostics.record(DiagnosticCode.RUNTIME_STOPPED)
        }
        leaseState = ForegroundServiceLifecyclePolicy.release(leaseState)
    }

    /** Kept across leases so a re-created coordinator starts with the persisted modes. */
    @Synchronized
    fun applyAppSettings(settings: AppAnnouncementSettings) {
        appSettings = settings
    }

    @Synchronized
    fun onNotification(
        notification: ParsedNotification,
        arrivedAtMs: Long = android.os.SystemClock.elapsedRealtime(),
    ) {
        val active = coordinator
        if (active == null) {
            AnnouncementDiagnostics.record(DiagnosticCode.RUNTIME_UNAVAILABLE, notification.packageName)
            return
        }
        active.onNotification(notification, arrivedAtMs)
    }

    /** Periodic/background self-check: rebuild a dead TTS engine if the system reclaimed it. */
    @Synchronized
    fun selfCheck() {
        val active = coordinator
        if (active == null) {
            AnnouncementDiagnostics.record(DiagnosticCode.RUNTIME_UNAVAILABLE, "self_check")
            return
        }
        active.selfCheck()
    }

    @Synchronized
    fun activeLeaseCount(): Int = leaseState.references

    /**
     * Master switch lifecycle: OFF stops the foreground keep-alive service (which cancels the
     * self-check timer in onDestroy); the settings update already disabled TTS, stopped the
     * queue and abandoned audio focus. ON restarts keep-alive and ensures listener rebind.
     * User settings in DataStore are never cleared by this transition.
     */
    private fun syncKeepAliveForMasterSwitch() {
        val ctx = appContext ?: return
        val masterEnabled = settingsState.value.enabled
        val action = MasterSwitchLifecyclePolicy.onSettingsChanged(masterEnabled, previousMasterEnabled)
        previousMasterEnabled = masterEnabled
        when (action) {
            KeepAliveAction.STOP_SERVICE -> {
                ctx.stopService(Intent(ctx, AnnouncementForegroundService::class.java))
                AnnouncementDiagnostics.record(DiagnosticCode.MASTER_OFF_KEEPALIVE_STOPPED)
            }
            KeepAliveAction.START_AND_REBIND -> {
                AnnouncementForegroundService.start(ctx)
                if (ListenerBinding.isAccessGranted(ctx) &&
                    !AnnouncementDiagnostics.snapshot().listenerConnected
                ) {
                    ListenerBinding.requestRebind(ctx, source = "master_on")
                }
                AnnouncementDiagnostics.record(DiagnosticCode.MASTER_ON_KEEPALIVE_RESTORED)
            }
            KeepAliveAction.NONE -> Unit
        }
    }
}
