package com.mizan.screenguard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.AppRuleEntity
import com.mizan.screenguard.data.DailyStatsEntity
import com.mizan.screenguard.data.DailyUsageEntity
import com.mizan.screenguard.data.FocusScheduleEntity
import com.mizan.screenguard.data.FocusWindow
import com.mizan.screenguard.data.PendingRuleChangeEntity
import com.mizan.screenguard.guard.GuardEngine
import com.mizan.screenguard.service.ProtectionChecker
import com.mizan.screenguard.service.ProtectionState
import com.mizan.screenguard.ui.theme.MizanCard
import com.mizan.screenguard.ui.theme.MizanEmerald
import com.mizan.screenguard.ui.theme.MizanGold
import com.mizan.screenguard.ui.theme.MizanMuted
import com.mizan.screenguard.ui.theme.MizanRed
import com.mizan.screenguard.ui.theme.MizanText
import java.time.LocalDateTime

@Composable
fun DashboardScreen(
    armed: Boolean,
    totalSeconds: Long,
    distractingSeconds: Long,
    globalLimit: Int,
    friendName: String,
    friendVerified: Boolean,
    protection: ProtectionState,
    stats: DailyStatsEntity?,
    rules: List<AppRuleEntity>,
    schedules: List<FocusScheduleEntity>,
    usages: List<DailyUsageEntity>,
    pendingChanges: List<PendingRuleChangeEntity>,
    onArm: () -> Unit,
    onOpenSettings: () -> Unit,
    onSendReport: () -> Unit,
    onCancelPending: (PendingRuleChangeEntity) -> Unit
) {
    val usedMinutes = (distractingSeconds / 60).toInt()
    val limitSeconds = globalLimit.coerceAtLeast(0) * 60L
    val remainingSeconds = (limitSeconds - distractingSeconds).coerceAtLeast(0L)
    val limitReached = armed && (globalLimit == 0 || distractingSeconds >= limitSeconds)
    val fraction = if (globalLimit <= 0) 1f else (distractingSeconds.toFloat() / limitSeconds).coerceIn(0f, 1f)
    val focusActive = GuardEngine.activeWindow(schedules.map(::toFocusWindow), LocalDateTime.now())
    val statusColor = when {
        !armed -> MizanGold
        limitReached -> MizanRed
        fraction >= 0.8f -> MizanGold
        else -> MizanEmerald
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 16.dp)
    ) {
        MizanCard(containerColor = MizanCard, borderColor = statusColor.copy(alpha = 0.4f)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("رصيد التطبيقات المشتّتة", color = MizanMuted, fontSize = 13.sp)
                    StatusPill(
                        text = if (armed) "مفعّل" else "غير مفعّل",
                        color = if (armed) MizanEmerald else MizanGold
                    )
                }
                Spacer(Modifier.height(14.dp))
                BudgetRing(
                    usedSeconds = distractingSeconds,
                    limitMinutes = globalLimit,
                    armed = armed,
                    centerTitle = "$usedMinutes",
                    centerSubtitle = "من $globalLimit دقيقة"
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    when {
                        !armed -> "فعّل الحماية لتبدأ العدّ"
                        limitReached -> "الرصيد نفد — التطبيقات المشتّتة مقفولة"
                        focusActive != null -> "وقت تركيز نشط: ${focusActive.label}"
                        else -> "متبقي ${formatLongDuration(remainingSeconds)}"
                    },
                    color = statusColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Spacer(Modifier.height(10.dp))
                if (armed) {
                    Text(
                        "لا يوجد إيقاف مباشر ولا تجاوز سريع. أي رفع للحد يحتاج موافقة صديقك.",
                        color = MizanMuted,
                        fontSize = 11.sp
                    )
                } else {
                    Button(
                        onClick = onArm,
                        colors = ButtonDefaults.buttonColors(containerColor = MizanEmerald),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("فعّل الحماية الآن") }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile("وقت الشاشة", formatLongDuration(totalSeconds), MizanText, Modifier.weight(1f))
            MetricTile("المشتّتات", formatLongDuration(distractingSeconds), MizanGold, Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile("مرات فتح الهاتف", (stats?.pickupsCount ?: 0).toString(), MizanEmerald, Modifier.weight(1f))
            MetricTile("محاولات العبث", (stats?.tamperAttemptsCount ?: 0).toString(), MizanRed, Modifier.weight(1f))
        }

        Spacer(Modifier.height(12.dp))
        MizanCard(containerColor = MizanCard, borderColor = MizanEmerald.copy(alpha = 0.4f)) {
            Column(Modifier.fillMaxWidth()) {
                SectionHeader(title = "الصديق المحاسب", emoji = "🤝")
                Spacer(Modifier.height(8.dp))
                Text(
                    friendName,
                    color = MizanText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (friendVerified) "✅ متحقق عبر Telegram" else "لم يُثبت بعد",
                    color = if (friendVerified) MizanEmerald else MizanGold,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "يستقبل: بدء الحماية، 80%، نفاد الرصيد، العبث، انقطاع الحماية، طلبات OTP، والتقرير اليومي.",
                    color = MizanMuted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onSendReport,
                        colors = ButtonDefaults.buttonColors(containerColor = MizanEmerald),
                        modifier = Modifier.weight(1f)
                    ) { Text("تقرير الآن") }
                    OutlinedButton(onClick = onOpenSettings, modifier = Modifier.weight(1f)) { Text("الإعدادات") }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        MizanCard(containerColor = MizanCard) {
            Column(Modifier.fillMaxWidth()) {
                SectionHeader(title = "حالة الحماية", emoji = "🛡️")
                Spacer(Modifier.height(8.dp))
                val missing = ProtectionChecker.missingLabels(protection)
                if (protection.allRequired) {
                    Text("كل الصلاحيات المطلوبة مفعّلة.", color = MizanEmerald, fontSize = 13.sp)
                } else {
                    Text("ناقص: ${missing.joinToString("، ")}", color = MizanGold, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onOpenSettings) { Text("أكمل الصلاحيات") }
                }
                if (!protection.notifications) {
                    Spacer(Modifier.height(6.dp))
                    Text("الإشعارات غير مفعّلة.", color = MizanGold, fontSize = 12.sp)
                }
                if (protection.batteryOptimized) {
                    Spacer(Modifier.height(6.dp))
                    Text("البطارية تحسّن التطبيق؛ قد تتوقف الحماية. عطّل التحسين لميزان.", color = MizanGold, fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        MizanCard(containerColor = MizanCard) {
            Column(Modifier.fillMaxWidth()) {
                SectionHeader(title = "أكثر التطبيقات استخدامًا اليوم", emoji = "📱")
                Spacer(Modifier.height(8.dp))
                val usageMap = usages.associateBy { it.packageName }
                val top = rules
                    .mapNotNull { rule -> usageMap[rule.packageName]?.let { rule to it.foregroundSeconds } }
                    .sortedByDescending { it.second }
                    .take(5)
                if (top.isEmpty()) {
                    EmptyState("ابدأ الاستخدام بعد التفعيل لعرض الترتيب.", "📊")
                } else {
                    top.forEach { (rule, seconds) ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(rule.packageName, 34.dp)
                            Spacer(Modifier.size(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(rule.appName, color = MizanText, fontSize = 14.sp)
                                Text(rule.category.label(), color = rule.category.color(), fontSize = 11.sp)
                            }
                            Text(formatLongDuration(seconds), color = MizanMuted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        if (pendingChanges.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            MizanCard(containerColor = MizanCard, borderColor = MizanGold) {
                Column(Modifier.fillMaxWidth()) {
                    SectionHeader(title = "طلبات معلّقة", emoji = "⏳")
                    Spacer(Modifier.height(8.dp))
                    pendingChanges.forEach { change ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(change.descriptionAr, color = MizanText, fontSize = 13.sp)
                                Text("لا يُطبّق حتى تصل موافقة/إشعار الصديق.", color = MizanMuted, fontSize = 11.sp)
                            }
                            TextButton(onClick = { onCancelPending(change) }) { Text("إلغاء", color = MizanGold) }
                        }
                    }
                }
            }
        }
    }
}

private fun toFocusWindow(schedule: FocusScheduleEntity) = FocusWindow(
    schedule.label,
    schedule.startMinuteOfDay,
    schedule.endMinuteOfDay,
    schedule.daysOfWeekMask,
    schedule.enabled
)
