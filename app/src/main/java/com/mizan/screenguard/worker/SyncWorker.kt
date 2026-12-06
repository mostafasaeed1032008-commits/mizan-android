package com.mizan.screenguard.worker

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mizan.screenguard.BuildConfig
import com.mizan.screenguard.MizanApplication
import com.mizan.screenguard.data.AppliedOpEntity
import com.mizan.screenguard.data.SyncCursorEntity
import com.mizan.screenguard.sync.SecureTokenStore
import com.mizan.screenguard.sync.SyncClient
import com.mizan.screenguard.sync.SyncConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Offline-first sync. With no configured backend URL or token it is a no-op,
 * never a fake success with invented data.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        // Runtime override (stored in Keystore-backed prefs) wins; compile-time fallback otherwise.
        val store = SecureTokenStore(applicationContext)
        val baseUrl = SyncConfig.resolveBaseUrl(
            store.get(SecureTokenStore.KEY_SYNC_BASE_URL),
            BuildConfig.SYNC_BASE_URL
        )
        val token = store.get(SecureTokenStore.KEY_ACCESS_TOKEN)
        if (!SyncConfig.isReady(baseUrl, token)) {
            return@withContext Result.success()
        }

        val deviceId = store.get(SecureTokenStore.KEY_DEVICE_ID) ?: UUID.randomUUID().toString().also {
            store.put(SecureTokenStore.KEY_DEVICE_ID, it)
        }
        val dao = (applicationContext as MizanApplication).database.dao()
        val client = SyncClient(baseUrl, token!!)

        return@withContext try {
            val deviceLabel = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android device" }
            client.registerDevice(deviceId, deviceLabel).getOrThrow()

            val ops = dao.pendingSyncOps(100)
            if (ops.isNotEmpty()) {
                client.push(ops).getOrThrow()
                ops.forEach { dao.markSyncOpSynced(it.opId) }
            }

            val cursor = dao.syncCursor(deviceId)?.lastServerSeq ?: 0L
            val pulled = client.pull(cursor).getOrThrow()
            var next = cursor
            for (change in pulled.changes) {
                if (dao.appliedOp(change.opId) == null) {
                    val inserted = dao.insertAppliedOp(AppliedOpEntity(change.opId, System.currentTimeMillis()))
                    if (inserted != -1L) {
                        // Entity application is added per entity type in later phases.
                    }
                }
                next = maxOf(next, change.serverSeq)
            }
            next = maxOf(next, pulled.nextCursor)
            dao.saveSyncCursor(SyncCursorEntity(deviceId, next, System.currentTimeMillis()))
            client.ack(deviceId, next).getOrThrow()
            Result.success()
        } catch (_: Exception) {
            dao.pendingSyncOps(100).forEach { dao.incrementSyncAttempt(it.opId) }
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "mizan-sync"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
