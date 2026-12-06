package com.mizan.screenguard.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mizan.screenguard.MizanApplication
import com.mizan.screenguard.data.Settings
import com.mizan.screenguard.telegram.PendingChangeApplier
import com.mizan.screenguard.telegram.TelegramClient
import com.mizan.screenguard.telegram.TelegramDestination
import com.mizan.screenguard.telegram.TelegramRouting
import android.os.SystemClock

class OutboxWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        return try {
            val settings = Settings(applicationContext)
            val dao = (applicationContext as MizanApplication).database.dao()
            var retryNeeded = false
            for (message in dao.pendingMessages()) {
                try {
                    val destination = TelegramRouting.destinationForMessage(
                        databaseKey = message.destination,
                        eventType = message.eventType,
                        relatedReportDate = message.relatedReportDate
                    )
                    val credentials = TelegramRouting.credentials(
                        destination = destination,
                        friendToken = settings.botToken,
                        friendChatId = settings.chatId,
                        reportToken = settings.reportBotToken,
                        reportChatId = settings.reportChatId
                    )
                    val verified = when (destination) {
                        TelegramDestination.FRIENDS -> settings.telegramVerified
                        TelegramDestination.PRIVATE_REPORTS -> settings.reportTelegramVerified
                    }
                    if (!credentials.isConfigured || !verified) {
                        continue
                    }

                    TelegramClient().send(credentials.botToken, credentials.chatId, message.message).getOrThrow()
                    dao.markSent(message.id)
                    message.relatedOtpRequestId?.let {
                        dao.markOtpDelivered(it, SystemClock.elapsedRealtime())
                    }
                    message.relatedPendingChangeId?.let {
                        PendingChangeApplier.checkAndApply(applicationContext, it)
                    }
                    message.relatedReportDate?.let { dao.markNightlyReportSent(it) }
                } catch (_: Exception) {
                    dao.incrementAttempt(message.id)
                    retryNeeded = true
                }
            }
            if (retryNeeded) Result.retry() else Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        fun schedule(context: Context) {
            val request = OneTimeWorkRequestBuilder<OutboxWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("mizan-outbox", ExistingWorkPolicy.KEEP, request)
        }
    }
}
