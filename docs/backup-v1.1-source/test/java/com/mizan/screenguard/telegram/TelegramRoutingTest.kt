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

    @Test(expected = IllegalArgumentException::class)
    fun `unknown persisted destination fails closed instead of routing to friend`() {
        TelegramRouting.destination("UNKNOWN")
    }
}
