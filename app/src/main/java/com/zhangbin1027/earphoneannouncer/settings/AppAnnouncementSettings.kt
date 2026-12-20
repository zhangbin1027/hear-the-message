package com.zhangbin1027.earphoneannouncer.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

const val DEFAULT_SELECTED_PACKAGE = "com.tencent.mm"

enum class AppAnnouncementMode {
    SOURCE_ONLY,
    SOURCE_AND_CONTENT,
    SOUND_ONLY,
}

data class AppAnnouncementSettings(
    val selectedPackages: Set<String> = setOf(DEFAULT_SELECTED_PACKAGE),
    val modes: Map<String, AppAnnouncementMode> = emptyMap(),
) {
    fun modeFor(packageName: String): AppAnnouncementMode =
        modes[packageName] ?: AppAnnouncementMode.SOURCE_ONLY
}

private val Context.appAnnouncementSettingsDataStore by preferencesDataStore(
    name = "app_announcement_settings",
)

class AppAnnouncementSettingsRepository(context: Context) {
    private val appContext = context.applicationContext

    val settings: Flow<AppAnnouncementSettings> = appContext.appAnnouncementSettingsDataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences -> preferences.toSettings() }

    suspend fun setSelected(packageName: String, selected: Boolean) {
        val normalized = packageName.trim()
        if (normalized.isEmpty()) return
        appContext.appAnnouncementSettingsDataStore.edit { preferences ->
            val current = preferences.selectedPackages()
            preferences[Keys.SELECTED_PACKAGES] = if (selected) {
                current + normalized
            } else {
                current - normalized
            }
        }
    }

    suspend fun setMode(packageName: String, mode: AppAnnouncementMode) {
        val normalized = packageName.trim()
        if (normalized.isEmpty()) return
        appContext.appAnnouncementSettingsDataStore.edit { preferences ->
            preferences[modeKey(normalized)] = mode.name
        }
    }

    suspend fun removeUninstalledPackages(installedPackages: Set<String>) {
        val installed = installedPackages.map(String::trim).filter(String::isNotEmpty).toSet()
        // An empty enumeration means PackageManager returned nothing (transient failure or
        // restricted visibility). Cleaning against it would wipe every saved selection.
        if (installed.isEmpty()) return
        try {
            appContext.appAnnouncementSettingsDataStore.edit { preferences ->
                val selected = preferences.selectedPackages()
                val cleaned = selected intersect installed
                if (cleaned != selected) preferences[Keys.SELECTED_PACKAGES] = cleaned

                preferences.asMap().keys.toList()
                    .filter { it.name.startsWith(MODE_PREFIX) }
                    .filter { it.name.removePrefix(MODE_PREFIX) !in installed }
                    .forEach { preferences.remove(it) }
            }
        } catch (_: IOException) {
            // A local DataStore failure must never clear the user's selections or crash the UI.
        }
    }

    private fun Preferences.selectedPackages(): Set<String> =
        this[Keys.SELECTED_PACKAGES] ?: setOf(DEFAULT_SELECTED_PACKAGE)

    private fun Preferences.toSettings(): AppAnnouncementSettings {
        val modes = asMap().mapNotNull { (key, value) ->
            if (!key.name.startsWith(MODE_PREFIX) || value !is String) return@mapNotNull null
            val packageName = key.name.removePrefix(MODE_PREFIX)
            val mode = runCatching { AppAnnouncementMode.valueOf(value) }.getOrNull()
            if (mode == null) null else packageName to mode
        }.toMap()
        return AppAnnouncementSettings(
            selectedPackages = selectedPackages(),
            modes = modes,
        )
    }

    private object Keys {
        val SELECTED_PACKAGES = stringSetPreferencesKey("selected_packages")
    }

    private companion object {
        const val MODE_PREFIX = "mode_"

        fun modeKey(packageName: String): Preferences.Key<String> =
            stringPreferencesKey(MODE_PREFIX + packageName)
    }
}
