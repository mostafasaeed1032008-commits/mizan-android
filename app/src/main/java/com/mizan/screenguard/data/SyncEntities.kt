package com.mizan.screenguard.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** One local write waiting to be pushed. op_id is the idempotency key. */
@Entity(tableName = "sync_ops", primaryKeys = ["opId"])
data class SyncOpEntity(
    val opId: String,
    val entity: String,
    val entityId: String,
    val opType: String,
    val payloadJson: String,
    val origin: String,
    val deviceId: String,
    val revision: Long,
    val clientUpdatedAt: Long,
    val deletedAt: Long? = null,
    val synced: Boolean = false,
    val attemptCount: Int = 0
)

/** Server op ids already applied locally. Prevents replay. */
@Entity(tableName = "applied_ops", primaryKeys = ["opId"])
data class AppliedOpEntity(
    val opId: String,
    val appliedAt: Long
)

/** Per-device position in the server change stream. */
@Entity(tableName = "sync_cursors", primaryKeys = ["deviceId"])
data class SyncCursorEntity(
    val deviceId: String,
    val lastServerSeq: Long,
    val updatedAt: Long
)

/** Android-only package selection. NEVER synced. */
@Entity(tableName = "local_schedule_app_scope", primaryKeys = ["scheduleBlockId", "packageName"])
data class LocalScheduleAppScopeEntity(
    val scheduleBlockId: String,
    val packageName: String,
    val isAllowed: Boolean,
    val updatedAt: Long
)

/** Daily category totals waiting for upload; this table never stores package identifiers. */
@Entity(tableName = "usage_sync_outbox", primaryKeys = ["eventId"])
data class UsageSyncOutboxEntity(
    val eventId: String,
    val localDate: String,
    val timezone: String,
    val category: String,
    val minutes: Int,
    val synced: Boolean = false
)
