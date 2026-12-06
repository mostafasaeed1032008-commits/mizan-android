package com.mizan.screenguard.worker

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object NightlyReportScheduler {
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<NightlyReportWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "mizan-nightly-report",
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}
