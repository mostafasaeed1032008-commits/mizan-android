package com.mizan.screenguard.sync

import com.mizan.screenguard.data.SyncOpEntity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

data class PulledChange(
    val serverSeq: Long,
    val opId: String,
    val entity: String,
    val entityId: String,
    val opType: String,
    val payloadJson: String,
    val origin: String,
    val deviceId: String,
    val revision: Long
)

data class PullResult(
    val changes: List<PulledChange>,
    val nextCursor: Long
)

/**
 * HTTP client for /api/v1/sync/bootstrap|push|pull|ack.
 * It does not fabricate responses. If no backend base URL or token is configured,
 * SyncWorker skips the network call.
 */
class SyncClient(
    private val baseUrl: String,
    private val accessToken: String,
    private val client: OkHttpClient = OkHttpClient()
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun registerDevice(deviceId: String, label: String): Result<Unit> = runCatching {
        val body = JSONObject()
            .put("deviceId", deviceId)
            .put("label", label.take(80))
            .put("platform", "android")
            .toString()
        val request = requestBuilder("$root/devices")
            .post(body.toRequestBody(jsonMedia))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("devices HTTP ${response.code}")
        }
    }

    /**
     * Pushing is idempotent by opId. A successful response means every op is
     * either newly stored or was already accepted earlier, so the caller can
     * safely mark the whole batch as synced.
     */
    fun push(ops: List<SyncOpEntity>): Result<Unit> = runCatching {
        if (ops.isEmpty()) return@runCatching
        val body = buildPushBody(ops)
        val request = requestBuilder("$root/sync/push")
            .post(body.toRequestBody(jsonMedia))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("sync/push HTTP ${response.code}")
        }
    }

    fun pull(cursor: Long, limit: Int = 100): Result<PullResult> = runCatching {
        val request = requestBuilder("$root/sync/pull?cursor=$cursor&limit=$limit").get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("sync/pull HTTP ${response.code}")
            val json = JSONObject(response.body?.string().orEmpty())
            val changes = JSONArray()
            val raw = json.optJSONArray("changes") ?: changes
            val result = mutableListOf<PulledChange>()
            for (i in 0 until raw.length()) {
                val item = raw.getJSONObject(i)
                result += PulledChange(
                    serverSeq = item.getLong("serverSeq"),
                    opId = item.getString("opId"),
                    entity = item.getString("entity"),
                    entityId = item.getString("entityId"),
                    opType = item.getString("opType"),
                    payloadJson = item.getJSONObject("payload").toString(),
                    origin = item.getString("origin"),
                    deviceId = item.getString("deviceId"),
                    revision = item.getLong("revision")
                )
            }
            PullResult(result, json.optLong("nextCursor", cursor))
        }
    }

    fun ack(deviceId: String, cursor: Long): Result<Unit> = runCatching {
        val body = JSONObject()
            .put("deviceId", deviceId)
            .put("lastServerSeq", cursor)
            .toString()
        val request = requestBuilder("$root/sync/ack")
            .post(body.toRequestBody(jsonMedia))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("sync/ack HTTP ${response.code}")
        }
    }

    private val root: String
        get() = baseUrl.trim().trimEnd('/')

    private fun requestBuilder(url: String): Request.Builder =
        Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
}

/**
 * Serializes the POST /api/v1/sync/push body.
 * The server contract requires `clientUpdatedAt` and `deletedAt` as ISO-8601
 * timestamps, not epoch milliseconds.
 */
internal fun buildPushBody(ops: List<SyncOpEntity>): String {
    val array = JSONArray()
    for (op in ops) {
        array.put(
            JSONObject()
                .put("opId", op.opId)
                .put("entity", op.entity)
                .put("entityId", op.entityId)
                .put("opType", op.opType)
                .put("payload", JSONObject(op.payloadJson))
                .put("origin", op.origin)
                .put("deviceId", op.deviceId)
                .put("revision", op.revision)
                .put("clientUpdatedAt", Instant.ofEpochMilli(op.clientUpdatedAt).toString())
                .put("deletedAt", op.deletedAt?.let { Instant.ofEpochMilli(it).toString() } ?: JSONObject.NULL)
        )
    }
    return JSONObject().put("ops", array).toString()
}
