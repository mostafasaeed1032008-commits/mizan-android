package com.mizan.screenguard.guard

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsGuardMatcherTest {
    @Test
    fun `allows developer options and unrelated app uninstall`() {
        assertNull(SettingsGuardMatcher.detect("com.android.settings", listOf("Developer options", "USB debugging")))
        assertNull(SettingsGuardMatcher.detect("com.android.settings", listOf("خيارات المطور")))
        assertNull(
            SettingsGuardMatcher.detect(
                "com.google.android.packageinstaller",
                listOf("Do you want to uninstall another app?", "Uninstall")
            )
        )
    }

    @Test
    fun `detects changes to Mizan and device time settings`() {
        assertNotNull(
            SettingsGuardMatcher.detect(
                "com.android.settings",
                listOf("معلومات التطبيق", "ميزان", "إيقاف إجباري")
            )
        )
        assertNotNull(
            SettingsGuardMatcher.detect(
                "com.google.android.packageinstaller",
                listOf("Mizan", "Do you want to uninstall this app?")
            )
        )
        assertNotNull(
            SettingsGuardMatcher.detect(
                "com.android.settings",
                listOf("التاريخ والوقت", "تعيين الوقت تلقائياً")
            )
        )
    }
}
