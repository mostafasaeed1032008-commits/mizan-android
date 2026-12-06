package com.mizan.screenguard.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mizan.screenguard.data.Settings
import com.mizan.screenguard.notify.MizanNotifier
import com.mizan.screenguard.service.MonitorService
import com.mizan.screenguard.service.ProtectionChecker
import com.mizan.screenguard.telegram.AccountabilityMessages
import com.mizan.screenguard.telegram.FriendReporter
import java.util.concurrent.TimeUnit

class ProtectionCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val settings = Settings(context)
        if (!settings.onboardingDone) return Result.success()
        if (!settings.armed) return Result.success()

        val state = ProtectionChecker.state(context)
        if (state.allRequired) {
            if (!MonitorService.isRunning) {
                val started = runCatching { MonitorService.start(context) }.isSuccess
                if (!started) {
                    reportLoss(context, settings, listOf("خدمة المراقبة توقفت ولم تُعد التشغيل"))
                }
            }
            return Result.success()
        }
        reportLoss(context, settings, ProtectionChecker.missingLabels(state))
        return Result.success()
    }

    private suspend fun reportLoss(context: Context, settings: Settings, missing: List<String>) {
        val now = System.currentTimeMillis()
        if (!settings.protectionAlertAllowed(now)) return
        settings.markProtectionAlert(now)
        val text = AccountabilityMessages.protectionLost(settings, missing, now)
        MizanNotifier.alert(context, 300, "حماية ميزان ضعيفة", missing.joinToString("، "))
        if (settings.alertOnProtectionLoss) {
            FriendReporter.notifyFriend(context, "PROTECTION_LOST", text)
        }
    }
}

object ProtectionWatchdog {
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<ProtectionCheckWorker>(15, TimeUnit.MINUTES)
            .setInitialDelay(5, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "mizan-protection-watchdog",
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun runNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<ProtectionCheckWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "mizan-protection-watchdog-now",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }
}
