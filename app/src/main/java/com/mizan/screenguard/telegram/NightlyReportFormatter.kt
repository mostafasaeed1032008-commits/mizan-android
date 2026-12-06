package com.mizan.screenguard.telegram

import com.mizan.screenguard.guard.GuardEngine

data class ReportApp(val name: String, val foregroundSeconds: Long)

object NightlyReportFormatter {
    fun format(
        date: String,
        ownerName: String,
        friendName: String,
        totalSeconds: Long,
        usefulSeconds: Long,
        neutralSeconds: Long,
        distractingSeconds: Long,
        dailyLimitMinutes: Int,
        pickups: Int,
        selfControlSaves: Int,
        tamperAttempts: Int,
        topApps: List<ReportApp>,
        topDistractingApps: List<ReportApp>,
        pendingChanges: Int,
        protectionActive: Boolean
    ): String = buildString {
        val limitSeconds = dailyLimitMinutes.coerceAtLeast(0) * 60L
        val overSeconds = (distractingSeconds - limitSeconds).coerceAtLeast(0L)
        val budgetStatus = when {
            limitSeconds == 0L -> "صفر — التطبيقات المشتّتة مقفولة"
            overSeconds > 0L -> "تجاوز بمقدار ${GuardEngine.formatClock(overSeconds)}"
            distractingSeconds * 100L >= limitSeconds * 80L -> "اقترب من الحد"
            else -> "داخل الحد"
        }
        appendLine("📊 تقرير المحاسبة اليومي — $date")
        appendLine("المسؤول: $ownerName")
        appendLine("الصديق: $friendName")
        appendLine("━━━━━━━━━━━━━━")
        appendLine("⏱ وقت الشاشة: ${formatSeconds(totalSeconds)}")
        appendLine("✅ مفيد: ${formatSeconds(usefulSeconds)}")
        appendLine("⚖️ محايد: ${formatSeconds(neutralSeconds)}")
        appendLine("⚠️ مشتّت: ${formatSeconds(distractingSeconds)}")
        appendLine(
            "🎯 الرصيد المشترك: ${GuardEngine.formatClock(distractingSeconds)} " +
                "من ${GuardEngine.formatMinutes(dailyLimitMinutes)} — $budgetStatus"
        )
        appendLine("📱 مرات فتح الهاتف: $pickups")
        appendLine("✋ مرات ضبط النفس: $selfControlSaves")
        appendLine("🛡️ الحماية: ${if (protectionActive) "مفعّلة" else "غير مفعّلة"}")
        appendLine("🛑 محاولات العبث: $tamperAttempts")
        appendLine("📬 طلبات تعديل معلّقة: $pendingChanges")
        if (topApps.isNotEmpty()) {
            appendLine("━━━━━━━━━━━━━━")
            appendLine("أكثر التطبيقات استخدامًا:")
            topApps.take(5).forEachIndexed { index, app ->
                appendLine("${index + 1}. ${app.name} — ${formatSeconds(app.foregroundSeconds)}")
            }
        }
        if (topDistractingApps.isNotEmpty()) {
            appendLine("أكثر التطبيقات استهلاكًا للرصيد:")
            topDistractingApps.take(3).forEachIndexed { index, app ->
                appendLine("${index + 1}. ${app.name} — ${formatSeconds(app.foregroundSeconds)}")
            }
        }
        append("— ميزان: المحاسبة أولًا.")
    }

    fun formatSeconds(seconds: Long): String {
        val safe = seconds.coerceAtLeast(0)
        return "%02d:%02d:%02d".format(safe / 3600, (safe % 3600) / 60, safe % 60)
    }
}
