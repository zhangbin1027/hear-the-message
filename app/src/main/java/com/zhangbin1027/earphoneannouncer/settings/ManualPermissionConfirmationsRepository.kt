package com.zhangbin1027.earphoneannouncer.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.zhangbin1027.earphoneannouncer.ui.ManualPermissionConfirmations
import com.zhangbin1027.earphoneannouncer.ui.ManualPermissionKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.manualPermissionDataStore by preferencesDataStore(
    name = "manual_permission_confirmations",
)

/** Local-only persistence for manual "我已开启" confirmations (autostart / background activity). */
class ManualPermissionConfirmationsRepository(context: Context) {
    private val appContext = context.applicationContext

    val confirmations: Flow<ManualPermissionConfirmations> = appContext.manualPermissionDataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences ->
            val confirmed = buildMap {
                ManualPermissionKind.entries.forEach { kind ->
                    val atMs = preferences[keyFor(kind)]
                    if (atMs != null && atMs > 0L) put(kind, atMs)
                }
            }
            ManualPermissionConfirmations(confirmedAtMs = confirmed)
        }

    suspend fun confirm(kind: ManualPermissionKind, atMs: Long = System.currentTimeMillis()) {
        if (atMs <= 0L) return
        appContext.manualPermissionDataStore.edit { preferences ->
            preferences[keyFor(kind)] = atMs
        }
    }

    suspend fun revoke(kind: ManualPermissionKind) {
        appContext.manualPermissionDataStore.edit { preferences ->
            preferences.remove(keyFor(kind))
        }
    }

    private fun keyFor(kind: ManualPermissionKind) = longPreferencesKey(kind.storageKey)
}
