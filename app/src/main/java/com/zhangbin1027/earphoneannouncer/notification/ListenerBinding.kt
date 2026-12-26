package com.zhangbin1027.earphoneannouncer.notification

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import com.zhangbin1027.earphoneannouncer.diagnostics.AnnouncementDiagnostics
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticCode

/**
 * Asks the system to rebind the notification listener. Some OEM builds (including MagicOS)
 * leave the listener unbound after lock/background reclaim until a rebind is requested.
 */
object ListenerBinding {
    private var lastRequestAtMs = Long.MIN_VALUE / 2L

    @Synchronized
    fun requestRebind(context: Context, force: Boolean = false, source: String = "caller"): Boolean {
        val appContext = context.applicationContext
        if (!isAccessGranted(appContext)) return false
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastRequestAtMs < ListenerRebindPolicy.MIN_REQUEST_INTERVAL_MS) {
            return false
        }
        lastRequestAtMs = now
        val requested = runCatching {
            NotificationListenerService.requestRebind(
                ComponentName(appContext, EarphoneNotificationListenerService::class.java),
            )
        }.isSuccess
        AnnouncementDiagnostics.record(
            if (requested) DiagnosticCode.REBIND_REQUESTED else DiagnosticCode.REBIND_FAILED,
            "${appContext.packageName} source=$source",
        )
        return requested
    }

    fun isAccessGranted(context: Context): Boolean = runCatching {
        val appContext = context.applicationContext
        NotificationManagerCompat.getEnabledListenerPackages(appContext)
            .contains(appContext.packageName)
    }.getOrDefault(false)
}
