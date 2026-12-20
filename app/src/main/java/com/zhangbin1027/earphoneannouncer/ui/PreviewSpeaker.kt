package com.zhangbin1027.earphoneannouncer.ui

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.io.Closeable
import java.util.Locale

/**
 * UI-only preview voice for the "试听一句" card. It speaks a fixed sample sentence with the
 * current speech rate and never touches the announcement pipeline, stored settings or
 * notification content.
 */
internal class PreviewSpeaker(context: Context) : Closeable {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var ready = false
    private var pendingText: String? = null
    private var pendingRate: Float = 1f

    fun speak(sample: String, rate: Float) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { speak(sample, rate) }
            return
        }
        pendingText = sample
        pendingRate = rate.coerceIn(MIN_RATE, MAX_RATE)
        if (engine == null) {
            createEngine()
        } else if (ready) {
            flushPending()
        }
    }

    private fun createEngine() {
        val created = TextToSpeech(appContext) { status ->
            mainHandler.post {
                if (status == TextToSpeech.SUCCESS) {
                    val language = engine?.setLanguage(Locale.SIMPLIFIED_CHINESE)
                    ready = language != null && language >= TextToSpeech.LANG_AVAILABLE
                } else {
                    ready = false
                }
                if (ready) flushPending() else pendingText = null
            }
        }
        engine = created
    }

    private fun flushPending() {
        val tts = engine ?: return
        val text = pendingText ?: return
        if (!ready) return
        pendingText = null
        tts.setSpeechRate(pendingRate)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), UTTERANCE_ID)
    }

    override fun close() {
        val tts = engine
        engine = null
        ready = false
        pendingText = null
        if (tts != null) {
            runCatching { tts.stop() }
            runCatching { tts.shutdown() }
        }
    }

    private companion object {
        const val MIN_RATE = 0.5f
        const val MAX_RATE = 2.0f
        const val UTTERANCE_ID = "ui_preview"
    }
}
