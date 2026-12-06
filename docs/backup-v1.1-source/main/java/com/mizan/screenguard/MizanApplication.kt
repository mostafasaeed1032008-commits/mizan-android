package com.mizan.screenguard

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.mizan.screenguard.data.MizanDatabase
import com.mizan.screenguard.worker.NightlyReportScheduler

class MizanApplication : Application() {
    val database by lazy { MizanDatabase.get(this) }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("mizan_monitor", getString(com.mizan.screenguard.R.string.monitor_channel), NotificationManager.IMPORTANCE_LOW)
        )
        NightlyReportScheduler.schedule(this)
    }
}
