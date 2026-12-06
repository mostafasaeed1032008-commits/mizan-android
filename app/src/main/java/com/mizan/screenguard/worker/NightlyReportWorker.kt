package com.mizan.screenguard.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mizan.screenguard.data.Settings
import java.time.LocalDateTime
import java.time.LocalTime

class NightlyReportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        return try {
            val settings = Settings(applicationContext)
            val now = LocalDateTime.now()
            val scheduled = LocalTime.of(settings.nightlyReportHour, settings.nightlyReportMinute)
            val reportDate = if (now.toLocalTime() >= scheduled) now.toLocalDate() else now.toLocalDate().minusDays(1)
            DailyReportSender.enqueue(applicationContext, reportDate)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
