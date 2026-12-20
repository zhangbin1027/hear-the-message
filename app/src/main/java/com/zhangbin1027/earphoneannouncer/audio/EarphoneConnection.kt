package com.zhangbin1027.earphoneannouncer.audio

import android.media.AudioDeviceInfo

/** Public state consumed by the future TTS/policy pipeline. */
enum class EarphoneConnection {
    BLUETOOTH,
    WIRED,
    NONE,
}

/** Pure, side-effect-free classification of output device types for unit testing. */
object EarphoneDeviceClassifier {
    private val bluetoothTypes = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
    )

    private val wiredTypes = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
    )

    /** Bluetooth wins if both categories are currently present. */
    fun classify(outputDeviceTypes: Set<Int>): EarphoneConnection {
        return when {
            outputDeviceTypes.any(bluetoothTypes::contains) -> EarphoneConnection.BLUETOOTH
            outputDeviceTypes.any(wiredTypes::contains) -> EarphoneConnection.WIRED
            else -> EarphoneConnection.NONE
        }
    }
}
