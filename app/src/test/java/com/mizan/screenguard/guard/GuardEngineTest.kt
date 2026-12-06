package com.mizan.screenguard.guard

import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.FocusWindow
import com.mizan.screenguard.data.RuleSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class GuardEngineTest {
    private val distracting = RuleSnapshot("social", "شبكات", AppCategory.DISTRACTING)
    private val useful = RuleSnapshot("docs", "مستندات", AppCategory.USEFUL)

    @Test
    fun `overnight focus window observes starting weekday after midnight`() {
        val friday = 1 shl 4
        val window = FocusWindow("مذاكرة", 23 * 60, 6 * 60, friday)
        assertTrue(GuardEngine.isWindowActive(window, LocalDateTime.of(2026, 12, 5, 1, 30)))
    }

    @Test
    fun `one shared budget blocks every distracting app and leaves useful apps alone`() {
        val now = LocalDateTime.of(2026, 12, 5, 12, 0)
        assertEquals(
            GuardDecision.Allow,
            GuardEngine.evaluate(distracting, 59 * 60L, 60, now, emptyList())
        )
        assertTrue(
            GuardEngine.evaluate(distracting, 60 * 60L, 60, now, emptyList()) is GuardDecision.Block
        )
        assertEquals(
            GuardDecision.Allow,
            GuardEngine.evaluate(useful, 10_000L, 60, now, emptyList())
        )
    }

    @Test
    fun `zero budget blocks distractions immediately`() {
        assertTrue(
            GuardEngine.evaluate(
                distracting, 0, 0, LocalDateTime.of(2026, 12, 5, 12, 0), emptyList()
            ) is GuardDecision.Block
        )
    }

    @Test
    fun `active focus window blocks distractions even with unused budget`() {
        val now = LocalDateTime.of(2026, 12, 5, 12, 0)
        val window = FocusWindow("عمل عميق", 11 * 60, 13 * 60, 1 shl 5)
        assertTrue(
            GuardEngine.evaluate(distracting, 0, 60, now, listOf(window)) is GuardDecision.Block
        )
        assertEquals(
            GuardDecision.Allow,
            GuardEngine.evaluate(useful, 0, 60, now, listOf(window))
        )
    }
}
