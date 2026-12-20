package com.zhangbin1027.earphoneannouncer.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AnnouncementBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            AnnouncementForegroundService.start(context)
        }
    }
}
