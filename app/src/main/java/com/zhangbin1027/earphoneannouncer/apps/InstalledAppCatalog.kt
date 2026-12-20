package com.zhangbin1027.earphoneannouncer.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.util.LruCache
import java.util.Locale

data class InstalledAppEntry(
    val packageName: String,
    val label: String,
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

/** Enumerates launchable apps once and loads real icons lazily via PackageManager.loadIcon(). */
class InstalledAppCatalog(context: Context) {
    private val packageManager = context.applicationContext.packageManager
    private val ownPackageName = context.applicationContext.packageName
    private val iconCache = LruCache<String, Drawable>(ICON_CACHE_SIZE)

    @Volatile
    private var applicationInfos: Map<String, ApplicationInfo> = emptyMap()

    /** Enumeration is cheap: no icon is decoded here. */
    fun load(): List<InstalledAppEntry> {
        val launchablePackages = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            PackageManager.MATCH_ALL,
        ).map { it.activityInfo.packageName }.toSet()

        val infos = packageManager.getInstalledApplications(PackageManager.MATCH_ALL)
            .asSequence()
            .filter { it.packageName in launchablePackages }
            .filter { it.packageName != ownPackageName }
            .associateBy { it.packageName }
        applicationInfos = infos
        iconCache.evictAll()

        return infos.values.asSequence()
            .map { info ->
                InstalledAppEntry(
                    packageName = info.packageName,
                    label = info.loadLabel(packageManager).toString().trim()
                        .ifEmpty { info.packageName },
                    isSystemApp = info.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                )
            }
            .sortedBy { it.label.lowercase(Locale.ROOT) }
            .toList()
    }

    /** Called only for visible rows; the decoded icon is kept in a bounded memory cache. */
    fun loadIcon(packageName: String): Drawable? {
        iconCache.get(packageName)?.let { return it }
        val info = applicationInfos[packageName] ?: return null
        return runCatching { info.loadIcon(packageManager) }
            .getOrNull()
            ?.also { iconCache.put(packageName, it) }
    }

    fun installedLaunchablePackages(entries: List<InstalledAppEntry>): Set<String> =
        entries.mapTo(mutableSetOf()) { it.packageName }

    fun ownPackageName(): String = ownPackageName

    private companion object {
        const val ICON_CACHE_SIZE = 64
    }
}
