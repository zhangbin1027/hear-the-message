package com.zhangbin1027.earphoneannouncer.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.zhangbin1027.earphoneannouncer.announcement.AnnouncementRuntime
import com.zhangbin1027.earphoneannouncer.audio.AudioRoute
import com.zhangbin1027.earphoneannouncer.audio.EarphoneConnection
import com.zhangbin1027.earphoneannouncer.diagnostics.AnnouncementDiagnostics
import com.zhangbin1027.earphoneannouncer.diagnostics.DiagnosticCode
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.settings.ManualPermissionConfirmationsRepository
import com.zhangbin1027.earphoneannouncer.ui.screens.AppsScreen
import com.zhangbin1027.earphoneannouncer.ui.screens.BroadcastScreen
import com.zhangbin1027.earphoneannouncer.ui.screens.DiagnosticsScreen
import com.zhangbin1027.earphoneannouncer.ui.screens.GroupRulesScreen
import com.zhangbin1027.earphoneannouncer.ui.screens.HelpScreen
import com.zhangbin1027.earphoneannouncer.ui.screens.HomeScreen
import com.zhangbin1027.earphoneannouncer.ui.screens.MineScreen
import com.zhangbin1027.earphoneannouncer.ui.screens.PermissionsScreen
import com.zhangbin1027.earphoneannouncer.ui.screens.SenderRulesScreen
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassBackground
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassCardShape
import com.zhangbin1027.earphoneannouncer.ui.theme.GlassPalette
import kotlinx.coroutines.flow.StateFlow

@Composable
fun EarphoneAnnouncerApp(
    settingsRepository: AnnouncementSettingsRepository,
    appSettingsRepository: AppAnnouncementSettingsRepository,
    earphoneState: StateFlow<EarphoneConnection>,
    earphoneRoute: StateFlow<AudioRoute>,
    refreshToken: Int,
) {
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var showPermissions by rememberSaveable { mutableStateOf(false) }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }
    var showSenderRules by rememberSaveable { mutableStateOf(false) }
    var showGroupRules by rememberSaveable { mutableStateOf(false) }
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

    val secondaryOpen = showPermissions || showHelp || showDiagnostics ||
        showSenderRules || showGroupRules
    BackHandler(enabled = secondaryOpen) {
        showPermissions = false
        showHelp = false
        showDiagnostics = false
        showSenderRules = false
        showGroupRules = false
    }

    GlassBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            when {
                showPermissions -> PermissionsScreen(
                    snapshot = permissionSnapshot,
                    onAction = onPermissionAction,
                    onConfirmManual = onConfirmManual,
                    onRevokeManual = onRevokeManual,
                    onBack = { showPermissions = false },
                )

                showHelp -> HelpScreen(
                    onBack = { showHelp = false },
                    onOpenPermissions = {
                        showHelp = false
                        showPermissions = true
                    },
                    onOpenApps = {
                        showHelp = false
                        selectedTab = AppTab.APPS.ordinal
                    },
                )

                showDiagnostics -> DiagnosticsScreen(onBack = { showDiagnostics = false })

                showSenderRules -> SenderRulesScreen(
                    repository = settingsRepository,
                    settings = settings,
                    onBack = { showSenderRules = false },
                )

                showGroupRules -> GroupRulesScreen(
                    repository = settingsRepository,
                    settings = settings,
                    onBack = { showGroupRules = false },
                )

                else -> when (AppTab.entries.getOrElse(selectedTab) { AppTab.HOME }) {
                    AppTab.HOME -> HomeScreen(
                        settingsRepository = settingsRepository,
                        settings = settings,
                        connection = connection,
                        audioRoute = audioRoute,
                        permissionSnapshot = permissionSnapshot,
                        onOpenPermissions = { showPermissions = true },
                    )

                    AppTab.APPS -> AppsScreen(
                        repository = appSettingsRepository,
                        appSettings = appSettings,
                        refreshToken = refreshToken,
                        settings = settings,
                        onOpenSenderRules = { showSenderRules = true },
                        onOpenGroupRules = { showGroupRules = true },
                    )

                    AppTab.BROADCAST -> BroadcastScreen(
                        settingsRepository = settingsRepository,
                        appSettingsRepository = appSettingsRepository,
                        settings = settings,
                        appSettings = appSettings,
                    )

                    AppTab.MINE -> MineScreen(
                        settings = settings,
                        appSettings = appSettings,
                        audioRoute = audioRoute,
                        permissionSnapshot = permissionSnapshot,
                        onOpenPermissions = { showPermissions = true },
                        onOpenHelp = { showHelp = true },
                        onOpenDiagnostics = { showDiagnostics = true },
                        onRefreshSelfCheck = {
                            permissionRefresh += 1
                            AnnouncementRuntime.selfCheck()
                        },
                    )
                }
            }
        }
        if (!secondaryOpen) {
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

/** Floating frosted capsule navigation bar: 首页 / 应用 / 播报 / 我的; selected tab is deep teal. */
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
                elevation = 18.dp,
                shape = GlassCardShape,
                clip = false,
                ambientColor = Color(0x1F0E6B62),
                spotColor = Color(0x290E6B62),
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
                        if (selected) GlassPalette.Primary.copy(alpha = 0.12f) else Color.Transparent,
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
