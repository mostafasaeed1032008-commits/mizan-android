package com.mizan.screenguard.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class MizanConverters {
    @TypeConverter fun categoryToString(value: AppCategory): String = value.name
    @TypeConverter fun stringToCategory(value: String): AppCategory = AppCategory.valueOf(value)
}

@Database(
    entities = [
        AppRuleEntity::class, DailyUsageEntity::class, OutboxEntity::class,
        FocusScheduleEntity::class, AppSessionStateEntity::class,
        PendingRuleChangeEntity::class, OtpRequestEntity::class,
        DailyStatsEntity::class, NightlyReportEntity::class,
        SyncOpEntity::class, AppliedOpEntity::class,
        SyncCursorEntity::class, LocalScheduleAppScopeEntity::class,
        UsageSyncOutboxEntity::class
    ],
    version = 7,
    exportSchema = false
)
@TypeConverters(MizanConverters::class)
abstract class MizanDatabase : RoomDatabase() {
    abstract fun dao(): MizanDao

    companion object {
        @Volatile private var instance: MizanDatabase? = null
        fun get(context: Context): MizanDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context, MizanDatabase::class.java, "mizan.db")
                .addMigrations(
                    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4,
                    MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7
                )
                .build().also { instance = it }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS focus_schedules (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, label TEXT NOT NULL, " +
                        "startMinuteOfDay INTEGER NOT NULL, endMinuteOfDay INTEGER NOT NULL, " +
                        "daysOfWeekMask INTEGER NOT NULL, enabled INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS app_session_state (" +
                        "packageName TEXT NOT NULL PRIMARY KEY, activeSessionAllowanceSec INTEGER, " +
                        "activeSessionConsumedSec INTEGER NOT NULL, isQuickPass INTEGER NOT NULL, " +
                        "cooldownRemainingSec INTEGER NOT NULL, lastElapsedRealtimeMs INTEGER NOT NULL, " +
                        "lastBootCount INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS pending_rule_changes (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, changeType TEXT NOT NULL, " +
                        "payloadJson TEXT NOT NULL, descriptionAr TEXT NOT NULL, createdAtEpochMs INTEGER NOT NULL, " +
                        "effectiveAtEpochMs INTEGER NOT NULL, remainingCooldownMs INTEGER NOT NULL, " +
                        "lastElapsedRealtimeMs INTEGER NOT NULL, lastBootCount INTEGER NOT NULL, " +
                        "noticeOutboxId INTEGER NOT NULL, status TEXT NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS otp_requests (" +
                        "id TEXT NOT NULL PRIMARY KEY, changeType TEXT NOT NULL, payloadJson TEXT NOT NULL, " +
                        "descriptionAr TEXT NOT NULL, otpHash TEXT NOT NULL, sentAtElapsedMs INTEGER, " +
                        "failedAttempts INTEGER NOT NULL, status TEXT NOT NULL)"
                )
                db.execSQL("ALTER TABLE outbox ADD COLUMN eventType TEXT NOT NULL DEFAULT 'ALERT'")
                db.execSQL("ALTER TABLE outbox ADD COLUMN relatedPendingChangeId INTEGER")
                db.execSQL("ALTER TABLE outbox ADD COLUMN relatedOtpRequestId TEXT")
                db.execSQL("ALTER TABLE outbox ADD COLUMN attemptCount INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE outbox ADD COLUMN relatedReportDate TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS daily_stats (" +
                        "dateKey TEXT NOT NULL PRIMARY KEY, pickupsCount INTEGER NOT NULL, " +
                        "selfControlSavesCount INTEGER NOT NULL, tamperAttemptsCount INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS nightly_reports (" +
                        "dateKey TEXT NOT NULL PRIMARY KEY, outboxId INTEGER, sent INTEGER NOT NULL)"
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE outbox ADD COLUMN destination TEXT NOT NULL DEFAULT 'FRIENDS'")
                db.execSQL(
                    "UPDATE outbox SET destination = 'PRIVATE_REPORTS' " +
                        "WHERE eventType = 'NIGHTLY_REPORT' OR relatedReportDate IS NOT NULL"
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "UPDATE outbox SET sent = 1 " +
                        "WHERE sent = 0 AND eventType = 'REPORT_COPY' AND EXISTS (" +
                        "SELECT 1 FROM outbox report WHERE report.sent = 0 " +
                        "AND (report.eventType IN ('NIGHTLY_REPORT', 'MANUAL_REPORT') " +
                        "OR report.relatedReportDate IS NOT NULL) " +
                        "AND report.message = outbox.message)"
                )
                db.execSQL(
                    "UPDATE outbox SET sent = 1 " +
                        "WHERE sent = 0 AND (eventType IN ('NIGHTLY_REPORT', 'MANUAL_REPORT') " +
                        "OR relatedReportDate IS NOT NULL) AND EXISTS (" +
                        "SELECT 1 FROM outbox copy WHERE copy.sent = 1 " +
                        "AND copy.eventType = 'REPORT_COPY' AND copy.message = outbox.message)"
                )
                db.execSQL(
                    "UPDATE outbox SET destination = 'PRIVATE_REPORTS' " +
                        "WHERE eventType IN ('NIGHTLY_REPORT', 'MANUAL_REPORT', 'REPORT_COPY') " +
                        "OR relatedReportDate IS NOT NULL"
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS sync_ops (" +
                        "opId TEXT NOT NULL, entity TEXT NOT NULL, entityId TEXT NOT NULL, " +
                        "opType TEXT NOT NULL, payloadJson TEXT NOT NULL, origin TEXT NOT NULL, " +
                        "deviceId TEXT NOT NULL, revision INTEGER NOT NULL, " +
                        "clientUpdatedAt INTEGER NOT NULL, deletedAt INTEGER, " +
                        "synced INTEGER NOT NULL, attemptCount INTEGER NOT NULL, " +
                        "PRIMARY KEY(opId))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS applied_ops (" +
                        "opId TEXT NOT NULL, appliedAt INTEGER NOT NULL, PRIMARY KEY(opId))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS sync_cursors (" +
                        "deviceId TEXT NOT NULL, lastServerSeq INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, PRIMARY KEY(deviceId))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS local_schedule_app_scope (" +
                        "scheduleBlockId TEXT NOT NULL, packageName TEXT NOT NULL, " +
                        "isAllowed INTEGER NOT NULL, updatedAt INTEGER NOT NULL, " +
                        "PRIMARY KEY(scheduleBlockId, packageName))"
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS usage_sync_outbox (" +
                        "eventId TEXT NOT NULL, localDate TEXT NOT NULL, timezone TEXT NOT NULL, " +
                        "category TEXT NOT NULL, minutes INTEGER NOT NULL, synced INTEGER NOT NULL, " +
                        "PRIMARY KEY(eventId))"
                )
            }
        }
    }
}
