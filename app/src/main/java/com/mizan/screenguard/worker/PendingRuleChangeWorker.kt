package com.mizan.screenguard.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mizan.screenguard.MizanApplication
import com.mizan.screenguard.telegram.PendingChangeApplier

class PendingRuleChangeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val changeId = inputData.getLong(KEY_CHANGE_ID, -1L)
        if (changeId <= 0L) return Result.failure()
        return try {
            val applied = PendingChangeApplier.checkAndApply(applicationContext, changeId)
            if (!applied) {
                val change = (applicationContext as MizanApplication).database.dao().pendingChange(changeId)
                if (change?.status == "PENDING" && change.remainingCooldownMs > 0) {
                    PendingChangeApplier.schedule(applicationContext, changeId, change.remainingCooldownMs)
                }
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val KEY_CHANGE_ID = "pending_change_id"
    }
}
