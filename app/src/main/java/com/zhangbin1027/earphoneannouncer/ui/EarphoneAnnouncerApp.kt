package com.zhangbin1027.earphoneannouncer.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangbin1027.earphoneannouncer.R
import com.zhangbin1027.earphoneannouncer.audio.AudioRoute
import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.diagnostics.AnnouncementDiagnostics
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticCode
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.settings.ManualPermissionConfirmationsRepository
import com.zhangbin1027.earphoneannouncer.ui.screens.AppsScreen
import com.zhangbin1027.earphoneannouncer.ui.screens.DiagnosticsScreen
import com.zhangbin1027.earphoneannouncer.ui.screens.HelpScreen
import com.zhangbin1027.earphoneannouncer.ui.screens.HomeScreen
import com.zhangbin1027.earphoneannouncer.ui.screens.PermissionsScreen
import com.zhangbin1027.earphoneannouncer.ui.screens.SettingsScreen
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassBackground
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassCardShape
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPalette
import kotlinx.coroutines.flow.StateFlow

private enum class AppTab(val label: String, @DrawableRes val iconRes: Int) {
    HOME("首页", R.drawable.ic_tab_home),
    APPS("应用", R.drawable.ic_tab_apps),
    SETTINGS("设置", R.drawable.ic_tab_settings),
    PERMISSIONS("权限", R.drawable.ic_tab_shield),
}

@Composable
fun EarphoneAnnouncerApp(
    settingsRepository: AnnouncementSettingsRepository,
    appSettingsRepository: AppAnnouncementSettingsRepository,
    earphoneState: StateFlow<EarphoneConnection>,
    earphoneRoute: StateFlow<AudioRoute>,
    refreshToken: Int,
) {
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val settings by settingsRepository.settings.collectAsState(initial = null)
    val appSettings by appSettingsRepository.settings.collectAsState(initial = null)
    val connection by earphoneState.collectAsState()
    val audioRoute by earphoneRoute.collectAsState()
    val scope = rememberCoroutineScope()
    val manualConfirmationsRepository = remember {
        ManualPermissionConfirmationsRepository(context)
    }
    val manualConfirmations by manualConfirmationsRepository.confirmations
        .collectAsState(initial = ManualPermissionConfirmations())

    var permissionRefresh by remember { mutableStateOf(0) }
    val permissionSnapshot = remember(refreshToken, permissionRefresh, manualConfirmations) {
        PermissionInspector.read(context).copy(manualConfirmations = manualConfirmations)
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { permissionRefresh += 1 }
    val onPermissionAction: (PermissionAction) -> Unit = { action ->
        when (action) {
            PermissionAction.NOTIFICATION_LISTENER ->
                PermissionInspector.openNotificationListenerSettings(context)
            PermissionAction.NOTIFICATIONS -> {
                if (PermissionInspector.needsRuntimeNotificationPermission(context)) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    PermissionInspector.openAppNotificationSettings(context)
                }
            }
            PermissionAction.BATTERY ->
                PermissionInspector.openBatteryOptimizationSettings(context)
            PermissionAction.AUTOSTART,
            PermissionAction.BACKGROUND_ACTIVITY,
            -> PermissionInspector.openAutostartSettings(context)
            PermissionAction.APP_DETAILS ->
                PermissionInspector.openAppDetailsSettings(context)
        }
    }
    val onConfirmManual: (PermissionKind) -> Unit = { kind ->
        kind.toManualKind()?.let { manualKind ->
            scope.launchSettingWrite {
                manualConfirmationsRepository.confirm(manualKind, System.currentTimeMillis())
                AnnouncementDiagnostics.record(
                    DiagnosticCode.MANUAL_PERMISSION_CONFIRMED,
                    "kind=${manualKind.name}",
                )
            }
        }
    }
    val onRevokeManual: (PermissionKind) -> Unit = { kind ->
        kind.toManualKind()?.let { manualKind ->
            scope.launchSettingWrite {
                manualConfirmationsRepository.revoke(manualKind)
                AnnouncementDiagnostics.record(
                    DiagnosticCode.MANUAL_PERMISSION_REVOKED,
                    "kind=${manualKind.name}",
                )
            }
        }
    }

    BackHandler(enabled = showHelp || showDiagnostics) {
        showHelp = false
        showDiagnostics = false
    }

    GlassBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            if (showHelp) {
                HelpScreen(
                    onBack = { showHelp = false },
                    onOpenPermissions = {
                        showHelp = false
                        selectedTab = AppTab.PERMISSIONS.ordinal
                    },
                    onOpenApps = {
                        showHelp = false
                        selectedTab = AppTab.APPS.ordinal
                    },
                )
            } else if (showDiagnostics) {
                DiagnosticsScreen(onBack = { showDiagnostics = false })
            } else {
                when (AppTab.entries.getOrElse(selectedTab) { AppTab.HOME }) {
                    AppTab.HOME -> HomeScreen(
                        settingsRepository = settingsRepository,
                        settings = settings,
                        appSettings = appSettings,
                        connection = connection,
                        audioRoute = audioRoute,
                        permissionSnapshot = permissionSnapshot,
                        onOpenApps = { selectedTab = AppTab.APPS.ordinal },
                        onOpenPermissions = { selectedTab = AppTab.PERMISSIONS.ordinal },
                    )

                    AppTab.APPS -> AppsScreen(
                        repository = appSettingsRepository,
                        appSettings = appSettings,
                        refreshToken = refreshToken,
                    )

                    AppTab.SETTINGS -> SettingsScreen(
                        settingsRepository = settingsRepository,
                        appSettingsRepository = appSettingsRepository,
                        settings = settings,
                        appSettings = appSettings,
                        onOpenHelp = { showHelp = true },
                        onOpenDiagnostics = { showDiagnostics = true },
                    )

                    AppTab.PERMISSIONS -> PermissionsScreen(
                        snapshot = permissionSnapshot,
                        onAction = onPermissionAction,
                        onConfirmManual = onConfirmManual,
                        onRevokeManual = onRevokeManual,
                    )
                }
            }
        }
        if (!showHelp && !showDiagnostics) {
            GlassBottomBar(
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }
    }
}

/** Floating frosted capsule navigation bar; the selected tab is blue and bold. */
@Composable
private fun GlassBottomBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 20.dp,
                shape = GlassCardShape,
                clip = false,
                ambientColor = Color(0x333B6FD8),
                spotColor = Color(0x333B6FD8),
            )
            .clip(GlassCardShape)
            .background(GlassPalette.GlassFillStrong)
            .border(1.dp, GlassPalette.GlassStroke, GlassCardShape)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppTab.entries.forEachIndexed { index, tab ->
            val selected = index == selectedIndex
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(
                        if (selected) GlassPalette.Primary.copy(alpha = 0.13f) else Color.Transparent,
                    )
                    .selectable(
                        selected = selected,
                        role = Role.Tab,
                        onClick = { onSelect(index) },
                    )
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Icon(
                    painter = painterResource(tab.iconRes),
                    contentDescription = tab.label,
                    tint = if (selected) GlassPalette.Primary else GlassPalette.SecondaryText,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = tab.label,
                    color = if (selected) GlassPalette.Primary else GlassPalette.SecondaryText,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}
