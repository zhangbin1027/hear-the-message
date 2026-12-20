package com.zhangbin1027.earphoneannouncer.notification

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.zhangbin1027.earphoneannouncer.announcement.AnnouncementCoordinator
import com.zhangbin1027.earphoneannouncer.audio.EarphoneStateMonitor
import com.zhangbin1027.earphoneannouncer.tts.TtsSpeechEngine

class EarphoneNotificationListenerService : NotificationListenerService() {
    private val packageFilter = NotificationPackageFilter()
    private var earphoneStateMonitor: EarphoneStateMonitor? = null
    private var announcementCoordinator: AnnouncementCoordinator? = null

    override fun onCreate() {
        super.onCreate()
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        val monitor = EarphoneStateMonitor(audioManager)
        monitor.start()
        earphoneStateMonitor = monitor

        var coordinator: AnnouncementCoordinator? = null
        val tts = TtsSpeechEngine(
            context = this,
            earphoneState = monitor.state,
            onSpeechStarted = { request, timestampMs ->
                coordinator?.recordSpeechStarted(request.sender, timestampMs)
            },
        )
        val createdCoordinator = AnnouncementCoordinator(monitor.state, tts)
        coordinator = createdCoordinator
        announcementCoordinator = createdCoordinator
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
        announcementCoordinator?.close()
        announcementCoordinator = null
        earphoneStateMonitor?.stop()
        earphoneStateMonitor = null
        super.onDestroy()
    }

    /** Called by the future policy/audio pipeline; intentionally no-op in this task. */
    internal fun onNotificationParsed(notification: ParsedNotification) {
        announcementCoordinator?.onNotification(notification)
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
