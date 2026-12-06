package com.mizan.screenguard.telegram

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

internal enum class TelegramFailureKind {
    INPUT,
    CONNECTIVITY,
    HTTP_REJECTION,
    API_REJECTION,
    RESPONSE
}

internal class TelegramSendException(
    val kind: TelegramFailureKind,
    message: String
) : Exception(message)

internal object TelegramBotIdentity {
    fun usernameFromGetMe(
        ok: Boolean,
        username: String?,
        description: String?,
        botToken: String
    ): String {
        if (!ok) {
            throw TelegramFailureMapper.apiRejection(description, botToken)
        }
        if (username.isNullOrBlank()) {
            throw TelegramSendException(
                TelegramFailureKind.RESPONSE,
                "تعذر معرفة اسم البوت من Telegram. راجع رمز البوت."
            )
        }
        return "@$username"
    }
}

enum class TelegramDestination(val databaseKey: String) {
    FRIENDS("FRIENDS"),
    PRIVATE_REPORTS("PRIVATE_REPORTS")
}

data class TelegramCredentials(val botToken: String, val chatId: String) {
    val isConfigured: Boolean get() = botToken.isNotBlank() && chatId.isNotBlank()
    override fun toString(): String = "TelegramCredentials(configured=$isConfigured)"
}

object TelegramRouting {
    fun destination(databaseKey: String): TelegramDestination =
        TelegramDestination.entries.firstOrNull { it.databaseKey == databaseKey }
            ?: throw IllegalArgumentException("Unknown Telegram destination")

    fun destinationForMessage(
        databaseKey: String,
        eventType: String,
        relatedReportDate: String?
    ): TelegramDestination =
        if (eventType in REPORT_EVENT_TYPES || relatedReportDate != null) {
            TelegramDestination.PRIVATE_REPORTS
        } else {
            destination(databaseKey)
        }

    fun nightlyReportDestination(
        isVerified: Boolean,
        reportToken: String,
        reportChatId: String
    ): TelegramDestination? =
        if (isVerified && reportToken.isNotBlank() && reportChatId.isNotBlank()) {
            TelegramDestination.PRIVATE_REPORTS
        } else {
            null
        }

    fun credentials(
        destination: TelegramDestination,
        friendToken: String,
        friendChatId: String,
        reportToken: String,
        reportChatId: String
    ): TelegramCredentials = when (destination) {
        TelegramDestination.FRIENDS -> TelegramCredentials(friendToken, friendChatId)
        TelegramDestination.PRIVATE_REPORTS -> TelegramCredentials(reportToken, reportChatId)
    }

    private val REPORT_EVENT_TYPES = setOf("NIGHTLY_REPORT", "MANUAL_REPORT", "REPORT_COPY")
}

internal object TelegramFailureMapper {
    fun from(error: Exception): TelegramSendException = when (error) {
        is TelegramSendException -> error
        is IllegalArgumentException -> TelegramSendException(
            TelegramFailureKind.INPUT,
            "أدخل بيانات Telegram أولاً."
        )
        is IOException -> TelegramSendException(
            TelegramFailureKind.CONNECTIVITY,
            "تعذر الاتصال بخوادم Telegram. تحقق من الإنترنت أو إعدادات الشبكة وحاول مجددًا."
        )
        else -> TelegramSendException(
            TelegramFailureKind.RESPONSE,
            "تعذر إكمال طلب Telegram. حاول مجددًا."
        )
    }

    fun httpRejection(statusCode: Int, description: String?, botToken: String) =
        rejection(TelegramFailureKind.HTTP_REJECTION, "رفض خادم Telegram الطلب (HTTP $statusCode)", description, botToken)

    fun apiRejection(description: String?, botToken: String) =
        rejection(TelegramFailureKind.API_REJECTION, "رفضت Telegram API الطلب", description, botToken)

    private fun rejection(
        kind: TelegramFailureKind,
        title: String,
        description: String?,
        botToken: String
    ): TelegramSendException {
        val safeDescription = sanitizeDescription(description, botToken)
        val isChatIssue = description.orEmpty().lowercase(Locale.ROOT).let {
            "chat" in it || "chat_id" in it
        }
        val message = buildString {
            append(title)
            safeDescription?.let { append(": ").append(it) }
            if (isChatIssue) {
                append("\nتأكد أن المستلم بدأ محادثة مع البوت؛ وللمحادثة الشخصية استخدم Chat ID رقميًا.")
            }
        }
        return TelegramSendException(kind, message)
    }

    private fun sanitizeDescription(description: String?, botToken: String): String? {
        if (description.isNullOrBlank()) return null
        val safe = description
            .replace(botToken, "[بيانات مخفية]")
            .replace(Regex("(?i)https?://[^\\s]+"), "[رابط مخفي]")
            .replace(Regex("(?i)\\bbot\\d+:[A-Za-z0-9_-]+\\b"), "[بيانات مخفية]")
            .replace(Regex("[\\u0000-\\u001F\\u007F]"), " ")
            .trim()
            .take(240)
        return safe.takeIf { it.isNotBlank() }
    }
}

class TelegramClient {
    private val client = OkHttpClient.Builder()
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    fun send(botToken: String, chatId: String, text: String): Result<Unit> {
        return try {
            require(botToken.isNotBlank() && chatId.isNotBlank())
            val json = JSONObject().put("chat_id", chatId).put("text", text).toString()
            val request = Request.Builder()
                .url("https://api.telegram.org/bot$botToken/sendMessage")
                .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(body) }.getOrNull()
                val description = json?.optString("description")?.takeIf { it.isNotBlank() }
                if (!response.isSuccessful) {
                    throw TelegramFailureMapper.httpRejection(response.code, description, botToken)
                }
                if (json?.optBoolean("ok") != true) {
                    throw TelegramFailureMapper.apiRejection(description, botToken)
                }
            }
            Result.success(Unit)
        } catch (error: Exception) {
            Result.failure(TelegramFailureMapper.from(error))
        }
    }

    fun testDestination(botToken: String, chatId: String, text: String): Result<String> {
        return try {
            require(botToken.isNotBlank() && chatId.isNotBlank())
            val username = getBotUsername(botToken)
            send(botToken, chatId, text).getOrThrow()
            Result.success(username)
        } catch (error: Exception) {
            Result.failure(TelegramFailureMapper.from(error))
        }
    }

    private fun getBotUsername(botToken: String): String {
        val request = Request.Builder()
            .url("https://api.telegram.org/bot$botToken/getMe")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(body) }.getOrNull()
            val description = json?.optString("description")?.takeIf { it.isNotBlank() }
            if (!response.isSuccessful) {
                throw TelegramFailureMapper.httpRejection(response.code, description, botToken)
            }
            return TelegramBotIdentity.usernameFromGetMe(
                ok = json?.optBoolean("ok") == true,
                username = json?.optJSONObject("result")?.optString("username"),
                description = description,
                botToken = botToken
            )
        }
    }
}
