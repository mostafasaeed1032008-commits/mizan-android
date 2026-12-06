package com.mizan.screenguard.telegram

import android.content.Context
import com.mizan.screenguard.MizanApplication
import com.mizan.screenguard.data.OutboxEntity
import com.mizan.screenguard.data.Settings
import com.mizan.screenguard.guard.GuardEngine
import com.mizan.screenguard.worker.OutboxWorker
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

object AccountabilityMessages {
    private val timeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun owner(settings: Settings): String =
        settings.ownerName.ifBlank { "صاحب الجهاز" }

    fun friend(settings: Settings): String =
        settings.friendName.ifBlank { "صديق المحاسبة" }

    fun armNotice(settings: Settings): String = buildString {
        appendLine("🛡️ بدأ عقد المحاسبة في ميزان")
        appendLine("المسؤول: ${owner(settings)}")
        appendLine("الصديق: ${friend(settings)}")
        appendLine("الحد اليومي لكل التطبيقات المشتّتة معًا: ${GuardEngine.formatMinutes(settings.dailyDistractingLimitMinutes)}")
        appendLine("ستصلك: تنبيه 80%، تنبيه نفاد الرصيد، محاولات العبث، وانقطاع الحماية، وتقرير كل ليلة.")
        append("ميزان يمنع التطبيقات المشتّتة تلقائيًا عند نفاد الرصيد.")
    }

    fun limitWarning(settings: Settings, usedSeconds: Long): String = buildString {
        val limit = settings.dailyDistractingLimitMinutes
        val remaining = GuardEngine.remainingSeconds(usedSeconds, limit)
        appendLine("⚠️ تنبيه محاسبة — ${owner(settings)}")
        appendLine("استهلك 80% من رصيد التطبيقات المشتّتة اليوم.")
        appendLine("المستخدم: ${GuardEngine.formatClock(usedSeconds)} من ${GuardEngine.formatMinutes(limit)}")
        appendLine("المتبقي: ${GuardEngine.formatClock(remaining)}")
        append("سيتم قفل كل التطبيقات المشتّتة تلقائيًا عند انتهاء الرصيد.")
    }

    fun limitReached(settings: Settings, usedSeconds: Long): String = buildString {
        appendLine("🚫 نفد رصيد المحاسبة — ${owner(settings)}")
        appendLine("استُهلك كامل الحد اليومي: ${GuardEngine.formatClock(usedSeconds)} من ${GuardEngine.formatMinutes(settings.dailyDistractingLimitMinutes)}.")
        appendLine("تم قفل التطبيقات المشتّتة حتى بداية يوم جديد.")
        append("لن يُفتح شيء إلا بموافقتك عبر كود OTP.")
    }

    fun tamper(settings: Settings, reason: String): String = buildString {
        appendLine("🛑 محاولة عبث في ميزان")
        appendLine("المسؤول: ${owner(settings)}")
        appendLine("التفاصيل: $reason")
        appendLine("الوقت: ${LocalDateTime.now().format(timeFormat)}")
        append("تم إرجاعه للرئيسية ومنع الإجراء، وسُجّلت المحاولة في التقرير.")
    }

    fun protectionLost(settings: Settings, missing: List<String>, at: Long = System.currentTimeMillis()): String = buildString {
        appendLine("🚨 انكسرت حماية ميزان")
        appendLine("المسؤول: ${owner(settings)}")
        appendLine("المفقود: ${missing.joinToString("، ")}")
        appendLine("الوقت: ${java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).format(timeFormat)}")
        append("ميزان لم يعد قادرًا على منع التطبيقات المشتّتة. تواصل معه لإعادة التفعيل.")
    }

    fun disarmNotice(settings: Settings): String = buildString {
        appendLine("🔓 تم إيقاف حماية ميزان")
        appendLine("المسؤول: ${owner(settings)}")
        appendLine("تمت العملية بموافقتك عبر كود OTP.")
        append("لن تُفرض الحدود حتى يتم تفعيل الحماية من جديد.")
    }

    fun blockedApp(settings: Settings, appName: String, usedSeconds: Long): String = buildString {
        appendLine("⛔ محاولة فتح تطبيق مشتّت بعد نفاد الرصيد")
        appendLine("المسؤول: ${owner(settings)}")
        appendLine("التطبيق: $appName")
        appendLine("الاستهلاك: ${GuardEngine.formatClock(usedSeconds)} من ${GuardEngine.formatMinutes(settings.dailyDistractingLimitMinutes)}")
        append("تم إظهار شاشة القفل وإرجاعه للرئيسية.")
    }
}

object FriendReporter {
    suspend fun notifyFriend(context: Context, eventType: String, message: String) {
        val dao = (context.applicationContext as MizanApplication).database.dao()
        dao.enqueue(
            OutboxEntity(
                message = message,
                eventType = eventType,
                destination = TelegramDestination.FRIENDS.databaseKey
            )
        )
        OutboxWorker.schedule(context)
    }
}
