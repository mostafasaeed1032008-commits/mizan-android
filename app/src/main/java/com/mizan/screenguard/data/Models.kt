package com.mizan.screenguard.data

import android.content.pm.ApplicationInfo

enum class AppCategory { USEFUL, NEUTRAL, DISTRACTING }

object StarterAppClassifier {
    private val distractingPackages = setOf(
        // Social, short video, and feeds
        "com.facebook.katana", "com.facebook.lite",
        "com.instagram.android", "com.instagram.lite",
        "com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
        "com.google.android.youtube",
        "com.twitter.android",
        "com.reddit.frontpage",
        "com.snapchat.android",
        "com.threads",
        "tv.twitch.android.app",
        "com.pinterest",
        "com.linkedin.android",
        "com.tumblr",
        "com.discord",
        // Mobile games
        "com.roblox.client",
        "com.mojang.minecraftpe",
        "com.supercell.clashofclans",
        "com.supercell.clashroyale",
        "com.innersloth.spacemafia"
    )

    fun category(packageName: String, androidCategory: Int? = null, protected: Boolean = false): AppCategory {
        if (protected || packageName == "com.mizan.screenguard") return AppCategory.NEUTRAL
        if (packageName in distractingPackages) return AppCategory.DISTRACTING
        return when (androidCategory) {
            ApplicationInfo.CATEGORY_GAME,
            ApplicationInfo.CATEGORY_VIDEO,
            ApplicationInfo.CATEGORY_SOCIAL,
            ApplicationInfo.CATEGORY_NEWS -> AppCategory.DISTRACTING
            else -> AppCategory.NEUTRAL
        }
    }
}

data class RuleSnapshot(
    val packageName: String,
    val appName: String,
    val category: AppCategory,
    val systemProtected: Boolean = false
)

data class FocusWindow(
    val label: String,
    val startMinute: Int,
    val endMinute: Int,
    val daysMask: Int,
    val enabled: Boolean = true
)

data class DailyTotal(val dateKey: String, val totalSeconds: Long)

enum class ChangeDirection { TIGHTEN, RELAX, NOOP }
enum class OtpStatus { ACTIVE, USED, LOCKED, EXPIRED, NOT_DELIVERED }

data class OtpChallenge(
    val request: OtpRequestEntity,
    val rawCode: String,
    val telegramMessage: String
)

enum class OtpVerification { VALID, INVALID, EXPIRED, LOCKED, NOT_DELIVERED }
