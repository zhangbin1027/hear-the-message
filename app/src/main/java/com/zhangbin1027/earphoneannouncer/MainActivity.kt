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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zhangbin1027.earphoneannouncer.service.AnnouncementForegroundService
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettings
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsPolicy
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.ui.theme.EarphoneAnnouncerTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val settingsRepository by lazy { AnnouncementSettingsRepository(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AnnouncementForegroundService.start(this)
        setContent {
            EarphoneAnnouncerTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    SettingsScreen(settingsRepository)
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(repository: AnnouncementSettingsRepository) {
    val settings by repository.settings.collectAsState(initial = AnnouncementSettings())
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "耳机通知播报",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "所有设置仅保存在本机，修改后立即生效。",
            style = MaterialTheme.typography.bodyMedium,
        )
        HorizontalDivider()

        SettingSwitchRow(
            title = "开启播报",
            checked = settings.enabled,
            onCheckedChange = { value -> scope.launch { repository.setEnabled(value) } },
        )

        Text("语速：${"%.1f".format(settings.speechRate)}", style = MaterialTheme.typography.titleMedium)
        Slider(
            value = settings.speechRate,
            onValueChange = { value ->
                scope.launch { repository.setSpeechRate(value) }
            },
            valueRange = AnnouncementSettingsPolicy.MIN_SPEECH_RATE..AnnouncementSettingsPolicy.MAX_SPEECH_RATE,
            steps = 14,
            modifier = Modifier.fillMaxWidth(),
        )
        Text("范围 0.5–2.0", style = MaterialTheme.typography.bodySmall)

        Text(
            "同一发送人冷却：${settings.cooldownMs / 1_000} 秒",
            style = MaterialTheme.typography.titleMedium,
        )
        Slider(
            value = settings.cooldownMs / 1_000f,
            onValueChange = { value ->
                scope.launch { repository.setCooldownMs(value.toLong() * 1_000L) }
            },
            valueRange = 0f..300f,
            steps = 59,
            modifier = Modifier.fillMaxWidth(),
        )
        Text("范围 0–300 秒", style = MaterialTheme.typography.bodySmall)

        HorizontalDivider()
        SettingSwitchRow(
            title = "免打扰时段",
            checked = settings.quietHours.enabled,
            onCheckedChange = { value -> scope.launch { repository.setQuietEnabled(value) } },
        )
        Text(
            "${formatMinute(settings.quietHours.startMinute)} – ${formatMinute(settings.quietHours.endMinute)}",
            style = MaterialTheme.typography.titleMedium,
        )
        Text("开始时间", style = MaterialTheme.typography.bodySmall)
        Slider(
            value = settings.quietHours.startMinute.toFloat(),
            onValueChange = { value ->
                scope.launch { repository.setQuietStartMinute(value.toInt()) }
            },
            valueRange = 0f..1_439f,
            steps = 1_438,
            modifier = Modifier.fillMaxWidth(),
        )
        Text("结束时间", style = MaterialTheme.typography.bodySmall)
        Slider(
            value = settings.quietHours.endMinute.toFloat(),
            onValueChange = { value ->
                scope.launch { repository.setQuietEndMinute(value.toInt()) }
            },
            valueRange = 0f..1_439f,
            steps = 1_438,
            modifier = Modifier.fillMaxWidth(),
        )
        if (settings.quietHours.enabled &&
            settings.quietHours.startMinute == settings.quietHours.endMinute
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
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SettingSwitchRow(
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
