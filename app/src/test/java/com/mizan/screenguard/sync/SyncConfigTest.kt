package com.mizan.screenguard.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncConfigTest {
    @Test
    fun `runtime base url wins and is trimmed`() {
        assertEquals(
            "https://app.example/api/v1",
            SyncConfig.resolveBaseUrl("  https://app.example/api/v1/  ", "https://build.example/api/v1")
        )
    }

    @Test
    fun `falls back to build value when runtime blank`() {
        assertEquals(
            "https://build.example/api/v1",
            SyncConfig.resolveBaseUrl("   ", "https://build.example/api/v1/")
        )
        assertEquals(
            "https://build.example/api/v1",
            SyncConfig.resolveBaseUrl(null, "https://build.example/api/v1")
        )
    }

    @Test
    fun `empty when neither configured`() {
        assertEquals("", SyncConfig.resolveBaseUrl(null, null))
        assertEquals("", SyncConfig.resolveBaseUrl("", ""))
    }

    @Test
    fun `not ready without url or token`() {
        assertFalse(SyncConfig.isReady("", "token"))
        assertFalse(SyncConfig.isReady("https://app.example/api/v1", null))
        assertFalse(SyncConfig.isReady("https://app.example/api/v1", " "))
        assertTrue(SyncConfig.isReady("https://app.example/api/v1", "token"))
    }
}
