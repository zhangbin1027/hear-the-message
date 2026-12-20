package com.zhangbin1027.earphoneannouncer

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.zhangbin1027.earphoneannouncer.apps.AppListItem
import com.zhangbin1027.earphoneannouncer.apps.InstalledAppCatalog
import com.zhangbin1027.earphoneannouncer.apps.InstalledAppEntry
import com.zhangbin1027.earphoneannouncer.apps.InstalledAppPolicy
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementMode
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

@Composable
fun AppListSection(
    repository: AppAnnouncementSettingsRepository,
    refreshToken: Int,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val catalog = remember(context) { InstalledAppCatalog(context) }
    val settings by repository.settings.collectAsState(initial = AppAnnouncementSettings())
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf(emptyList<InstalledAppEntry>()) }
    var query by remember { mutableStateOf("") }
    var showSystemApps by remember { mutableStateOf(false) }

    LaunchedEffect(refreshToken) {
        val loaded = withContext(Dispatchers.Default) { catalog.load() }
        entries = loaded
        repository.removeUninstalledPackages(catalog.installedLaunchablePackages(loaded))
    }

    val visibleApps = InstalledAppPolicy.filterAndSort(
        apps = entries.map { it.toListItem() },
        selectedPackages = settings.selectedPackages,
        query = query,
        showSystemApps = showSystemApps,
        ownPackageName = catalog.ownPackageName(),
    )
    val entriesByPackage = entries.associateBy { it.packageName }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HorizontalDivider()
        Text("应用列表", style = MaterialTheme.typography.titleLarge)
        Text(
            "默认预选微信；未勾选的应用通知不会播报。",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("搜索应用名称或包名") },
        )
        SettingSwitchRow(
            title = "显示系统应用",
            checked = showSystemApps,
            onCheckedChange = { showSystemApps = it },
        )

        if (visibleApps.isEmpty()) {
            Text("没有匹配的可启动应用。", style = MaterialTheme.typography.bodyMedium)
        } else {
            visibleApps.forEach { item ->
                entriesByPackage[item.packageName]?.let { entry ->
                    AppListRow(
                        entry = entry,
                        selected = item.packageName in settings.selectedPackages,
                        mode = settings.modeFor(item.packageName),
                        onSelectedChange = { selected ->
                            scope.launchAppSettingWrite {
                                repository.setSelected(item.packageName, selected)
                            }
                        },
                        onModeChange = { mode ->
                            scope.launchAppSettingWrite {
                                repository.setMode(item.packageName, mode)
                            }
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun AppListRow(
    entry: InstalledAppEntry,
    selected: Boolean,
    mode: AppAnnouncementMode,
    onSelectedChange: (Boolean) -> Unit,
    onModeChange: (AppAnnouncementMode) -> Unit,
) {
    val icon = remember(entry.icon) {
        entry.icon.toBitmap(width = 48, height = 48).asImageBitmap()
    }
    var modeMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(
            bitmap = icon,
            contentDescription = entry.label,
            modifier = Modifier.size(40.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(entry.label, style = MaterialTheme.typography.bodyLarge)
            Text(entry.packageName, style = MaterialTheme.typography.bodySmall)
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

private fun kotlinx.coroutines.CoroutineScope.launchAppSettingWrite(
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
