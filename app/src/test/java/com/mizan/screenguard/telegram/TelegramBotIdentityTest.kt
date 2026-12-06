package com.mizan.screenguard.telegram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TelegramBotIdentityTest {
    @Test
    fun `getMe response exposes only bot username for destination confirmation`() {
        assertEquals(
            "@mizan_private_reports_bot",
            TelegramBotIdentity.usernameFromGetMe(
                ok = true,
                username = "mizan_private_reports_bot",
                description = null,
                botToken = "secret-token"
            )
        )
    }

    @Test
    fun `getMe API error remains sanitized`() {
        val secret = "123456789:private-secret"
        val error = runCatching {
            TelegramBotIdentity.usernameFromGetMe(
                ok = false,
                username = null,
                description = "Bad token $secret https://api.telegram.org/bot$secret/getMe",
                botToken = secret
            )
        }.exceptionOrNull()

        assertEquals(TelegramFailureKind.API_REJECTION, (error as TelegramSendException).kind)
        assertFalse(requireNotNull(error.message).contains(secret))
        assertFalse(requireNotNull(error.message).contains("api.telegram.org"))
    }
}
