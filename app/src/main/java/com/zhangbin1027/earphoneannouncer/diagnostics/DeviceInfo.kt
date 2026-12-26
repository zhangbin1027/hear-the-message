package com.zhangbin1027.earphoneannouncer.diagnostics

import android.os.Build

/**
 * Public, non-sensitive build information only (Build.BRAND/MODEL/VERSION.RELEASE/SDK_INT/DISPLAY).
 * Never reads IMEI, serial number, Android ID or subscriber identifiers, and needs no permission.
 */
data class DeviceInfo(
    val brand: String? = null,
    val model: String? = null,
    val androidRelease: String? = null,
    val sdkInt: Int? = null,
    val buildDisplay: String? = null,
    val magicOsVersion: String? = null,
) {
    /** Build.MODEL may arrive as a localized/unknown value; blank becomes 未知. */
    fun fields(): List<Pair<String, String>> = listOf(
        "品牌" to DeviceInfoPolicy.text(brand),
        "型号" to DeviceInfoPolicy.model(model),
        "Android 版本" to DeviceInfoPolicy.text(androidRelease),
        "SDK" to DeviceInfoPolicy.sdk(sdkInt),
        "构建号" to DeviceInfoPolicy.text(buildDisplay),
        "MagicOS 版本" to DeviceInfoPolicy.text(magicOsVersion),
    )

    fun summaryBlock(): String = fields().joinToString("\n") { (label, value) -> "$label: $value" }

    companion object {
        val UNKNOWN = DeviceInfo()
    }
}

/**
 * Pure formatting helpers (trim, single-line, unknown fallback). No value here is a secret:
 * only public Build fields are formatted, and anything unavailable degrades to 未知.
 */
object DeviceInfoPolicy {
    const val UNKNOWN = "未知"

    private val UNKNOWN_VARIANTS = setOf("unknown", "未知", "null", "n/a")

    fun text(raw: String?): String {
        val cleaned = raw
            ?.replace('\n', ' ')
            ?.replace('\r', ' ')
            ?.trim()
        if (cleaned.isNullOrEmpty() || cleaned.lowercase() in UNKNOWN_VARIANTS) return UNKNOWN
        return cleaned
    }

    fun model(raw: String?): String = text(raw)

    fun sdk(sdkInt: Int?): String = if (sdkInt != null && sdkInt > 0) sdkInt.toString() else UNKNOWN

    /**
     * MagicOS version keys, tried in order: HONOR ships it as `ro.build.version.magic`
     * (e.g. "MagicOS_11.0.0"); `ro.build.magicos.version` is kept as a secondary key.
     * All blank/absent -> null -> 未知. Never guessed.
     */
    fun firstNonBlank(vararg rawValues: String?): String? =
        rawValues.firstOrNull { value -> !value.isNullOrBlank() }
}

/** Reads only public Build fields plus optional MagicOS build properties; failures -> null (未知). */
object DeviceInfoReader {
    fun read(): DeviceInfo = DeviceInfo(
        brand = Build.BRAND,
        model = Build.MODEL,
        androidRelease = Build.VERSION.RELEASE,
        sdkInt = Build.VERSION.SDK_INT,
        buildDisplay = Build.DISPLAY,
        magicOsVersion = readMagicOsVersion(),
    )

    private fun systemProperty(key: String): String? = runCatching {
        val clazz = Class.forName("android.os.SystemProperties")
        val method = clazz.getMethod("get", String::class.java)
        (method.invoke(null, key) as? String)
    }.getOrNull()

    private fun readMagicOsVersion(): String? = DeviceInfoPolicy.firstNonBlank(
        systemProperty("ro.build.version.magic"),
        systemProperty("ro.build.magicos.version"),
    )
}
