package com.mizan.screenguard.telegram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TelegramRoutingTest {
    @Test
    fun `friend notices and private reports select independent credentials`() {
        val friend = TelegramRouting.credentials(
            destination = TelegramRouting.destination("FRIENDS"),
            friendToken = "friend-token",
            friendChatId = "friend-chat",
            reportToken = "private-token",
            reportChatId = "private-chat"
        )
        val reports = TelegramRouting.credentials(
            destination = TelegramRouting.destination("PRIVATE_REPORTS"),
            friendToken = "friend-token",
            friendChatId = "friend-chat",
            reportToken = "private-token",
            reportChatId = "private-chat"
        )

        assertEquals("friend-token", friend.botToken)
        assertEquals("friend-chat", friend.chatId)
        assertEquals("private-token", reports.botToken)
        assertEquals("private-chat", reports.chatId)
        assertFalse(TelegramCredentials("", "").isConfigured)
    }

    @Test
    fun `nightly reports require a verified private destination and never fall back to friend`() {
        assertEquals(
            TelegramDestination.PRIVATE_REPORTS,
            TelegramRouting.nightlyReportDestination(
                isVerified = true,
                reportToken = "private-token",
                reportChatId = "private-chat"
            )
        )
        assertEquals(
            null,
            TelegramRouting.nightlyReportDestination(
                isVerified = false,
                reportToken = "private-token",
                reportChatId = "private-chat"
            )
        )
        assertEquals(
            null,
            TelegramRouting.nightlyReportDestination(
                isVerified = true,
                reportToken = "",
                reportChatId = ""
            )
        )
    }

    @Test
    fun `persisted report outbox items are forced to the private destination`() {
        assertEquals(
            TelegramDestination.PRIVATE_REPORTS,
            TelegramRouting.destinationForMessage("FRIENDS", "NIGHTLY_REPORT", "2026-12-06")
        )
        assertEquals(
            TelegramDestination.PRIVATE_REPORTS,
            TelegramRouting.destinationForMessage("FRIENDS", "MANUAL_REPORT", null)
        )
        assertEquals(
            TelegramDestination.FRIENDS,
            TelegramRouting.destinationForMessage("FRIENDS", "ALERT", null)
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `unknown persisted destination fails closed instead of routing to friend`() {
        TelegramRouting.destinationForMessage("UNKNOWN", "ALERT", null)
    }
}
