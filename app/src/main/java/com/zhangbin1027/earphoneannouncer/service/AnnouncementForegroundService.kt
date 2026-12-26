package com.zhangbin1027.earphoneannouncer.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.zhangbin1027.earphoneannouncer.R
import com.zhangbin1027.earphoneannouncer.announcement.AnnouncementRuntime
import com.zhangbin1027.earphoneannouncer.diagnostics.AnnouncementDiagnostics
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticCode
import com.zhangbin1027.earphoneannouncer.notification.ListenerBinding

class AnnouncementForegroundService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var foregroundStarted = false
    private var lastLoggedIntervalMs: Long? = null
    private var wasHealthy = false
    private var recoveryUntilMs = 0L
    private var lastSelfCheckRebindAtMs: Long? = null

    /**
     * Background freeze self-check: if the listener dropped, rebind immediately (never masked
     * by heartbeat frequency); if the runtime/TTS engine was reclaimed, rebuild it; then
     * schedule the next wake-up at a healthy (60s) or dense (10s) interval.
     */
    private val selfCheckRunnable = object : Runnable {
        override fun run() {
            if (!AnnouncementRuntime.isMasterEnabled()) return
            val accessGranted = ListenerBinding.isAccessGranted(this@AnnouncementForegroundService)
            var state = AnnouncementDiagnostics.snapshot()
            val rebindNowMs = android.os.SystemClock.elapsedRealtime()
            // A request that is still not effective after a full dense interval failed: say so
            // honestly instead of pretending the listener recovered.
            if (SelfCheckRebindPolicy.isPreviousRequestIneffective(
                    lastRequestAtMs = lastSelfCheckRebindAtMs,
                    listenerConnected = state.listenerConnected,
                    nowMs = rebindNowMs,
                    retryIntervalMs = SelfCheckPolicy.DENSE_INTERVAL_MS,
                )
            ) {
                val waitedMs = rebindNowMs - (lastSelfCheckRebindAtMs ?: rebindNowMs)
                AnnouncementDiagnostics.record(
                    DiagnosticCode.REBIND_FAILED,
                    "source=self_check still_disconnected afterMs=$waitedMs",
                )
            }
            when (SelfCheckRebindPolicy.decide(
                accessGranted = accessGranted,
                listenerConnected = state.listenerConnected,
                nowMs = rebindNowMs,
                lastRequestAtMs = lastSelfCheckRebindAtMs,
                retryIntervalMs = SelfCheckPolicy.DENSE_INTERVAL_MS,
            )) {
                RebindCheckAction.REQUEST_REBIND -> {
                    lastSelfCheckRebindAtMs = rebindNowMs
                    ListenerBinding.requestRebind(
                        this@AnnouncementForegroundService,
                        force = true,
                        source = "self_check",
                    )
                }
                RebindCheckAction.NO_ACTION -> lastSelfCheckRebindAtMs = null
                RebindCheckAction.WAIT_FOR_RETRY -> Unit
            }
            AnnouncementRuntime.selfCheck()
            state = AnnouncementDiagnostics.snapshot()
            val now = android.os.SystemClock.elapsedRealtime()
            val checkState = SelfCheckState(
                listenerConnected = state.listenerConnected,
                ttsReady = state.ttsReady,
                recentRecovery = now < recoveryUntilMs,
            )
            val healthyNow = SelfCheckPolicy.isHealthy(checkState)
            recoveryUntilMs = SelfCheckPolicy.nextRecoveryUntilMs(
                previousRecoveryUntilMs = recoveryUntilMs,
                wasHealthy = wasHealthy,
                isHealthyNow = healthyNow,
                nowMs = now,
            )
            wasHealthy = healthyNow

            val finalState = checkState.copy(recentRecovery = now < recoveryUntilMs)
            val mode = SelfCheckPolicy.mode(finalState)
            val intervalMs = SelfCheckPolicy.intervalMs(finalState)
            AnnouncementDiagnostics.setSelfCheckIntervalMs(intervalMs)
            if (lastLoggedIntervalMs != intervalMs) {
                lastLoggedIntervalMs = intervalMs
                AnnouncementDiagnostics.record(
                    DiagnosticCode.SELF_CHECK_SCHEDULED,
                    "intervalMs=$intervalMs mode=${mode.name} " +
                        "gapThresholdMs=${SelfCheckPolicy.gapThresholdMs(intervalMs)} " +
                        "listenerConnected=${state.listenerConnected} ttsReady=${state.ttsReady}",
                )
            }
            mainHandler.postDelayed(this, intervalMs)
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (!AnnouncementRuntime.isMasterEnabled()) {
            stopSelf()
            return
        }
        AnnouncementDiagnostics.initDeviceInfo()
        createNotificationChannel()
        val notification = buildNotification()
        val started = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification, 0)
            }
            true
        } catch (error: RuntimeException) {
            AnnouncementDiagnostics.record(
                DiagnosticCode.SERVICE_START_FAILED,
                "startForeground:${error.javaClass.simpleName}",
            )
            false
        }
        if (!started) {
            stopSelf()
            return
        }
        foregroundStarted = true
        AnnouncementRuntime.acquire(this)
        AnnouncementDiagnostics.setForegroundServiceRunning(true)
        AnnouncementDiagnostics.record(DiagnosticCode.SERVICE_STARTED)
        mainHandler.removeCallbacks(selfCheckRunnable)
        mainHandler.post(selfCheckRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (foregroundStarted) {
            // Wake-up path: any (re)start request triggers an immediate state self-check.
            mainHandler.removeCallbacks(selfCheckRunnable)
            mainHandler.post(selfCheckRunnable)
        }
        return if (foregroundStarted) START_STICKY else START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        AnnouncementDiagnostics.record(DiagnosticCode.SERVICE_TASK_REMOVED)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        if (foregroundStarted) {
            AnnouncementDiagnostics.setForegroundServiceRunning(false)
            AnnouncementDiagnostics.record(DiagnosticCode.SERVICE_STOPPED)
            AnnouncementRuntime.release()
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.foreground_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.foreground_channel_description)
                setShowBadge(false)
            },
        )
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.foreground_notification_title))
            .setContentText(getString(R.string.foreground_notification_text))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "announcement_service"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            if (!AnnouncementRuntime.isMasterEnabled()) return
            val appContext = context.applicationContext
            val intent = Intent(appContext, AnnouncementForegroundService::class.java)
            val failure = runCatching {
                ContextCompat.startForegroundService(appContext, intent)
            }.exceptionOrNull()
            if (failure != null) {
                AnnouncementDiagnostics.record(
                    DiagnosticCode.SERVICE_START_FAILED,
                    "start:${failure.javaClass.simpleName}",
                )
            }
        }
    }
}
