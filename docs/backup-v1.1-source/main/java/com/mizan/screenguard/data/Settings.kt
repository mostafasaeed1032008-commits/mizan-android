package com.mizan.screenguard.data

import android.content.Context

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("mizan_settings", Context.MODE_PRIVATE)
    var armed: Boolean
        get() = prefs.getBoolean("armed", false)
        set(value) { prefs.edit().putBoolean("armed", value).apply() }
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
    var overlayEnabled: Boolean
        get() = prefs.getBoolean("overlay_enabled", false)
        set(value) { prefs.edit().putBoolean("overlay_enabled", value).apply() }
    var nightlyReportHour: Int
        get() = prefs.getInt("nightly_report_hour", 23)
        set(value) { prefs.edit().putInt("nightly_report_hour", value.coerceIn(0, 23)).apply() }
    var nightlyReportMinute: Int
        get() = prefs.getInt("nightly_report_minute", 30)
        set(value) { prefs.edit().putInt("nightly_report_minute", value.coerceIn(0, 59)).apply() }
}
