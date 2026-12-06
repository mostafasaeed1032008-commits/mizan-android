package com.mizan.screenguard.guard

import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.AppSessionStateEntity
import com.mizan.screenguard.data.FocusWindow
import com.mizan.screenguard.data.RuleSnapshot
import java.time.LocalDateTime

sealed interface GuardDecision {
    data object Allow : GuardDecision
    data class AllowSession(val remainingSeconds: Int?) : GuardDecision
    data class IntentPrompt(val appName: String, val remainingDailySeconds: Int?, val sessionLimitMinutes: Int?) : GuardDecision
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

    fun evaluate(
        rule: RuleSnapshot,
        usedSeconds: Long,
        now: LocalDateTime,
        windows: List<FocusWindow>,
        session: AppSessionStateEntity? = null,
        nowElapsedMs: Long = 0L,
        bootCount: Int = 0
    ): GuardDecision {
        if (rule.systemProtected || rule.category != AppCategory.DISTRACTING) return GuardDecision.Allow
        windows.firstOrNull { isWindowActive(it, now) }?.let {
            return GuardDecision.Block("وقت تركيز نشط: ${it.label}")
        }
        if (rule.dailyLimitMinutes != null && usedSeconds >= rule.dailyLimitMinutes * 60L) {
            return GuardDecision.Block("انتهى رصيد ${rule.appName} اليوم")
        }
        val remainingDaily = rule.dailyLimitMinutes?.let { (it * 60L - usedSeconds).coerceAtLeast(0).toInt() }
        if (session != null) {
            val cooldownRemaining = if (session.lastBootCount == bootCount && nowElapsedMs >= session.lastElapsedRealtimeMs) {
                (session.cooldownRemainingSec -
                    ((nowElapsedMs - session.lastElapsedRealtimeMs) / 1000).toInt()).coerceAtLeast(0)
            } else session.cooldownRemainingSec
            if (cooldownRemaining > 0) {
                return GuardDecision.Block("راحة إجبارية متبقية: ${cooldownRemaining / 60}:${(cooldownRemaining % 60).toString().padStart(2, '0')}")
            }
            val cooldownDuration = (rule.cooldownMinutes ?: 15) * 60L
            val exitDurationSec = if (session.lastBootCount == bootCount && nowElapsedMs >= session.lastElapsedRealtimeMs) {
                (nowElapsedMs - session.lastElapsedRealtimeMs) / 1000
            } else 0L
            if (session.activeSessionAllowanceSec != null &&
                session.activeSessionConsumedSec >= session.activeSessionAllowanceSec
            ) {
                return GuardDecision.IntentPrompt(rule.appName, remainingDaily, rule.sessionLimitMinutes)
            }
            if (session.activeSessionConsumedSec > 0 && exitDurationSec >= cooldownDuration) {
                return GuardDecision.IntentPrompt(rule.appName, remainingDaily, rule.sessionLimitMinutes)
            }
            if (session.activeSessionAllowanceSec != null || session.activeSessionConsumedSec > 0) {
                val remaining = session.activeSessionAllowanceSec?.let {
                    (it - session.activeSessionConsumedSec).coerceAtLeast(0)
                }
                return GuardDecision.AllowSession(remaining)
            }
        }
        return GuardDecision.IntentPrompt(rule.appName, remainingDaily, rule.sessionLimitMinutes)
    }

    fun startSession(
        packageName: String,
        allowanceSeconds: Int?,
        quickPass: Boolean,
        nowElapsedMs: Long,
        bootCount: Int
    ) = AppSessionStateEntity(
        packageName = packageName,
        activeSessionAllowanceSec = allowanceSeconds,
        activeSessionConsumedSec = 0,
        isQuickPass = quickPass,
        lastElapsedRealtimeMs = nowElapsedMs,
        lastBootCount = bootCount
    )

    fun consumeSecond(
        state: AppSessionStateEntity,
        rule: RuleSnapshot,
        nowElapsedMs: Long,
        bootCount: Int
    ): Pair<AppSessionStateEntity, Boolean> {
        val nextConsumed = state.activeSessionConsumedSec + 1
        val hitLimit = state.activeSessionAllowanceSec != null &&
            nextConsumed >= state.activeSessionAllowanceSec
        val updated = state.copy(
            activeSessionConsumedSec = nextConsumed,
            cooldownRemainingSec = if (hitLimit) (rule.cooldownMinutes ?: 15) * 60 else state.cooldownRemainingSec,
            lastElapsedRealtimeMs = nowElapsedMs,
            lastBootCount = bootCount
        )
        return updated to hitLimit
    }
}
