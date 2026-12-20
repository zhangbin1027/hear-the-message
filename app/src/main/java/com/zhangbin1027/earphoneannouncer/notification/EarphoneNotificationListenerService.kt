package com.zhangbin1027.earphoneannouncer.notification

import android.app.Notification
import android.app.Person
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.zhangbin1027.earphoneannouncer.announcement.AnnouncementRuntime
import com.zhangbin1027.earphoneannouncer.diagnostics.AnnouncementDiagnostics
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticCode
import com.zhangbin1027.earphoneannouncer.service.AnnouncementForegroundService
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.util.RetryBackoff
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch

class EarphoneNotificationListenerService : NotificationListenerService() {
    private val packageFilter = NotificationPackageFilter()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var connected = false
    private var rebindAttempts = 0

    private val rebindRunnable = object : Runnable {
        override fun run() {
            if (connected) return
            if (!ListenerBinding.isAccessGranted(this@EarphoneNotificationListenerService)) return
            ListenerBinding.requestRebind(this@EarphoneNotificationListenerService, force = true)
            if (connected) return
            val delayMs = ListenerRebindPolicy.retryDelayMs(rebindAttempts)
            rebindAttempts += 1
            mainHandler.postDelayed(this, delayMs)
        }
    }

    override fun onCreate() {
        super.onCreate()
        connected = false
        AnnouncementDiagnostics.setListenerConnected(false)
        AnnouncementRuntime.acquire(this)
        serviceScope.launch {
            AppAnnouncementSettingsRepository(this@EarphoneNotificationListenerService)
                .settings
                .retryWhen { _, attempt ->
                    AnnouncementDiagnostics.record(
                        DiagnosticCode.SETTINGS_RETRY,
                        "app_settings#${attempt + 1}",
                    )
                    delay(RetryBackoff.delayMs(attempt))
                    true
                }
                .collectLatest { settings ->
                    // The first snapshot both opens the package gate and feeds the decision layer.
                    packageFilter.updateSelectedPackages(settings.selectedPackages)
                    AnnouncementDiagnostics.setGate(
                        ready = packageFilter.hasReceivedFirstSnapshot(),
                        selectedCount = settings.selectedPackages.size,
                    )
                    AnnouncementRuntime.applyAppSettings(settings)
                }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
        rebindAttempts = 0
        mainHandler.removeCallbacks(rebindRunnable)
        AnnouncementDiagnostics.setListenerConnected(true)
        AnnouncementDiagnostics.record(DiagnosticCode.LISTENER_CONNECTED, packageName)
        // Backup keepalive: a successful bind is a good moment to make sure the FGS exists.
        AnnouncementForegroundService.start(this)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        connected = false
        mainHandler.removeCallbacks(rebindRunnable)
        AnnouncementDiagnostics.setListenerConnected(false)
        AnnouncementDiagnostics.record(DiagnosticCode.LISTENER_DISCONNECTED, packageName)
        scheduleRebind()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val packageName = sbn.packageName ?: return
        AnnouncementDiagnostics.onIncoming(packageName)
        if (!packageFilter.hasReceivedFirstSnapshot()) {
            AnnouncementDiagnostics.record(DiagnosticCode.GATE_NOT_READY, packageName)
            return
        }
        if (!packageFilter.isSelected(packageName)) {
            AnnouncementDiagnostics.noteIgnored(packageName)
            return
        }
        val snapshot = sbn.toSnapshot()
        if (snapshot == null) {
            AnnouncementDiagnostics.record(DiagnosticCode.EXTRAS_MISSING, packageName)
            return
        }
        val parsed = NotificationParser.parse(snapshot)
        if (parsed == null) {
            AnnouncementDiagnostics.record(DiagnosticCode.EXTRAS_MISSING, packageName)
            return
        }
        if (parsed.isSummary) {
            AnnouncementDiagnostics.record(DiagnosticCode.SUMMARY_SKIPPED, packageName)
            return
        }
        if (!parsed.hasSource) {
            AnnouncementDiagnostics.record(DiagnosticCode.NO_SENDER_SKIPPED, packageName)
            return
        }

        // The parsed object is intentionally kept only for this callback; diagnostics store
        // only technical metadata (package name / parse field name / enums), never title,
        // text or sender.
        val sourceName = parsed.sourceField?.fieldName ?: "NONE"
        AnnouncementDiagnostics.record(
            DiagnosticCode.NOTIFICATION_PARSED,
            "$packageName source=$sourceName",
        )
        if (parsed.isFallback) {
            AnnouncementDiagnostics.record(DiagnosticCode.SENDER_FALLBACK, packageName)
        }
        onNotificationParsed(parsed)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) = Unit

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        connected = false
        AnnouncementDiagnostics.setListenerConnected(false)
        AnnouncementDiagnostics.record(DiagnosticCode.LISTENER_DESTROYED, packageName)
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

    private fun scheduleRebind() {
        mainHandler.removeCallbacks(rebindRunnable)
        rebindAttempts = 0
        if (!ListenerBinding.isAccessGranted(this)) return
        mainHandler.postDelayed(rebindRunnable, ListenerRebindPolicy.retryDelayMs(0))
    }

    private fun StatusBarNotification.toSnapshot(): NotificationSnapshot? {
        val notification = notification ?: return null
        val extras = notification.extras ?: return null
        return NotificationSnapshot(
            packageName = packageName,
            title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            titleBig = extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString(),
            text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
            conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString(),
            isGroupSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            templateClassName = extras.getString(Notification.EXTRA_TEMPLATE),
            messages = extractMessages(extras),
            people = extractPeople(extras),
        )
    }

    private fun extractPeople(extras: Bundle): List<String> {
        val people = runCatching {
            @Suppress("DEPRECATION")
            extras.getParcelableArrayList<Person>(Notification.EXTRA_PEOPLE_LIST)
        }.getOrNull() ?: return emptyList()
        return people.mapNotNull { person ->
            person?.name?.toString()?.trim()?.takeIf { it.isNotBlank() }
        }
    }

    private fun extractMessages(extras: Bundle): List<SnapshotMessage> {
        val raw = runCatching {
            @Suppress("DEPRECATION")
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        }.getOrNull() ?: return emptyList()
        return runCatching {
            Notification.MessagingStyle.Message.getMessagesFromBundleArray(raw).mapNotNull { message ->
                @Suppress("DEPRECATION")
                val sender = message.senderPerson?.name?.toString()?.takeIf { it.isNotBlank() }
                    ?: message.sender?.toString()?.takeIf { it.isNotBlank() }
                val messageText = message.text?.toString()
                if (sender == null && messageText == null) {
                    null
                } else {
                    SnapshotMessage(sender = sender, text = messageText)
                }
            }
        }.getOrDefault(emptyList())
    }
}
