package com.mizan.screenguard.guard

import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.AppRuleEntity
import com.mizan.screenguard.data.ChangeDirection
import com.mizan.screenguard.data.FocusScheduleEntity
import com.mizan.screenguard.data.OtpChallenge
import com.mizan.screenguard.data.OtpRequestEntity
import com.mizan.screenguard.data.OtpVerification
import com.mizan.screenguard.data.PendingRuleChangeEntity
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

object StrictLockEngine {
    private const val SIX_HOURS_MS = 6 * 60 * 60 * 1000L
    private const val ONE_DAY_MS = 24 * 60 * 60 * 1000L
    private const val OTP_LIFETIME_MS = 15 * 60 * 1000L
    private const val MAX_FAILED_ATTEMPTS = 5

    fun classifyAppRuleChange(old: AppRuleEntity, updated: AppRuleEntity): ChangeDirection {
        if (old == updated) return ChangeDirection.NOOP
        val relaxesCategory = old.category == AppCategory.DISTRACTING &&
            updated.category != AppCategory.DISTRACTING
        val raisesDailyLimit = limitIncreased(old.dailyLimitMinutes, updated.dailyLimitMinutes)
        val raisesSessionLimit = limitIncreased(old.sessionLimitMinutes, updated.sessionLimitMinutes)
        val shortensCooldown = (old.cooldownMinutes ?: 15) > (updated.cooldownMinutes ?: 15)
        if (relaxesCategory || raisesDailyLimit || raisesSessionLimit || shortensCooldown) {
            return ChangeDirection.RELAX
        }
        return ChangeDirection.TIGHTEN
    }

    fun classifyScheduleChange(
        old: FocusScheduleEntity?,
        updated: FocusScheduleEntity?
    ): ChangeDirection {
        if (old == updated) return ChangeDirection.NOOP
        if (updated == null) return ChangeDirection.RELAX
        if (old == null) return if (updated.enabled) ChangeDirection.TIGHTEN else ChangeDirection.NOOP
        if (old.enabled && !updated.enabled) return ChangeDirection.RELAX
        if (!old.enabled && updated.enabled) return ChangeDirection.TIGHTEN
        return ChangeDirection.RELAX
    }

    /** Increasing the shared daily budget is a relaxation; lowering it is always allowed. */
    fun classifyGlobalLimitChange(oldMinutes: Int, newMinutes: Int): ChangeDirection = when {
        newMinutes > oldMinutes -> ChangeDirection.RELAX
        newMinutes < oldMinutes -> ChangeDirection.TIGHTEN
        else -> ChangeDirection.NOOP
    }

    /** Turning off a friend alert is a relaxation and needs the friend's OTP. */
    fun classifyAlertChange(oldEnabled: Boolean, newEnabled: Boolean): ChangeDirection = when {
        oldEnabled && !newEnabled -> ChangeDirection.RELAX
        !oldEnabled && newEnabled -> ChangeDirection.TIGHTEN
        else -> ChangeDirection.NOOP
    }

    fun createOtpChallenge(
        changeType: String,
        payloadJson: String,
        descriptionAr: String,
        reasonAr: String,
        rawOtp: String = generateOtp()
    ): OtpChallenge {
        require(rawOtp.matches(Regex("\\d{6}"))) { "OTP must contain exactly six digits" }
        require(reasonAr.trim().length >= 3) { "سبب طلب التعديل يجب أن يحتوي على 3 أحرف على الأقل" }
        val id = UUID.randomUUID().toString()
        val request = OtpRequestEntity(
            id = id,
            changeType = changeType,
            payloadJson = payloadJson,
            descriptionAr = descriptionAr,
            otpHash = hashOtp(id, rawOtp)
        )
        val message = buildString {
            appendLine("🔐 طلب تعديل في ميزان")
            appendLine("التعديل: $descriptionAr")
            appendLine("السبب: ${reasonAr.trim()}")
            append("كود الموافقة صالح 15 دقيقة من وصول الرسالة: $rawOtp")
        }
        return OtpChallenge(request, rawOtp, message)
    }

    fun verifyOtpAttempt(
        request: OtpRequestEntity,
        candidate: String,
        nowElapsedMs: Long
    ): Pair<OtpRequestEntity, OtpVerification> {
        if (request.status != "ACTIVE") {
            return request to if (request.status == "LOCKED") OtpVerification.LOCKED else OtpVerification.EXPIRED
        }
        val sentAt = request.sentAtElapsedMs ?: return request to OtpVerification.NOT_DELIVERED
        if (nowElapsedMs < sentAt || nowElapsedMs - sentAt >= OTP_LIFETIME_MS) {
            return request.copy(status = "EXPIRED") to OtpVerification.EXPIRED
        }
        if (candidate.length != 6 || !MessageDigest.isEqual(
                hashOtp(request.id, candidate).toByteArray(),
                request.otpHash.toByteArray()
            )
        ) {
            val attempts = request.failedAttempts + 1
            val updated = request.copy(
                failedAttempts = attempts,
                status = if (attempts >= MAX_FAILED_ATTEMPTS) "LOCKED" else "ACTIVE"
            )
            return updated to if (attempts >= MAX_FAILED_ATTEMPTS) {
                OtpVerification.LOCKED
            } else OtpVerification.INVALID
        }
        return request.copy(status = "USED") to OtpVerification.VALID
    }

    fun scheduleCooldownChange(
        changeType: String,
        payloadJson: String,
        descriptionAr: String,
        highSecurity: Boolean,
        nowWallMs: Long,
        nowElapsedMs: Long,
        bootCount: Int,
        zoneId: ZoneId
    ): PendingRuleChangeEntity {
        val nextMidnight = Instant.ofEpochMilli(nowWallMs)
            .atZone(zoneId).toLocalDate().plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        val delayMs = if (highSecurity) ONE_DAY_MS else maxOf(SIX_HOURS_MS, nextMidnight - nowWallMs)
        return PendingRuleChangeEntity(
            changeType = changeType,
            payloadJson = payloadJson,
            descriptionAr = descriptionAr,
            createdAtEpochMs = nowWallMs,
            effectiveAtEpochMs = nowWallMs + delayMs,
            remainingCooldownMs = delayMs,
            lastElapsedRealtimeMs = nowElapsedMs,
            lastBootCount = bootCount
        )
    }

    fun tickPendingChange(
        change: PendingRuleChangeEntity,
        nowElapsedMs: Long,
        bootCount: Int
    ): PendingRuleChangeEntity {
        val elapsedDelta = if (change.lastBootCount == bootCount && nowElapsedMs >= change.lastElapsedRealtimeMs) {
            nowElapsedMs - change.lastElapsedRealtimeMs
        } else 0L
        return change.copy(
            remainingCooldownMs = (change.remainingCooldownMs - elapsedDelta).coerceAtLeast(0L),
            lastElapsedRealtimeMs = nowElapsedMs,
            lastBootCount = bootCount
        )
    }

    fun isReadyToApply(
        change: PendingRuleChangeEntity,
        noticeWasSent: Boolean,
        nowElapsedMs: Long,
        bootCount: Int
    ): Boolean {
        val ticked = tickPendingChange(change, nowElapsedMs, bootCount)
        return ticked.status == "PENDING" && ticked.remainingCooldownMs == 0L && noticeWasSent
    }

    private fun limitIncreased(oldValue: Int?, newValue: Int?): Boolean =
        when {
            oldValue == newValue -> false
            oldValue == null -> false
            newValue == null -> true
            else -> newValue > oldValue
        }

    private fun limitDecreased(oldValue: Int?, newValue: Int?): Boolean =
        when {
            oldValue == newValue -> false
            oldValue == null -> false
            newValue == null -> true
            else -> newValue < oldValue
        }

    private fun generateOtp(): String = "%06d".format(SecureRandom().nextInt(1_000_000))

    private fun hashOtp(id: String, code: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest("$id:$code".toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
