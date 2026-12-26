package com.zhangbin1027.earphoneannouncer.notification

import android.annotation.SuppressLint
import android.app.Notification
import android.app.Person
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.zhangbin1027.earphoneannouncer.announcement.AnnouncementRuntime
import com.zhangbin1027.earphoneannouncer.announcement.NotificationStartupBuffer
import com.zhangbin1027.earphoneannouncer.announcement.StartupBufferOutcome
import com.zhangbin1027.earphoneannouncer.diagnostics.AnnouncementDiagnostics
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticCode
import com.zhangbin1027.earphoneannouncer.service.AnnouncementForegroundService
import com.zhangbin1027.earphoneannouncer.service.SelfCheckPolicy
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
    private val startupBuffer = NotificationStartupBuffer()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var rebindAttempts = 0
    private var disconnectedAtMs: Long? = null

    /** Single source of truth for the bound state is the process-wide diagnostics snapshot. */
    private fun isListenerConnected(): Boolean =
        AnnouncementDiagnostics.snapshot().listenerConnected

    private val rebindRunnable = object : Runnable {
        override fun run() {
            if (isListenerConnected()) return
            if (!ListenerBinding.isAccessGranted(this@EarphoneNotificationListenerService)) return
            ListenerBinding.requestRebind(
                this@EarphoneNotificationListenerService,
                force = true,
                source = "listener_retry",
            )
            if (isListenerConnected()) return
            val delayMs = ListenerRebindPolicy.retryDelayMs(rebindAttempts)
            rebindAttempts += 1
            mainHandler.postDelayed(this, delayMs)
        }
    }

    override fun onCreate() {
        super.onCreate()
        AnnouncementDiagnostics.setListenerConnected(false)
        AnnouncementRuntime.acquire(this)
        AnnouncementRuntime.setOnTtsReadyCallback { drainStartupBuffer() }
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
                    drainStartupBuffer()
                }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        rebindAttempts = 0
        mainHandler.removeCallbacks(rebindRunnable)
        AnnouncementDiagnostics.setListenerConnected(true)
        val gapMs = disconnectedAtMs?.let { (SystemClock.elapsedRealtime() - it).coerceAtLeast(0L) }
        if (gapMs != null) {
            // A disconnect→reconnect gap is a technical sign that the process may have been frozen.
            val intervalMs = AnnouncementDiagnostics.snapshot().selfCheckIntervalMs
                ?: SelfCheckPolicy.HEALTHY_INTERVAL_MS
            AnnouncementDiagnostics.record(
                DiagnosticCode.LISTENER_RECONNECTED,
                "$packageName gapMs=$gapMs intervalMs=$intervalMs " +
                    "gapThresholdMs=${SelfCheckPolicy.gapThresholdMs(intervalMs)} " +
                    "suspicious=${SelfCheckPolicy.isGapSuspicious(gapMs, intervalMs)}",
            )
        }
        disconnectedAtMs = null
        AnnouncementDiagnostics.record(DiagnosticCode.LISTENER_CONNECTED, packageName)
        drainStartupBuffer()
        // Backup keepalive: a successful bind is a good moment to make sure the FGS exists.
        AnnouncementForegroundService.start(this)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        disconnectedAtMs = SystemClock.elapsedRealtime()
        mainHandler.removeCallbacks(rebindRunnable)
        AnnouncementDiagnostics.setListenerConnected(false)
        AnnouncementDiagnostics.record(DiagnosticCode.LISTENER_DISCONNECTED, packageName)
        // Rebind immediately instead of waiting for the backoff timer, then keep retrying.
        if (ListenerBinding.isAccessGranted(this)) {
            ListenerBinding.requestRebind(this, force = true, source = "listener_disconnect")
        }
        scheduleRebind()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val packageName = sbn.packageName ?: return
        val arrivedAtMs = SystemClock.elapsedRealtime()
        AnnouncementDiagnostics.onIncoming(packageName)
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
        // Dedup/cooldown metadata stays in memory only; never persisted or logged as content.
        val enriched = parsed.copy(
            notificationKey = sbn.key,
            postTimeMs = sbn.postTime,
            title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        )
        if (packageFilter.hasReceivedFirstSnapshot() && !packageFilter.isSelected(packageName)) {
            AnnouncementDiagnostics.noteIgnored(packageName)
            return
        }
        if (!startupReady()) {
            bufferOrDrop(enriched, arrivedAtMs)
            return
        }
        deliverParsed(enriched, arrivedAtMs)
    }

    /** Ready = package selection loaded from DataStore AND TTS engine initialized. */
    private fun startupReady(): Boolean =
        packageFilter.hasReceivedFirstSnapshot() && AnnouncementDiagnostics.snapshot().ttsReady

    private fun bufferOrDrop(notification: ParsedNotification, arrivedAtMs: Long) {
        val packageName = notification.packageName
        val result = startupBuffer.enqueue(
            notification = notification,
            arrivedAtMs = arrivedAtMs,
            ready = startupReady(),
            nowMs = SystemClock.elapsedRealtime(),
        )
        if (result.expiredDropped > 0) {
            AnnouncementDiagnostics.record(
                DiagnosticCode.STARTUP_BUFFER_EXPIRED,
                "$packageName dropped=${result.expiredDropped}",
            )
        }
        when (result.outcome) {
            StartupBufferOutcome.DELIVER_NOW -> deliverParsed(notification, arrivedAtMs)
            StartupBufferOutcome.BUFFERED -> AnnouncementDiagnostics.record(
                DiagnosticCode.STARTUP_BUFFERED,
                "$packageName buffered=${result.entries.size}",
            )
            StartupBufferOutcome.DROPPED_CAP -> AnnouncementDiagnostics.record(
                DiagnosticCode.STARTUP_BUFFER_DROPPED,
                "$packageName capDropped=${result.capDropped} buffered=${result.entries.size}",
            )
            StartupBufferOutcome.DROPPED_EXPIRED -> Unit
        }
    }

    /** Drains buffered cold-start/reconnect notifications in FIFO order once settings and TTS are ready. */
    private fun drainStartupBuffer() {
        if (!startupReady()) return
        val result = startupBuffer.drain(ready = true, nowMs = SystemClock.elapsedRealtime())
        if (result.expiredCount > 0) {
            AnnouncementDiagnostics.record(
                DiagnosticCode.STARTUP_BUFFER_EXPIRED,
                "drainExpired=${result.expiredCount}",
            )
        }
        if (result.toDeliver.isEmpty()) return
        AnnouncementDiagnostics.record(
            DiagnosticCode.STARTUP_BUFFER_DRAINED,
            "count=${result.toDeliver.size}",
        )
        result.toDeliver.forEach { entry ->
            deliverParsed(entry.notification, entry.arrivedAtMs)
        }
    }

    private fun deliverParsed(notification: ParsedNotification, arrivedAtMs: Long) {
        val packageName = notification.packageName
        if (!packageFilter.isSelected(packageName)) {
            AnnouncementDiagnostics.noteIgnored(packageName)
            return
        }
        // Self-heal a missing/reclaimed engine before deciding this notification.
        AnnouncementRuntime.selfCheck()
        onNotificationParsed(notification, arrivedAtMs)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) = Unit

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        AnnouncementDiagnostics.setListenerConnected(false)
        AnnouncementDiagnostics.record(DiagnosticCode.LISTENER_DESTROYED, packageName)
        AnnouncementRuntime.setOnTtsReadyCallback(null)
        startupBuffer.clear()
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

    /**
     * MessagingStyle extraction is best-effort: the whole call is wrapped in runCatching and
     * degrades to an empty list on any platform/API mismatch, so suppressing the NewApi lint
     * here does not change behaviour on API 29 devices.
     */
    @SuppressLint("NewApi")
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
