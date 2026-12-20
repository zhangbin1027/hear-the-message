package com.zhangbin1027.earphoneannouncer

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.zhangbin1027.earphoneannouncer.apps.AppListItem
import com.zhangbin1027.earphoneannouncer.apps.InstalledAppCatalog
import com.zhangbin1027.earphoneannouncer.apps.InstalledAppEntry
import com.zhangbin1027.earphoneannouncer.apps.InstalledAppPolicy
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementMode
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

private const val REFRESH_THROTTLE_MS = 5_000L
private const val ICON_BITMAP_SIZE = 48

private class RefreshGate(var lastRefreshMs: Long = 0L)

/** Hoisted state: the LazyColumn content lambda itself is not a composable scope. */
internal class AppListUiState(
    val repository: AppAnnouncementSettingsRepository,
    val catalog: InstalledAppCatalog,
    val scope: CoroutineScope,
    val iconCache: MutableMap<String, ImageBitmap>,
    val refreshGate: RefreshGate,
) {
    var entries by mutableStateOf(emptyList<InstalledAppEntry>())
    var query by mutableStateOf("")
    var showSystemApps by mutableStateOf(false)
    var settings = AppAnnouncementSettings()
    var visibleApps = emptyList<AppListItem>()
}

@Composable
internal fun rememberAppListUiState(
    repository: AppAnnouncementSettingsRepository,
    refreshToken: Int,
): AppListUiState {
    val context = LocalContext.current
    val catalog = remember(context) { InstalledAppCatalog(context) }
    val settings by repository.settings.collectAsState(initial = AppAnnouncementSettings())
    val scope = rememberCoroutineScope()
    val state = remember(catalog, repository, scope) {
        AppListUiState(repository, catalog, scope, mutableMapOf(), RefreshGate())
    }

    // Reading the state here subscribes the whole settings column, so search/filter/selection
    // changes rebuild the LazyColumn items without recomputing on every scroll frame.
    val entries = state.entries
    val query = state.query
    val showSystemApps = state.showSystemApps
    val visibleApps = remember(entries, query, showSystemApps, settings.selectedPackages, catalog) {
        InstalledAppPolicy.filterAndSort(
            apps = entries.map { it.toListItem() },
            selectedPackages = settings.selectedPackages,
            query = query,
            showSystemApps = showSystemApps,
            ownPackageName = catalog.ownPackageName(),
        )
    }
    state.settings = settings
    state.visibleApps = visibleApps

    LaunchedEffect(refreshToken) {
        val now = SystemClock.elapsedRealtime()
        if (entries.isNotEmpty() && now - state.refreshGate.lastRefreshMs < REFRESH_THROTTLE_MS) {
            return@LaunchedEffect
        }
        state.refreshGate.lastRefreshMs = now
        // A failed enumeration yields an empty list, which removeUninstalledPackages() ignores.
        val loaded = withContext(Dispatchers.Default) {
            runCatching { catalog.load() }.getOrElse { emptyList() }
        }
        state.entries = loaded
        repository.removeUninstalledPackages(catalog.installedLaunchablePackages(loaded))
    }
    return state
}

/** LazyColumn section: only visible rows are composed, and icons are decoded on demand. */
internal fun LazyListScope.appListSection(state: AppListUiState) {
    item(key = "app-list-header") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HorizontalDivider()
            Text("应用列表", style = MaterialTheme.typography.titleLarge)
            Text(
                "默认预选微信；未勾选的应用通知不会播报。",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    item(key = "app-list-search") {
        OutlinedTextField(
            value = state.query,
            onValueChange = { state.query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("搜索应用名称或包名") },
        )
    }
    item(key = "app-list-system-switch") {
        SettingSwitchRow(
            title = "显示系统应用",
            checked = state.showSystemApps,
            onCheckedChange = { state.showSystemApps = it },
        )
    }

    if (state.visibleApps.isEmpty()) {
        item(key = "app-list-empty") {
            Text("没有匹配的可启动应用。", style = MaterialTheme.typography.bodyMedium)
        }
    } else {
        items(state.visibleApps, key = { it.packageName }) { app ->
            AppListRow(
                item = app,
                catalog = state.catalog,
                iconCache = state.iconCache,
                selected = app.packageName in state.settings.selectedPackages,
                mode = state.settings.modeFor(app.packageName),
                onSelectedChange = { selected ->
                    state.scope.launchAppSettingWrite {
                        state.repository.setSelected(app.packageName, selected)
                    }
                },
                onModeChange = { mode ->
                    state.scope.launchAppSettingWrite {
                        state.repository.setMode(app.packageName, mode)
                    }
                },
            )
        }
    }
    item(key = "app-list-footer") { Spacer(Modifier.height(8.dp)) }
}

@Composable
private fun AppListRow(
    item: AppListItem,
    catalog: InstalledAppCatalog,
    iconCache: MutableMap<String, ImageBitmap>,
    selected: Boolean,
    mode: AppAnnouncementMode,
    onSelectedChange: (Boolean) -> Unit,
    onModeChange: (AppAnnouncementMode) -> Unit,
) {
    val icon by produceState<ImageBitmap?>(
        initialValue = iconCache[item.packageName],
        key1 = item.packageName,
        key2 = catalog,
    ) {
        if (value == null) {
            val bitmap = withContext(Dispatchers.Default) {
                catalog.loadIcon(item.packageName)?.let { drawable ->
                    runCatching {
                        drawable.toBitmap(width = ICON_BITMAP_SIZE, height = ICON_BITMAP_SIZE)
                            .asImageBitmap()
                    }.getOrNull()
                }
            }
            // The cache is only touched on main, after the background decode returns.
            if (bitmap != null) iconCache[item.packageName] = bitmap
            value = bitmap
        }
    }
    var modeMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) {
            Image(
                bitmap = icon!!,
                contentDescription = item.label,
                modifier = Modifier.size(40.dp),
            )
        } else {
            Spacer(Modifier.size(40.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(item.label, style = MaterialTheme.typography.bodyLarge)
            Text(item.packageName, style = MaterialTheme.typography.bodySmall)
            if (selected) {
                Button(
                    onClick = { modeMenuExpanded = true },
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(mode.displayName())
                }
                DropdownMenu(
                    expanded = modeMenuExpanded,
                    onDismissRequest = { modeMenuExpanded = false },
                ) {
                    AppAnnouncementMode.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.displayName()) },
                            onClick = {
                                modeMenuExpanded = false
                                onModeChange(option)
                            },
                        )
                    }
                }
            }
        }
        Switch(checked = selected, onCheckedChange = onSelectedChange)
    }
}

private fun InstalledAppEntry.toListItem(): AppListItem = AppListItem(
    packageName = packageName,
    label = label,
    isSystemApp = isSystemApp,
)

private fun AppAnnouncementMode.displayName(): String = when (this) {
    AppAnnouncementMode.SOURCE_ONLY -> "只播来源"
    AppAnnouncementMode.SOURCE_AND_CONTENT -> "来源+内容"
    AppAnnouncementMode.SOUND_ONLY -> "仅提示音"
}

private fun CoroutineScope.launchAppSettingWrite(
    action: suspend () -> Unit,
) {
    launch {
        try {
            action()
        } catch (_: IOException) {
            // A local DataStore failure must not crash the settings screen.
        }
    }
}
