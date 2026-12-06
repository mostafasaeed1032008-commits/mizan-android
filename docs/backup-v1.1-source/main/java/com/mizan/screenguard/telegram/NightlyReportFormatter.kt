package com.mizan.screenguard.telegram

data class ReportApp(val name: String, val foregroundSeconds: Long)

object NightlyReportFormatter {
    fun format(
        date: String,
        totalSeconds: Long,
        usefulSeconds: Long,
        neutralSeconds: Long,
        distractingSeconds: Long,
        pickups: Int,
        selfControlSaves: Int,
        tamperAttempts: Int,
        topApps: List<ReportApp>,
        pendingChanges: Int
    ): String = buildString {
        appendLine("📊 ملخص ميزان اليوم — $date")
        appendLine("وقت الشاشة: ${formatSeconds(totalSeconds)}")
        appendLine("مفيد: ${formatSeconds(usefulSeconds)}")
        appendLine("محايد: ${formatSeconds(neutralSeconds)}")
        appendLine("مشتّت: ${formatSeconds(distractingSeconds)}")
        appendLine("مرات فتح الهاتف: $pickups")
        appendLine("مرات ضبط النفس: $selfControlSaves")
        appendLine("محاولات العبث: $tamperAttempts")
        appendLine("أكثر التطبيقات استخدامًا:")
        topApps.take(3).forEachIndexed { index, app ->
            appendLine("${index + 1}. ${app.name} — ${formatSeconds(app.foregroundSeconds)}")
        }
        append("طلبات تعديل معلّقة: $pendingChanges")
    }

    fun formatSeconds(seconds: Long): String {
        val safe = seconds.coerceAtLeast(0)
        return "%02d:%02d:%02d".format(safe / 3600, (safe % 3600) / 60, safe % 60)
    }
}
