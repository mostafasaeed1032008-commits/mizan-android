package com.mizan.screenguard

import android.app.Application
import com.mizan.screenguard.data.MizanDatabase
import com.mizan.screenguard.notify.MizanNotifier
import com.mizan.screenguard.worker.NightlyReportScheduler
import com.mizan.screenguard.worker.ProtectionWatchdog
import com.mizan.screenguard.worker.SyncWorker

class MizanApplication : Application() {
    val database by lazy { MizanDatabase.get(this) }

    override fun onCreate() {
        super.onCreate()
        MizanNotifier.ensureChannels(this)
        NightlyReportScheduler.schedule(this)
        ProtectionWatchdog.schedule(this)
        ProtectionWatchdog.runNow(this)
        SyncWorker.schedule(this)
    }
}
