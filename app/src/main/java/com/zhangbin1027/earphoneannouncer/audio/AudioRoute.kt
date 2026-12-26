package com.zhangbin1027.earphoneannouncer.audio

import android.media.AudioDeviceInfo

/** Real output-route category derived from AudioManager.getDevices(GET_DEVICES_OUTPUTS). */
enum class AudioRouteKind { HEADSET, SPEAKER, UNKNOWN }

/** Pure device description (type only) used by the route policy and its JVM unit tests. */
data class AudioDeviceDescription(val type: Int)

/**
 * Real, content-free audio output route. Status is derived from the actual output devices,
 * never fabricated from a cached connection flag.
 */
data class AudioRoute(
    val kind: AudioRouteKind,
    val connection: EarphoneConnection,
    val deviceType: Int = AudioDeviceInfo.TYPE_UNKNOWN,
) {
    val displayName: String
        get() = AudioRoutePolicy.displayName(this)

    val isHeadset: Boolean
        get() = kind == AudioRouteKind.HEADSET && connection != EarphoneConnection.NONE

    val isSpeaker: Boolean
        get() = kind == AudioRouteKind.SPEAKER

    val isUnknown: Boolean
        get() = kind == AudioRouteKind.UNKNOWN
}

/** Pure classification/label policy; no Android service access and no permissions added. */
object AudioRoutePolicy {
    private val bluetoothPriority = mapOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP to 30,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO to 25,
        AudioDeviceInfo.TYPE_BLE_HEADSET to 20,
    )

    private val wiredPriority = mapOf(
        AudioDeviceInfo.TYPE_USB_HEADSET to 18,
        AudioDeviceInfo.TYPE_USB_DEVICE to 16,
        AudioDeviceInfo.TYPE_USB_ACCESSORY to 14,
        AudioDeviceInfo.TYPE_WIRED_HEADSET to 12,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES to 10,
    )

    private val speakerTypes = setOf(
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE,
    )

    /** Picks the highest-priority headset output; fails closed to UNKNOWN when unreadable. */
    fun fromDevices(devices: List<AudioDeviceDescription>): AudioRoute {
        val headsets = devices.filter { it.type in bluetoothPriority || it.type in wiredPriority }
        val best = headsets.maxByOrNull { priorityOf(it.type) }
        if (best != null) {
            return AudioRoute(
                kind = AudioRouteKind.HEADSET,
                connection = EarphoneDeviceClassifier.classify(setOf(best.type)),
                deviceType = best.type,
            )
        }
        if (devices.any { it.type in speakerTypes }) {
            return AudioRoute(
                kind = AudioRouteKind.SPEAKER,
                connection = EarphoneConnection.NONE,
            )
        }
        return AudioRoute(
            kind = AudioRouteKind.UNKNOWN,
            connection = EarphoneConnection.NONE,
        )
    }

    /** Status label: headset type / speaker / unknown, never a fake headset state. */
    fun displayName(route: AudioRoute): String = when (route.kind) {
        AudioRouteKind.HEADSET -> fallbackTypeName(route.deviceType)
        AudioRouteKind.SPEAKER -> "扬声器（未连接耳机）"
        AudioRouteKind.UNKNOWN -> "未知路由"
    }

    fun fallbackTypeName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        -> "蓝牙耳机"
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
        -> "有线耳机"
        else -> "耳机"
    }

    private fun priorityOf(type: Int): Int =
        bluetoothPriority[type] ?: wiredPriority[type] ?: 0
}
