package com.zhangbin1027.earphoneannouncer.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import java.util.Locale

data class InstalledAppEntry(
    val packageName: String,
    val label: String,
    val icon: Drawable,
    val isSystemApp: Boolean,
)

data class AppListItem(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
)

object InstalledAppPolicy {
    fun filterAndSort(
        apps: List<AppListItem>,
        selectedPackages: Set<String>,
        query: String,
        showSystemApps: Boolean,
        ownPackageName: String,
    ): List<AppListItem> {
        val normalizedQuery = query.trim().lowercase(Locale.ROOT)
        return apps.asSequence()
            .filter { it.packageName != ownPackageName }
            .filter { showSystemApps || !it.isSystemApp }
            .filter {
                normalizedQuery.isEmpty() ||
                    it.label.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                    it.packageName.lowercase(Locale.ROOT).contains(normalizedQuery)
            }
            .sortedWith(
                compareByDescending<AppListItem> { it.packageName in selectedPackages }
                    .thenBy { it.label.lowercase(Locale.ROOT) }
                    .thenBy { it.packageName },
            )
            .toList()
    }

    fun cleanSelectedPackages(
        selectedPackages: Set<String>,
        installedLaunchablePackages: Set<String>,
    ): Set<String> = selectedPackages intersect installedLaunchablePackages
}

class InstalledAppCatalog(context: Context) {
    private val packageManager = context.applicationContext.packageManager
    private val ownPackageName = context.applicationContext.packageName

    fun load(): List<InstalledAppEntry> {
        val launchablePackages = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            PackageManager.MATCH_ALL,
        ).map { it.activityInfo.packageName }.toSet()

        return packageManager.getInstalledApplications(PackageManager.MATCH_ALL)
            .asSequence()
            .filter { it.packageName in launchablePackages }
            .filter { it.packageName != ownPackageName }
            .map { info ->
                InstalledAppEntry(
                    packageName = info.packageName,
                    label = info.loadLabel(packageManager).toString().trim()
                        .ifEmpty { info.packageName },
                    icon = info.loadIcon(packageManager),
                    isSystemApp = info.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                )
            }
            .sortedBy { it.label.lowercase(Locale.ROOT) }
            .toList()
    }

    fun installedLaunchablePackages(entries: List<InstalledAppEntry>): Set<String> =
        entries.mapTo(mutableSetOf()) { it.packageName }

    fun ownPackageName(): String = ownPackageName
}
