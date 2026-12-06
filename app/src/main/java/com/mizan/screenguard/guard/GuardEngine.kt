package com.mizan.screenguard.guard

import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.FocusWindow
import com.mizan.screenguard.data.RuleSnapshot
import java.time.LocalDateTime

sealed interface GuardDecision {
    data object Allow : GuardDecision
    data class Block(val reason: String) : GuardDecision
}

object GuardEngine {
    fun isWindowActive(window: FocusWindow, now: LocalDateTime): Boolean {
        if (!window.enabled) return false
        val minute = now.hour * 60 + now.minute
        val todayBit = 1 shl (now.dayOfWeek.value - 1)
        if (window.startMinute == window.endMinute) return window.daysMask and todayBit != 0
        if (window.startMinute < window.endMinute) {
            return window.daysMask and todayBit != 0 && minute in window.startMinute until window.endMinute
        }
        if (minute >= window.startMinute) return window.daysMask and todayBit != 0
        if (minute < window.endMinute) {
            val yesterday = now.dayOfWeek.minus(1L)
            return window.daysMask and (1 shl (yesterday.value - 1)) != 0
        }
        return false
    }

    fun activeWindow(windows: List<FocusWindow>, now: LocalDateTime): FocusWindow? =
        windows.firstOrNull { isWindowActive(it, now) }

    /**
     * A single hard gate for every distracting app. There is no per-app budget,
     * no quick pass, and no cooldown: when the shared daily budget is finished
     * the app is blocked until the next day (or a friend-approved change).
     */
    fun evaluate(
        rule: RuleSnapshot,
        distractingUsedSeconds: Long,
        dailyLimitMinutes: Int,
        now: LocalDateTime,
        windows: List<FocusWindow>
    ): GuardDecision {
        if (rule.systemProtected || rule.category != AppCategory.DISTRACTING) {
            return GuardDecision.Allow
        }
        activeWindow(windows, now)?.let { window ->
            return GuardDecision.Block("وقت تركيز نشط الآن: ${window.label}")
        }
        val limitSeconds = dailyLimitMinutes.coerceAtLeast(0) * 60L
        if (limitSeconds == 0L) {
            return GuardDecision.Block("رصيد التطبيقات المشتّتة صفر اليوم. عُد غدًا.")
        }
        if (distractingUsedSeconds >= limitSeconds) {
            return GuardDecision.Block(
                "انتهى رصيد التطبيقات المشتّتة اليوم (${formatMinutes(dailyLimitMinutes)}). عُد غدًا."
            )
        }
        return GuardDecision.Allow
    }

    fun remainingSeconds(distractingUsedSeconds: Long, dailyLimitMinutes: Int): Long =
        (dailyLimitMinutes.coerceAtLeast(0) * 60L - distractingUsedSeconds).coerceAtLeast(0L)

    fun budgetFraction(distractingUsedSeconds: Long, dailyLimitMinutes: Int): Float {
        val limit = dailyLimitMinutes.coerceAtLeast(0) * 60f
        if (limit <= 0f) return 1f
        return (distractingUsedSeconds / limit).coerceIn(0f, 1f)
    }

    fun formatMinutes(minutes: Int): String = when {
        minutes <= 0 -> "0 دقيقة"
        minutes == 1 -> "دقيقة واحدة"
        minutes == 2 -> "دقيقتان"
        minutes < 11 -> "$minutes دقائق"
        else -> "$minutes دقيقة"
    }

    fun formatClock(seconds: Long): String {
        val safe = seconds.coerceAtLeast(0)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        return if (hours > 0) "$hours س $minutes د" else "$minutes د"
    }
}
