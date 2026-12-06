package com.mizan.screenguard.worker

import android.content.Context
import com.mizan.screenguard.MizanApplication
import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.NightlyReportEntity
import com.mizan.screenguard.data.OutboxEntity
import com.mizan.screenguard.data.Settings
import com.mizan.screenguard.telegram.NightlyReportFormatter
import com.mizan.screenguard.telegram.ReportApp
import com.mizan.screenguard.telegram.TelegramDestination
import java.time.LocalDate

object DailyReportSender {
    suspend fun enqueue(context: Context, date: LocalDate, manual: Boolean = false): Boolean {
        val app = context.applicationContext as MizanApplication
        val dao = app.database.dao()
        val settings = Settings(context)
        val dateKey = date.toString()
        if (!manual && dao.nightlyReport(dateKey) != null) return false

        val rows = dao.reportUsage(dateKey)
        if (!manual && rows.isEmpty()) return false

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
            ownerName = settings.ownerName.ifBlank { "صاحب الجهاز" },
            friendName = settings.friendName.ifBlank { "صديق المحاسبة" },
            totalSeconds = rows.sumOf { it.foregroundSeconds },
            usefulSeconds = useful,
            neutralSeconds = neutral,
            distractingSeconds = distracting,
            dailyLimitMinutes = settings.dailyDistractingLimitMinutes,
            pickups = stats?.pickupsCount ?: 0,
            selfControlSaves = stats?.selfControlSavesCount ?: 0,
            tamperAttempts = stats?.tamperAttemptsCount ?: 0,
            topApps = rows.take(5).map { ReportApp(it.appName ?: it.packageName, it.foregroundSeconds) },
            topDistractingApps = rows
                .filter { it.category == AppCategory.DISTRACTING.name }
                .take(3)
                .map { ReportApp(it.appName ?: it.packageName, it.foregroundSeconds) },
            pendingChanges = pendingCount,
            protectionActive = settings.armed
        )

        val primaryDestination = when {
            settings.sendNightlyReportToFriend && settings.telegramVerified -> TelegramDestination.FRIENDS
            settings.reportTelegramVerified -> TelegramDestination.PRIVATE_REPORTS
            else -> TelegramDestination.FRIENDS
        }
        val queued = if (manual) {
            dao.enqueue(
                OutboxEntity(
                    message = text,
                    eventType = "MANUAL_REPORT",
                    destination = primaryDestination.databaseKey
                )
            )
            true
        } else {
            dao.enqueueNightlyReport(
                NightlyReportEntity(dateKey),
                OutboxEntity(message = text, destination = primaryDestination.databaseKey)
            ) != null
        }

        if (queued && primaryDestination == TelegramDestination.FRIENDS && settings.reportTelegramVerified) {
            dao.enqueue(
                OutboxEntity(
                    message = text,
                    eventType = "REPORT_COPY",
                    destination = TelegramDestination.PRIVATE_REPORTS.databaseKey
                )
            )
        }
        if (queued) OutboxWorker.schedule(context)
        return queued
    }
}
