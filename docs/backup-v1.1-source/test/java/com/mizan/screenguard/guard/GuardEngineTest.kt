package com.mizan.screenguard.guard

import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.FocusWindow
import com.mizan.screenguard.data.RuleSnapshot
import com.mizan.screenguard.data.AppSessionStateEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class GuardEngineTest {
    @Test
    fun `overnight focus window observes starting weekday after midnight`() {
        val friday = 1 shl 4
        val window = FocusWindow("مذاكرة", 23 * 60, 6 * 60, friday)
        assertTrue(GuardEngine.isWindowActive(window, LocalDateTime.of(2026, 12, 5, 1, 30)))
    }

    @Test
    fun `daily limit blocks distractions but leaves useful apps available`() {
        val distracting = RuleSnapshot("social", "شبكات", AppCategory.DISTRACTING, dailyLimitMinutes = 30)
        val useful = distracting.copy(category = AppCategory.USEFUL)
        assertEquals(
            GuardDecision.Block("انتهى رصيد شبكات اليوم"),
            GuardEngine.evaluate(distracting, 1800, LocalDateTime.now(), emptyList())
        )
        assertEquals(
            GuardDecision.Allow,
            GuardEngine.evaluate(useful, 10_000, LocalDateTime.now(), emptyList())
        )
    }

    @Test
    fun `distracting app prompts once then quick pass blocks and starts cooldown`() {
        val rule = RuleSnapshot("social", "شبكات", AppCategory.DISTRACTING, 30, 5, 15)
        val now = LocalDateTime.of(2026, 12, 5, 12, 0)
        assertTrue(
            GuardEngine.evaluate(rule, 0, now, emptyList()) is GuardDecision.IntentPrompt
        )
        var session = GuardEngine.startSession("social", 2, true, 1000, 9)
        assertEquals(
            GuardDecision.AllowSession(2),
            GuardEngine.evaluate(rule, 0, now, emptyList(), session, 1000, 9)
        )
        repeat(2) {
            session = GuardEngine.consumeSecond(session, rule, 2000L + it * 1000L, 9).first
        }
        assertEquals(900, session.cooldownRemainingSec)
        val blocked = GuardEngine.evaluate(rule, 2, now, emptyList(), session, 4000, 9)
        assertTrue(blocked is GuardDecision.Block)
    }
}
