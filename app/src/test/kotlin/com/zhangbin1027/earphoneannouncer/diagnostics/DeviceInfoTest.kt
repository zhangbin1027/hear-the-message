package com.zhangbin1027.earphoneannouncer.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceInfoTest {
    @Test
    fun formatsKnownPublicBuildFields() {
        val info = DeviceInfo(
            brand = "HONOR",
            model = "WKL-AN20",
            androidRelease = "15",
            sdkInt = 35,
            buildDisplay = "HONORWKL-AN20 8.0.0.180(C00E180R102P1)",
            magicOsVersion = "8.0.0",
        )
        assertEquals("HONOR", DeviceInfoPolicy.text(info.brand))
        assertEquals("WKL-AN20", DeviceInfoPolicy.model(info.model))
        assertEquals("15", DeviceInfoPolicy.text(info.androidRelease))
        assertEquals("35", DeviceInfoPolicy.sdk(info.sdkInt))
        assertEquals("HONORWKL-AN20 8.0.0.180(C00E180R102P1)", DeviceInfoPolicy.text(info.buildDisplay))
        assertEquals("8.0.0", DeviceInfoPolicy.text(info.magicOsVersion))
        assertEquals(
            "品牌: HONOR\n型号: WKL-AN20\nAndroid 版本: 15\nSDK: 35\n构建号: HONORWKL-AN20 8.0.0.180(C00E180R102P1)\nMagicOS 版本: 8.0.0",
            info.summaryBlock(),
        )
        assertEquals(6, info.fields().size)
    }

    @Test
    fun missingOrBlankValuesDegradeToUnknown() {
        val info = DeviceInfo(
            brand = "  ",
            model = null,
            androidRelease = "unknown",
            sdkInt = null,
            buildDisplay = "\n",
            magicOsVersion = null,
        )
        info.fields().forEach { (label, value) ->
            assertEquals("$label 应为未知", "未知", value)
        }
    }

    @Test
    fun magicOsStaysUnknownWhenPropertyIsMissing() {
        // MagicOS build properties are absent on most ROMs; it must degrade to 未知, never guess.
        val info = DeviceInfo(brand = "HONOR", model = "WKL-AN20", androidRelease = "14", sdkInt = 34, buildDisplay = "abc", magicOsVersion = null)
        assertEquals("未知", DeviceInfoPolicy.text(info.magicOsVersion))
        val labels = info.fields().map { it.first }
        assertEquals(listOf("品牌", "型号", "Android 版本", "SDK", "构建号", "MagicOS 版本"), labels)
    }

    @Test
    fun magicOsPrefersVersionMagicKey() {
        // HONOR ships MagicOS as ro.build.version.magic (e.g. MagicOS_11.0.0); it wins when present.
        val picked = DeviceInfoPolicy.firstNonBlank(
            "MagicOS_11.0.0",
            "8.0.0",
        )
        assertEquals("MagicOS_11.0.0", picked)
        assertEquals("MagicOS_11.0.0", DeviceInfoPolicy.text(picked))
    }

    @Test
    fun magicOsFallsBackToSecondaryKeyWhenPrimaryBlank() {
        val picked = DeviceInfoPolicy.firstNonBlank(
            null,
            " ",
            "8.0.0",
        )
        assertEquals("8.0.0", picked)
    }

    @Test
    fun magicOsAllKeysBlankDegradesToUnknown() {
        val picked = DeviceInfoPolicy.firstNonBlank(null, "", "   ")
        assertEquals(null, picked)
        assertEquals("未知", DeviceInfoPolicy.text(picked))
    }

    @Test
    fun zeroOrNegativeSdkIsUnknown() {
        assertEquals("未知", DeviceInfoPolicy.sdk(0))
        assertEquals("未知", DeviceInfoPolicy.sdk(-1))
        assertEquals("未知", DeviceInfoPolicy.sdk(null))
        assertEquals("29", DeviceInfoPolicy.sdk(29))
    }

    @Test
    fun newlinesAreFlattenedAndTrimmed() {
        assertEquals("a b c", DeviceInfoPolicy.text(" a\nb\rc "))
    }

    @Test
    fun unknownInfoFallsBackToSixUnknownFields() {
        val block = DeviceInfo.UNKNOWN.summaryBlock()
        assertEquals("未知", DeviceInfoPolicy.text("unknown"))
        assertEquals("未知", DeviceInfoPolicy.text("未知"))
        assertTrue(block.lines().all { it.endsWith(": 未知") })
        assertFalse(block.contains("IMEI"))
        assertFalse(block.contains("serial"))
    }

    @Test
    fun summaryIncludesDeviceInfoBlock() {
        val buffer = DiagnosticsBuffer(capacity = 3, clock = { 1_000L })
        buffer.setDeviceInfo(
            DeviceInfo("HONOR", "WKL-AN20", "15", 35, "HONORWKL-AN20 8.0.0.180", null),
        )
        val summary = buildDiagnosticsSummary(buffer.state, listenerAccessGranted = true)
        assertTrue(summary.contains("设备信息（仅公开 Build 字段，不含敏感标识）:"))
        assertTrue(summary.contains("  品牌: HONOR"))
        assertTrue(summary.contains("  型号: WKL-AN20"))
        assertTrue(summary.contains("  Android 版本: 15"))
        assertTrue(summary.contains("  SDK: 35"))
        assertTrue(summary.contains("  构建号: HONORWKL-AN20 8.0.0.180"))
        assertTrue(summary.contains("  MagicOS 版本: 未知"))
    }

    @Test
    fun summaryWithoutDeviceInfoSaysUnknown() {
        val buffer = DiagnosticsBuffer(capacity = 3, clock = { 1_000L })
        val summary = buildDiagnosticsSummary(buffer.state, listenerAccessGranted = false)
        assertTrue(summary.contains("  ${DeviceInfoPolicy.UNKNOWN}"))
    }
}
