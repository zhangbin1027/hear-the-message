package com.zhangbin1027.earphoneannouncer.notification

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.zhangbin1027.earphoneannouncer.announcement.AnnouncementRuntime
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class EarphoneNotificationListenerService : NotificationListenerService() {
    private val packageFilter = NotificationPackageFilter()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        AnnouncementRuntime.acquire(this)
        serviceScope.launch {
            AppAnnouncementSettingsRepository(this@EarphoneNotificationListenerService)
                .settings
                .collectLatest { settings ->
                    // The first snapshot both opens the package gate and feeds the decision layer.
                    packageFilter.updateSelectedPackages(settings.selectedPackages)
                    AnnouncementRuntime.applyAppSettings(settings)
                }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!packageFilter.isSelected(sbn.packageName)) return
        val snapshot = sbn.toSnapshot() ?: return
        val parsed = NotificationParser.parse(snapshot) ?: return
        if (!parsed.hasSource || parsed.isSummary) return

        // The parsed object is intentionally kept only for this callback. A later policy/audio
        // task will consume it in memory; do not log or persist title/text/content here.
        onNotificationParsed(parsed)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) = Unit

    override fun onDestroy() {
        serviceScope.cancel()
        AnnouncementRuntime.release()
        super.onDestroy()
    }

    /** Delivers the in-memory parsed notification to the process-wide announcement runtime. */
    internal fun onNotificationParsed(notification: ParsedNotification) {
        AnnouncementRuntime.onNotification(notification)
    }

    /** Called by the future DataStore settings pipeline when the user changes app selection. */
    fun updateSelectedPackages(packageNames: Set<String>) {
        packageFilter.updateSelectedPackages(packageNames)
    }

    private fun StatusBarNotification.toSnapshot(): NotificationSnapshot? {
        val notification = notification ?: return null
        val extras = notification.extras ?: return null
        return NotificationSnapshot(
            packageName = packageName,
            title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
            conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString(),
            isGroupSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            templateClassName = notification.extras.getString(Notification.EXTRA_TEMPLATE),
        )
    }
}
