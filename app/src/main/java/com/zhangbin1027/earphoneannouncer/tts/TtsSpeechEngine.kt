package com.zhangbin1027.earphoneannouncer.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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
 * Local-only TTS engine. It never logs or persists the utterance text.
 * The engine refuses to start speech unless a Bluetooth or wired output is present.
 */
class TtsSpeechEngine(
    context: Context,
    private val earphoneState: StateFlow<EarphoneConnection>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : Closeable {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val pending = ArrayDeque<SpeechRequest>()
    private val lastSpokenAtMs = mutableMapOf<String, Long>()
    private val audioFocusRequest = AudioFocusRequest.Builder(
        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
    ).setAudioAttributes(
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build(),
    ).build()

    private var textToSpeech: TextToSpeech? = null
    private var initialized = false
    private var chineseLanguageAvailable = false
    private var enabled = true
    private var speechRate = 1.0f
    private var activeUtteranceId: String? = null
    private var stateJob: Job

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) = Unit

        override fun onDone(utteranceId: String) {
            finishUtterance(utteranceId)
        }

        override fun onError(utteranceId: String) {
            finishUtterance(utteranceId)
        }
    }

    init {
        textToSpeech = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) initializeChineseVoice()
        }
        textToSpeech?.setOnUtteranceProgressListener(progressListener)
        stateJob = scope.launch {
            earphoneState.collectLatest { connection ->
                if (connection == EarphoneConnection.NONE) {
                    stopAndClear()
                } else {
                    drainQueue()
                }
            }
        }
    }

    fun setEnabled(value: Boolean) {
        enabled = value
        if (!value) stopAndClear()
    }

    fun setSpeechRate(value: Float) {
        speechRate = value.coerceIn(0.5f, 2.0f)
        textToSpeech?.setSpeechRate(speechRate)
    }

    fun enqueue(request: SpeechRequest, nowMs: Long = SystemClock.elapsedRealtime()): SpeechAdmission {
        val admission = SpeechQueuePolicy.admit(
            request = request,
            enabled = enabled,
            nowMs = nowMs,
            lastSpokenAtMs = lastSpokenAtMs[request.sender],
        )
        if (admission != SpeechAdmission.ACCEPT) return admission
        if (earphoneState.value == EarphoneConnection.NONE) return SpeechAdmission.INVALID

        lastSpokenAtMs[request.sender] = nowMs
        val updated = SpeechQueueReducer.enqueue(pending.toList(), request)
        pending.clear()
        pending.addAll(updated)
        drainQueue()
        return SpeechAdmission.ACCEPT
    }

    private fun initializeChineseVoice() {
        val engine = textToSpeech ?: return
        val locale = Locale.SIMPLIFIED_CHINESE
        val availability = engine.isLanguageAvailable(locale)
        chineseLanguageAvailable = availability >= TextToSpeech.LANG_AVAILABLE &&
            engine.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE
        initialized = chineseLanguageAvailable
        engine.setSpeechRate(speechRate)
        drainQueue()
    }

    private fun drainQueue() {
        if (!enabled || !initialized || !chineseLanguageAvailable) return
        if (earphoneState.value == EarphoneConnection.NONE) return
        if (activeUtteranceId != null) return
        val request = pending.removeFirstOrNull() ?: return
        if (audioManager.requestAudioFocus(audioFocusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            pending.addFirst(request)
            return
        }

        val utteranceId = UUID.randomUUID().toString()
        activeUtteranceId = utteranceId
        val result = textToSpeech?.speak(request.utterance, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
            ?: TextToSpeech.ERROR
        if (result == TextToSpeech.ERROR) finishUtterance(utteranceId)
    }

    private fun stopAndClear() {
        pending.clear()
        activeUtteranceId = null
        textToSpeech?.stop()
        audioManager.abandonAudioFocusRequest(audioFocusRequest)
    }

    private fun finishUtterance(utteranceId: String) {
        if (activeUtteranceId != utteranceId) return
        activeUtteranceId = null
        audioManager.abandonAudioFocusRequest(audioFocusRequest)
        if (earphoneState.value != EarphoneConnection.NONE) drainQueue()
    }

    override fun close() {
        stateJob.cancel()
        stopAndClear()
        textToSpeech?.shutdown()
        textToSpeech = null
        initialized = false
        chineseLanguageAvailable = false
    }
}
