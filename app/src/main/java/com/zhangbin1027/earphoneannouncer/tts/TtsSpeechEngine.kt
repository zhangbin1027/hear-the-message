package com.zhangbin1027.earphoneannouncer.tts

import android.content.Context
import android.media.AudioAttributes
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
import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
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
    private val onSpeechStarted: (SpeechRequest, Long) -> Unit = { _, _ -> },
) : Closeable {
    private companion object {
        const val MIN_SPEECH_RATE = 0.5f
        const val MAX_SPEECH_RATE = 2.0f
        const val CHIME_VOLUME = 80
        const val CHIME_DURATION_MS = 150
    }

    private data class QueuedSpeech(
        val request: SpeechRequest,
        val enqueuedAtMs: Long,
    )

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val pending = ArrayDeque<QueuedSpeech>()
    private val lastSpokenAtMs = mutableMapOf<String, Long>()
    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        mainHandler.post {
            if (change == AudioManager.AUDIOFOCUS_LOSS ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
            ) {
                stopAndClear()
            }
        }
    }
    private val audioFocusRequest = AudioFocusRequest.Builder(
        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
    ).setAudioAttributes(
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build(),
    ).setOnAudioFocusChangeListener(audioFocusListener).build()

    private var textToSpeech: TextToSpeech? = null
    private var toneGenerator: ToneGenerator? = null
    private var initialized = false
    private var chineseLanguageAvailable = false
    private var enabled = false
    private var speechRate = 1.0f
    private var cooldownMs = DEFAULT_SAME_SENDER_COOLDOWN_MS
    private var activeUtteranceId: String? = null
    private var stateJob: Job

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) = Unit

        override fun onDone(utteranceId: String) {
            mainHandler.post { finishUtterance(utteranceId) }
        }

        override fun onError(utteranceId: String) {
            mainHandler.post { finishUtterance(utteranceId) }
        }
    }

    init {
        textToSpeech = TextToSpeech(appContext) { status ->
            mainHandler.post {
                if (status == TextToSpeech.SUCCESS) initializeChineseVoice()
            }
        }
        textToSpeech?.setOnUtteranceProgressListener(progressListener)
        stateJob = scope.launch(Dispatchers.Main.immediate) {
            earphoneState.collectLatest { connection ->
                if (connection == EarphoneConnection.NONE) {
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
            enabled = value
            if (!value) stopAndClear()
        }
    }

    /** Safe to call from any thread; TTS configuration is applied on main. */
    fun setSpeechRate(value: Float) {
        mainHandler.post {
            speechRate = value.coerceIn(MIN_SPEECH_RATE, MAX_SPEECH_RATE)
            textToSpeech?.setSpeechRate(speechRate)
        }
    }

    /** Safe to call from any thread; cooldown enforcement is updated on main. */
    fun setCooldownMs(value: Long) {
        mainHandler.post {
            cooldownMs = value.coerceAtLeast(0L)
            cleanupExpiredCooldowns(SystemClock.elapsedRealtime())
        }
    }

    /**
     * Safe to call from any thread. The callback receives the admission result on main.
     * Cooldown is recorded only after TextToSpeech accepts the utterance.
     */
    fun enqueue(
        request: SpeechRequest,
        nowMs: Long = SystemClock.elapsedRealtime(),
        onResult: (SpeechAdmission) -> Unit = {},
    ) {
        mainHandler.post {
            onResult(enqueueOnMain(request, nowMs))
        }
    }

    /**
     * SOUND_ONLY mode: a short locally generated tone, no TTS utterance and no notification text.
     * The callback runs on main only after the tone has actually started.
     */
    fun playChime(onStarted: () -> Unit = {}) {
        mainHandler.post {
            if (!enabled || earphoneState.value == EarphoneConnection.NONE) return@post
            val generator = toneGenerator ?: runCatching {
                ToneGenerator(AudioManager.STREAM_MUSIC, CHIME_VOLUME)
            }.getOrNull()?.also { toneGenerator = it } ?: return@post
            val started = runCatching {
                generator.startTone(ToneGenerator.TONE_PROP_BEEP, CHIME_DURATION_MS)
            }.getOrDefault(false)
            if (started) onStarted()
        }
    }

    @MainThread
    private fun enqueueOnMain(request: SpeechRequest, nowMs: Long): SpeechAdmission {
        check(Looper.myLooper() == Looper.getMainLooper())
        cleanupExpiredCooldowns(nowMs)
        val admission = SpeechQueuePolicy.admit(
            request = request,
            enabled = enabled,
            nowMs = nowMs,
            lastSpokenAtMs = lastSpokenAtMs[request.sender],
            cooldownMs = cooldownMs,
        )
        if (admission != SpeechAdmission.ACCEPT) return admission
        if (earphoneState.value == EarphoneConnection.NONE) return SpeechAdmission.INVALID

        pending.addLast(QueuedSpeech(request, nowMs))
        while (pending.size > DEFAULT_MAX_PENDING_SPEECHES) pending.removeFirst()
        drainQueue(nowMs)
        return SpeechAdmission.ACCEPT
    }

    @MainThread
    private fun initializeChineseVoice() {
        check(Looper.myLooper() == Looper.getMainLooper())
        val engine = textToSpeech ?: return
        val locale = Locale.SIMPLIFIED_CHINESE
        val availability = engine.isLanguageAvailable(locale)
        chineseLanguageAvailable = availability >= TextToSpeech.LANG_AVAILABLE &&
            engine.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE
        initialized = chineseLanguageAvailable
        engine.setSpeechRate(speechRate)
        drainQueue()
    }

    @MainThread
    private fun drainQueue(nowMs: Long = SystemClock.elapsedRealtime()) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (!enabled || !initialized || !chineseLanguageAvailable) return
        if (earphoneState.value == EarphoneConnection.NONE) return
        if (activeUtteranceId != null) return

        cleanupExpiredCooldowns(nowMs)
        while (pending.isNotEmpty()) {
            val queued = pending.removeFirst()
            if (SpeechQueuePolicy.isExpired(queued.enqueuedAtMs, nowMs)) continue

            val admission = SpeechQueuePolicy.admit(
                request = queued.request,
                enabled = enabled,
                nowMs = nowMs,
                lastSpokenAtMs = lastSpokenAtMs[queued.request.sender],
                cooldownMs = cooldownMs,
            )
            if (admission != SpeechAdmission.ACCEPT) continue

            if (audioManager.requestAudioFocus(audioFocusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                if (!SpeechQueuePolicy.isExpired(queued.enqueuedAtMs, nowMs)) {
                    pending.addFirst(queued)
                }
                return
            }

            val utteranceId = UUID.randomUUID().toString()
            activeUtteranceId = utteranceId
            val result = textToSpeech?.speak(
                queued.request.utterance,
                TextToSpeech.QUEUE_FLUSH,
                Bundle(),
                utteranceId,
            ) ?: TextToSpeech.ERROR
            if (result == TextToSpeech.SUCCESS) {
                // Cooldown starts only once TTS has accepted the request.
                lastSpokenAtMs[queued.request.sender] = nowMs
                onSpeechStarted(queued.request, nowMs)
                return
            }
            finishUtterance(utteranceId)
        }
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
    private fun stopAndClear() {
        check(Looper.myLooper() == Looper.getMainLooper())
        pending.clear()
        activeUtteranceId = null
        textToSpeech?.stop()
        audioManager.abandonAudioFocusRequest(audioFocusRequest)
    }

    @MainThread
    private fun finishUtterance(utteranceId: String) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (activeUtteranceId != utteranceId) return
        activeUtteranceId = null
        audioManager.abandonAudioFocusRequest(audioFocusRequest)
        if (earphoneState.value != EarphoneConnection.NONE) drainQueue()
    }

    override fun close() {
        mainHandler.post {
            stateJob.cancel()
            stopAndClear()
            textToSpeech?.shutdown()
            textToSpeech = null
            toneGenerator?.release()
            toneGenerator = null
            initialized = false
            chineseLanguageAvailable = false
        }
    }
}
