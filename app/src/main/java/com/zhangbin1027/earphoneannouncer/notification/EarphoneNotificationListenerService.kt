package com.zhangbin1027.earphoneannouncer.notification

import android.app.Notification
import android.app.Person
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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

private const val EXTRA_TICKER_TEXT_KEY = "android.tickerText"

class EarphoneNotificationListenerService : NotificationListenerService() {
    private val packageFilter = NotificationPackageFilter()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var connected = false
    private var rebindAttempts = 0
    private var disconnectedAtMs: Long? = null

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
        val gapMs = disconnectedAtMs?.let { (SystemClock.elapsedRealtime() - it).coerceAtLeast(0L) }
        if (gapMs != null) {
            // A disconnect→reconnect gap is a technical sign that the process may have been frozen.
            AnnouncementDiagnostics.record(
                DiagnosticCode.LISTENER_RECONNECTED,
                "$packageName gapMs=$gapMs",
            )
        }
        disconnectedAtMs = null
        AnnouncementDiagnostics.record(DiagnosticCode.LISTENER_CONNECTED, packageName)
        // Backup keepalive: a successful bind is a good moment to make sure the FGS exists.
        AnnouncementForegroundService.start(this)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        connected = false
        disconnectedAtMs = SystemClock.elapsedRealtime()
        mainHandler.removeCallbacks(rebindRunnable)
        AnnouncementDiagnostics.setListenerConnected(false)
        AnnouncementDiagnostics.record(DiagnosticCode.LISTENER_DISCONNECTED, packageName)
        // Rebind immediately instead of waiting for the backoff timer, then keep retrying.
        if (ListenerBinding.isAccessGranted(this)) {
            ListenerBinding.requestRebind(this, force = true)
        }
        scheduleRebind()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val packageName = sbn.packageName ?: return
        val arrivedAtMs = SystemClock.elapsedRealtime()
        AnnouncementDiagnostics.onIncoming(packageName)
        if (!packageFilter.hasReceivedFirstSnapshot()) {
            AnnouncementDiagnostics.record(DiagnosticCode.GATE_NOT_READY, packageName)
            return
        }
        if (!packageFilter.isSelected(packageName)) {
            AnnouncementDiagnostics.noteIgnored(packageName)
            return
        }
        // Self-heal a missing/reclaimed engine before deciding this notification.
        AnnouncementRuntime.selfCheck()
        val notification = sbn.notification
        val extras = notification?.extras
        val flags = notification?.flags ?: 0
        val category = notification?.category ?: "none"
        val isSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val isGroup = runCatching { sbn.isGroup }.getOrDefault(false) ||
            !notification?.group.isNullOrEmpty()
        val tickerLength = notification?.tickerText?.length
            ?: extras?.getCharSequence(EXTRA_TICKER_TEXT_KEY)?.length
            ?: 0
        AnnouncementDiagnostics.record(
            DiagnosticCode.NOTIFICATION_META,
            "$packageName arrivedMs=$arrivedAtMs category=$category " +
                "flags=0x${Integer.toHexString(flags)} " +
                "summary=$isSummary group=$isGroup tickerLen=$tickerLength " +
                "extras={${describeExtras(extras)}}",
        )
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
        val attemptsDetail = parsed.attempts.joinToString("; ") { "${it.source}=${it.outcome}" }
        AnnouncementDiagnostics.record(
            DiagnosticCode.PARSE_ATTEMPTS,
            if (attemptsDetail.isBlank()) "$packageName attempts=none" else "$packageName $attemptsDetail",
        )
        if (parsed.isSummary) {
            AnnouncementDiagnostics.record(DiagnosticCode.SUMMARY_SKIPPED, "$packageName summary=true")
            return
        }
        if (!parsed.hasSource) {
            AnnouncementDiagnostics.record(DiagnosticCode.NO_SENDER_SKIPPED, "$packageName reason=no_source")
            return
        }

        // The parsed object is intentionally kept only for this callback; diagnostics store
        // only technical metadata (package name / parse field name / enums), never title,
        // text or sender.
        val sourceName = parsed.sourceField?.fieldName ?: "NONE"
        val contentLength = parsed.content?.trim()?.takeIf { it.isNotBlank() }?.length ?: 0
        AnnouncementDiagnostics.record(
            DiagnosticCode.NOTIFICATION_PARSED,
            "$packageName source=$sourceName " +
                "content=${if (contentLength > 0) "present(len=$contentLength)" else "empty"}",
        )
        if (parsed.isFallback) {
            AnnouncementDiagnostics.record(DiagnosticCode.SENDER_FALLBACK, packageName)
        }
        onNotificationParsed(parsed, arrivedAtMs)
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
    internal fun onNotificationParsed(notification: ParsedNotification, arrivedAtMs: Long) {
        AnnouncementRuntime.onNotification(notification, arrivedAtMs)
    }

    /** Called by the future DataStore settings pipeline when the user changes app selection. */
    fun updateSelectedPackages(packageNames: Set<String>) {
        packageFilter.updateSelectedPackages(packageNames)
    }

    private fun scheduleRebind() {
        mainHandler.removeCallbacks(rebindRunnable)
        rebindAttempts = 0
        if (!ListenerBinding.isAccessGranted(this)) return
        // Immediate rebind was requested in onListenerDisconnected; retry backoff follows.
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
            tickerText = extras.getCharSequence(EXTRA_TICKER_TEXT_KEY)?.toString(),
            conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString(),
            isGroupSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            templateClassName = extras.getString(Notification.EXTRA_TEMPLATE),
            messages = extractMessages(extras),
            people = extractPeople(extras),
        )
    }

    /**
     * Diagnostics-only description: extras key names plus value type and length/count.
     * Never reads or formats the value content itself.
     */
    private fun describeExtras(extras: Bundle?): String {
        if (extras == null || extras.keySet().isEmpty()) return "none"
        return extras.keySet().sorted().joinToString("; ") { key ->
            @Suppress("DEPRECATION")
            val value = runCatching { extras.get(key) }.getOrNull()
            "$key=${valueMeta(value)}"
        }
    }

    private fun valueMeta(value: Any?): String {
        if (value == null) return "null"
        val typeName = value.javaClass.simpleName.ifBlank { value.javaClass.name }
        return when (value) {
            is CharSequence -> "$typeName(chars=${value.length})"
            is Bundle -> "$typeName(keys=${value.keySet().size})"
            is Map<*, *> -> "$typeName(size=${value.size})"
            is Collection<*> -> "$typeName(size=${value.size})"
            is Array<*> -> "$typeName(size=${value.size})"
            else -> {
                val arrayLength = runCatching { java.lang.reflect.Array.getLength(value) }.getOrNull()
                if (arrayLength != null) "$typeName(size=$arrayLength)" else typeName
            }
        }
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
