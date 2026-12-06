package com.mizan.screenguard.sync

import com.mizan.screenguard.data.SyncOpEntity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * Guards the wire format of POST /api/v1/sync/push. The web route rejects
 * epoch milliseconds, so a regression here would break sync silently.
 */
class SyncClientContractTest {
    private fun syncOp(
        clientUpdatedAt: Long = 1_765_000_000_000L,
        deletedAt: Long? = null
    ) = SyncOpEntity(
        opId = "4f0f0d3e-1b2c-4f5a-8b6c-7d8e9f0a1b2c",
        entity = "settings",
        entityId = "owner",
        opType = "upsert",
        payloadJson = """{"theme":"dark","nested":{"enabled":true}}""",
        origin = "android",
        deviceId = "device-1",
        revision = 3,
        clientUpdatedAt = clientUpdatedAt,
        deletedAt = deletedAt
    )

    @Test
    fun `push body uses ISO-8601 timestamps and nested payload objects`() {
        val updatedAt = 1_765_000_000_000L
        val deletedAt = 1_765_000_600_000L
        val item = JSONObject(buildPushBody(listOf(syncOp(updatedAt, deletedAt))))
            .getJSONArray("ops")
            .getJSONObject(0)

        assertEquals(Instant.ofEpochMilli(updatedAt), Instant.parse(item.getString("clientUpdatedAt")))
        assertEquals(Instant.ofEpochMilli(deletedAt), Instant.parse(item.getString("deletedAt")))
        assertTrue(item.get("payload") is JSONObject)
        assertEquals("dark", item.getJSONObject("payload").getString("theme"))
        assertTrue(item.getJSONObject("payload").getJSONObject("nested").getBoolean("enabled"))
    }

    @Test
    fun `push body contains every field required by the web contract`() {
        val item = JSONObject(buildPushBody(listOf(syncOp())))
            .getJSONArray("ops")
            .getJSONObject(0)

        val keys = mutableSetOf<String>()
        val iterator = item.keys()
        while (iterator.hasNext()) keys += iterator.next()

        assertEquals(
            setOf(
                "opId",
                "entity",
                "entityId",
                "opType",
                "payload",
                "origin",
                "deviceId",
                "revision",
                "clientUpdatedAt",
                "deletedAt"
            ),
            keys
        )
    }

    @Test
    fun `push body encodes a missing deletion as JSON null`() {
        val item = JSONObject(buildPushBody(listOf(syncOp())))
            .getJSONArray("ops")
            .getJSONObject(0)

        assertTrue(item.isNull("deletedAt"))
        // A raw epoch value would still parse as a number, so prove it is ISO text.
        assertFalse(item.getString("clientUpdatedAt").toLongOrNull() != null)
        assertTrue(item.getString("clientUpdatedAt").endsWith("Z"))
    }
}
