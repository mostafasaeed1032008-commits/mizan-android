package com.mizan.screenguard.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mizan.screenguard.MizanApplication
import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.NightlyReportEntity
import com.mizan.screenguard.data.OutboxEntity
import com.mizan.screenguard.data.Settings
import com.mizan.screenguard.telegram.NightlyReportFormatter
import com.mizan.screenguard.telegram.ReportApp
import com.mizan.screenguard.telegram.TelegramDestination
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class NightlyReportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        return try {
            val settings = Settings(applicationContext)
            val now = LocalDateTime.now()
            val scheduled = LocalTime.of(settings.nightlyReportHour, settings.nightlyReportMinute)
            val reportDate = if (now.toLocalTime() >= scheduled) now.toLocalDate() else now.toLocalDate().minusDays(1)
            enqueueReport(reportDate)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private suspend fun enqueueReport(date: LocalDate) {
        val app = applicationContext as MizanApplication
        val dao = app.database.dao()
        val dateKey = date.toString()
        if (dao.nightlyReport(dateKey) != null) return
        val rows = dao.reportUsage(dateKey)
        if (rows.isEmpty()) return

        var useful = 0L
        var neutral = 0L
        var distracting = 0L
        rows.forEach { row ->
            when (row.category) {
                AppCategory.USEFUL.name -> useful += row.foregroundSeconds
                AppCategory.DISTRACTING.name -> distracting += row.foregroundSeconds
                else -> neutral += row.foregroundSeconds
            }
        }
        val stats = dao.dailyStats(dateKey)
        val pendingCount = dao.pendingChanges().size
        val text = NightlyReportFormatter.format(
            date = dateKey,
            totalSeconds = rows.sumOf { it.foregroundSeconds },
            usefulSeconds = useful,
            neutralSeconds = neutral,
            distractingSeconds = distracting,
            pickups = stats?.pickupsCount ?: 0,
            selfControlSaves = stats?.selfControlSavesCount ?: 0,
            tamperAttempts = stats?.tamperAttemptsCount ?: 0,
            topApps = rows.take(3).map { ReportApp(it.appName ?: it.packageName, it.foregroundSeconds) },
            pendingChanges = pendingCount
        )
        val outboxId = dao.enqueueNightlyReport(
            NightlyReportEntity(dateKey),
            OutboxEntity(
                message = text,
                destination = TelegramDestination.PRIVATE_REPORTS.databaseKey
            )
        )
        if (outboxId != null) OutboxWorker.schedule(applicationContext)
    }
}
