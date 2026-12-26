package com.zhangbin1027.earphoneannouncer.audio

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Observes real audio output routing and headset product name without owning any service.
 * Call start/stop from the lifecycle owner; both operations are idempotent.
 *
 * On Android 13+ (API 33+), `route` comes from `getAudioDevicesForAttributes` using the exact
 * same AudioAttributes as TTS playback, so a connected headset with audio routed to the speaker
 * is detected as SPEAKER. On API 29-32 that public API is unavailable, so the fallback is the
 * available output device list and a wrong-route headset cannot be detected on those versions.
 * Product names are read via AudioDeviceInfo.getProductName() on API 31+; if Bluetooth
 * permission is denied, the name degrades to the device type without affecting routing or
 * speech. No permissions are added. `state` remains the derived headset connection.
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
        val outputDevices = readOutputDevices()
        val connection = EarphoneDeviceClassifier.classify(outputDevices.map { it.type }.toSet())
        val routedDevices = readRoutedDevices(outputDevices)
        mutableRoute.value = AudioRoutePolicy.fromDevices(routedDevices, connection)
        mutableState.value = connection
    }

    /**
     * Real routing for announcement audio on API 33+ (getAudioDevicesForAttributes). That public
     * API does not exist on API 30-32 either, so API 29-32 falls back to the available output
     * device list; SecurityException also degrades to the output list instead of UNKNOWN.
     */
    private fun readRoutedDevices(outputDevices: List<AudioDeviceDescription>): List<AudioDeviceDescription> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val routed = routedDevicesApi33() ?: outputDevices
            if (routed.isNotEmpty()) return routed
        }
        return outputDevices
    }

    /** API 33+ only; null on SecurityException so the caller degrades to the available outputs. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun routedDevicesApi33(): List<AudioDeviceDescription>? = try {
        audioManager.getAudioDevicesForAttributes(AnnouncementAudioAttributes.SPEECH)
            .map(::toDescription)
    } catch (_: SecurityException) {
        // Bluetooth permission denied must degrade, not turn the route into UNKNOWN.
        null
    }

    private fun readOutputDevices(): List<AudioDeviceDescription> = try {
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .map(::toDescription)
    } catch (_: SecurityException) {
        // Some platform builds restrict Bluetooth device inspection; fail closed.
        emptyList()
    }

    private fun toDescription(device: AudioDeviceInfo): AudioDeviceDescription {
        val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { device.productName?.toString() }.getOrNull()
        } else {
            null
        }
        return AudioDeviceDescription(type = device.type, productName = name)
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
