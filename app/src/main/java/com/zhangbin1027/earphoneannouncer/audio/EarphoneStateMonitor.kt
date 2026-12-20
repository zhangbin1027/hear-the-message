package com.zhangbin1027.earphoneannouncer.audio

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Observes audio output routing without owning any long-lived Android service.
 * Call start/stop from the lifecycle owner; both operations are idempotent.
 */
class EarphoneStateMonitor(
    private val audioManager: AudioManager,
    private val callbackHandler: Handler = Handler(Looper.getMainLooper()),
) {
    private val mutableState = MutableStateFlow(EarphoneConnection.NONE)
    private var registered = false

    val state: StateFlow<EarphoneConnection> = mutableState.asStateFlow()

    @Synchronized
    fun start() {
        if (registered) {
            refresh()
            return
        }
        refresh()
        audioManager.registerAudioDeviceCallback(deviceCallback, callbackHandler)
        registered = true
    }

    @Synchronized
    fun stop() {
        if (!registered) return
        audioManager.unregisterAudioDeviceCallback(deviceCallback)
        registered = false
    }

    /** Refreshes synchronously and is safe to call from an audio-device callback. */
    fun refresh() {
        val outputTypes = try {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .map(AudioDeviceInfo::getType)
                .toSet()
        } catch (_: SecurityException) {
            // Some platform builds restrict Bluetooth device inspection; fail closed.
            emptySet()
        }
        mutableState.value = EarphoneDeviceClassifier.classify(outputTypes)
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            refresh()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            refresh()
        }

        override fun onAudioDevicesUpdated(updatedDevices: Array<out AudioDeviceInfo>) {
            refresh()
        }
    }
}
