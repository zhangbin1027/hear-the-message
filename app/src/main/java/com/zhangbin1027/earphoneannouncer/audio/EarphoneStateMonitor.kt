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
 * Observes real audio output routing without owning any long-lived Android service.
 * Call start/stop from the lifecycle owner; both operations are idempotent.
 * No permissions are added; `state` remains the derived headset connection for existing code.
 */
class EarphoneStateMonitor(
    private val audioManager: AudioManager,
    private val callbackHandler: Handler = Handler(Looper.getMainLooper()),
) {
    private val mutableRoute = MutableStateFlow(
        AudioRoute(AudioRouteKind.UNKNOWN, EarphoneConnection.NONE),
    )
    private val mutableState = MutableStateFlow(EarphoneConnection.NONE)
    private var registered = false

    val route: StateFlow<AudioRoute> = mutableRoute.asStateFlow()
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
        val devices = readOutputDevices()
        val resolved = AudioRoutePolicy.fromDevices(devices)
        mutableRoute.value = resolved
        mutableState.value = resolved.connection
    }

    private fun readOutputDevices(): List<AudioDeviceDescription> = try {
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .map { AudioDeviceDescription(type = it.type) }
    } catch (_: SecurityException) {
        // Some platform builds restrict device inspection; fail closed as unknown route.
        emptyList()
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            refresh()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            refresh()
        }
    }
}
