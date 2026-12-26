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
}
