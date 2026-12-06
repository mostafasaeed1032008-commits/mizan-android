package com.mizan.screenguard.guard

import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.AppRuleEntity
import com.mizan.screenguard.data.ChangeDirection
import com.mizan.screenguard.data.FocusScheduleEntity
import com.mizan.screenguard.data.OtpVerification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class StrictLockEngineTest {
    @Test
    fun `classifies relaxing app rules and schedule removal as protected`() {
        val base = AppRuleEntity("social", "شبكات", AppCategory.DISTRACTING, 30, 5, 15, false)
        assertEquals(
            ChangeDirection.TIGHTEN,
            StrictLockEngine.classifyAppRuleChange(base, base.copy(dailyLimitMinutes = 20))
        )
        assertEquals(
            ChangeDirection.RELAX,
            StrictLockEngine.classifyAppRuleChange(base, base.copy(dailyLimitMinutes = 45))
        )
        assertEquals(
            ChangeDirection.RELAX,
            StrictLockEngine.classifyAppRuleChange(base, base.copy(category = AppCategory.NEUTRAL))
        )
        val schedule = FocusScheduleEntity(1, "تركيز", 600, 800, 127, true)
        assertEquals(ChangeDirection.RELAX, StrictLockEngine.classifyScheduleChange(schedule, null))
    }

    @Test
    fun `shortening default cooldown is a protected relaxation`() {
        val rule = AppRuleEntity("social", "شبكات", AppCategory.DISTRACTING, null, null, null, false)
        assertEquals(
            ChangeDirection.RELAX,
            StrictLockEngine.classifyAppRuleChange(rule, rule.copy(cooldownMinutes = 10))
        )
    }

    @Test
    fun `raising the shared daily limit or disabling an alert is a protected relaxation`() {
        assertEquals(ChangeDirection.RELAX, StrictLockEngine.classifyGlobalLimitChange(60, 90))
        assertEquals(ChangeDirection.TIGHTEN, StrictLockEngine.classifyGlobalLimitChange(60, 30))
        assertEquals(ChangeDirection.NOOP, StrictLockEngine.classifyGlobalLimitChange(60, 60))
        assertEquals(ChangeDirection.RELAX, StrictLockEngine.classifyAlertChange(true, false))
        assertEquals(ChangeDirection.TIGHTEN, StrictLockEngine.classifyAlertChange(false, true))
    }

    @Test
    fun `cooldown has six hour floor and requires delivered notice`() {
        val zone = ZoneId.of("Africa/Cairo")
        val now = ZonedDateTime.of(2026, 12, 5, 23, 55, 0, 0, zone).toInstant().toEpochMilli()
        val pending = StrictLockEngine.scheduleCooldownChange(
            "APP_RULE", "{}", "زيادة الحد", false, now, 10_000, 4, zone
        )
        assertTrue(pending.remainingCooldownMs >= 6 * 60 * 60 * 1000L)
        val ticked = StrictLockEngine.tickPendingChange(pending, 10_000 + 7 * 60 * 60 * 1000L, 4)
        assertEquals(0L, ticked.remainingCooldownMs)
        assertFalse(StrictLockEngine.isReadyToApply(ticked, false, 10_000 + 7 * 60 * 60 * 1000L, 4))
        assertTrue(StrictLockEngine.isReadyToApply(ticked, true, 10_000 + 7 * 60 * 60 * 1000L, 4))
    }

    @Test
    fun `high security change waits twenty four hours and reboot does not shorten timer`() {
        val pending = StrictLockEngine.scheduleCooldownChange(
            "DISARM", "{}", "إيقاف الحماية", true, 1000, 500, 7, ZoneId.of("Africa/Cairo")
        )
        assertEquals(24 * 60 * 60 * 1000L, pending.remainingCooldownMs)
        val afterReboot = StrictLockEngine.tickPendingChange(pending, 100, 8)
        assertEquals(pending.remainingCooldownMs, afterReboot.remainingCooldownMs)
    }

    @Test
    fun `otp only works after delivery and locks after five invalid attempts`() {
        val challenge = StrictLockEngine.createOtpChallenge(
            "APP_RULE", "{}", "رفع الحد", "أحتاج وقتًا إضافيًا", rawOtp = "123456"
        )
        val delivered = challenge.request.copy(sentAtElapsedMs = 1000)
        assertEquals(
            OtpVerification.NOT_DELIVERED,
            StrictLockEngine.verifyOtpAttempt(challenge.request, "123456", 2000).second
        )
        var current = delivered
        repeat(4) {
            val result = StrictLockEngine.verifyOtpAttempt(current, "000000", 2000)
            assertEquals(OtpVerification.INVALID, result.second)
            current = result.first
        }
        val locked = StrictLockEngine.verifyOtpAttempt(current, "000000", 2000)
        assertEquals(OtpVerification.LOCKED, locked.second)
        assertEquals(OtpVerification.VALID, StrictLockEngine.verifyOtpAttempt(delivered, "123456", 2000).second)
    }
}
