package com.zhangbin1027.earphoneannouncer.audio

import android.media.AudioDeviceInfo
import com.zhangbin1027.earphoneannouncer.announcement.AnnouncementDecision
import com.zhangbin1027.earphoneannouncer.announcement.AnnouncementDecisionPolicy
import com.zhangbin1027.earphoneannouncer.announcement.QuietHours
import com.zhangbin1027.earphoneannouncer.notification.ParsedNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioRoutePolicyTest {
    @Test
    fun bluetoothA2dp_reportsBluetoothHeadsetRoute() {
        val route = AudioRoutePolicy.fromDevices(
            listOf(
                AudioDeviceDescription(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER),
                AudioDeviceDescription(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP),
            ),
        )
        assertEquals(AudioRouteKind.HEADSET, route.kind)
        assertEquals(EarphoneConnection.BLUETOOTH, route.connection)
        assertEquals("蓝牙耳机", route.displayName)
        assertTrue(route.isHeadset)
        assertFalse(route.isSpeaker)
    }

    @Test
    fun wiredHeadset_reportsWiredHeadsetRoute() {
        val route = AudioRoutePolicy.fromDevices(
            listOf(AudioDeviceDescription(AudioDeviceInfo.TYPE_WIRED_HEADSET)),
        )
        assertEquals(AudioRouteKind.HEADSET, route.kind)
        assertEquals(EarphoneConnection.WIRED, route.connection)
        assertEquals("有线耳机", route.displayName)
    }

    @Test
    fun speakerOnly_reportsSpeakerRouteWithoutFakeHeadset() {
        val route = AudioRoutePolicy.fromDevices(
            listOf(AudioDeviceDescription(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)),
        )
        assertEquals(AudioRouteKind.SPEAKER, route.kind)
        assertEquals(EarphoneConnection.NONE, route.connection)
        assertEquals("扬声器（未连接耳机）", route.displayName)
        assertTrue(route.isSpeaker)
        assertFalse(route.isHeadset)
    }

    @Test
    fun emptyDevices_reportsUnknownRoute() {
        val route = AudioRoutePolicy.fromDevices(emptyList())
        assertEquals(AudioRouteKind.UNKNOWN, route.kind)
        assertEquals(EarphoneConnection.NONE, route.connection)
        assertEquals("未知路由", route.displayName)
        assertTrue(route.isUnknown)
    }

    @Test
    fun routedSpeakerWithConnectedBluetoothOutput_isSpeakerAndBlocksWhenSwitchOff() {
        // Real routing (getDevicesForAttributes) selects the speaker while a Bluetooth headset
        // remains in the available output list. route.kind must be SPEAKER, never HEADSET.
        val routed = AudioRoutePolicy.fromDevices(
            routedDevices = listOf(AudioDeviceDescription(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)),
            connection = EarphoneConnection.BLUETOOTH,
        )
        assertEquals(AudioRouteKind.SPEAKER, routed.kind)
        assertEquals(EarphoneConnection.BLUETOOTH, routed.connection)
        assertTrue(routed.isSpeaker)
        assertFalse(routed.isHeadset)
        assertTrue(routed.displayName.contains("扬声器"))

        val notification = ParsedNotification(
            packageName = "com.tencent.mm",
            sender = "联系人甲",
            groupName = null,
            content = "你好",
            isGroup = false,
            isSummary = false,
        )
        val decision = AnnouncementDecisionPolicy.decide(
            notification = notification,
            earphoneConnection = EarphoneConnection.BLUETOOTH,
            enabled = true,
            nowMinute = 12 * 60,
            quietHours = QuietHours(),
            nowMs = 31_000L,
            lastSpokenAtMs = null,
            allowSpeakerWhenNoEarphone = false,
            audioRoute = routed,
        )
        assertEquals(
            AnnouncementDecision.Skip(AnnouncementDecision.SkipReason.NO_EARPHONE),
            decision,
        )
    }

    @Test
    fun bluetoothWinsOverWiredAndSpeaker() {
        val route = AudioRoutePolicy.fromDevices(
            listOf(
                AudioDeviceDescription(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER),
                AudioDeviceDescription(AudioDeviceInfo.TYPE_WIRED_HEADPHONES),
                AudioDeviceDescription(AudioDeviceInfo.TYPE_BLUETOOTH_SCO),
            ),
        )
        assertEquals(AudioRouteKind.HEADSET, route.kind)
        assertEquals(EarphoneConnection.BLUETOOTH, route.connection)
    }

    @Test
    fun bluetoothHeadset_showsProductNameWhenAvailable() {
        val route = AudioRoutePolicy.fromDevices(
            listOf(AudioDeviceDescription(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "FreeBuds Pro 3")),
        )
        assertEquals(AudioRouteKind.HEADSET, route.kind)
        assertEquals(EarphoneConnection.BLUETOOTH, route.connection)
        assertEquals("FreeBuds Pro 3", route.displayName)
    }

    @Test
    fun bluetoothHeadset_blankProductNameFallsBackToType() {
        val route = AudioRoutePolicy.fromDevices(
            listOf(AudioDeviceDescription(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "   ")),
        )
        assertEquals("蓝牙耳机", route.displayName)
    }

    @Test
    fun wiredHeadset_showsWiredLabelWithoutFabricatingModel() {
        val route = AudioRoutePolicy.fromDevices(
            listOf(AudioDeviceDescription(AudioDeviceInfo.TYPE_WIRED_HEADSET, "Some Analog Headset")),
        )
        assertEquals("有线耳机", route.displayName)
    }

    @Test
    fun usbCHeadset_showsProductNameOrFallsBackToType() {
        val named = AudioRoutePolicy.fromDevices(
            listOf(AudioDeviceDescription(AudioDeviceInfo.TYPE_USB_HEADSET, "USB-C EarPods")),
        )
        assertEquals("USB-C EarPods", named.displayName)

        val unnamed = AudioRoutePolicy.fromDevices(
            listOf(AudioDeviceDescription(AudioDeviceInfo.TYPE_USB_HEADSET, null)),
        )
        assertEquals("有线耳机", unnamed.displayName)
    }

    @Test
    fun bluetoothPermissionDenied_degradesNameButStillAnnounces() {
        // With BLUETOOTH_CONNECT denied, AudioDeviceInfo.getProductName() yields null.
        val route = AudioRoutePolicy.fromDevices(
            listOf(AudioDeviceDescription(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, null)),
        )
        assertEquals("蓝牙耳机", route.displayName)
        assertEquals(EarphoneConnection.BLUETOOTH, route.connection)

        val notification = ParsedNotification(
            packageName = "com.tencent.mm",
            sender = "联系人甲",
            groupName = null,
            content = "你好",
            isGroup = false,
            isSummary = false,
        )
        val decision = AnnouncementDecisionPolicy.decide(
            notification = notification,
            earphoneConnection = EarphoneConnection.BLUETOOTH,
            enabled = true,
            nowMinute = 12 * 60,
            quietHours = QuietHours(),
            nowMs = 31_000L,
            lastSpokenAtMs = null,
            allowSpeakerWhenNoEarphone = false,
            audioRoute = route,
        )
        assertEquals(
            AnnouncementDecision.Speak(
                com.zhangbin1027.earphoneannouncer.tts.SpeechRequest("联系人甲", "联系人甲 发来微信消息"),
            ),
            decision,
        )
    }

    @Test
    fun routeRefreshesAcrossConnectDisconnectAndSwitch() {
        val bluetooth = AudioRoutePolicy.fromDevices(
            listOf(
                AudioDeviceDescription(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER),
                AudioDeviceDescription(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Buds"),
            ),
        )
        assertEquals("Buds", bluetooth.displayName)

        val disconnected = AudioRoutePolicy.fromDevices(
            listOf(AudioDeviceDescription(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)),
        )
        assertEquals(AudioRouteKind.SPEAKER, disconnected.kind)
        assertEquals("扬声器（未连接耳机）", disconnected.displayName)

        val wired = AudioRoutePolicy.fromDevices(
            listOf(
                AudioDeviceDescription(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER),
                AudioDeviceDescription(AudioDeviceInfo.TYPE_WIRED_HEADSET),
            ),
        )
        assertEquals(AudioRouteKind.HEADSET, wired.kind)
        assertEquals("有线耳机", wired.displayName)
    }
}
