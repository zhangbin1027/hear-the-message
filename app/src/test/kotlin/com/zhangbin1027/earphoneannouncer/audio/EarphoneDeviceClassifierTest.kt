package com.zhangbin1027.earphoneannouncer.audio

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class EarphoneDeviceClassifierTest {
    @Test
    fun noOutputDevice_isNone() {
        assertEquals(
            EarphoneConnection.NONE,
            EarphoneDeviceClassifier.classify(emptySet()),
        )
    }

    @Test
    fun bluetoothA2dp_isBluetooth() {
        assertEquals(
            EarphoneConnection.BLUETOOTH,
            EarphoneDeviceClassifier.classify(setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)),
        )
    }

    @Test
    fun bluetoothScoAndBleHeadset_areBluetooth() {
        assertEquals(
            EarphoneConnection.BLUETOOTH,
            EarphoneDeviceClassifier.classify(
                setOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET),
            ),
        )
    }

    @Test
    fun wiredHeadphonesAndHeadset_areWired() {
        assertEquals(
            EarphoneConnection.WIRED,
            EarphoneDeviceClassifier.classify(
                setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET),
            ),
        )
    }

    @Test
    fun usbAudioDevices_areWired() {
        assertEquals(
            EarphoneConnection.WIRED,
            EarphoneDeviceClassifier.classify(
                setOf(AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET),
            ),
        )
    }

    @Test
    fun bluetoothTakesPrecedenceWhenBothArePresent() {
        assertEquals(
            EarphoneConnection.BLUETOOTH,
            EarphoneDeviceClassifier.classify(
                setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_WIRED_HEADPHONES),
            ),
        )
    }

    @Test
    fun unknownOutputDevice_isNone() {
        assertEquals(
            EarphoneConnection.NONE,
            EarphoneDeviceClassifier.classify(setOf(9999)),
        )
    }
}
