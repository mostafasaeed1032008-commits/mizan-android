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
        DailyStatsEntity::class, NightlyReportEntity::class
    ],
    version = 4,
    exportSchema = false
)
@TypeConverters(MizanConverters::class)
abstract class MizanDatabase : RoomDatabase() {
    abstract fun dao(): MizanDao

    companion object {
        @Volatile private var instance: MizanDatabase? = null
        fun get(context: Context): MizanDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context, MizanDatabase::class.java, "mizan.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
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
    }
}
