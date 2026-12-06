package com.mizan.screenguard.data

import android.content.Context

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("mizan_settings", Context.MODE_PRIVATE)

    var armed: Boolean
        get() = prefs.getBoolean("armed", false)
        set(value) { prefs.edit().putBoolean("armed", value).apply() }

    var onboardingDone: Boolean
        get() = prefs.getBoolean("onboarding_done", false)
        set(value) { prefs.edit().putBoolean("onboarding_done", value).apply() }

    var ownerName: String
        get() = prefs.getString("owner_name", "").orEmpty()
        set(value) { prefs.edit().putString("owner_name", value.trim()).apply() }

    var friendName: String
        get() = prefs.getString("friend_name", "").orEmpty()
        set(value) { prefs.edit().putString("friend_name", value.trim()).apply() }

    var botToken: String
        get() = prefs.getString("bot_token", "").orEmpty()
        set(value) { prefs.edit().putString("bot_token", value).apply() }

    var chatId: String
        get() = prefs.getString("chat_id", "").orEmpty()
        set(value) { prefs.edit().putString("chat_id", value).apply() }

    var telegramVerified: Boolean
        get() = prefs.getBoolean("telegram_verified", false)
        set(value) { prefs.edit().putBoolean("telegram_verified", value).apply() }

    var reportBotToken: String
        get() = prefs.getString("report_bot_token", "").orEmpty()
        set(value) { prefs.edit().putString("report_bot_token", value).apply() }

    var reportChatId: String
        get() = prefs.getString("report_chat_id", "").orEmpty()
        set(value) { prefs.edit().putString("report_chat_id", value).apply() }

    var reportTelegramVerified: Boolean
        get() = prefs.getBoolean("report_telegram_verified", false)
        set(value) { prefs.edit().putBoolean("report_telegram_verified", value).apply() }

    var dailyDistractingLimitMinutes: Int
        get() = prefs.getInt("daily_distracting_limit", 60).coerceIn(0, 720)
        set(value) { prefs.edit().putInt("daily_distracting_limit", value.coerceIn(0, 720)).apply() }

    var sendNightlyReportToFriend: Boolean
        get() = prefs.getBoolean("send_nightly_to_friend", true)
        set(value) { prefs.edit().putBoolean("send_nightly_to_friend", value).apply() }

    var alertOnLimit: Boolean
        get() = prefs.getBoolean("alert_on_limit", true)
        set(value) { prefs.edit().putBoolean("alert_on_limit", value).apply() }

    var alertOnTamper: Boolean
        get() = prefs.getBoolean("alert_on_tamper", true)
        set(value) { prefs.edit().putBoolean("alert_on_tamper", value).apply() }

    var alertOnProtectionLoss: Boolean
        get() = prefs.getBoolean("alert_on_protection_loss", true)
        set(value) { prefs.edit().putBoolean("alert_on_protection_loss", value).apply() }

    var overlayEnabled: Boolean
        get() = prefs.getBoolean("overlay_enabled", false)
        set(value) { prefs.edit().putBoolean("overlay_enabled", value).apply() }

    var nightlyReportHour: Int
        get() = prefs.getInt("nightly_report_hour", 23)
        set(value) { prefs.edit().putInt("nightly_report_hour", value.coerceIn(0, 23)).apply() }

    var nightlyReportMinute: Int
        get() = prefs.getInt("nightly_report_minute", 30)
        set(value) { prefs.edit().putInt("nightly_report_minute", value.coerceIn(0, 59)).apply() }

    fun limitAlertLevel(dateKey: String): Int =
        if (prefs.getString("limit_alert_date", "") == dateKey) {
            prefs.getInt("limit_alert_level", 0)
        } else 0

    fun markLimitAlert(dateKey: String, level: Int) {
        val current = limitAlertLevel(dateKey)
        if (level <= current) return
        prefs.edit()
            .putString("limit_alert_date", dateKey)
            .putInt("limit_alert_level", level)
            .apply()
    }

    fun protectionAlertAllowed(nowWallMs: Long, minimumIntervalMs: Long = 6 * 60 * 60 * 1000L): Boolean =
        nowWallMs - prefs.getLong("last_protection_alert_at", 0L) >= minimumIntervalMs

    fun markProtectionAlert(nowWallMs: Long) {
        prefs.edit().putLong("last_protection_alert_at", nowWallMs).apply()
    }

    fun lastProtectionAlertAt(): Long = prefs.getLong("last_protection_alert_at", 0L)
}
