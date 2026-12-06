package com.mizan.screenguard.telegram

import org.junit.Assert.assertTrue
import org.junit.Test

class NightlyReportFormatterTest {
    @Test
    fun `report contains accountability copy budget status and top applications`() {
        val report = NightlyReportFormatter.format(
            date = "2026-12-05",
            ownerName = "أحمد",
            friendName = "محمد",
            totalSeconds = 7325,
            usefulSeconds = 1800,
            neutralSeconds = 1200,
            distractingSeconds = 4325,
            dailyLimitMinutes = 60,
            pickups = 29,
            selfControlSaves = 4,
            tamperAttempts = 1,
            topApps = listOf(ReportApp("YouTube", 2400), ReportApp("Facebook", 1925)),
            topDistractingApps = listOf(ReportApp("TikTok", 2500)),
            pendingChanges = 1,
            protectionActive = true
        )
        assertTrue(report.contains("تقرير المحاسبة اليومي"))
        assertTrue(report.contains("المسؤول: أحمد"))
        assertTrue(report.contains("الصديق: محمد"))
        assertTrue(report.contains("02:02:05"))
        assertTrue(report.contains("29"))
        assertTrue(report.contains("مرات ضبط النفس: 4"))
        assertTrue(report.contains("YouTube"))
        assertTrue(report.contains("TikTok"))
        assertTrue(report.contains("تجاوز بمقدار"))
        assertTrue(report.contains("طلبات تعديل معلّقة: 1"))
    }
}
