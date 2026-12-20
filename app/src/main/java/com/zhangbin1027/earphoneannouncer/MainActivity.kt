package com.zhangbin1027.earphoneannouncer

import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zhangbin1027.earphoneannouncer.audio.EarphoneStateMonitor
import com.zhangbin1027.earphoneannouncer.service.AnnouncementForegroundService
import com.zhangbin1027.earphoneannouncer.settings.AnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.settings.AppAnnouncementSettingsRepository
import com.zhangbin1027.earphoneannouncer.ui.EarphoneAnnouncerApp
import com.zhangbin1027.earphoneannouncer.ui.theme.EarphoneAnnouncerTheme

class MainActivity : ComponentActivity() {
    private val settingsRepository by lazy { AnnouncementSettingsRepository(applicationContext) }
    private val appSettingsRepository by lazy {
        AppAnnouncementSettingsRepository(applicationContext)
    }
    private val earphoneMonitor by lazy {
        EarphoneStateMonitor(getSystemService(AudioManager::class.java))
    }
    private var refreshToken by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(TRANSPARENT_SCRIM, TRANSPARENT_SCRIM),
            navigationBarStyle = SystemBarStyle.light(TRANSPARENT_SCRIM, TRANSPARENT_SCRIM),
        )
        AnnouncementForegroundService.start(this)
        setContent {
            EarphoneAnnouncerTheme {
                EarphoneAnnouncerApp(
                    settingsRepository = settingsRepository,
                    appSettingsRepository = appSettingsRepository,
                    earphoneState = earphoneMonitor.state,
                    refreshToken = refreshToken,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        earphoneMonitor.start()
    }

    override fun onStop() {
        earphoneMonitor.stop()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshToken++
    }

    private companion object {
        const val TRANSPARENT_SCRIM = android.graphics.Color.TRANSPARENT
    }
}
