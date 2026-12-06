package com.mizan.screenguard.guard

data class TamperMatch(val reason: String, val targetKey: String)

object SettingsGuardMatcher {
    private val settingsPackages = setOf(
        "com.android.settings", "com.android.packageinstaller", "com.google.android.packageinstaller",
        "com.miui.securitycenter", "com.samsung.android.lool", "com.coloros.safecenter"
    )
    private val developerOptions = listOf("developer options", "خيارات المطور")
    private val dateTime = listOf("date & time", "date and time", "التاريخ والوقت", "تعيين الوقت")
    private val sensitive = listOf(
        "uninstall", "force stop", "app info", "clear data", "clear storage",
        "إلغاء التثبيت", "إيقاف إجباري", "معلومات التطبيق", "إمكانية الوصول",
        "accessibility", "usage access", "display over other apps", "مسؤول الجهاز"
    )

    fun detect(packageName: String, visibleTexts: List<String>): TamperMatch? {
        if (packageName !in settingsPackages) return null
        val texts = visibleTexts.joinToString(" ").lowercase()
        if (developerOptions.any { texts.contains(it) }) return null
        if (dateTime.any { texts.contains(it) }) return TamperMatch("تم رصد محاولة تغيير الوقت", "date-time")
        val mentionsMizan = texts.contains("میزان") || texts.contains("ميزان") ||
            texts.contains("mizan") || texts.contains("com.mizan.screenguard")
        if (mentionsMizan && sensitive.any { texts.contains(it) }) {
            return TamperMatch("محاولة تعديل إعدادات ميزان", "mizan-settings")
        }
        return null
    }
}
