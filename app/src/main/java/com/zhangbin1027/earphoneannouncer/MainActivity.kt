package com.zhangbin1027.earphoneannouncer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zhangbin1027.earphoneannouncer.service.AnnouncementForegroundService
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsPolicy
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.ui.theme.EarphoneAnnouncerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.IOException

class MainActivity : ComponentActivity() {
    private val settingsRepository by lazy { AnnouncementSettingsRepository(applicationContext) }
    private val appSettingsRepository by lazy {
        AppAnnouncementSettingsRepository(applicationContext)
    }
    private var appListRefreshToken by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AnnouncementForegroundService.start(this)
        setContent {
            EarphoneAnnouncerTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    SettingsScreen(settingsRepository, appSettingsRepository, appListRefreshToken)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        appListRefreshToken++
    }
}

@Composable
private fun SettingsScreen(
    repository: AnnouncementSettingsRepository,
    appSettingsRepository: AppAnnouncementSettingsRepository,
    appListRefreshToken: Int,
) {
    val settings by repository.settings.collectAsState(initial = AnnouncementSettings())
    val scope = rememberCoroutineScope()
    val appListState = rememberAppListUiState(appSettingsRepository, appListRefreshToken)
    var speechRate by remember(settings.speechRate) {
        mutableFloatStateOf(settings.speechRate)
    }
    var cooldownSeconds by remember(settings.cooldownMs) {
        mutableFloatStateOf(settings.cooldownMs / 1_000f)
    }
    var quietStartMinute by remember(settings.quietHours.startMinute) {
        mutableFloatStateOf(settings.quietHours.startMinute.toFloat())
    }
    var quietEndMinute by remember(settings.quietHours.endMinute) {
        mutableFloatStateOf(settings.quietHours.endMinute.toFloat())
    }

    // LazyColumn replaces the old Column + verticalScroll: the app list can now hold hundreds of
    // rows without composing (or decoding icons for) the ones off screen.
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "title") {
            Text(
                text = "耳机通知播报",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        item(key = "subtitle") {
            Text(
                text = "所有设置仅保存在本机，修改后立即生效。",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        item(key = "header-divider") { HorizontalDivider() }
        item(key = "master-switch") {
            SettingSwitchRow(
                title = "开启播报",
                checked = settings.enabled,
                onCheckedChange = { value ->
                    scope.launchSettingWrite { repository.setEnabled(value) }
                },
            )
        }
        item(key = "speech-rate") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("语速：${"%.1f".format(speechRate)}", style = MaterialTheme.typography.titleMedium)
                Slider(
                    value = speechRate,
                    onValueChange = { value -> speechRate = value },
                    onValueChangeFinished = {
                        scope.launchSettingWrite { repository.setSpeechRate(speechRate) }
                    },
                    valueRange = AnnouncementSettingsPolicy.MIN_SPEECH_RATE..AnnouncementSettingsPolicy.MAX_SPEECH_RATE,
                    steps = 14,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("范围 0.5–2.0", style = MaterialTheme.typography.bodySmall)
            }
        }
        item(key = "cooldown") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "同一发送人冷却：${cooldownSeconds.toLong()} 秒",
                    style = MaterialTheme.typography.titleMedium,
                )
                Slider(
                    value = cooldownSeconds,
                    onValueChange = { value -> cooldownSeconds = value },
                    onValueChangeFinished = {
                        scope.launchSettingWrite {
                            repository.setCooldownMs(cooldownSeconds.toLong() * 1_000L)
                        }
                    },
                    valueRange = 0f..300f,
                    steps = 59,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("范围 0–300 秒", style = MaterialTheme.typography.bodySmall)
            }
        }
        item(key = "quiet-divider") { HorizontalDivider() }
        item(key = "quiet-switch") {
            SettingSwitchRow(
                title = "免打扰时段",
                checked = settings.quietHours.enabled,
                onCheckedChange = { value ->
                    scope.launchSettingWrite { repository.setQuietEnabled(value) }
                },
            )
        }
        item(key = "quiet-range") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${formatMinute(quietStartMinute.toInt())} – ${formatMinute(quietEndMinute.toInt())}",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text("开始时间", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = quietStartMinute,
                    onValueChange = { value -> quietStartMinute = value },
                    onValueChangeFinished = {
                        scope.launchSettingWrite {
                            repository.setQuietStartMinute(quietStartMinute.toInt())
                        }
                    },
                    valueRange = 0f..1_439f,
                    steps = 1_438,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("结束时间", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = quietEndMinute,
                    onValueChange = { value -> quietEndMinute = value },
                    onValueChangeFinished = {
                        scope.launchSettingWrite {
                            repository.setQuietEndMinute(quietEndMinute.toInt())
                        }
                    },
                    valueRange = 0f..1_439f,
                    steps = 1_438,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (settings.quietHours.enabled &&
                    quietStartMinute.toInt() == quietEndMinute.toInt()
                ) {
                    Text(
                        text = "注意：免打扰起止时间相同，表示全天静默。",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                    )
                } else {
                    Text(
                        text = "例如 23:00 – 07:00 表示跨午夜免打扰。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        appListSection(appListState)
        item(key = "footer") { Spacer(Modifier.height(8.dp)) }
    }
}

private fun CoroutineScope.launchSettingWrite(action: suspend () -> Unit) {
    launch {
        try {
            action()
        } catch (_: IOException) {
            // A corrupt local DataStore must not crash the settings screen.
        }
    }
}

@Composable
internal fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun formatMinute(totalMinutes: Int): String {
    val hour = totalMinutes / 60
    val minute = totalMinutes % 60
    return "%02d:%02d".format(hour, minute)
}
