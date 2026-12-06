package com.mizan.screenguard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mizan.screenguard.data.Settings
import com.mizan.screenguard.service.ProtectionState
import com.mizan.screenguard.ui.theme.MizanCanvas
import com.mizan.screenguard.ui.theme.MizanEmerald
import com.mizan.screenguard.ui.theme.MizanGold
import com.mizan.screenguard.ui.theme.MizanMuted
import com.mizan.screenguard.ui.theme.MizanText

@Composable
fun OnboardingScreen(
    settings: Settings,
    protection: ProtectionState,
    friendVerified: Boolean,
    onUsageAccess: () -> Unit,
    onAccessibility: () -> Unit,
    onOverlay: () -> Unit,
    onAdmin: () -> Unit,
    onBattery: () -> Unit,
    onRequestNotifications: () -> Unit,
    onTestFriend: (botToken: String, chatId: String, friendName: String) -> Unit,
    onComplete: (armNow: Boolean) -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    var ownerName by remember { mutableStateOf(settings.ownerName) }
    var friendName by remember { mutableStateOf(settings.friendName) }
    var botToken by remember { mutableStateOf(settings.botToken) }
    var chatId by remember { mutableStateOf(settings.chatId) }
    var tokenVisible by remember { mutableStateOf(false) }
    var limit by remember { mutableIntStateOf(settings.dailyDistractingLimitMinutes) }

    val totalSteps = 4
    val canContinue = when (step) {
        0 -> ownerName.trim().length >= 2 && friendName.trim().length >= 2
        1 -> friendVerified
        else -> true
    }
    val canArm = protection.allRequired && friendVerified

    fun persistNames() {
        settings.ownerName = ownerName.trim()
        settings.friendName = friendName.trim()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MizanCanvas)
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Text("ميزان", color = MizanEmerald, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("المحاسبة أولاً", color = MizanMuted, fontSize = 14.sp)
        Spacer(Modifier.height(10.dp))
        StepDots(current = step, total = totalSteps)
        Spacer(Modifier.height(18.dp))

        when (step) {
            0 -> Column(Modifier.fillMaxWidth()) {
                SectionHeader(
                    title = "هذا ليس تطبيق حظر فقط",
                    subtitle = "ميزان يربطك بصديق واحد يحاسبك، يستلم التنبيهات، ويوافق على أي تخفيف.",
                    emoji = "🛡️"
                )
                Spacer(Modifier.height(16.dp))
                Point("رصيد واحد", "كل التطبيقات المشتّتة تشارك نفس الدقائق اليومية.")
                Point("حظر كامل", "عند الحد، تظهر شاشة قفل كاملة ولا تجاوز سريع.")
                Point("صديق محاسب", "الصديق يستقبل التنبيهات والتقرير، ويرسل كود OTP لأي تخفيف.")
                Spacer(Modifier.height(18.dp))
                OutlinedTextField(
                    value = ownerName,
                    onValueChange = { ownerName = it },
                    label = { Text("اسمك") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = friendName,
                    onValueChange = { friendName = it },
                    label = { Text("اسم صديق المحاسبة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            1 -> Column(Modifier.fillMaxWidth()) {
                SectionHeader(
                    title = "اربط صديقك عبر Telegram",
                    subtitle = "الصديق هو الذي يستلم الكود، التنبيهات، والتقرير. يجب نجاح اختبار حقيقي قبل التفعيل.",
                    emoji = "🤝"
                )
                Spacer(Modifier.height(14.dp))
                Point("إنشاء بوت", "من BotFather اصنع بوتًا جديدًا وخذ Bot Token.")
                Point("معرّف الصديق", "اطلب من الصديق بدء المحادثة مع البوت، وأرسل Chat ID رقميًا. يمكن استخدام @userinfobot لمعرفته.")
                Point("اختبار", "اضغط الاختبار؛ إذا وصلت رسالة للصديق يعتبر متحققًا.")
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = botToken,
                    onValueChange = { botToken = it },
                    label = { Text("Bot Token") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (tokenVisible) VisualTransformation.None else PasswordVisualTransformation()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = chatId,
                    onValueChange = { chatId = it },
                    label = { Text("Friend Chat ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { tokenVisible = !tokenVisible }) {
                    Text(if (tokenVisible) "إخفاء الرمز" else "إظهار الرمز")
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        persistNames()
                        onTestFriend(botToken.trim(), chatId.trim(), friendName.trim())
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MizanEmerald),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("اختبار إرسال رسالة للصديق") }
                Spacer(Modifier.height(10.dp))
                Text(
                    if (friendVerified) "✅ تم التحقق من وجهة الصديق" else "لم يتم التحقق بعد",
                    color = if (friendVerified) MizanEmerald else MizanGold,
                    fontSize = 13.sp
                )
            }
            2 -> Column(Modifier.fillMaxWidth()) {
                SectionHeader(
                    title = "رصيد واحد لكل المشتّتات",
                    subtitle = "Instagram + TikTok + Facebook + الألعاب... كلها تخصم من نفس الرصيد اليومي.",
                    emoji = "⏱️"
                )
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("الحد اليومي", color = MizanText, fontWeight = FontWeight.SemiBold)
                        Text("دقائق لكل التطبيقات المشتّتة معًا", color = MizanMuted, fontSize = 12.sp)
                    }
                    Text("$limit د", color = MizanEmerald, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { limit = (limit - 5).coerceAtLeast(0) }) { Text("−5") }
                    OutlinedButton(onClick = { limit = (limit + 5).coerceAtMost(720) }) { Text("+5") }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(30, 45, 60, 90, 120).forEach { preset ->
                        CategoryChip(
                            label = "$preset د",
                            selected = limit == preset,
                            accent = MizanEmerald
                        ) { limit = preset }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "عند انتهاء الرصيد، تُقفل التطبيقات المشتّتة. رفع الحد لاحقًا يحتاج موافقة صديقك.",
                    color = MizanMuted,
                    fontSize = 12.sp
                )
            }
            else -> Column(Modifier.fillMaxWidth()) {
                SectionHeader(
                    title = "فعّل كل الحماية",
                    subtitle = "بدون هذه الصلاحيات لا يمكن للتطبيق عد الوقت وإظهار شاشة القفل.",
                    emoji = "🔐"
                )
                Spacer(Modifier.height(12.dp))
                MizanCard(containerColor = MizanCanvas, borderColor = MizanGold) {
                    Column(Modifier.fillMaxWidth()) {
                        Text("ميزان يحتاج موافقة يدوية لكل صلاحية", color = MizanGold, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Samsung One UI قد تمنع التشغيل في الخلفية. عطّل تحسين البطارية لميزان، واسمح بالإشعارات.",
                            color = MizanMuted,
                            fontSize = 12.sp
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                PermissionRow(
                    label = "بيانات الاستخدام",
                    description = "لحساب وقت كل تطبيق والرصيد المشترك.",
                    enabled = protection.usageAccess,
                    onClick = onUsageAccess
                )
                PermissionRow(
                    label = "خدمة إمكانية الوصول",
                    description = "لإظهار شاشة القفل وحماية إعدادات ميزان.",
                    enabled = protection.accessibility,
                    onClick = onAccessibility
                )
                PermissionRow(
                    label = "الظهور فوق التطبيقات",
                    description = "لعرض شاشة القفل فوق التطبيق المشتّت.",
                    enabled = protection.overlay,
                    onClick = onOverlay
                )
                PermissionRow(
                    label = "مسؤول الجهاز",
                    description = "لتقليل فرص إزالة الحماية بدون قصد.",
                    enabled = protection.deviceAdmin,
                    onClick = onAdmin
                )
                PermissionRow(
                    label = "الإشعارات",
                    description = "لتنبيهك وصديقك وإبقاء الخدمة ظاهرة.",
                    enabled = protection.notifications,
                    onClick = onRequestNotifications
                )
                PermissionRow(
                    label = "تحسين البطارية",
                    description = "Samsung: اسمح لميزان بالعمل في الخلفية.",
                    enabled = !protection.batteryOptimized,
                    actionLabel = "عطّل التحسين",
                    onClick = onBattery
                )
            }
        }

        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (step > 0) {
                OutlinedButton(onClick = { step -= 1 }, modifier = Modifier.weight(1f)) { Text("رجوع") }
            }
            if (step < totalSteps - 1) {
                Button(
                    onClick = {
                        persistNames()
                        if (step == 2) settings.dailyDistractingLimitMinutes = limit
                        step += 1
                    },
                    enabled = canContinue,
                    colors = ButtonDefaults.buttonColors(containerColor = MizanEmerald),
                    modifier = Modifier.weight(1f)
                ) { Text("التالي") }
            } else {
                Button(
                    onClick = {
                        persistNames()
                        settings.dailyDistractingLimitMinutes = limit
                        onComplete(canArm)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = if (canArm) MizanEmerald else MizanGold),
                    modifier = Modifier.weight(1f)
                ) { Text(if (canArm) "فعّل الحماية الآن" else "احفظ وأكمل لاحقًا") }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StepDots(current: Int, total: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(total) { index ->
            Box(
                Modifier
                    .weight(1f)
                    .height(5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (index <= current) MizanEmerald else MizanCanvas)
                    .border(1.dp, MizanMuted.copy(alpha = 0.3f), RoundedCornerShape(50))
            )
        }
    }
}

@Composable
private fun Point(title: String, body: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text("•", color = MizanEmerald, fontWeight = FontWeight.Bold)
        Spacer(Modifier.size(8.dp))
        Column {
            Text(title, color = MizanText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(body, color = MizanMuted, fontSize = 12.sp)
        }
    }
}
