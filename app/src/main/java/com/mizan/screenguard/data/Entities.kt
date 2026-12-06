package com.mizan.screenguard.data

import androidx.room.Entity
import androidx.room.ColumnInfo

@Entity(tableName = "app_rules", primaryKeys = ["packageName"])
data class AppRuleEntity(
    val packageName: String,
    val appName: String,
    val category: AppCategory,
    val dailyLimitMinutes: Int?,
    val sessionLimitMinutes: Int?,
    val cooldownMinutes: Int?,
    val isSystemProtected: Boolean
)

@Entity(tableName = "daily_usage", primaryKeys = ["dateKey", "packageName"])
data class DailyUsageEntity(
    val dateKey: String,
    val packageName: String,
    val foregroundSeconds: Long = 0
)

@Entity(tableName = "outbox")
data class OutboxEntity(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0,
    val message: String,
    val createdAt: Long = System.currentTimeMillis(),
    val sent: Boolean = false,
    @ColumnInfo(defaultValue = "'ALERT'") val eventType: String = "ALERT",
    val relatedPendingChangeId: Long? = null,
    val relatedOtpRequestId: String? = null,
    val relatedReportDate: String? = null,
    @ColumnInfo(defaultValue = "'FRIENDS'") val destination: String = "FRIENDS",
    @ColumnInfo(defaultValue = "0") val attemptCount: Int = 0
)

@Entity(tableName = "focus_schedules")
data class FocusScheduleEntity(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val daysOfWeekMask: Int,
    val enabled: Boolean = true
)

@Entity(tableName = "app_session_state", primaryKeys = ["packageName"])
data class AppSessionStateEntity(
    val packageName: String,
    val activeSessionAllowanceSec: Int? = null,
    val activeSessionConsumedSec: Int = 0,
    val isQuickPass: Boolean = false,
    val cooldownRemainingSec: Int = 0,
    val lastElapsedRealtimeMs: Long = 0,
    val lastBootCount: Int = -1
)

@Entity(tableName = "pending_rule_changes")
data class PendingRuleChangeEntity(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0,
    val changeType: String,
    val payloadJson: String,
    val descriptionAr: String,
    val createdAtEpochMs: Long,
    val effectiveAtEpochMs: Long,
    val remainingCooldownMs: Long,
    val lastElapsedRealtimeMs: Long,
    val lastBootCount: Int,
    val noticeOutboxId: Long = 0,
    val status: String = "PENDING"
)

@Entity(tableName = "otp_requests", primaryKeys = ["id"])
data class OtpRequestEntity(
    val id: String,
    val changeType: String,
    val payloadJson: String,
    val descriptionAr: String,
    val otpHash: String,
    val sentAtElapsedMs: Long? = null,
    val failedAttempts: Int = 0,
    val status: String = "ACTIVE"
)

@Entity(tableName = "daily_stats", primaryKeys = ["dateKey"])
data class DailyStatsEntity(
    val dateKey: String,
    val pickupsCount: Int = 0,
    val selfControlSavesCount: Int = 0,
    val tamperAttemptsCount: Int = 0
)

@Entity(tableName = "nightly_reports", primaryKeys = ["dateKey"])
data class NightlyReportEntity(
    val dateKey: String,
    val outboxId: Long? = null,
    val sent: Boolean = false
)

data class UsageReportRow(
    val packageName: String,
    val appName: String?,
    val category: String?,
    val foregroundSeconds: Long
)
