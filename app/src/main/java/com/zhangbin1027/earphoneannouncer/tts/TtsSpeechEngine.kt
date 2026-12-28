package com.zhangbin1027.earphoneannouncer.tts

import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.annotation.MainThread
import com.zhangbin1027.earphoneannouncer.audio.AnnouncementAudioAttributes
import com.zhangbin1027.earphoneannouncer.audio.AudioRoute
import com.zhangbin1027.earphoneannouncer.audio.AudioRouteKind
import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.diagnostics.AnnouncementDiagnostics
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticCode
import com.zhangbin1027.earphoneannouncer.settings.MusicHandlingMode
import com.zhangbin1027.earphoneannouncer.util.RetryBackoff
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.Closeable
import java.util.Locale
import java.util.UUID

/**
 * Local-only TTS engine. All mutable state and Android audio/TTS calls are confined to main.
 * It never logs or persists utterance text and refuses to speak without an earphone.
 */
class TtsSpeechEngine(
    context: Context,
    private val earphoneState: StateFlow<EarphoneConnection>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val onSpeechStarted: (SpeechRequest, String, Long) -> Unit = { _, _, _ -> },
    private val earphoneRoute: StateFlow<AudioRoute>? = null,
    private val allowSpeakerWhenNoEarphone: () -> Boolean = { false },
    private val onTtsReady: () -> Unit = {},
) : Closeable {
    private companion object {
        const val MIN_SPEECH_RATE = 0.5f
        const val MAX_SPEECH_RATE = 2.0f
        const val CHIME_VOLUME = 80
        const val CHIME_DURATION_MS = 150
        const val DRAIN_RETRY_MS = 1_500L
        const val UTTERANCE_WATCHDOG_MS = 20_000L
        const val TTS_INIT_TIMEOUT_MS = 10_000L
        const val TTS_RETRY_BASE_MS = 2_000L
        const val TTS_RETRY_MAX_MS = 30_000L
    }

    private data class QueuedSpeech(
        val request: SpeechRequest,
        val enqueuedAtMs: Long,
        val packageName: String,
        val arrivedAtMs: Long,
        val bypassQueue: Boolean,
        val cooldownKey: String,
        val extraCooldownKeys: List<String> = emptyList(),
        val retryCount: Int = 0,
    )

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val pending = ArrayDeque<QueuedSpeech>()
    private val lastSpokenAtMs = mutableMapOf<String, Long>()
    private val ttsAudioAttributes = AnnouncementAudioAttributes.SPEECH
    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        mainHandler.post {
            if (change == AudioManager.AUDIOFOCUS_LOSS ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
            ) {
                stopAndClear(FocusReleaseTrigger.FOCUS_LOSS)
            }
        }
    }
    /**
     * PAUSE: AUDIOFOCUS_GAIN_TRANSIENT (public API, API 8+) asks the current owner (music player)
     * to pause; abandoning restores playback. DUCK: AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK only lowers
     * the music volume. Both use the exact AudioAttributes TTS speaks with.
     */
    private fun buildFocusRequest(gainType: Int): AudioFocusRequest =
        AudioFocusRequest.Builder(gainType)
            .setAudioAttributes(ttsAudioAttributes)
            .setOnAudioFocusChangeListener(audioFocusListener)
            .build()

    private val pauseFocusRequest = buildFocusRequest(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
    private val duckFocusRequest = buildFocusRequest(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)

    private fun focusRequestFor(mode: MusicHandlingMode): AudioFocusRequest = when (mode) {
        MusicHandlingMode.PAUSE -> pauseFocusRequest
        MusicHandlingMode.DUCK -> duckFocusRequest
    }

    private var focusSession = AudioFocusSessionState()
    /** Single lifecycle snapshot; every mutation goes through [TtsLifecyclePolicy.reduce]. */
    private var lifecycle = TtsLifecycleState()
    private var textToSpeech: TextToSpeech? = null
    private var toneGenerator: ToneGenerator? = null
    private var chineseLanguageAvailable = false
    private var enabled = false
    private var speakerAllowed = allowSpeakerWhenNoEarphone()
    private var speechRate = 1.0f
    private var cooldownMs = DEFAULT_SAME_SENDER_COOLDOWN_MS
    private var musicHandling = MusicHandlingMode.PAUSE
    private var drainRetryScheduled = false
    private var stateJob: Job

    private fun applyLifecycle(event: TtsEvent) {
        lifecycle = TtsLifecyclePolicy.reduce(lifecycle, event)
    }

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) {
            mainHandler.post {
                AnnouncementDiagnostics.setLastUtteranceStage("started")
                AnnouncementDiagnostics.record(DiagnosticCode.TTS_UTTERANCE_STARTED)
            }
        }

        override fun onDone(utteranceId: String) {
            mainHandler.post {
                AnnouncementDiagnostics.setLastUtteranceStage("done")
                AnnouncementDiagnostics.record(DiagnosticCode.TTS_UTTERANCE_DONE)
                finishUtterance(utteranceId)
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String) {
            onError(utteranceId, TextToSpeech.ERROR)
        }

        override fun onError(utteranceId: String, errorCode: Int) {
            mainHandler.post {
                AnnouncementDiagnostics.setLastUtteranceStage("error:$errorCode")
                AnnouncementDiagnostics.record(
                    DiagnosticCode.TTS_UTTERANCE_ERROR,
                    "error=$errorCode",
                )
                finishUtterance(utteranceId)
            }
        }
    }

    private val ttsInitTimeoutRunnable = Runnable {
        if (!TtsLifecyclePolicy.canAcceptInitCallback(lifecycle)) return@Runnable
        handleTtsInitFailure("init_timeout")
    }

    private val ttsRetryRunnable = Runnable {
        if (lifecycle.closed) return@Runnable
        applyLifecycle(TtsEvent.RetryFired)
        releaseTts()
        createTextToSpeech()
    }

    private val drainRetryRunnable = Runnable {
        drainRetryScheduled = false
        if (!lifecycle.closed) drainQueue()
    }

    private val utteranceWatchdogRunnable = Runnable {
        if (!TtsLifecyclePolicy.shouldFireWatchdog(lifecycle)) return@Runnable
        applyLifecycle(TtsEvent.WatchdogTimeout)
        // Stop the wedged utterance first so the engine is never left speaking after a timeout.
        runCatching { textToSpeech?.stop() }
        AnnouncementDiagnostics.setLastUtteranceStage("timeout")
        AnnouncementDiagnostics.record(DiagnosticCode.AUDIO_FOCUS_TIMEOUT, "utterance_timeout")
        releaseFocus(FocusReleaseTrigger.TIMEOUT)
        if (canSpeakNow()) drainQueue()
    }

    init {
        createTextToSpeech()
        stateJob = scope.launch(Dispatchers.Main.immediate) {
            earphoneState.collectLatest { connection ->
                if (connection == EarphoneConnection.NONE && !speakerAllowed) {
                    stopAndClear()
                } else {
                    drainQueue()
                }
            }
        }
    }

    /** Safe to call from any thread; state mutation is always posted to main. */
    fun setEnabled(value: Boolean) {
        mainHandler.post {
            if (lifecycle.closed) return@post
            enabled = value
            if (!value) stopAndClear()
        }
    }

    /** Safe to call from any thread; TTS configuration is applied on main. */
    fun setSpeechRate(value: Float) {
        mainHandler.post {
            if (lifecycle.closed) return@post
            speechRate = value.coerceIn(MIN_SPEECH_RATE, MAX_SPEECH_RATE)
            textToSpeech?.setSpeechRate(speechRate)
        }
    }

    /** Safe to call from any thread; cooldown enforcement is updated on main. */
    fun setCooldownMs(value: Long) {
        mainHandler.post {
            if (lifecycle.closed) return@post
            cooldownMs = value.coerceAtLeast(0L)
            cleanupExpiredCooldowns(SystemClock.elapsedRealtime())
        }
    }

    /** Safe to call from any thread; enables speaker fallback only when the user confirmed it. */
    fun setAllowSpeaker(value: Boolean) {
        mainHandler.post {
            if (lifecycle.closed) return@post
            speakerAllowed = value
            if (!value && earphoneState.value == EarphoneConnection.NONE) {
                stopAndClear()
            } else {
                drainQueue()
            }
        }
    }

    /**
     * Safe to call from any thread. Selects how the next focus session treats playing music:
     * PAUSE (AUDIOFOCUS_GAIN_TRANSIENT) or DUCK (AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK). If a focus
     * is already held, it stays held with the mode that acquired it and is abandoned with the
     * matching request, so switching mid-session never leaks the old request.
     */
    fun setMusicHandling(mode: MusicHandlingMode) {
        mainHandler.post {
            if (lifecycle.closed) return@post
            musicHandling = mode
        }
    }

    /**
     * Safe to call from any thread. The callback receives the admission result on main.
     * Cooldown is recorded only after TextToSpeech accepts the utterance.
     */
    fun enqueue(
        request: SpeechRequest,
        nowMs: Long = SystemClock.elapsedRealtime(),
        packageName: String = "",
        arrivedAtMs: Long = nowMs,
        bypassQueue: Boolean = false,
        cooldownKey: String = request.sender,
        extraCooldownKeys: List<String> = emptyList(),
        onResult: (SpeechAdmission) -> Unit = {},
    ) {
        mainHandler.post {
            onResult(
                enqueueOnMain(
                    request, nowMs, packageName, arrivedAtMs, bypassQueue, cooldownKey, extraCooldownKeys,
                ),
            )
        }
    }

    /** Rebuilds a missing or wedged engine (called from the foreground self-check). */
    fun selfCheck() {
        mainHandler.post {
            val missingEngine = textToSpeech == null
            if (!TtsLifecyclePolicy.shouldRebuildOnSelfCheck(lifecycle, missingEngine)) return@post
            AnnouncementDiagnostics.record(
                DiagnosticCode.TTS_ENGINE_REBUILT,
                "missingEngine=$missingEngine initialized=${lifecycle.initialized} " +
                    "initPending=${lifecycle.initPending} retryScheduled=${lifecycle.retryScheduled}",
            )
            releaseTts()
            createTextToSpeech()
        }
    }

    /**
     * SOUND_ONLY mode: a short locally generated tone, no TTS utterance and no notification text.
     * Callbacks run on main only after the tone attempt completes.
     */
    fun playChime(
        onStarted: () -> Unit = {},
        onResult: (Boolean) -> Unit = {},
    ) {
        mainHandler.post {
            if (lifecycle.closed || !enabled || !canSpeakNow() || !confirmRoute("chime")) {
                AnnouncementDiagnostics.setLastChimeResult(false)
                AnnouncementDiagnostics.record(DiagnosticCode.CHIME_FAILED, "not_ready")
                onResult(false)
                return@post
            }
            val generator = toneGenerator ?: runCatching {
                ToneGenerator(AudioManager.STREAM_MUSIC, CHIME_VOLUME)
            }.getOrNull()?.also { toneGenerator = it }
            if (generator == null) {
                AnnouncementDiagnostics.setLastChimeResult(false)
                AnnouncementDiagnostics.record(DiagnosticCode.CHIME_FAILED, "tone_generator=null")
                onResult(false)
                return@post
            }
            val started = runCatching {
                generator.startTone(ToneGenerator.TONE_PROP_BEEP, CHIME_DURATION_MS)
            }.getOrDefault(false)
            AnnouncementDiagnostics.setLastChimeResult(started)
            AnnouncementDiagnostics.record(
                if (started) DiagnosticCode.CHIME_PLAYED else DiagnosticCode.CHIME_FAILED,
                if (started) "started" else "startTone=false",
            )
            if (started) onStarted()
            onResult(started)
        }
    }

    @MainThread
    private fun createTextToSpeech() {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (lifecycle.closed) return
        applyLifecycle(TtsEvent.InitRequested)
        mainHandler.removeCallbacks(ttsInitTimeoutRunnable)
        mainHandler.postDelayed(ttsInitTimeoutRunnable, TTS_INIT_TIMEOUT_MS)
        AnnouncementDiagnostics.setTtsState(
            ready = false,
            languageOk = false,
            attempts = lifecycle.initAttempts,
        )
        val engine = runCatching {
            TextToSpeech(appContext) { status ->
                mainHandler.post {
                    if (!TtsLifecyclePolicy.canAcceptInitCallback(lifecycle)) return@post
                    mainHandler.removeCallbacks(ttsInitTimeoutRunnable)
                    if (status == TextToSpeech.SUCCESS) {
                        initializeChineseVoice()
                    } else {
                        handleTtsInitFailure("init_status=$status")
                    }
                }
            }
        }.getOrNull()
        if (engine == null) {
            // A throwing constructor must not crash the runtime; retry like any init failure.
            handleTtsInitFailure("create_exception")
            return
        }
        textToSpeech = engine
        runCatching { engine.setAudioAttributes(ttsAudioAttributes) }
        engine.setOnUtteranceProgressListener(progressListener)
    }

    @MainThread
    private fun handleTtsInitFailure(reason: String) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (lifecycle.closed) return
        applyLifecycle(TtsEvent.InitFailed)
        chineseLanguageAvailable = false
        AnnouncementDiagnostics.setTtsState(
            ready = false,
            languageOk = false,
            attempts = lifecycle.initAttempts,
        )
        AnnouncementDiagnostics.record(
            DiagnosticCode.TTS_INIT_RETRY,
            "$reason attempt=${lifecycle.initAttempts}",
        )
        scheduleTtsRetry()
    }

    @MainThread
    private fun scheduleTtsRetry() {
        if (!TtsLifecyclePolicy.shouldScheduleInitRetry(lifecycle)) return
        applyLifecycle(TtsEvent.RetryScheduled)
        val delayMs = RetryBackoff.delayMs(
            attempt = (lifecycle.initAttempts - 1).coerceAtLeast(0),
            baseMs = TTS_RETRY_BASE_MS,
            maxMs = TTS_RETRY_MAX_MS,
        )
        mainHandler.postDelayed(ttsRetryRunnable, delayMs)
    }

    @MainThread
    private fun releaseTts() {
        runCatching { textToSpeech?.stop() }
        runCatching { textToSpeech?.shutdown() }
        textToSpeech = null
        chineseLanguageAvailable = false
        mainHandler.removeCallbacks(ttsInitTimeoutRunnable)
        mainHandler.removeCallbacks(utteranceWatchdogRunnable)
        applyLifecycle(TtsEvent.EngineReleased)
        // Switching/releasing the engine mid-utterance must not leak focus or the watchdog.
        releaseFocus(FocusReleaseTrigger.ENGINE_RELEASED)
        AnnouncementDiagnostics.setTtsState(
            ready = false,
            languageOk = false,
            attempts = lifecycle.initAttempts,
        )
    }

    @MainThread
    private fun initializeChineseVoice() {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (lifecycle.closed) return
        val engine = textToSpeech
        if (engine == null) {
            handleTtsInitFailure("engine_null")
            return
        }
        val availability = runCatching { engine.isLanguageAvailable(Locale.SIMPLIFIED_CHINESE) }
            .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        val languageResult = if (availability >= TextToSpeech.LANG_AVAILABLE) {
            runCatching { engine.setLanguage(Locale.SIMPLIFIED_CHINESE) }
                .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        } else {
            availability
        }
        if (languageResult >= TextToSpeech.LANG_AVAILABLE) {
            chineseLanguageAvailable = true
            applyLifecycle(TtsEvent.InitSucceeded)
            runCatching { engine.setSpeechRate(speechRate) }
            AnnouncementDiagnostics.setTtsState(
                ready = true,
                languageOk = true,
                attempts = lifecycle.initAttempts,
            )
            AnnouncementDiagnostics.record(
                DiagnosticCode.TTS_READY,
                "attempt=${lifecycle.initAttempts}",
            )
            drainQueue()
            onTtsReady()
        } else {
            handleTtsInitFailure("language=$languageResult")
        }
    }

    @MainThread
    private fun enqueueOnMain(
        request: SpeechRequest,
        nowMs: Long,
        packageName: String,
        arrivedAtMs: Long,
        bypassQueue: Boolean,
        cooldownKey: String,
        extraCooldownKeys: List<String> = emptyList(),
    ): SpeechAdmission {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (lifecycle.closed) return SpeechAdmission.INVALID
        cleanupExpiredCooldowns(nowMs)
        val admission = SpeechQueuePolicy.admit(
            request = request,
            enabled = enabled,
            nowMs = nowMs,
            lastSpokenAtMs = lastSpokenAtMs[cooldownKey],
            cooldownMs = cooldownMs,
        )
        if (admission != SpeechAdmission.ACCEPT) return admission
        if (!canSpeakNow() || !confirmRoute("enqueue")) return SpeechAdmission.INVALID

        val queued = QueuedSpeech(
            request = request,
            enqueuedAtMs = nowMs,
            packageName = packageName,
            arrivedAtMs = arrivedAtMs,
            bypassQueue = bypassQueue,
            cooldownKey = cooldownKey,
            extraCooldownKeys = extraCooldownKeys,
        )
        if (bypassQueue) {
            // Delayed past the threshold (e.g. after a freeze): drop whatever is pending,
            // preempt any active utterance, and speak this one next without TTL expiry.
            stopAndClear()
            pending.addFirst(queued)
        } else {
            pending.addLast(queued)
            while (pending.size > DEFAULT_MAX_PENDING_SPEECHES) pending.removeFirst()
        }
        drainQueue(nowMs)
        return SpeechAdmission.ACCEPT
    }

    @MainThread
    private fun drainQueue(nowMs: Long = SystemClock.elapsedRealtime()) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (lifecycle.closed || !enabled || pending.isEmpty()) return
        if (!canSpeakNow() || !confirmRoute("drain")) return
        if (lifecycle.activeUtteranceId != null) return
        if (!lifecycle.initialized || !chineseLanguageAvailable) {
            if (pending.isNotEmpty()) {
                AnnouncementDiagnostics.record(
                    DiagnosticCode.TTS_NOT_READY,
                    "pending=${pending.size} initPending=${lifecycle.initPending}",
                )
                if (!lifecycle.initPending) scheduleTtsRetry()
            }
            return
        }

        cleanupExpiredCooldowns(nowMs)
        while (pending.isNotEmpty()) {
            val queued = pending.removeFirst()
            if (queued.bypassQueue) {
                if (SpeechQueuePolicy.isBypassExpired(
                        arrivedAtMs = queued.arrivedAtMs,
                        enqueuedAtMs = queued.enqueuedAtMs,
                        nowMs = nowMs,
                        retryCount = queued.retryCount,
                    )
                ) {
                    recordBypassExpired(queued, nowMs, "deadline")
                    continue
                }
            } else if (SpeechQueuePolicy.isExpired(queued.enqueuedAtMs, nowMs)) {
                continue
            }

            val admission = SpeechQueuePolicy.admit(
                request = queued.request,
                enabled = enabled,
                nowMs = nowMs,
                lastSpokenAtMs = lastSpokenAtMs[queued.cooldownKey],
                cooldownMs = cooldownMs,
            )
            if (admission != SpeechAdmission.ACCEPT) continue

            // Request focus once per speech session (pause or duck per setting); denial never drops speech.
            ensureAudioFocusForSession()

            val utteranceId = UUID.randomUUID().toString()
            applyLifecycle(TtsEvent.SpeakStarted(utteranceId))
            mainHandler.removeCallbacks(utteranceWatchdogRunnable)
            mainHandler.postDelayed(utteranceWatchdogRunnable, UTTERANCE_WATCHDOG_MS)
            val result = runCatching {
                textToSpeech?.speak(
                    queued.request.utterance,
                    TextToSpeech.QUEUE_FLUSH,
                    Bundle(),
                    utteranceId,
                )
            }.getOrNull() ?: TextToSpeech.ERROR
            AnnouncementDiagnostics.setLastSpeakResult(result)
            if (result == TextToSpeech.SUCCESS) {
                // Cooldown starts only once TTS has accepted the request.
                lastSpokenAtMs[queued.cooldownKey] = nowMs
                queued.extraCooldownKeys.forEach { key -> lastSpokenAtMs[key] = nowMs }
                onSpeechStarted(queued.request, queued.cooldownKey, nowMs)
                AnnouncementDiagnostics.record(
                    DiagnosticCode.TTS_SPEAK_ACCEPTED,
                    "result=SUCCESS",
                )
                val latencyMs = if (queued.arrivedAtMs > 0L) {
                    (nowMs - queued.arrivedAtMs).coerceAtLeast(0L)
                } else {
                    -1L
                }
                AnnouncementDiagnostics.record(
                    DiagnosticCode.SPEAK_LATENCY,
                    "${queued.packageName.ifBlank { "unknown" }} delayMs=$latencyMs " +
                        "bypass=${queued.bypassQueue}",
                )
                return
            }
            AnnouncementDiagnostics.record(
                DiagnosticCode.TTS_SPEAK_FAILED,
                "result=$result",
            )
            AnnouncementDiagnostics.setLastUtteranceStage("speak_failed:$result")
            applyLifecycle(TtsEvent.UtteranceEnded(utteranceId))
            mainHandler.removeCallbacks(utteranceWatchdogRunnable)
            releaseFocus(FocusReleaseTrigger.SPEAK_FAILED)
            if (queued.bypassQueue) {
                requeueBypassOrDrop(queued, nowMs, "speak_failed")
            } else if (!SpeechQueuePolicy.isExpired(queued.enqueuedAtMs, nowMs)) {
                pending.addFirst(queued)
                scheduleDrainRetry(queued)
            }
            return
        }
    }

    /**
     * A bypass request is retried at most [SpeechQueuePolicy.isBypassExpired]'s limits.
     * Past the deadline or retry cap it is dropped with a `bypass_expired` diagnostic instead
     * of occupying the queue head forever.
     */
    @MainThread
    private fun requeueBypassOrDrop(queued: QueuedSpeech, nowMs: Long, cause: String) {
        val next = queued.copy(retryCount = queued.retryCount + 1)
        if (SpeechQueuePolicy.isBypassExpired(
                arrivedAtMs = next.arrivedAtMs,
                enqueuedAtMs = next.enqueuedAtMs,
                nowMs = nowMs,
                retryCount = next.retryCount,
            )
        ) {
            recordBypassExpired(next, nowMs, cause)
            return
        }
        pending.addFirst(next)
        scheduleDrainRetry(next)
    }

    @MainThread
    private fun recordBypassExpired(queued: QueuedSpeech, nowMs: Long, cause: String) {
        val baselineMs = if (queued.arrivedAtMs > 0L) queued.arrivedAtMs else queued.enqueuedAtMs
        val waitMs = (nowMs - baselineMs).coerceAtLeast(0L)
        AnnouncementDiagnostics.record(
            DiagnosticCode.BYPASS_EXPIRED,
            "${queued.packageName.ifBlank { "unknown" }} reason=bypass_expired " +
                "waitMs=$waitMs retries=${queued.retryCount} cause=$cause",
        )
    }

    @MainThread
    private fun scheduleDrainRetry(queued: QueuedSpeech) {
        if (lifecycle.closed || drainRetryScheduled) return
        val nowMs = SystemClock.elapsedRealtime()
        val remainingMs = if (queued.bypassQueue) {
            val baselineMs = if (queued.arrivedAtMs > 0L) queued.arrivedAtMs else queued.enqueuedAtMs
            DEFAULT_BYPASS_MAX_WAIT_MS - (nowMs - baselineMs)
        } else {
            DEFAULT_PENDING_SPEECH_TTL_MS - (nowMs - queued.enqueuedAtMs)
        }
        if (remainingMs <= 0L) return
        drainRetryScheduled = true
        mainHandler.postDelayed(drainRetryRunnable, minOf(DRAIN_RETRY_MS, remainingMs))
    }

    @MainThread
    private fun cleanupExpiredCooldowns(nowMs: Long) {
        val iterator = lastSpokenAtMs.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (nowMs - entry.value >= cooldownMs) iterator.remove()
        }
    }

    @MainThread
    private fun canSpeakNow(): Boolean =
        earphoneState.value != EarphoneConnection.NONE || speakerAllowed

    /** Confirms the real output route before speaking. Unknown routes fail closed. */
    @MainThread
    private fun confirmRoute(stage: String): Boolean {
        val route = earphoneRoute?.value
        val connection = earphoneState.value
        val label = route?.displayName ?: when (connection) {
            EarphoneConnection.BLUETOOTH -> "蓝牙耳机"
            EarphoneConnection.WIRED -> "有线耳机"
            EarphoneConnection.NONE -> "扬声器（未连接耳机）"
        }
        AnnouncementDiagnostics.setAudioRoute(label)
        val ok = when {
            route == null -> true
            route.kind == AudioRouteKind.HEADSET -> route.connection == connection
            route.kind == AudioRouteKind.SPEAKER -> speakerAllowed
            else -> false
        }
        AnnouncementDiagnostics.record(
            DiagnosticCode.AUDIO_ROUTE_CONFIRMED,
            "stage=$stage route=${route?.kind?.name ?: "inferred"} " +
                "connection=${connection.name} named=${route?.deviceName != null} " +
                "speakerAllowed=$speakerAllowed ok=$ok",
        )
        return ok
    }

    /**
     * Requests focus once per continuous speech session: AUDIOFOCUS_GAIN_TRANSIENT to pause
     * music (default) or AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK to lower its volume. A denial is
     * recorded and never blocks the utterance.
     */
    @MainThread
    private fun ensureAudioFocusForSession() {
        if (!AudioFocusPolicy.shouldRequest(focusSession)) return
        val mode = musicHandling
        val request = focusRequestFor(mode)
        val result = runCatching { audioManager.requestAudioFocus(request) }
            .getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        AnnouncementDiagnostics.setLastAudioFocusResult(result)
        val granted = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        focusSession = AudioFocusPolicy.onRequest(focusSession, granted, mode)
        AnnouncementDiagnostics.setAudioFocusHeld(focusSession.held)
        val gain = when (AudioFocusPolicy.gainKind(mode)) {
            FocusGainKind.TRANSIENT_PAUSE -> "AUDIOFOCUS_GAIN_TRANSIENT"
            FocusGainKind.TRANSIENT_MAY_DUCK -> "AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK"
        }
        AnnouncementDiagnostics.record(
            if (granted) DiagnosticCode.AUDIO_FOCUS_GRANTED else DiagnosticCode.AUDIO_FOCUS_DENIED,
            "result=$result mode=${mode.name} gain=$gain mayDuck=${mode == MusicHandlingMode.DUCK}",
        )
    }

    /**
     * Abandons the request that actually acquired focus (pause or duck) on queue-empty, error,
     * interrupt, timeout, stop, route-loss or engine-release so music always resumes.
     */
    @MainThread
    private fun releaseFocus(trigger: FocusReleaseTrigger) {
        if (!focusSession.held) return
        val mode = focusSession.heldMode ?: musicHandling
        val request = focusRequestFor(mode)
        val abandoned = runCatching { audioManager.abandonAudioFocusRequest(request) }
            .getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        focusSession = AudioFocusPolicy.onRelease(focusSession)
        AnnouncementDiagnostics.setAudioFocusHeld(false)
        AnnouncementDiagnostics.record(
            DiagnosticCode.AUDIO_FOCUS_RELEASED,
            "reason=${trigger.reason} mode=${mode.name} abandonResult=$abandoned",
        )
    }

    @MainThread
    private fun stopAndClear(trigger: FocusReleaseTrigger = FocusReleaseTrigger.STOP) {
        check(Looper.myLooper() == Looper.getMainLooper())
        pending.clear()
        applyLifecycle(TtsEvent.Stopped)
        drainRetryScheduled = false
        mainHandler.removeCallbacks(drainRetryRunnable)
        mainHandler.removeCallbacks(utteranceWatchdogRunnable)
        runCatching { textToSpeech?.stop() }
        releaseFocus(trigger)
    }

    @MainThread
    private fun finishUtterance(utteranceId: String) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (lifecycle.activeUtteranceId != utteranceId) return
        applyLifecycle(TtsEvent.UtteranceEnded(utteranceId))
        mainHandler.removeCallbacks(utteranceWatchdogRunnable)
        // Keep focus while the session still has queued utterances to avoid pause/resume flutter.
        if (AudioFocusPolicy.shouldRelease(
                focusSession,
                FocusReleaseTrigger.QUEUE_EMPTY,
                pending.isNotEmpty(),
            )
        ) {
            releaseFocus(FocusReleaseTrigger.QUEUE_EMPTY)
        }
        if (canSpeakNow()) {
            drainQueue()
        } else {
            releaseFocus(FocusReleaseTrigger.ROUTE_LOST)
        }
    }

    override fun close() {
        if (lifecycle.closed) return
        applyLifecycle(TtsEvent.Closed)
        if (Looper.myLooper() == Looper.getMainLooper()) {
            closeOnMain()
        } else {
            mainHandler.post { closeOnMain() }
        }
    }

    @MainThread
    private fun closeOnMain() {
        check(Looper.myLooper() == Looper.getMainLooper())
        stateJob.cancel()
        mainHandler.removeCallbacks(ttsInitTimeoutRunnable)
        mainHandler.removeCallbacks(ttsRetryRunnable)
        mainHandler.removeCallbacks(drainRetryRunnable)
        mainHandler.removeCallbacks(utteranceWatchdogRunnable)
        drainRetryScheduled = false
        stopAndClear()
        releaseTts()
        toneGenerator?.let { runCatching { it.release() } }
        toneGenerator = null
        enabled = false
        AnnouncementDiagnostics.setTtsState(
            ready = false,
            languageOk = false,
            attempts = lifecycle.initAttempts,
        )
    }
}
