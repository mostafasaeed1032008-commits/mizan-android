package com.mizan.screenguard.ui

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.core.content.ContextCompat
import com.mizan.screenguard.MizanApplication
import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.AppRuleEntity
import com.mizan.screenguard.data.ChangeDirection
import com.mizan.screenguard.data.FocusScheduleEntity
import com.mizan.screenguard.data.Settings
import com.mizan.screenguard.data.StarterAppClassifier
import com.mizan.screenguard.guard.StrictLockEngine
import com.mizan.screenguard.service.MonitorService
import com.mizan.screenguard.telegram.PendingChangeApplier
import com.mizan.screenguard.telegram.TelegramClient
import com.mizan.screenguard.worker.OutboxWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import org.json.JSONObject

private val Canvas = Color(0xFF0B0F17)
private val SurfaceColor = Color(0xFF111827)
private val CardColor = Color(0xFF162032)
private val Emerald = Color(0xFF10B981)
private val Gold = Color(0xFFF59E0B)
private val Muted = Color(0xFF94A3B8)

private data class ProtectedEdit(
    val type: String,
    val payload: String,
    val description: String,
    val highSecurity: Boolean = false
)

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            MaterialTheme {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl
                ) {
                    MizanHome(
                        onUsageAccess = {
                            startActivity(Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS))
                        },
                        onAccessibilityAccess = {
                            startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        onEnableAdmin = {
                            val component = android.content.ComponentName(this, com.mizan.screenguard.service.MizanDeviceAdminReceiver::class.java)
                            startActivity(Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                                putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, component)
                                putExtra(android.app.admin.DevicePolicyManager.EXTRA_ADD_EXPLANATION, "يستخدم ميزان هذه الصلاحية لتقليل فرص إزالة الحماية دون قصد.")
                            })
                        },
                        onOverlayAccess = {
                            startActivity(Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                        },
                        onStartMonitor = { enabled ->
                            val intent = Intent(this, MonitorService::class.java).apply {
                                if (!enabled) action = MonitorService.ACTION_STOP
                            }
                            if (enabled) ContextCompat.startForegroundService(this, intent) else startService(intent)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MizanHome(
    onUsageAccess: () -> Unit,
    onAccessibilityAccess: () -> Unit,
    onEnableAdmin: () -> Unit,
    onOverlayAccess: () -> Unit,
    onStartMonitor: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as MizanApplication
    val dao = app.database.dao()
    val settings = remember { Settings(context) }
    val scope = rememberCoroutineScope()
    var page by remember { mutableIntStateOf(0) }
    var totalSeconds by remember { mutableStateOf(0L) }
    var rules by remember { mutableStateOf(emptyList<AppRuleEntity>()) }
    var schedules by remember { mutableStateOf(emptyList<FocusScheduleEntity>()) }
    var pendingChanges by remember { mutableStateOf(emptyList<com.mizan.screenguard.data.PendingRuleChangeEntity>()) }
    var usages by remember { mutableStateOf(emptyList<com.mizan.screenguard.data.DailyUsageEntity>()) }
    var botToken by remember { mutableStateOf(settings.botToken) }
    var chatId by remember { mutableStateOf(settings.chatId) }
    var reportBotToken by remember { mutableStateOf(settings.reportBotToken) }
    var reportChatId by remember { mutableStateOf(settings.reportChatId) }
    var friendTelegramStatus by remember { mutableStateOf("") }
    var reportTelegramStatus by remember { mutableStateOf("") }
    var friendTelegramVerified by remember { mutableStateOf(settings.telegramVerified) }
    var reportTelegramVerified by remember { mutableStateOf(settings.reportTelegramVerified) }
    var toast by remember { mutableStateOf("") }
    var armed by remember { mutableStateOf(settings.armed) }
    var protectedEdit by remember { mutableStateOf<ProtectedEdit?>(null) }
    var editReason by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }
    var otpRequestId by remember { mutableStateOf<String?>(null) }
    var protectedStatus by remember { mutableStateOf("") }
    var otpRequested by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        scope.launch {
            dao.observeRules().collect { rules = it }
        }
        scope.launch {
            dao.observeSchedules().collect { schedules = it }
        }
        while (true) {
            val date = LocalDate.now().toString()
            totalSeconds = withContext(Dispatchers.IO) { dao.totalSeconds(date) ?: 0L }
            usages = withContext(Dispatchers.IO) {
                dao.observeDailyUsage(date).let { flow ->
                    flow.first()
                }
            }
            pendingChanges = withContext(Dispatchers.IO) { dao.pendingChanges() }
            armed = settings.armed
            otpRequestId?.let { requestId ->
                val request = withContext(Dispatchers.IO) { dao.otpRequest(requestId) }
                if (request?.sentAtElapsedMs != null && protectedStatus.startsWith("تم حفظ الطلب")) {
                    protectedStatus = "تم إرسال الكود. أدخله خلال 15 دقيقة من وصول الرسالة."
                }
            }
            delay(1500)
        }
    }

    fun proposeProtectedChange(edit: ProtectedEdit) {
        protectedEdit = edit
        editReason = ""
        otpCode = ""
        otpRequestId = null
        protectedStatus = ""
        otpRequested = false
    }

    fun saveRuleChange(old: AppRuleEntity, updated: AppRuleEntity) {
        val direction = StrictLockEngine.classifyAppRuleChange(old, updated)
        if (!settings.armed || direction != ChangeDirection.RELAX) {
            scope.launch(Dispatchers.IO) { dao.saveRule(updated) }
            return
        }
        proposeProtectedChange(
            ProtectedEdit("APP_RULE", rulePayload(updated).toString(), "تعديل قاعدة ${old.appName}")
        )
    }

    fun saveScheduleChange(old: FocusScheduleEntity, updated: FocusScheduleEntity) {
        val direction = StrictLockEngine.classifyScheduleChange(old, updated)
        if (!settings.armed || direction != ChangeDirection.RELAX) {
            scope.launch(Dispatchers.IO) { dao.saveSchedule(updated) }
            return
        }
        proposeProtectedChange(
            ProtectedEdit("FOCUS_SCHEDULE", schedulePayload(updated).toString(), "تخفيف وقت التركيز: ${old.label}")
        )
    }

    fun deleteSchedule(schedule: FocusScheduleEntity) {
        if (!settings.armed) {
            scope.launch(Dispatchers.IO) { dao.deleteSchedule(schedule.id) }
            return
        }
        proposeProtectedChange(
            ProtectedEdit(
                "FOCUS_SCHEDULE",
                JSONObject().put("action", "DELETE").put("id", schedule.id).toString(),
                "حذف وقت التركيز: ${schedule.label}"
            )
        )
    }

    fun requestOtp(reason: String) {
        val edit = protectedEdit ?: return
        if (settings.botToken.isBlank() || settings.chatId.isBlank()) {
            protectedStatus = "أدخل بيانات Telegram واختبر الإرسال أولاً."
            return
        }
        scope.launch {
            try {
                val challenge = StrictLockEngine.createOtpChallenge(
                    changeType = edit.type,
                    payloadJson = edit.payload,
                    descriptionAr = edit.description,
                    reasonAr = reason
                )
                withContext(Dispatchers.IO) {
                    dao.enqueueOtpRequest(
                        challenge.request,
                        com.mizan.screenguard.data.OutboxEntity(
                            message = challenge.telegramMessage,
                            eventType = "OTP_REQUEST",
                            relatedOtpRequestId = challenge.request.id
                        )
                    )
                }
                OutboxWorker.schedule(context)
                otpRequestId = challenge.request.id
                otpRequested = true
                protectedStatus = "تم حفظ الطلب. سيبدأ وقت صلاحية الكود بعد وصول الرسالة لصديقك."
            } catch (error: Exception) {
                protectedStatus = error.message ?: "تعذر إنشاء طلب الموافقة."
            }
        }
    }

    fun verifyOtp() {
        val requestId = otpRequestId ?: return
        val edit = protectedEdit ?: return
        scope.launch {
            try {
                val request = withContext(Dispatchers.IO) { dao.otpRequest(requestId) }
                    ?: error("طلب الموافقة غير موجود.")
                val (updated, result) = StrictLockEngine.verifyOtpAttempt(
                    request,
                    otpCode,
                    android.os.SystemClock.elapsedRealtime()
                )
                withContext(Dispatchers.IO) { dao.saveOtpRequest(updated) }
                when (result) {
                    com.mizan.screenguard.data.OtpVerification.VALID -> {
                        withContext(Dispatchers.IO) {
                            PendingChangeApplier.apply(context, edit.type, edit.payload)
                        }
                        if (edit.type == "DISARM") {
                            armed = false
                            settings.armed = false
                            onStartMonitor(false)
                        }
                        protectedEdit = null
                        toast = "تم تطبيق التعديل بموافقة صديقك."
                    }
                    com.mizan.screenguard.data.OtpVerification.NOT_DELIVERED ->
                        protectedStatus = "لم يصل إشعار الكود لصديقك بعد؛ لا يمكن التحقق حتى يُرسل."
                    com.mizan.screenguard.data.OtpVerification.INVALID ->
                        protectedStatus = "الكود غير صحيح. المحاولات المتبقية: ${5 - updated.failedAttempts}."
                    com.mizan.screenguard.data.OtpVerification.LOCKED ->
                        protectedStatus = "تم إيقاف هذا الكود بعد خمس محاولات خاطئة."
                    com.mizan.screenguard.data.OtpVerification.EXPIRED ->
                        protectedStatus = "انتهت صلاحية الكود. أغلق الطلب وابدأ تعديلًا جديدًا."
                }
            } catch (error: Exception) {
                protectedStatus = error.message ?: "تعذر التحقق من الكود."
            }
        }
    }

    fun scheduleProtectedChange() {
        val edit = protectedEdit ?: return
        if (settings.botToken.isBlank() || settings.chatId.isBlank()) {
            protectedStatus = "يلزم ضبط Telegram لإرسال إشعار لصديقك."
            return
        }
        scope.launch {
            try {
                val nowWall = System.currentTimeMillis()
                val pending = StrictLockEngine.scheduleCooldownChange(
                    changeType = edit.type,
                    payloadJson = edit.payload,
                    descriptionAr = edit.description,
                    highSecurity = edit.highSecurity,
                    nowWallMs = nowWall,
                    nowElapsedMs = android.os.SystemClock.elapsedRealtime(),
                    bootCount = bootCount(context),
                    zoneId = ZoneId.systemDefault()
                )
                val changeId = withContext(Dispatchers.IO) {
                    dao.enqueueCooldownChange(
                        pending,
                        com.mizan.screenguard.data.OutboxEntity(
                            message = "⏳ طلب تعديل محمي في ميزان\n" +
                                "التعديل: ${edit.description}\n" +
                                "سيُطبّق بعد انتهاء فترة الانتظار ووصول هذا الإشعار."
                        )
                    )
                }
                PendingChangeApplier.schedule(context, changeId, pending.remainingCooldownMs)
                OutboxWorker.schedule(context)
                protectedEdit = null
                toast = "سُجّل الطلب. لا يُطبّق حتى ينتهي الانتظار ويصل إشعار Telegram لصديقك."
            } catch (error: Exception) {
                protectedStatus = error.message ?: "تعذر حفظ طلب التأجيل."
            }
        }
    }

    Surface(color = Canvas, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ميزان", color = Emerald, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text("كل ثانية لها قيمة", color = Muted, fontSize = 13.sp)
                }
                Text(if (armed) "الحماية مفعّلة" else "وضع الإعداد", color = if (armed) Emerald else Gold, fontSize = 13.sp)
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("الرئيسية", "التطبيقات", "التركيز", "الإعدادات").forEachIndexed { index, label ->
                    TextButton(onClick = { page = index }, colors = ButtonDefaults.textButtonColors(
                        contentColor = if (page == index) Emerald else Muted
                    )) { Text(label, fontWeight = if (page == index) FontWeight.Bold else FontWeight.Normal) }
                }
            }
            if (toast.isNotBlank()) {
                Text(toast, color = Gold, fontSize = 12.sp, modifier = Modifier.padding(vertical = 5.dp))
            }
            when (page) {
                0 -> DashboardPage(
                    totalSeconds, usages, rules, armed, onStartMonitor, settings.overlayEnabled,
                    pendingChanges, onOverlayAccess,
                    onCancelPending = { change ->
                        scope.launch(Dispatchers.IO) { dao.setPendingStatus(change.id, "CANCELLED") }
                        androidx.work.WorkManager.getInstance(context).cancelUniqueWork("pending-rule-${change.id}")
                    }
                )
                1 -> AppsPage(
                    rules = rules,
                    onCategoryChange = { rule, category ->
                        if (rule.isSystemProtected) toast = "هذا التطبيق أساسي ولا يمكن تغييره."
                        else saveRuleChange(rule, rule.copy(category = category))
                    },
                    onDailyLimitChange = { rule, limit ->
                        if (rule.isSystemProtected) toast = "هذا التطبيق أساسي ولا يمكن تغييره."
                        else saveRuleChange(rule, rule.copy(dailyLimitMinutes = limit))
                    },
                    onSessionLimitChange = { rule, limit ->
                        if (rule.isSystemProtected) toast = "هذا التطبيق أساسي ولا يمكن تغييره."
                        else saveRuleChange(rule, rule.copy(sessionLimitMinutes = limit))
                    },
                    onCooldownChange = { rule, minutes ->
                        if (rule.isSystemProtected) toast = "هذا التطبيق أساسي ولا يمكن تغييره."
                        else saveRuleChange(rule, rule.copy(cooldownMinutes = minutes))
                    },
                    onRefresh = {
                    scope.launch(Dispatchers.IO) {
                        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        @Suppress("DEPRECATION")
                        val activities = context.packageManager.queryIntentActivities(launcher, 0)
                        activities.distinctBy { it.activityInfo.packageName }
                            .filterNot { it.activityInfo.packageName == context.packageName }
                            .forEach { info ->
                                val pkg = info.activityInfo.packageName
                                if (dao.getRule(pkg) == null) {
                                    val application = context.packageManager.getApplicationInfo(pkg, 0)
                                    val category = StarterAppClassifier.category(pkg, application.category)
                                    dao.saveRule(AppRuleEntity(
                                        pkg, info.loadLabel(context.packageManager).toString(), category,
                                        if (category == AppCategory.DISTRACTING) 30 else null,
                                        if (category == AppCategory.DISTRACTING) 5 else null,
                                        if (category == AppCategory.DISTRACTING) 15 else null,
                                        isEssentialPackage(context, pkg)
                                    ))
                                }
                            }
                    }
                })
                2 -> FocusSchedulesPage(
                    schedules = schedules,
                    onAdd = { schedule -> scope.launch(Dispatchers.IO) { dao.saveSchedule(schedule) } },
                    onToggle = { old, updated -> saveScheduleChange(old, updated) },
                    onDelete = ::deleteSchedule
                )
                else -> SettingsPage(
                    context = context,
                    botToken = botToken,
                    chatId = chatId,
                    reportBotToken = reportBotToken,
                    reportChatId = reportChatId,
                    friendTelegramStatus = friendTelegramStatus,
                    reportTelegramStatus = reportTelegramStatus,
                    friendTelegramVerified = friendTelegramVerified,
                    reportTelegramVerified = reportTelegramVerified,
                    armed = armed,
                    onToken = { botToken = it; settings.telegramVerified = false; friendTelegramVerified = false },
                    onChatId = { chatId = it; settings.telegramVerified = false; friendTelegramVerified = false },
                    onReportToken = { reportBotToken = it; settings.reportTelegramVerified = false; reportTelegramVerified = false },
                    onReportChatId = { reportChatId = it; settings.reportTelegramVerified = false; reportTelegramVerified = false },
                    onTestTelegram = {
                        settings.botToken = botToken.trim()
                        settings.chatId = chatId.trim()
                        settings.telegramVerified = false
                        friendTelegramVerified = false
                        friendTelegramStatus = "جارٍ اختبار إعدادات إشعارات الصديق…"
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                TelegramClient().testDestination(
                                    botToken.trim(),
                                    chatId.trim(),
                                    "✅ رسالة اختبار من ميزان"
                                )
                            }
                            friendTelegramStatus = result.fold(
                                { botUsername ->
                                    settings.telegramVerified = true
                                    friendTelegramVerified = true
                                    com.mizan.screenguard.worker.OutboxWorker.schedule(context)
                                    "تم إرسال الاختبار إلى الصديق باستخدام البوت $botUsername."
                                },
                                { settings.telegramVerified = false; friendTelegramVerified = false; it.message ?: "تعذر الإرسال" }
                            )
                        }
                    },
                    onTestReports = {
                        settings.reportBotToken = reportBotToken.trim()
                        settings.reportChatId = reportChatId.trim()
                        settings.reportTelegramVerified = false
                        reportTelegramVerified = false
                        reportTelegramStatus = "جارٍ اختبار وجهة التقارير الخاصة…"
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                TelegramClient().testDestination(
                                    reportBotToken.trim(),
                                    reportChatId.trim(),
                                    "✅ رسالة اختبار لوجهة تقارير ميزان الخاصة بك"
                                )
                            }
                            reportTelegramStatus = result.fold(
                                { botUsername ->
                                    settings.reportTelegramVerified = true
                                    reportTelegramVerified = true
                                    com.mizan.screenguard.worker.OutboxWorker.schedule(context)
                                    "تم التحقق من التقارير عبر البوت $botUsername."
                                },
                                {
                                    settings.reportTelegramVerified = false
                                    reportTelegramVerified = false
                                    it.message ?: "تعذر التحقق من وجهة التقارير."
                                }
                            )
                        }
                    },
                    onUsageAccess = onUsageAccess,
                    onAccessibilityAccess = onAccessibilityAccess,
                    onEnableAdmin = onEnableAdmin,
                    onOverlayAccess = onOverlayAccess,
                    onArm = {
                        if (armed) {
                            proposeProtectedChange(
                                ProtectedEdit(
                                    type = "DISARM",
                                    payload = "{}",
                                    description = "إيقاف حماية ميزان",
                                    highSecurity = true
                                )
                            )
                            return@SettingsPage
                        }
                        val missing = when {
                            !hasUsageAccess(context) -> "فعّل صلاحية بيانات الاستخدام أولاً"
                            !isAccessibilityEnabled(context) -> "فعّل خدمة إمكانية الوصول أولاً"
                            !AndroidSettings.canDrawOverlays(context) -> "فعّل صلاحية الظهور فوق التطبيقات أولاً"
                            !isDeviceAdmin(context) -> "فعّل صلاحية مسؤول الجهاز أولاً"
                            !settings.telegramVerified -> "أرسل رسالة اختبار Telegram بنجاح أولاً"
                            else -> null
                        }
                        if (missing != null) {
                            toast = missing
                            when {
                                !hasUsageAccess(context) -> onUsageAccess()
                                !isAccessibilityEnabled(context) -> onAccessibilityAccess()
                                !AndroidSettings.canDrawOverlays(context) -> onOverlayAccess()
                                !isDeviceAdmin(context) -> onEnableAdmin()
                            }
                        } else {
                            armed = true
                            settings.armed = armed
                            settings.overlayEnabled = AndroidSettings.canDrawOverlays(context)
                            onStartMonitor(armed)
                        }
                    }
                )
            }
        }
    }
    protectedEdit?.let { edit ->
        StrictLockDialog(
            description = edit.description,
            reason = editReason,
            code = otpCode,
            status = protectedStatus,
            codeRequested = otpRequested,
            onReasonChange = { editReason = it },
            onCodeChange = { otpCode = it },
            onRequestCode = { requestOtp(editReason) },
            onVerifyCode = ::verifyOtp,
            onDelay = ::scheduleProtectedChange,
            onDismiss = { protectedEdit = null }
        )
    }
}

@Composable
private fun DashboardPage(
    totalSeconds: Long,
    usages: List<com.mizan.screenguard.data.DailyUsageEntity>,
    rules: List<AppRuleEntity>,
    armed: Boolean,
    onStart: (Boolean) -> Unit,
    overlayEnabled: Boolean,
    pendingChanges: List<com.mizan.screenguard.data.PendingRuleChangeEntity>,
    onOverlay: () -> Unit,
    onCancelPending: (com.mizan.screenguard.data.PendingRuleChangeEntity) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceColor), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("إجمالي وقت الشاشة اليوم", color = Muted)
                    Spacer(Modifier.height(8.dp))
                    Text(MonitorService.formatDuration(totalSeconds), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                    Text("وقت الواجهة سيظهر هنا بعد تفعيل صلاحية الاستخدام", color = Muted, fontSize = 12.sp)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("تطبيقات اليوم", usages.size.toString(), Modifier.weight(1f))
                StatCard("مشتّتة", rules.count { it.category == AppCategory.DISTRACTING }.toString(), Modifier.weight(1f))
            }
        }
        item {
            SectionCard("حالة المراقبة") {
                Text(if (armed) "المراقبة تعمل في الخلفية" else "المراقبة متوقفة", color = if (armed) Emerald else Gold)
                Spacer(Modifier.height(10.dp))
                Button(onClick = { onStart(!armed) }, colors = ButtonDefaults.buttonColors(containerColor = Emerald)) {
                    Text(if (armed) "إيقاف المراقبة" else "بدء المراقبة")
                }
                if (!overlayEnabled) {
                    TextButton(onClick = onOverlay) { Text("تفعيل العداد العائم", color = Emerald) }
                }
            }
        }
        item {
            SectionCard("أكثر التطبيقات استخدامًا اليوم") {
                val usageMap = usages.associateBy { it.packageName }
                val top = rules.mapNotNull { rule ->
                    usageMap[rule.packageName]?.let { rule to it.foregroundSeconds }
                }.sortedByDescending { it.second }.take(5)
                if (top.isEmpty()) Text("ابدأ المراقبة لعرض تفاصيل الاستخدام.", color = Muted)
                top.forEach { (rule, seconds) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(rule.appName, color = Color.White)
                        Text(MonitorService.formatDuration(seconds), color = Muted)
                    }
                }
            }
        }
        if (pendingChanges.isNotEmpty()) {
            item {
                SectionCard("طلبات تعديل بانتظار الإشعار والوقت") {
                    pendingChanges.forEach { change ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(change.descriptionAr, color = Color.White)
                                Text(
                                    "متبقٍ تقريبًا: ${(change.effectiveAtEpochMs - System.currentTimeMillis()).coerceAtLeast(0) / 3_600_000} ساعة",
                                    color = Muted,
                                    fontSize = 11.sp
                                )
                                Text("لا يُطبّق حتى يصل إشعار Telegram لصديقك.", color = Gold, fontSize = 11.sp)
                            }
                            TextButton(onClick = { onCancelPending(change) }) { Text("إلغاء", color = Gold) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppsPage(
    rules: List<AppRuleEntity>,
    onCategoryChange: (AppRuleEntity, AppCategory) -> Unit,
    onDailyLimitChange: (AppRuleEntity, Int?) -> Unit,
    onSessionLimitChange: (AppRuleEntity, Int?) -> Unit,
    onCooldownChange: (AppRuleEntity, Int?) -> Unit,
    onRefresh: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Text("التصنيف المبدئي قابل للتعديل حسب احتياجك.", color = Muted, fontSize = 13.sp)
        TextButton(onClick = onRefresh) { Text("مزامنة التطبيقات المثبّتة", color = Emerald) }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(rules, key = { it.packageName }) { rule ->
                val next = when (rule.category) {
                    AppCategory.NEUTRAL -> AppCategory.DISTRACTING
                    AppCategory.DISTRACTING -> AppCategory.USEFUL
                    AppCategory.USEFUL -> AppCategory.NEUTRAL
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = CardColor),
                    shape = RoundedCornerShape(15.dp)
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(rule.appName, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text(rule.packageName, color = Muted, fontSize = 10.sp)
                            }
                            TextButton(
                                enabled = !rule.isSystemProtected,
                                onClick = { onCategoryChange(rule, next) }
                            ) {
                                Text(rule.category.arabic(), color = if (rule.category == AppCategory.DISTRACTING) Gold else Emerald)
                            }
                        }
                        if (rule.category == AppCategory.DISTRACTING) {
                            LimitStepper(
                                label = "الحد اليومي",
                                value = rule.dailyLimitMinutes,
                                unit = "د",
                                enabled = !rule.isSystemProtected,
                                onDecrease = {
                                    val current = rule.dailyLimitMinutes ?: return@LimitStepper
                                    onDailyLimitChange(rule, if (current <= 5) null else current - 5)
                                },
                                onIncrease = { onDailyLimitChange(rule, (rule.dailyLimitMinutes ?: 25) + 5) }
                            )
                            LimitStepper(
                                label = "حد الجلسة",
                                value = rule.sessionLimitMinutes,
                                unit = "د",
                                enabled = !rule.isSystemProtected,
                                onDecrease = {
                                    val current = rule.sessionLimitMinutes ?: return@LimitStepper
                                    onSessionLimitChange(rule, if (current <= 5) null else current - 5)
                                },
                                onIncrease = { onSessionLimitChange(rule, (rule.sessionLimitMinutes ?: 0) + 5) }
                            )
                            LimitStepper(
                                label = "فترة الراحة",
                                value = rule.cooldownMinutes ?: 15,
                                unit = "د",
                                enabled = !rule.isSystemProtected,
                                onDecrease = {
                                    val current = rule.cooldownMinutes ?: 15
                                    onCooldownChange(rule, (current - 5).coerceAtLeast(5))
                                },
                                onIncrease = { onCooldownChange(rule, (rule.cooldownMinutes ?: 15) + 5) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LimitStepper(
    label: String,
    value: Int?,
    unit: String,
    enabled: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Muted, modifier = Modifier.weight(1f))
        TextButton(enabled = enabled && value != null, onClick = onDecrease) { Text("−5") }
        Text(value?.let { "$it $unit" } ?: "بلا حد", color = Color.White)
        TextButton(enabled = enabled, onClick = onIncrease) { Text("+5") }
    }
}

@Composable
private fun FocusSchedulesPage(
    schedules: List<FocusScheduleEntity>,
    onAdd: (FocusScheduleEntity) -> Unit,
    onToggle: (FocusScheduleEntity, FocusScheduleEntity) -> Unit,
    onDelete: (FocusScheduleEntity) -> Unit
) {
    var label by remember { mutableStateOf("") }
    var startText by remember { mutableStateOf("23:00") }
    var endText by remember { mutableStateOf("06:00") }
    var daysMask by remember { mutableIntStateOf(127) }
    var error by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Text("أضف فترة يمنع فيها فتح التطبيقات المصنّفة مشتّتة.", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(label, { label = it }, label = { Text("اسم وقت التركيز") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                startText, { startText = it }, label = { Text("من (ساعة)") },
                singleLine = true, modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                endText, { endText = it }, label = { Text("إلى") },
                singleLine = true, modifier = Modifier.weight(1f)
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("ن", "ث", "ر", "خ", "ج", "س", "ح").forEachIndexed { index, day ->
                val bit = 1 shl index
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(day, color = Muted, fontSize = 11.sp)
                    Checkbox(
                        checked = daysMask and bit != 0,
                        onCheckedChange = { checked ->
                            daysMask = if (checked) daysMask or bit else daysMask and bit.inv()
                        }
                    )
                }
            }
        }
        Button(
            onClick = {
                val start = parseMinuteOfDay(startText)
                val end = parseMinuteOfDay(endText)
                if (label.isBlank() || start == null || end == null || daysMask == 0) {
                    error = "أدخل اسمًا ووقتين صالحين واختر يومًا واحدًا على الأقل."
                } else {
                    onAdd(
                        FocusScheduleEntity(
                            label = label.trim(),
                            startMinuteOfDay = start,
                            endMinuteOfDay = end,
                            daysOfWeekMask = daysMask
                        )
                    )
                    error = ""
                    label = ""
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = Emerald)
        ) { Text("إضافة وقت تركيز") }
        if (error.isNotBlank()) Text(error, color = Gold, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(schedules, key = { it.id }) { schedule ->
                Card(colors = CardDefaults.cardColors(containerColor = CardColor)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text(schedule.label, color = Color.White, fontWeight = FontWeight.Bold)
                        Text(
                            "${formatMinuteOfDay(schedule.startMinuteOfDay)} – ${formatMinuteOfDay(schedule.endMinuteOfDay)} · ${daysLabel(schedule.daysOfWeekMask)}",
                            color = Muted
                        )
                        Row {
                            TextButton(onClick = {
                                onToggle(schedule, schedule.copy(enabled = !schedule.enabled))
                            }) {
                                Text(if (schedule.enabled) "إيقاف" else "تفعيل", color = if (schedule.enabled) Gold else Emerald)
                            }
                            TextButton(onClick = { onDelete(schedule) }) { Text("حذف", color = Gold) }
                            Text(
                                if (schedule.enabled) "مفعّل" else "متوقف",
                                color = Muted,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(
    context: Context,
    botToken: String,
    chatId: String,
    reportBotToken: String,
    reportChatId: String,
    friendTelegramStatus: String,
    reportTelegramStatus: String,
    friendTelegramVerified: Boolean,
    reportTelegramVerified: Boolean,
    armed: Boolean,
    onToken: (String) -> Unit,
    onChatId: (String) -> Unit,
    onReportToken: (String) -> Unit,
    onReportChatId: (String) -> Unit,
    onTestTelegram: () -> Unit,
    onTestReports: () -> Unit,
    onUsageAccess: () -> Unit,
    onAccessibilityAccess: () -> Unit,
    onEnableAdmin: () -> Unit,
    onOverlayAccess: () -> Unit,
    onArm: () -> Unit
) {
    var friendTokenVisible by remember { mutableStateOf(false) }
    var reportTokenVisible by remember { mutableStateOf(false) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            SectionCard("الصلاحيات") {
                PermissionRow("الوصول لبيانات الاستخدام", hasUsageAccess(context), onUsageAccess)
                PermissionRow("الظهور فوق التطبيقات", AndroidSettings.canDrawOverlays(context), onOverlayAccess)
                PermissionRow("خدمة إمكانية الوصول", isAccessibilityEnabled(context), onAccessibilityAccess)
                PermissionRow("مسؤول الجهاز", isDeviceAdmin(context), onEnableAdmin)
                Text("ملاحظة: قد تختلف طريقة منح الصلاحيات حسب إصدار Android والشركة المصنّعة.", color = Muted, fontSize = 11.sp)
            }
        }
        item {
            SectionCard("إشعارات الصديق / المحاسبة") {
                Text("هذه الوجهة تستقبل تنبيهات المحاسبة ورموز OTP وطلبات التعديلات. استخدم بوت الصديق ومعرّف محادثته.", color = Muted, fontSize = 12.sp)
                OutlinedTextField(
                    value = botToken, onValueChange = onToken, label = { Text("Bot Token") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !armed,
                    visualTransformation = if (friendTokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { friendTokenVisible = !friendTokenVisible }) {
                            Icon(
                                imageVector = if (friendTokenVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (friendTokenVisible) "إخفاء رمز بوت الصديق" else "إظهار رمز بوت الصديق"
                            )
                        }
                    }
                )
                OutlinedTextField(
                    value = chatId, onValueChange = onChatId, label = { Text("Friend Chat ID") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !armed
                )
                Button(onClick = onTestTelegram, enabled = !armed, colors = ButtonDefaults.buttonColors(containerColor = Emerald)) {
                    Text("حفظ واختبار إشعارات الصديق")
                }
                if (armed) Text("بيانات Telegram مقفلة؛ أوقف الحماية بطلب محمي لتغييرها.", color = Gold, fontSize = 11.sp)
                Text(
                    if (friendTelegramVerified) "تم التحقق من وجهة إشعارات الصديق." else "لم يتم التحقق من وجهة إشعارات الصديق.",
                    color = if (friendTelegramVerified) Emerald else Muted,
                    fontSize = 11.sp
                )
                if (friendTelegramStatus.isNotBlank()) Text(friendTelegramStatus, color = Gold, fontSize = 12.sp)
            }
        }
        item {
            SectionCard("التقارير الخاصة بك") {
                Text(
                    "وجهة مستقلة عن إشعارات الصديق. أدخل بيانات بوتك أنت وChat ID لحسابك. ابدأ المحادثة مع البوت أولًا؛ معرّف الحساب الشخصي رقمي.",
                    color = Muted,
                    fontSize = 12.sp
                )
                OutlinedTextField(
                    value = reportBotToken,
                    onValueChange = onReportToken,
                    label = { Text("Bot Token للتقارير الخاصة") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = if (reportTokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { reportTokenVisible = !reportTokenVisible }) {
                            Icon(
                                imageVector = if (reportTokenVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (reportTokenVisible) "إخفاء رمز بوت التقارير" else "إظهار رمز بوت التقارير"
                            )
                        }
                    }
                )
                OutlinedTextField(
                    value = reportChatId,
                    onValueChange = onReportChatId,
                    label = { Text("Chat ID الخاص بك") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Button(onClick = onTestReports, colors = ButtonDefaults.buttonColors(containerColor = Emerald)) {
                    Text("حفظ واختبار وجهة التقارير")
                }
                Text(
                    if (reportTelegramVerified) "تم التحقق من وجهة التقارير الخاصة." else "لم يتم التحقق؛ ستبقى التقارير في الطابور ولن تُرسل.",
                    color = if (reportTelegramVerified) Emerald else Muted,
                    fontSize = 11.sp
                )
                if (reportTelegramStatus.isNotBlank()) Text(reportTelegramStatus, color = Gold, fontSize = 12.sp)
            }
        }
        item {
            SectionCard("تفعيل الحماية") {
                Text("المراقبة تعتمد على صلاحية بيانات الاستخدام. العداد العائم اختياري.", color = Muted, fontSize = 12.sp)
                Button(onClick = onArm, colors = ButtonDefaults.buttonColors(containerColor = if (armed) Gold else Emerald)) {
                    Text(if (armed) "إيقاف الحماية" else "تفعيل الحماية")
                }
                Text("حدود التطبيقات وفترات التركيز تُفرض عند تفعيل الحماية وخدمة إمكانية الوصول.", color = Muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun PermissionRow(label: String, enabled: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color.White)
        Text(if (enabled) "مفعّلة" else "مطلوبة", color = if (enabled) Emerald else Gold)
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceColor), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun StatCard(title: String, value: String, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = CardColor), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(15.dp)) {
            Text(value, color = Emerald, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(title, color = Muted, fontSize = 12.sp)
        }
    }
}

private fun AppCategory.arabic() = when (this) {
    AppCategory.USEFUL -> "مفيد"
    AppCategory.NEUTRAL -> "محايد"
    AppCategory.DISTRACTING -> "مشتّت"
}

private fun hasUsageAccess(context: Context): Boolean {
    val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    @Suppress("DEPRECATION")
    return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName) ==
        AppOpsManager.MODE_ALLOWED
}

private fun isAccessibilityEnabled(context: Context): Boolean {
    val services = AndroidSettings.Secure.getString(context.contentResolver, AndroidSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    return services?.contains(context.packageName, ignoreCase = true) == true
}

private fun isDeviceAdmin(context: Context): Boolean {
    val manager = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager
    val component = android.content.ComponentName(context, com.mizan.screenguard.service.MizanDeviceAdminReceiver::class.java)
    return manager.isAdminActive(component)
}

private fun rulePayload(rule: AppRuleEntity): JSONObject = JSONObject()
    .put("packageName", rule.packageName)
    .put("appName", rule.appName)
    .put("category", rule.category.name)
    .put("dailyLimitMinutes", rule.dailyLimitMinutes ?: JSONObject.NULL)
    .put("sessionLimitMinutes", rule.sessionLimitMinutes ?: JSONObject.NULL)
    .put("cooldownMinutes", rule.cooldownMinutes ?: JSONObject.NULL)
    .put("isSystemProtected", rule.isSystemProtected)

private fun schedulePayload(schedule: FocusScheduleEntity): JSONObject = JSONObject()
    .put("action", "SAVE")
    .put("id", schedule.id)
    .put("label", schedule.label)
    .put("startMinuteOfDay", schedule.startMinuteOfDay)
    .put("endMinuteOfDay", schedule.endMinuteOfDay)
    .put("daysOfWeekMask", schedule.daysOfWeekMask)
    .put("enabled", schedule.enabled)

private fun parseMinuteOfDay(value: String): Int? {
    val parts = value.trim().split(":")
    if (parts.size != 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return hour * 60 + minute
}

private fun formatMinuteOfDay(value: Int): String =
    "%02d:%02d".format(value / 60, value % 60)

private fun daysLabel(mask: Int): String {
    val days = listOf("ن", "ث", "ر", "خ", "ج", "س", "ح")
    return days.filterIndexed { index, _ -> mask and (1 shl index) != 0 }.joinToString(" ")
}

private fun bootCount(context: Context): Int =
    AndroidSettings.Global.getInt(context.contentResolver, AndroidSettings.Global.BOOT_COUNT, 0)

private fun isEssentialPackage(context: Context, packageName: String): Boolean {
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    @Suppress("DEPRECATION")
    val defaultLauncher = context.packageManager.resolveActivity(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo?.packageName
    return packageName == context.packageName || packageName == defaultLauncher ||
        packageName in setOf(
            "com.android.systemui", "com.android.phone", "com.android.dialer",
            "com.google.android.dialer", "com.android.contacts", "com.google.android.contacts",
            "com.google.android.deskclock", "com.android.deskclock"
        )
}
