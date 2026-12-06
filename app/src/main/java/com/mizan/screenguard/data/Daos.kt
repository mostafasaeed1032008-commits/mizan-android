package com.mizan.screenguard.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MizanDao {
    @Query("SELECT * FROM app_rules ORDER BY appName")
    fun observeRules(): Flow<List<AppRuleEntity>>

    @Query("SELECT * FROM app_rules WHERE packageName = :packageName LIMIT 1")
    suspend fun rule(packageName: String): AppRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveRule(rule: AppRuleEntity)

    @Query("SELECT * FROM focus_schedules ORDER BY startMinuteOfDay")
    fun observeSchedules(): Flow<List<FocusScheduleEntity>>

    @Query("SELECT * FROM focus_schedules")
    suspend fun schedules(): List<FocusScheduleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSchedule(schedule: FocusScheduleEntity): Long

    @Query("DELETE FROM focus_schedules WHERE id = :id")
    suspend fun deleteSchedule(id: Long)

    @Query("SELECT * FROM app_session_state WHERE packageName = :packageName LIMIT 1")
    suspend fun sessionState(packageName: String): AppSessionStateEntity?

    @Query("SELECT * FROM app_session_state")
    suspend fun allSessionStates(): List<AppSessionStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSessionState(state: AppSessionStateEntity)

    @Query("SELECT * FROM pending_rule_changes WHERE status = 'PENDING' ORDER BY id")
    suspend fun pendingChanges(): List<PendingRuleChangeEntity>

    @Query("SELECT * FROM pending_rule_changes WHERE id = :id LIMIT 1")
    suspend fun pendingChange(id: Long): PendingRuleChangeEntity?

    @Insert
    suspend fun insertPendingChange(change: PendingRuleChangeEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePendingChange(change: PendingRuleChangeEntity)

    @Query("UPDATE pending_rule_changes SET noticeOutboxId = :outboxId WHERE id = :changeId")
    suspend fun linkNotice(changeId: Long, outboxId: Long)

    @Query("UPDATE pending_rule_changes SET status = :status WHERE id = :id")
    suspend fun setPendingStatus(id: Long, status: String)

    @Insert
    suspend fun insertOtp(request: OtpRequestEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveOtpRequest(request: OtpRequestEntity)

    @Query("SELECT * FROM otp_requests WHERE id = :id LIMIT 1")
    suspend fun otpRequest(id: String): OtpRequestEntity?

    @Query("UPDATE otp_requests SET sentAtElapsedMs = :elapsedMs WHERE id = :id")
    suspend fun markOtpDelivered(id: String, elapsedMs: Long)

    @Insert
    suspend fun insertOutbox(item: OutboxEntity): Long

    @androidx.room.Transaction
    suspend fun enqueueCooldownChange(change: PendingRuleChangeEntity, notice: OutboxEntity): Long {
        val changeId = insertPendingChange(change)
        val outboxId = insertOutbox(
            notice.copy(eventType = "COOLDOWN_NOTICE", relatedPendingChangeId = changeId)
        )
        linkNotice(changeId, outboxId)
        return changeId
    }

    @Query("SELECT * FROM daily_stats WHERE dateKey = :date LIMIT 1")
    suspend fun dailyStats(date: String): DailyStatsEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun ensureDailyStats(stats: DailyStatsEntity)

    @Query("UPDATE daily_stats SET pickupsCount = pickupsCount + 1 WHERE dateKey = :date")
    suspend fun incrementPickups(date: String)

    @Query("UPDATE daily_stats SET selfControlSavesCount = selfControlSavesCount + 1 WHERE dateKey = :date")
    suspend fun incrementSelfControlSaves(date: String)

    @Query("UPDATE daily_stats SET tamperAttemptsCount = tamperAttemptsCount + 1 WHERE dateKey = :date")
    suspend fun incrementTamperAttempts(date: String)

    @Transaction
    suspend fun recordPickup(date: String) {
        ensureDailyStats(DailyStatsEntity(date))
        incrementPickups(date)
    }

    @Transaction
    suspend fun recordSelfControlSave(date: String) {
        ensureDailyStats(DailyStatsEntity(date))
        incrementSelfControlSaves(date)
    }

    @Transaction
    suspend fun recordTamperAttempt(date: String) {
        ensureDailyStats(DailyStatsEntity(date))
        incrementTamperAttempts(date)
    }

    @androidx.room.Transaction
    suspend fun enqueueOtpRequest(request: OtpRequestEntity, message: OutboxEntity) {
        insertOtp(request)
        insertOutbox(message.copy(eventType = "OTP_REQUEST", relatedOtpRequestId = request.id))
    }

    @Query("SELECT * FROM outbox WHERE id = :id LIMIT 1")
    suspend fun outboxItem(id: Long): OutboxEntity?

    @Query("SELECT * FROM nightly_reports WHERE dateKey = :date LIMIT 1")
    suspend fun nightlyReport(date: String): NightlyReportEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNightlyReport(report: NightlyReportEntity): Long

    @Query("UPDATE nightly_reports SET outboxId = :outboxId WHERE dateKey = :date")
    suspend fun linkNightlyReport(date: String, outboxId: Long)

    @Query("UPDATE nightly_reports SET sent = 1 WHERE dateKey = :date")
    suspend fun markNightlyReportSent(date: String)

    @androidx.room.Transaction
    suspend fun enqueueNightlyReport(report: NightlyReportEntity, message: OutboxEntity): Long? {
        val inserted = insertNightlyReport(report)
        if (inserted == -1L) return null
        val outboxId = insertOutbox(
            message.copy(eventType = "NIGHTLY_REPORT", relatedReportDate = report.dateKey)
        )
        linkNightlyReport(report.dateKey, outboxId)
        return outboxId
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addUsage(usage: DailyUsageEntity)

    @Query("SELECT SUM(foregroundSeconds) FROM daily_usage WHERE dateKey = :date")
    suspend fun totalSeconds(date: String): Long?

    @Query(
        "SELECT SUM(u.foregroundSeconds) FROM daily_usage u " +
            "INNER JOIN app_rules r ON r.packageName = u.packageName " +
            "WHERE u.dateKey = :date AND r.category = 'DISTRACTING'"
    )
    suspend fun distractingSeconds(date: String): Long?

    @Query(
        "SELECT dateKey AS dateKey, SUM(foregroundSeconds) AS totalSeconds FROM daily_usage " +
            "WHERE dateKey BETWEEN :from AND :to GROUP BY dateKey ORDER BY dateKey"
    )
    suspend fun dailyTotals(from: String, to: String): List<DailyTotal>

    @Query("SELECT * FROM daily_usage WHERE dateKey = :date")
    fun observeDailyUsage(date: String): Flow<List<DailyUsageEntity>>

    @Query(
        "SELECT u.packageName AS packageName, r.appName AS appName, r.category AS category, " +
            "u.foregroundSeconds AS foregroundSeconds FROM daily_usage u " +
            "LEFT JOIN app_rules r ON r.packageName = u.packageName " +
            "WHERE u.dateKey = :date ORDER BY u.foregroundSeconds DESC"
    )
    suspend fun reportUsage(date: String): List<UsageReportRow>

    @Query("SELECT foregroundSeconds FROM daily_usage WHERE dateKey = :date AND packageName = :packageName")
    suspend fun usageFor(date: String, packageName: String): Long?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun ensureUsage(usage: DailyUsageEntity)

    @Query("UPDATE daily_usage SET foregroundSeconds = foregroundSeconds + 1 WHERE dateKey = :date AND packageName = :packageName")
    suspend fun incrementUsage(date: String, packageName: String)

    @Query(
        "UPDATE daily_usage SET foregroundSeconds = foregroundSeconds + :seconds " +
            "WHERE dateKey = :date AND packageName = :packageName"
    )
    suspend fun incrementUsageBy(date: String, packageName: String, seconds: Long)

    @Transaction
    suspend fun recordSecond(date: String, packageName: String) {
        recordSeconds(date, packageName, 1L)
    }

    @Transaction
    suspend fun recordSeconds(date: String, packageName: String, seconds: Long) {
        if (seconds <= 0L) return
        ensureUsage(DailyUsageEntity(date, packageName))
        incrementUsageBy(date, packageName, seconds)
    }

    @Query("SELECT * FROM outbox WHERE sent = 0 ORDER BY id")
    suspend fun pendingMessages(): List<OutboxEntity>

    @Insert
    suspend fun enqueue(item: OutboxEntity): Long

    @Query("UPDATE outbox SET sent = 1 WHERE id = :id")
    suspend fun markSent(id: Long)

    @Query("UPDATE outbox SET attemptCount = attemptCount + 1 WHERE id = :id")
    suspend fun incrementAttempt(id: Long)

    @Query("SELECT * FROM app_rules WHERE packageName = :packageName LIMIT 1")
    suspend fun getRule(packageName: String): AppRuleEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSyncOp(op: SyncOpEntity): Long

    @Query("SELECT * FROM sync_ops WHERE synced = 0 ORDER BY clientUpdatedAt LIMIT :limit")
    suspend fun pendingSyncOps(limit: Int): List<SyncOpEntity>

    @Query("UPDATE sync_ops SET synced = 1 WHERE opId = :opId")
    suspend fun markSyncOpSynced(opId: String)

    @Query("UPDATE sync_ops SET attemptCount = attemptCount + 1 WHERE opId = :opId")
    suspend fun incrementSyncAttempt(opId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAppliedOp(op: AppliedOpEntity): Long

    @Query("SELECT opId FROM applied_ops WHERE opId = :opId LIMIT 1")
    suspend fun appliedOp(opId: String): String?

    @Query("SELECT * FROM sync_cursors WHERE deviceId = :deviceId LIMIT 1")
    suspend fun syncCursor(deviceId: String): SyncCursorEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSyncCursor(cursor: SyncCursorEntity)

    @Query("SELECT * FROM local_schedule_app_scope WHERE scheduleBlockId = :scheduleBlockId")
    suspend fun localAppScope(scheduleBlockId: String): List<LocalScheduleAppScopeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveLocalAppScope(item: LocalScheduleAppScopeEntity)

    @Query(
        "SELECT DISTINCT dateKey FROM daily_usage " +
            "WHERE dateKey > :afterDate AND dateKey < :beforeDate ORDER BY dateKey"
    )
    suspend fun completedUsageDates(afterDate: String, beforeDate: String): List<String>

    @Query(
        "SELECT COALESCE(r.category, 'NEUTRAL') AS category, " +
            "SUM(u.foregroundSeconds) AS totalSeconds FROM daily_usage u " +
            "LEFT JOIN app_rules r ON r.packageName = u.packageName " +
            "WHERE u.dateKey = :date GROUP BY COALESCE(r.category, 'NEUTRAL')"
    )
    suspend fun usageCategoryTotals(date: String): List<DailyCategoryTotal>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertUsageSyncSummary(summary: UsageSyncOutboxEntity): Long

    @Query("SELECT * FROM usage_sync_outbox WHERE synced = 0 ORDER BY localDate, category LIMIT :limit")
    suspend fun pendingUsageSyncSummaries(limit: Int): List<UsageSyncOutboxEntity>

    @Query("UPDATE usage_sync_outbox SET synced = 1 WHERE eventId = :eventId")
    suspend fun markUsageSyncSummarySynced(eventId: String)

    @Query("DELETE FROM usage_sync_outbox WHERE synced = 0")
    suspend fun deletePendingUsageSyncSummaries()
}

data class DailyCategoryTotal(
    val category: String,
    val totalSeconds: Long
)
