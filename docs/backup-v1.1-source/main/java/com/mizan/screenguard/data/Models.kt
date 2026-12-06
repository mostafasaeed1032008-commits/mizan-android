package com.mizan.screenguard.data

enum class AppCategory { USEFUL, NEUTRAL, DISTRACTING }

object StarterAppClassifier {
    private val distractingPackages = setOf(
        "com.facebook.katana", "com.instagram.android", "com.zhiliaoapp.musically",
        "com.google.android.youtube", "com.twitter.android", "com.reddit.frontpage",
        "com.snapchat.android", "com.threads", "tv.twitch.android.app"
    )

    fun category(packageName: String, androidCategory: Int? = null, protected: Boolean = false): AppCategory {
        if (protected || packageName == "com.mizan.screenguard") return AppCategory.NEUTRAL
        return if (packageName in distractingPackages || (androidCategory != null && androidCategory in setOf(0, 3, 5))) {
            AppCategory.DISTRACTING
        } else AppCategory.NEUTRAL
    }
}

data class RuleSnapshot(
    val packageName: String,
    val appName: String,
    val category: AppCategory,
    val dailyLimitMinutes: Int? = 30,
    val sessionLimitMinutes: Int? = 5,
    val cooldownMinutes: Int? = 15,
    val systemProtected: Boolean = false
)

data class FocusWindow(
    val label: String,
    val startMinute: Int,
    val endMinute: Int,
    val daysMask: Int,
    val enabled: Boolean = true
)

enum class ChangeDirection { TIGHTEN, RELAX, NOOP }
enum class OtpStatus { ACTIVE, USED, LOCKED, EXPIRED, NOT_DELIVERED }

data class OtpChallenge(
    val request: OtpRequestEntity,
    val rawCode: String,
    val telegramMessage: String
)

enum class OtpVerification { VALID, INVALID, EXPIRED, LOCKED, NOT_DELIVERED }
