package com.zhangbin1027.earphoneannouncer.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Real, readable permission states. Autostart is not detectable on MagicOS and stays manual. */
data class PermissionSnapshot(
    val listenerEnabled: Boolean,
    val notificationsEnabled: Boolean,
    val batteryUnrestricted: Boolean,
    val manualConfirmations: ManualPermissionConfirmations = ManualPermissionConfirmations(),
)

enum class PermissionAction {
    NOTIFICATION_LISTENER,
    NOTIFICATIONS,
    BATTERY,
    AUTOSTART,
    BACKGROUND_ACTIVITY,
    APP_DETAILS,
}

object PermissionInspector {
    fun read(context: Context): PermissionSnapshot {
        val appContext = context.applicationContext
        val listenerEnabled = runCatching {
            NotificationManagerCompat.getEnabledListenerPackages(appContext)
                .contains(appContext.packageName)
        }.getOrDefault(false)
        val notificationsEnabled = runCatching {
            NotificationManagerCompat.from(appContext).areNotificationsEnabled()
        }.getOrDefault(false)
        val batteryUnrestricted = runCatching {
            val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
            powerManager.isIgnoringBatteryOptimizations(appContext.packageName)
        }.getOrDefault(false)
        return PermissionSnapshot(
            listenerEnabled = listenerEnabled,
            notificationsEnabled = notificationsEnabled,
            batteryUnrestricted = batteryUnrestricted,
        )
    }

    fun needsRuntimeNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
    }

    fun openNotificationListenerSettings(context: Context) {
        startSafely(
            context = context,
            intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
            fallback = Intent(Settings.ACTION_SETTINGS),
        )
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        startSafely(context, intent, fallback = appDetailsIntent(context))
    }

    fun openBatteryOptimizationSettings(context: Context) {
        startSafely(
            context = context,
            intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            fallback = appDetailsIntent(context),
        )
    }

    /** Tries the MagicOS/HarmonyOS startup manager first, falling back to the app details page. */
    fun openAutostartSettings(context: Context) {
        val candidates = listOf(
            ComponentName(
                "com.hihonor.systemmanager",
                "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            ),
            ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            ),
        )
        for (component in candidates) {
            if (startSafely(context, Intent().setComponent(component))) return
        }
        startSafely(context, appDetailsIntent(context), fallback = Intent(Settings.ACTION_SETTINGS))
    }

    /** Fallback entry for every guide card: open this app's system details page. */
    fun openAppDetailsSettings(context: Context) {
        startSafely(
            context = context,
            intent = appDetailsIntent(context),
            fallback = Intent(Settings.ACTION_SETTINGS),
        )
    }

    private fun appDetailsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.fromParts("package", context.packageName, null))

    private fun startSafely(context: Context, intent: Intent, fallback: Intent? = null): Boolean {
        val launch = runCatching {
            context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (launch) return true
        if (fallback != null) {
            runCatching {
                context.startActivity(Intent(fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        return false
    }
}
