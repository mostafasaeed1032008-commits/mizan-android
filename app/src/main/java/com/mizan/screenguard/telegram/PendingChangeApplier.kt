package com.mizan.screenguard.telegram

import android.content.Context
import android.content.Intent
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.mizan.screenguard.MizanApplication
import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.AppRuleEntity
import com.mizan.screenguard.data.FocusScheduleEntity
import com.mizan.screenguard.data.Settings
import com.mizan.screenguard.service.MonitorService
import com.mizan.screenguard.worker.PendingRuleChangeWorker
import org.json.JSONObject

object PendingChangeApplier {
    suspend fun apply(context: Context, changeType: String, payloadJson: String) {
        val dao = (context.applicationContext as MizanApplication).database.dao()
        val payload = JSONObject(payloadJson)
        when (changeType) {
            "APP_RULE" -> dao.saveRule(
                AppRuleEntity(
                    packageName = payload.getString("packageName"),
                    appName = payload.getString("appName"),
                    category = AppCategory.valueOf(payload.getString("category")),
                    dailyLimitMinutes = nullableInt(payload, "dailyLimitMinutes"),
                    sessionLimitMinutes = nullableInt(payload, "sessionLimitMinutes"),
                    cooldownMinutes = nullableInt(payload, "cooldownMinutes"),
                    isSystemProtected = payload.optBoolean("isSystemProtected", false)
                )
            )
            "FOCUS_SCHEDULE" -> {
                if (payload.getString("action") == "DELETE") {
                    dao.deleteSchedule(payload.getLong("id"))
                } else {
                    dao.saveSchedule(
                        FocusScheduleEntity(
                            id = payload.optLong("id", 0L),
                            label = payload.getString("label"),
                            startMinuteOfDay = payload.getInt("startMinuteOfDay"),
                            endMinuteOfDay = payload.getInt("endMinuteOfDay"),
                            daysOfWeekMask = payload.getInt("daysOfWeekMask"),
                            enabled = payload.optBoolean("enabled", true)
                        )
                    )
                }
            }
            "DISARM" -> {
                Settings(context).armed = false
                context.stopService(Intent(context, MonitorService::class.java))
            }
            "GLOBAL_LIMIT" -> {
                Settings(context).dailyDistractingLimitMinutes = payload.getInt("minutes")
            }
            "ALERT_SETTINGS" -> {
                val settings = Settings(context)
                settings.alertOnLimit = payload.optBoolean("alertOnLimit", settings.alertOnLimit)
                settings.alertOnTamper = payload.optBoolean("alertOnTamper", settings.alertOnTamper)
                settings.alertOnProtectionLoss =
                    payload.optBoolean("alertOnProtectionLoss", settings.alertOnProtectionLoss)
                settings.sendNightlyReportToFriend =
                    payload.optBoolean("sendNightlyReportToFriend", settings.sendNightlyReportToFriend)
            }
            "TELEGRAM_CREDENTIALS" -> {
                val settings = Settings(context)
                settings.botToken = payload.getString("botToken")
                settings.chatId = payload.getString("chatId")
                settings.telegramVerified = false
            }
            else -> error("Unsupported protected change type: $changeType")
        }
    }

    suspend fun checkAndApply(context: Context, changeId: Long): Boolean {
        val dao = (context.applicationContext as MizanApplication).database.dao()
        val change = dao.pendingChange(changeId) ?: return false
        if (change.status != "PENDING") return false
        val bootCount = bootCount(context)
        val updated = com.mizan.screenguard.guard.StrictLockEngine.tickPendingChange(
            change, android.os.SystemClock.elapsedRealtime(), bootCount
        )
        dao.savePendingChange(updated)
        val noticeWasSent = dao.outboxItem(updated.noticeOutboxId)?.sent == true
        if (updated.remainingCooldownMs > 0 || !noticeWasSent) return false
        apply(context, updated.changeType, updated.payloadJson)
        dao.setPendingStatus(updated.id, "APPLIED")
        return true
    }

    fun schedule(context: Context, changeId: Long, delayMs: Long) {
        val request = OneTimeWorkRequestBuilder<PendingRuleChangeWorker>()
            .setInputData(workDataOf(PendingRuleChangeWorker.KEY_CHANGE_ID to changeId))
            .setInitialDelay(delayMs.coerceAtLeast(0L), java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "pending-rule-$changeId",
            androidx.work.ExistingWorkPolicy.REPLACE,
            request
        )
    }

    private fun nullableInt(json: JSONObject, key: String): Int? =
        if (json.isNull(key)) null else json.getInt(key)

    private fun bootCount(context: Context): Int =
        android.provider.Settings.Global.getInt(
            context.contentResolver,
            android.provider.Settings.Global.BOOT_COUNT,
            0
        )
}
