package com.mizan.screenguard.telegram

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class TelegramFailureMapperTest {
    @Test
    fun `connection timeout is reported as network reachability without exception details`() {
        val secret = "123456789:do-not-display-this"
        val mapped = TelegramFailureMapper.from(
            SocketTimeoutException("failed to connect with $secret")
        )

        assertEquals(TelegramFailureKind.CONNECTIVITY, mapped.kind)
        val message = requireNotNull(mapped.message)
        assertTrue(message.contains("تحقق من الإنترنت"))
        assertFalse(message.contains(secret))
    }

    @Test
    fun `http and Telegram API rejections are distinct and never include credentials`() {
        val secret = "123456789:do-not-display-this"
        val http = TelegramFailureMapper.httpRejection(401, "Unauthorized", secret)
        val api = TelegramFailureMapper.apiRejection("Bad Request: chat not found", secret)

        assertEquals(TelegramFailureKind.HTTP_REJECTION, http.kind)
        assertTrue(requireNotNull(http.message).contains("HTTP 401"))
        assertEquals(TelegramFailureKind.API_REJECTION, api.kind)
        assertTrue(requireNotNull(api.message).contains("بدأ محادثة مع البوت"))
        listOf(http, api).forEach { assertFalse(requireNotNull(it.message).contains(secret)) }
    }

    @Test
    fun `http 400 provides safe Telegram description and actionable chat id hint`() {
        val secret = "123456789:do-not-display-this"
        val mapped = TelegramFailureMapper.httpRejection(
            400,
            "Bad Request: chat not found; https://api.telegram.org/bot$secret/sendMessage",
            secret
        )
        val message = requireNotNull(mapped.message)

        assertTrue(message.contains("HTTP 400"))
        assertTrue(message.contains("Bad Request: chat not found"))
        assertTrue(message.contains("بدأ محادثة مع البوت"))
        assertTrue(message.contains("Chat ID رقميًا"))
        assertFalse(message.contains(secret))
        assertFalse(message.contains("api.telegram.org"))
    }

    @Test
    fun `generic IO failure text is not forwarded to users`() {
        val secret = "123456789:do-not-display-this"
        val mapped = TelegramFailureMapper.from(IOException("request URL contained $secret"))

        assertEquals(TelegramFailureKind.CONNECTIVITY, mapped.kind)
        val message = requireNotNull(mapped.message)
        assertFalse(message.contains(secret))
        assertFalse(message.contains("request URL"))
    }
}
