package com.zhangbin1027.earphoneannouncer.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.zhangbin1027.earphoneannouncer.R
import com.zhangbin1027.earphoneannouncer.apps.AppListItem
import com.zhangbin1027.earphoneannouncer.apps.InstalledAppCatalog
import com.zhangbin1027.earphoneannouncer.apps.InstalledAppEntry
import com.zhangbin1027.earphoneannouncer.apps.InstalledAppPolicy
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementMode
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.settings.SenderRuleMode
import com.zhangbin1027.earphoneannouncer.ui.TAB_CONTENT_BOTTOM_PADDING_DP
import com.zhangbin1027.earphoneannouncer.ui.displayName
import com.zhangbin1027.earphoneannouncer.ui.launchSettingWrite
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassCard
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPalette
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassRowDivider
import com.zhangbin1027.earphoneannouncer.ui.theme.glassSwitchColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val REFRESH_THROTTLE_MS = 5_000L
private const val ICON_BITMAP_SIZE = 96

@Composable
internal fun AppsScreen(
    repository: AppAnnouncementSettingsRepository,
    appSettings: AppAnnouncementSettings?,
    refreshToken: Int,
    settings: AnnouncementSettings?,
    onOpenSenderRules: () -> Unit,
    onOpenGroupRules: () -> Unit,
) {
    val context = LocalContext.current
    val catalog = remember(context) { InstalledAppCatalog(context) }
    val scope = rememberCoroutineScope()
    val iconCache = remember { mutableMapOf<String, ImageBitmap>() }
    var entries by remember { mutableStateOf<List<InstalledAppEntry>?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var showSystemApps by rememberSaveable { mutableStateOf(false) }
    var lastRefreshMs by remember { mutableStateOf(0L) }

    LaunchedEffect(refreshToken) {
        val now = SystemClock.elapsedRealtime()
        if (entries != null && now - lastRefreshMs < REFRESH_THROTTLE_MS) return@LaunchedEffect
        lastRefreshMs = now
        // A failed enumeration keeps the previous list untouched and skips the cleanup below.
        val loaded = withContext(Dispatchers.Default) {
            runCatching { catalog.load() }.getOrNull()
        }
        if (loaded != null) {
            entries = loaded
            loadFailed = false
            repository.removeUninstalledPackages(catalog.installedLaunchablePackages(loaded))
        } else {
            loadFailed = true
        }
    }

    val selectedPackages = appSettings?.selectedPackages
    val loadedEntries = entries
    val visibleApps = remember(loadedEntries, query, showSystemApps, selectedPackages, catalog) {
        if (loadedEntries == null || selectedPackages == null) {
            emptyList()
        } else {
            InstalledAppPolicy.filterAndSort(
                apps = loadedEntries.map { it.toListItem() },
                selectedPackages = selectedPackages,
                query = query,
                showSystemApps = showSystemApps,
                ownPackageName = catalog.ownPackageName(),
            )
        }
    }
    // A load failure without any previous entries shows the retry message; with old entries the list stays visible.
    val listLoading = (loadedEntries == null && !loadFailed) || selectedPackages == null

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 18.dp,
            bottom = TAB_CONTENT_BOTTOM_PADDING_DP.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "apps-header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "应用",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = "勾选需要播报的应用，默认已预选微信；点应用名可切换播报方式",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
        }
        item(key = "apps-rules") {
            GlassCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)) {
                RuleLinkRow(
                    title = "发送人黑白名单",
                    subtitle = senderRuleSummary(settings),
                    onClick = onOpenSenderRules,
                )
                GlassRowDivider()
                RuleLinkRow(
                    title = "群聊规则",
                    subtitle = groupRuleSummary(settings),
                    onClick = onOpenGroupRules,
                )
            }
        }
        item(key = "apps-search") {
            SearchField(query = query, onQueryChange = { query = it })
        }
        item(key = "apps-system-filter") {
            SystemFilterCard(
                showSystemApps = showSystemApps,
                onToggle = { showSystemApps = it },
            )
        }
        when {
            listLoading -> item(key = "apps-loading") {
                MessageCard("正在读取已安装应用…")
            }
            loadedEntries == null -> item(key = "apps-failed") {
                MessageCard("读取应用列表失败，请稍后返回重试。")
            }
            visibleApps.isEmpty() -> item(key = "apps-empty") {
                MessageCard(
                    if (query.isBlank()) {
                        "没有可显示的应用"
                    } else {
                        "没有匹配「${query.trim()}」的应用"
                    },
                )
            }
            else -> items(visibleApps, key = { it.packageName }) { app ->
                AppRow(
                    item = app,
                    catalog = catalog,
                    iconCache = iconCache,
                    selected = app.packageName in (selectedPackages ?: emptySet()),
                    mode = appSettings?.modeFor(app.packageName) ?: AppAnnouncementMode.SOURCE_ONLY,
                    onSelectedChange = { selected ->
                        scope.launchSettingWrite {
                            repository.setSelected(app.packageName, selected)
                        }
                    },
                    onModeChange = { mode ->
                        val wasSelected = app.packageName in (selectedPackages ?: emptySet())
                        scope.launchSettingWrite {
                            repository.setMode(app.packageName, mode)
                            if (!wasSelected) repository.setSelected(app.packageName, true)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    GlassCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = null,
                tint = GlassPalette.SecondaryText,
                modifier = Modifier.size(20.dp),
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "搜索应用名称或包名",
                        color = GlassPalette.SecondaryText.copy(alpha = 0.75f),
                        fontSize = 15.sp,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "搜索应用名称或包名" },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 15.sp, color = GlassPalette.Ink),
                    cursorBrush = SolidColor(GlassPalette.Primary),
                )
            }
            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClickLabel = "清除搜索") {
                            onQueryChange("")
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "清除搜索",
                        tint = GlassPalette.SecondaryText,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SystemFilterCard(
    showSystemApps: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    GlassCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "显示系统应用",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = GlassPalette.Ink,
                )
                Text(
                    text = "默认隐藏系统应用，开启后一并显示",
                    fontSize = 12.sp,
                    color = GlassPalette.SecondaryText,
                )
            }
            Switch(
                checked = showSystemApps,
                onCheckedChange = onToggle,
                colors = glassSwitchColors(),
            )
        }
    }
}

@Composable
private fun MessageCard(text: String) {
    GlassCard {
        Text(
            text = text,
            fontSize = 14.sp,
            color = GlassPalette.SecondaryText,
        )
    }
}

@Composable
private fun AppRow(
    item: AppListItem,
    catalog: InstalledAppCatalog,
    iconCache: MutableMap<String, ImageBitmap>,
    selected: Boolean,
    mode: AppAnnouncementMode,
    onSelectedChange: (Boolean) -> Unit,
    onModeChange: (AppAnnouncementMode) -> Unit,
) {
    var modeMenuExpanded by remember { mutableStateOf(false) }

    GlassCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIcon(item = item, catalog = catalog, iconCache = iconCache)
            Box(modifier = Modifier.weight(1f)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            onClickLabel = "选择 ${item.label} 的播报模式",
                            role = Role.Button,
                        ) {
                            modeMenuExpanded = true
                        }
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.label,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlassPalette.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (selected) {
                        Text(
                            text = mode.displayName(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = GlassPalette.Primary,
                        )
                    } else {
                        Text(
                            text = item.packageName,
                            fontSize = 11.sp,
                            color = GlassPalette.SecondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                DropdownMenu(
                    expanded = modeMenuExpanded,
                    onDismissRequest = { modeMenuExpanded = false },
                ) {
                    AppAnnouncementMode.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.displayName()) },
                            leadingIcon = {
                                if (selected && option == mode) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check),
                                        contentDescription = "当前模式",
                                        tint = GlassPalette.Primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            onClick = {
                                modeMenuExpanded = false
                                onModeChange(option)
                            },
                        )
                    }
                }
            }
            Switch(
                checked = selected,
                onCheckedChange = onSelectedChange,
                colors = glassSwitchColors(),
            )
        }
    }
}

@Composable
private fun AppIcon(
    item: AppListItem,
    catalog: InstalledAppCatalog,
    iconCache: MutableMap<String, ImageBitmap>,
) {
    // Cached icons render immediately; uncached ones decode off the main thread and update state.
    var bitmap by remember(item.packageName, catalog) {
        mutableStateOf(iconCache[item.packageName])
    }
    LaunchedEffect(item.packageName, catalog) {
        if (bitmap == null) {
            bitmap = decodeAppIcon(item.packageName, catalog, iconCache)
        }
    }
    val loaded = bitmap
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = "${item.label} 图标",
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(13.dp)),
        )
    } else {
        // Default system app glyph while the real icon decodes (or when an app exposes no icon); never a fake square.
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(GlassPalette.Primary.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_app_placeholder),
                contentDescription = "${item.label} 图标",
                tint = GlassPalette.SecondaryText.copy(alpha = 0.70f),
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
private fun RuleLinkRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "打开$title", role = Role.Button, onClick = onClick)
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = GlassPalette.Ink,
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = GlassPalette.SecondaryText,
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = GlassPalette.SecondaryText.copy(alpha = 0.65f),
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun senderRuleSummary(settings: AnnouncementSettings?): String {
    val mode = settings?.senderRuleMode ?: return "读取中…"
    val count = settings.senderList.size
    return when (mode) {
        SenderRuleMode.OFF -> "已关闭 · 点此设置黑名单或白名单"
        SenderRuleMode.BLACKLIST -> "黑名单 · $count 人（名单内不播）"
        SenderRuleMode.WHITELIST -> "白名单 · $count 人（只播名单内）"
    }
}

private fun groupRuleSummary(settings: AnnouncementSettings?): String {
    val rule = settings?.groupChatRule ?: return "读取中…"
    if (!rule.announceGroupMessages) return "群消息不播"
    val parts = mutableListOf("群消息播报")
    if (rule.mentionOnly) parts += "仅@我时播"
    if (rule.senderOnly) parts += "只播发送人"
    return parts.joinToString(" · ")
}

/** Decodes one app icon off the main thread and caches it on main; null when unavailable. */
private suspend fun decodeAppIcon(
    packageName: String,
    catalog: InstalledAppCatalog,
    iconCache: MutableMap<String, ImageBitmap>,
): ImageBitmap? {
    val decoded = withContext(Dispatchers.Default) {
        catalog.loadIcon(packageName)?.let { drawable ->
            runCatching {
                drawable.toBitmap(width = ICON_BITMAP_SIZE, height = ICON_BITMAP_SIZE)
                    .asImageBitmap()
            }.getOrNull()
        }
    }
    if (decoded != null) iconCache[packageName] = decoded
    return decoded
}

private fun InstalledAppEntry.toListItem(): AppListItem = AppListItem(
    packageName = packageName,
    label = label,
    isSystemApp = isSystemApp,
)
