package com.mizan.screenguard.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.mizan.screenguard.R
import com.mizan.screenguard.guard.GuardEngine
import com.mizan.screenguard.ui.MainActivity

object MizanNotifier {
    const val CHANNEL_MONITOR = "mizan_monitor"
    const val CHANNEL_ALERTS = "mizan_alerts"
    const val LIVE_NOTIFICATION_ID = 23

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_MONITOR,
                context.getString(R.string.monitor_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.monitor_channel_description)
                setShowBadge(false)
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ALERTS,
                context.getString(R.string.alerts_channel),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.alerts_channel_description)
                enableVibration(true)
                setShowBadge(true)
            }
        )
    }

    fun liveNotification(
        context: Context,
        distractingSeconds: Long,
        dailyLimitMinutes: Int,
        totalSeconds: Long,
        armed: Boolean
    ): Notification {
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val limitSeconds = dailyLimitMinutes.coerceAtLeast(0) * 60L
        val body = if (armed) {
            "المشتّتات ${GuardEngine.formatClock(distractingSeconds)} من ${GuardEngine.formatMinutes(dailyLimitMinutes)}" +
                " · الشاشة ${GuardEngine.formatClock(totalSeconds)}"
        } else {
            "الحماية غير مفعّلة — أكمل الإعداد لتبدأ المحاسبة"
        }
        return NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_mizan)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(
                limitSeconds.coerceAtLeast(1L).toInt(),
                distractingSeconds.coerceAtMost(limitSeconds).toInt(),
                false
            )
            .build()
    }

    fun alert(context: Context, id: Int, title: String, text: String) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val open = PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_mizan)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setColor(0xFFF59E0B.toInt())
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}
