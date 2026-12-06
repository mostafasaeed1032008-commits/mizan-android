package com.mizan.screenguard.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mizan.screenguard.data.Settings
import com.mizan.screenguard.service.ProtectionState
import com.mizan.screenguard.ui.theme.MizanCard
import com.mizan.screenguard.ui.theme.MizanEmerald
import com.mizan.screenguard.ui.theme.MizanGold
import com.mizan.screenguard.ui.theme.MizanMuted
import com.mizan.screenguard.ui.theme.MizanRed
import com.mizan.screenguard.ui.theme.MizanText

@Composable
fun SettingsScreen(
    settings: Settings,
    armed: Boolean,
    protection: ProtectionState,
    globalLimit: Int,
    alertOnLimit: Boolean,
    alertOnTamper: Boolean,
    alertOnProtectionLoss: Boolean,
    reportHour: Int,
    reportMinute: Int,
    ownerName: String,
    friendName: String,
    friendVerified: Boolean,
    reportVerified: Boolean,
    onLimitChange: (Int) -> Unit,
    onAlertOnLimitChange: (Boolean) -> Unit,
    onAlertOnTamperChange: (Boolean) -> Unit,
    onAlertOnProtectionLossChange: (Boolean) -> Unit,
    onReportTime: (Int, Int) -> Unit,
    onOwnerNameChange: (String) -> Unit,
    onFriendNameChange: (String) -> Unit,
    onTestFriend: (String, String) -> Unit,
    onTestReport: (String, String) -> Unit,
    onUsageAccess: () -> Unit,
    onAccessibility: () -> Unit,
    onOverlay: () -> Unit,
    onAdmin: () -> Unit,
    onBattery: () -> Unit,
    onRequestNotifications: () -> Unit,
    onArm: () -> Unit,
    onDisarm: () -> Unit,
    onSendReport: () -> Unit
) {
    val context = LocalContext.current
    var tokenVisible by remember { mutableStateOf(false) }
    var botToken by remember { mutableStateOf(settings.botToken) }
    var chatId by remember { mutableStateOf(settings.chatId) }
    var reportTokenVisible by remember { mutableStateOf(false) }
    var reportBotToken by remember { mutableStateOf(settings.reportBotToken) }
    var reportChatId by remember { mutableStateOf(settings.reportChatId) }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(bottom = 16.dp)
    ) {
        MizanCard(containerColor = MizanCard, borderColor = MizanGold) {
            Column(Modifier.fillMaxWidth()) {
                SectionHeader(title = "حساب المحاسبة", emoji = "🤝")
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = ownerName,
                    onValueChange = onOwnerNameChange,
                    label = { Text("اسمك") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = friendName,
                    onValueChange = onFriendNameChange,
                    label = { Text("اسم صديق المحاسبة") },
                    singleLine = true,
                    enabled = !armed,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (friendVerified) "✅ الصديق متحقق عبر Telegram" else "الصديق غير متحقق",
                    color = if (friendVerified) MizanEmerald else MizanGold,
                    fontSize = 12.sp
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        MizanCard(containerColor = MizanCard) {
            Column(Modifier.fillMaxWidth()) {
                SectionHeader(title = "الرصيد اليومي المشترك", emoji = "⏱️")
                Spacer(Modifier.height(8.dp))
                Text(
                    "كل التطبيقات المشتّتة تخصم من نفس الدقائق. لا يوجد حد لكل تطبيق منفصل.",
                    color = MizanMuted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("الحد اليومي", color = MizanText, fontWeight = FontWeight.SemiBold)
                        Text("دقيقة لكل المشتّتات معًا", color = MizanMuted, fontSize = 12.sp)
                    }
                    Text("$globalLimit د", color = MizanEmerald, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onLimitChange((globalLimit - 5).coerceAtLeast(0)) }) { Text("−5") }
                    OutlinedButton(onClick = { onLimitChange(globalLimit + 5) }) { Text("+5") }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 30, 45, 60, 90, 120).forEach { preset ->
                        CategoryChip("$preset د", globalLimit == preset, MizanEmerald) { onLimitChange(preset) }
                    }
                }
                if (armed) {
                    Spacer(Modifier.height(8.dp))
                    Text("خفض الحد يُطبّق فورًا. رفعه يحتاج كود موافقة من صديقك.", color = MizanGold, fontSize = 11.sp)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        MizanCard(containerColor = MizanCard) {
            Column(Modifier.fillMaxWidth()) {
                SectionHeader(title = "Telegram الصديق", emoji = "📨")
                Spacer(Modifier.height(8.dp))
                Text(
                    "هذه الوجهة تستقبل التنبيهات ورموز OTP وطلبات التعديلات. الصديق يجب أن يبدأ المحادثة مع البوت.",
                    color = MizanMuted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = botToken,
                    onValueChange = { botToken = it },
                    label = { Text("Bot Token") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !armed,
                    visualTransformation = if (tokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { tokenVisible = !tokenVisible }) {
                            Icon(
                                imageVector = if (tokenVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (tokenVisible) "إخفاء الرمز" else "إظهار الرمز"
                            )
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = chatId,
                    onValueChange = { chatId = it },
                    label = { Text("Friend Chat ID") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !armed
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onTestFriend(botToken.trim(), chatId.trim()) },
                    enabled = !armed,
                    colors = ButtonDefaults.buttonColors(containerColor = MizanEmerald),
                    modifier = Modifier.fillMaxWidth()
                ) {                 Text("حفظ واختبار تنبيه الصديق") }
                if (armed) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "بيانات الصديق مقفلة. أي تغيير يحتاج إيقاف الحماية بموافقة OTP.",
                        color = MizanGold,
                        fontSize = 11.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        MizanCard(containerColor = MizanCard) {
            Column(Modifier.fillMaxWidth()) {
                SectionHeader(title = "بوت التقارير الخاص", emoji = "🔒")
                Spacer(Modifier.height(8.dp))
                Text(
                    "التقرير اليومي يُرسل إلى هذه الوجهة فقط، ولا يُرسل إلى بوت صديق المحاسبة.",
                    color = MizanMuted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (reportVerified) "تم التحقق من بوت التقارير الخاص" else "لم يتم التحقق من بوت التقارير الخاص",
                    color = if (reportVerified) MizanEmerald else MizanGold,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = reportBotToken,
                    onValueChange = { reportBotToken = it },
                    label = { Text("Bot Token التقارير") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = if (reportTokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { reportTokenVisible = !reportTokenVisible }) {
                            Icon(
                                imageVector = if (reportTokenVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (reportTokenVisible) "إخفاء الرمز" else "إظهار الرمز"
                            )
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = reportChatId,
                    onValueChange = { reportChatId = it },
                    label = { Text("Chat ID الخاص بك") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onTestReport(reportBotToken.trim(), reportChatId.trim()) },
                    colors = ButtonDefaults.buttonColors(containerColor = MizanEmerald),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("حفظ واختبار بوت التقارير") }
            }
        }

        Spacer(Modifier.height(12.dp))
        MizanCard(containerColor = MizanCard) {
            Column(Modifier.fillMaxWidth()) {
                SectionHeader(title = "التنبيهات والتقارير", emoji = "🔔")
                Spacer(Modifier.height(8.dp))
                ToggleRow("تنبيه 80% ونفاد الرصيد", "يرسل للصديق عند اقتراب الحد وعند القفل.", alertOnLimit, onAlertOnLimitChange)
                ToggleRow("تنبيهات العبث", "محاولات فتح إعدادات الحماية أو إزالة التطبيق.", alertOnTamper, onAlertOnTamperChange)
                ToggleRow("تنبيه انقطاع الحماية", "فقدان صلاحية أو توقف خدمة المراقبة.", alertOnProtectionLoss, onAlertOnProtectionLossChange)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("وقت التقرير", color = MizanText, fontWeight = FontWeight.SemiBold)
                        Text("%02d:%02d".format(reportHour, reportMinute), color = MizanMuted, fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = {
                        TimePickerDialog(
                            context,
                            { _, hour, minute -> onReportTime(hour, minute) },
                            reportHour,
                            reportMinute,
                            true
                        ).show()
                    }) { Text("تغيير") }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onSendReport,
                    colors = ButtonDefaults.buttonColors(containerColor = MizanEmerald),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("أرسل تقرير اليوم الآن") }
            }
        }

        Spacer(Modifier.height(12.dp))
        MizanCard(containerColor = MizanCard) {
            Column(Modifier.fillMaxWidth()) {
                SectionHeader(title = "الحماية والصلاحيات", emoji = "🛡️")
                Spacer(Modifier.height(8.dp))
                PermissionRow("بيانات الاستخدام", "عدّ وقت التطبيقات والرصيد.", protection.usageAccess, onClick = onUsageAccess)
                PermissionRow("خدمة إمكانية الوصول", "شاشة القفل وحماية الإعدادات.", protection.accessibility, onClick = onAccessibility)
                PermissionRow("الظهور فوق التطبيقات", "شاشة القفل فوق التطبيق.", protection.overlay, onClick = onOverlay)
                PermissionRow("مسؤول الجهاز", "تقليل فرص الإزالة غير المقصودة.", protection.deviceAdmin, onClick = onAdmin)
                PermissionRow("الإشعارات", "تنبيهاتك وصديقك والخدمة.", protection.notifications, onClick = onRequestNotifications)
                PermissionRow(
                    "تحسين البطارية",
                    "Samsung: اسمح لميزان بالعمل في الخلفية.",
                    !protection.batteryOptimized,
                    actionLabel = "عطّل التحسين",
                    onClick = onBattery
                )
                Spacer(Modifier.height(10.dp))
                if (armed) {
                    OutlinedButton(
                        onClick = onDisarm,
                        modifier = Modifier.fillMaxWidth(),
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = MizanRed)
                    ) { Text("إيقاف الحماية (يحتاج OTP للصديق)") }
                    Spacer(Modifier.height(6.dp))
                    Text("لا يوجد زر إيقاف في الرئيسية. أي تخفيف يمر عبر صديقك.", color = MizanMuted, fontSize = 11.sp)
                } else {
                    Button(
                        onClick = onArm,
                        colors = ButtonDefaults.buttonColors(containerColor = MizanEmerald),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("تفعيل الحماية") }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("ميزان 1.2 · بيانات التطبيق محفوظة على الجهاز", color = MizanMuted, fontSize = 11.sp)
    }
}

@Composable
private fun ToggleRow(label: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = MizanText, fontSize = 14.sp)
            Text(description, color = MizanMuted, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
