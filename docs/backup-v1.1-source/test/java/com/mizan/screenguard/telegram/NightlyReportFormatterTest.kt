package com.mizan.screenguard.telegram

import org.junit.Assert.assertTrue
import org.junit.Test

class NightlyReportFormatterTest {
    @Test
    fun `report contains complete Arabic usage totals and top applications`() {
        val report = NightlyReportFormatter.format(
            date = "2026-12-05",
            totalSeconds = 7325,
            usefulSeconds = 1800,
            neutralSeconds = 1200,
            distractingSeconds = 4325,
            pickups = 29,
            selfControlSaves = 4,
            tamperAttempts = 1,
            topApps = listOf(ReportApp("YouTube", 2400), ReportApp("Facebook", 1925)),
            pendingChanges = 1
        )
        assertTrue(report.contains("02:02:05"))
        assertTrue(report.contains("29"))
        assertTrue(report.contains("مرات ضبط النفس: 4"))
        assertTrue(report.contains("YouTube"))
        assertTrue(report.contains("طلبات تعديل معلّقة: 1"))
    }
}
