package com.zhangbin1027.earphoneannouncer.audio

import android.media.AudioDeviceInfo

/** Real output-route category derived from AudioManager.getDevices/GetDevicesForAttributes. */
enum class AudioRouteKind { HEADSET, SPEAKER, UNKNOWN }

/** Pure device description used by the route policy and its JVM unit tests. */
data class AudioDeviceDescription(
    val type: Int,
    val productName: String? = null,
)

/**
 * Real, content-free audio output route. [deviceName] is only the hardware product name
 * reported by AudioDeviceInfo.getProductName(); no notification data is ever part of it.
 */
data class AudioRoute(
    val kind: AudioRouteKind,
    val connection: EarphoneConnection,
    val deviceType: Int = AudioDeviceInfo.TYPE_UNKNOWN,
    val deviceName: String? = null,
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

    private val usbTypes = setOf(
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
    )

    private val speakerTypes = setOf(
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE,
    )

    /**
     * Derives the real route from the devices actually selected for announcement audio
     * (getAudioDevicesForAttributes), while [connection] may still be derived from the wider
     * output device list. A connected headset with speaker routing therefore produces
     * SPEAKER, never a fake HEADSET. Fails closed to UNKNOWN when unreadable.
     */
    fun fromDevices(
        routedDevices: List<AudioDeviceDescription>,
        connection: EarphoneConnection = EarphoneDeviceClassifier.classify(
            routedDevices.map { it.type }.toSet(),
        ),
    ): AudioRoute {
        val headsets = routedDevices.filter { it.type in bluetoothPriority || it.type in wiredPriority }
        val best = headsets.maxByOrNull { priorityOf(it.type) }
        if (best != null) {
            return AudioRoute(
                kind = AudioRouteKind.HEADSET,
                connection = EarphoneDeviceClassifier.classify(setOf(best.type)),
                deviceType = best.type,
                deviceName = best.productName?.trim()?.takeIf { it.isNotEmpty() },
            )
        }
        if (routedDevices.any { it.type in speakerTypes }) {
            return AudioRoute(kind = AudioRouteKind.SPEAKER, connection = connection)
        }
        return AudioRoute(kind = AudioRouteKind.UNKNOWN, connection = connection)
    }

    /**
     * Status label: Bluetooth product name when available (fallback 「蓝牙耳机」), wired
     「有线耳机」(USB-C shows its product name when readable, otherwise the type fallback),
     speaker or unknown. Never fabricates a model name.
     */
    fun displayName(route: AudioRoute): String = when (route.kind) {
        AudioRouteKind.HEADSET -> when (route.connection) {
            EarphoneConnection.BLUETOOTH -> route.deviceName ?: "蓝牙耳机"
            EarphoneConnection.WIRED -> if (route.deviceType in usbTypes) {
                route.deviceName ?: "有线耳机"
            } else {
                "有线耳机"
            }
            EarphoneConnection.NONE -> "耳机"
        }
        AudioRouteKind.SPEAKER -> if (route.connection != EarphoneConnection.NONE) {
            "扬声器（耳机已连接但未走耳机）"
        } else {
            "扬声器（未连接耳机）"
        }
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
