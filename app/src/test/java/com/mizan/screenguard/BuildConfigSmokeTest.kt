package com.mizan.screenguard

import org.junit.Assert.assertEquals
import org.junit.Test

class BuildConfigSmokeTest {
    @Test
    fun `uses standalone Mizan Android application id`() {
        assertEquals("com.mizan.screenguard", BuildConfig.APPLICATION_ID)
    }
}
