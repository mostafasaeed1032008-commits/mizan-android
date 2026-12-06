package com.mizan.screenguard.ui

import android.app.usage.UsageEvents
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mizan.screenguard.MizanApplication
import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.AppRuleEntity
import com.mizan.screenguard.data.ChangeDirection
import com.mizan.screenguard.data.DailyStatsEntity
import com.mizan.screenguard.data.FocusScheduleEntity
import com.mizan.screenguard.data.OtpVerification
import com.mizan.screenguard.data.OutboxEntity
import com.mizan.screenguard.data.PendingRuleChangeEntity
import com.mizan.screenguard.data.Settings
import com.mizan.screenguard.data.StarterAppClassifier
import com.mizan.screenguard.guard.StrictLockEngine
import com.mizan.screenguard.service.MonitorService
import com.mizan.screenguard.service.ProtectionChecker
import com.mizan.screenguard.service.ProtectionState
import com.mizan.screenguard.telegram.AccountabilityMessages
import com.mizan.screenguard.telegram.FriendReporter
import com.mizan.screenguard.telegram.PendingChangeApplier
import com.mizan.screenguard.telegram.TelegramClient
import com.mizan.screenguard.ui.theme.MizanCanvas
import com.mizan.screenguard.ui.theme.MizanCard
import com.mizan.screenguard.ui.theme.MizanEmerald
import com.mizan.screenguard.ui.theme.MizanGold
import com.mizan.screenguard.ui.theme.MizanMuted
import com.mizan.screenguard.ui.theme.MizanText
import com.mizan.screenguard.worker.DailyReportSender
import com.mizan.screenguard.worker.NightlyReportScheduler
import com.mizan.screenguard.worker.OutboxWorker
import com.mizan.screenguard.worker.ProtectionWatchdog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime

private const val TAB_HOME = 0
private const val TAB_APPS = 1
private const val TAB_FOCUS = 2
private const val TAB_SETTINGS = 3

data class ProtectedEdit(
    val type: String,
    val payload: String,
    val description: String
)

private data class DashboardSnapshot(
    val totalSeconds: Long,
    val distractingSeconds: Long,
    val usages: List<com.mizan.screenguard.data.DailyUsageEntity>,
    val pendingChanges: List<PendingRuleChangeEntity>,
    val stats: DailyStatsEntity?
)

@Composable
fun MizanApp(
    settingsRequestKey: Int,
    onRequestNotifications: () -> Unit,
    onUsageAccess: () -> Unit,
    onAccessibility: () -> Unit,
    onOverlay: () -> Unit,
    onAdmin: () -> Unit,
    onBattery: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as MizanApplication
    val dao = app.database.dao()
    val settings = remember { Settings(context) }
    val scope = rememberCoroutineScope()

    var onboardingDone by remember { mutableStateOf(settings.onboardingDone) }
    var armed by remember { mutableStateOf(settings.armed) }
    var selectedTab by remember { mutableIntStateOf(TAB_HOME) }

    val rules by dao.observeRules().collectAsState(initial = emptyList())
    val schedules by dao.observeSchedules().collectAsState(initial = emptyList())

    var totalSeconds by remember { mutableStateOf(0L) }
    var distractingSeconds by remember { mutableStateOf(0L) }
    var usages by remember { mutableStateOf(emptyList<com.mizan.screenguard.data.DailyUsageEntity>()) }
    var pendingChanges by remember { mutableStateOf(emptyList<PendingRuleChangeEntity>()) }
    var stats by remember { mutableStateOf<DailyStatsEntity?>(null) }
    var protection by remember { mutableStateOf(ProtectionChecker.state(context)) }

    var globalLimit by remember { mutableIntStateOf(settings.dailyDistractingLimitMinutes) }
    var alertOnLimit by remember { mutableStateOf(settings.alertOnLimit) }
    var alertOnTamper by remember { mutableStateOf(settings.alertOnTamper) }
    var alertOnProtectionLoss by remember { mutableStateOf(settings.alertOnProtectionLoss) }
    var reportHour by remember { mutableIntStateOf(settings.nightlyReportHour) }
    var reportMinute by remember { mutableIntStateOf(settings.nightlyReportMinute) }
    var friendVerified by remember { mutableStateOf(settings.telegramVerified) }
    var reportVerified by remember { mutableStateOf(settings.reportTelegramVerified) }
    var ownerName by remember { mutableStateOf(settings.ownerName) }
    var friendName by remember { mutableStateOf(settings.friendName) }

    var protectedEdit by remember { mutableStateOf<ProtectedEdit?>(null) }
    var editReason by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }
    var otpRequestId by remember { mutableStateOf<String?>(null) }
    var protectedStatus by remember { mutableStateOf("") }
    var otpRequested by remember { mutableStateOf(false) }

    fun showMessage(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(settingsRequestKey) {
        if (settingsRequestKey > 0) selectedTab = TAB_SETTINGS
    }

    LaunchedEffect(Unit) {
        syncInstalledApps(context, dao)
        while (true) {
            val date = LocalDate.now().toString()
            val (total, distracting, dayUsages, pending, dayStats) = withContext(Dispatchers.IO) {
                DashboardSnapshot(
                    totalSeconds = dao.totalSeconds(date) ?: 0L,
                    distractingSeconds = dao.distractingSeconds(date) ?: 0L,
                    usages = dao.observeDailyUsage(date).first(),
                    pendingChanges = dao.pendingChanges(),
                    stats = dao.dailyStats(date)
                )
            }
            totalSeconds = total
            distractingSeconds = distracting
            usages = dayUsages
            pendingChanges = pending
            stats = dayStats
            protection = ProtectionChecker.state(context)
            armed = settings.armed
            friendVerified = settings.telegramVerified
            globalLimit = settings.dailyDistractingLimitMinutes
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
        if (!armed || direction != ChangeDirection.RELAX) {
            scope.launch(Dispatchers.IO) { dao.saveRule(updated) }
            return
        }
        proposeProtectedChange(
            ProtectedEdit("APP_RULE", rulePayload(updated).toString(), "تغيير تصنيف ${old.appName}")
        )
    }

    fun saveScheduleChange(old: FocusScheduleEntity, updated: FocusScheduleEntity) {
        val direction = StrictLockEngine.classifyScheduleChange(old, updated)
        if (!armed || direction != ChangeDirection.RELAX) {
            scope.launch(Dispatchers.IO) { dao.saveSchedule(updated) }
            return
        }
        proposeProtectedChange(
            ProtectedEdit("FOCUS_SCHEDULE", schedulePayload(updated).toString(), "تخفيف وقت التركيز: ${old.label}")
        )
    }

    fun deleteSchedule(schedule: FocusScheduleEntity) {
        if (!armed) {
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

    fun saveGlobalLimit(newMinutes: Int) {
        val safe = newMinutes.coerceIn(0, 720)
        if (safe == globalLimit) return
        val direction = StrictLockEngine.classifyGlobalLimitChange(globalLimit, safe)
        if (!armed || direction != ChangeDirection.RELAX) {
            settings.dailyDistractingLimitMinutes = safe
            globalLimit = safe
            return
        }
        proposeProtectedChange(
            ProtectedEdit(
                "GLOBAL_LIMIT",
                JSONObject().put("minutes", safe).toString(),
                "رفع الحد اليومي المشترك إلى ${safe} دقيقة"
            )
        )
    }

    fun currentAlertPayload(overrideName: String? = null, overrideValue: Boolean? = null): JSONObject {
        var limit = alertOnLimit
        var tamper = alertOnTamper
        var protectionLoss = alertOnProtectionLoss
        when (overrideName) {
            "alertOnLimit" -> limit = overrideValue ?: limit
            "alertOnTamper" -> tamper = overrideValue ?: tamper
            "alertOnProtectionLoss" -> protectionLoss = overrideValue ?: protectionLoss
        }
        return JSONObject()
            .put("alertOnLimit", limit)
            .put("alertOnTamper", tamper)
            .put("alertOnProtectionLoss", protectionLoss)
    }

    fun applyAlertPayload(payload: JSONObject) {
        settings.alertOnLimit = payload.optBoolean("alertOnLimit", settings.alertOnLimit)
        settings.alertOnTamper = payload.optBoolean("alertOnTamper", settings.alertOnTamper)
        settings.alertOnProtectionLoss =
            payload.optBoolean("alertOnProtectionLoss", settings.alertOnProtectionLoss)
        alertOnLimit = settings.alertOnLimit
        alertOnTamper = settings.alertOnTamper
        alertOnProtectionLoss = settings.alertOnProtectionLoss
    }

    fun setAlertToggle(name: String, old: Boolean, new: Boolean, label: String) {
        val payload = currentAlertPayload(overrideName = name, overrideValue = new)
        val direction = StrictLockEngine.classifyAlertChange(old, new)
        if (!armed || direction != ChangeDirection.RELAX) {
            applyAlertPayload(payload)
            return
        }
        proposeProtectedChange(
            ProtectedEdit("ALERT_SETTINGS", payload.toString(), "تعطيل: $label")
        )
    }

    fun saveReportTime(hour: Int, minute: Int) {
        settings.nightlyReportHour = hour
        settings.nightlyReportMinute = minute
        reportHour = hour
        reportMinute = minute
        NightlyReportScheduler.schedule(context)
    }

    fun requestOtp(reason: String) {
        val edit = protectedEdit ?: return
        if (!settings.telegramVerified || settings.botToken.isBlank() || settings.chatId.isBlank()) {
            protectedStatus = "أثبت وجهة صديق المحاسبة عبر Telegram أولاً."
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
                        OutboxEntity(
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
                    OtpVerification.VALID -> {
                        withContext(Dispatchers.IO) { PendingChangeApplier.apply(context, edit.type, edit.payload) }
                        val payload = runCatching { JSONObject(edit.payload) }.getOrNull()
                        when (edit.type) {
                            "DISARM" -> {
                                armed = false
                                settings.armed = false
                                MonitorService.stop(context)
                                scope.launch(Dispatchers.IO) {
                                    FriendReporter.notifyFriend(
                                        context,
                                        "DISARMED",
                                        AccountabilityMessages.disarmNotice(settings)
                                    )
                                }
                            }
                            "GLOBAL_LIMIT" -> payload?.let { globalLimit = it.getInt("minutes") }
                            "ALERT_SETTINGS" -> payload?.let(::applyAlertPayload)
                        }
                        protectedEdit = null
                        showMessage("تم تطبيق التعديل بموافقة صديقك.")
                    }
                    OtpVerification.NOT_DELIVERED ->
                        protectedStatus = "لم يصل إشعار الكود لصديقك بعد؛ لا يمكن التحقق حتى يُرسل."
                    OtpVerification.INVALID ->
                        protectedStatus = "الكود غير صحيح. المحاولات المتبقية: ${5 - updated.failedAttempts}."
                    OtpVerification.LOCKED ->
                        protectedStatus = "تم إيقاف هذا الكود بعد خمس محاولات خاطئة."
                    OtpVerification.EXPIRED ->
                        protectedStatus = "انتهت صلاحية الكود. أغلق الطلب وابدأ تعديلًا جديدًا."
                }
            } catch (error: Exception) {
                protectedStatus = error.message ?: "تعذر التحقق من الكود."
            }
        }
    }

    fun requestDisarm() {
        proposeProtectedChange(
            ProtectedEdit("DISARM", "{}", "إيقاف حماية ميزان")
        )
    }

    fun arm() {
        if (!settings.telegramVerified) {
            showMessage("أثبت صديق المحاسبة عبر Telegram أولاً.")
            return
        }
        val protectionState = ProtectionChecker.state(context)
        if (!protectionState.allRequired) {
            showMessage("اكمل الصلاحيات المطلوبة: ${ProtectionChecker.missingLabels(protectionState).joinToString("، ")}")
            return
        }
        settings.armed = true
        settings.overlayEnabled = protectionState.overlay
        settings.onboardingDone = true
        armed = true
        onboardingDone = true
        MonitorService.start(context)
        ProtectionWatchdog.runNow(context)
        scope.launch(Dispatchers.IO) {
            FriendReporter.notifyFriend(context, "ARMED", AccountabilityMessages.armNotice(settings))
        }
        showMessage("الحماية مفعّلة. الصديق أصبح جزءًا من المحاسبة.")
    }

    fun sendManualReport() {
        if (!settings.reportTelegramVerified ||
            settings.reportBotToken.isBlank() ||
            settings.reportChatId.isBlank()
        ) {
            showMessage("اربط بوت التقارير الخاص بك أولاً من الإعدادات.")
            return
        }
        scope.launch {
            val sent = withContext(Dispatchers.IO) {
                DailyReportSender.enqueue(context, LocalDate.now(), manual = true)
            }
            showMessage(if (sent) "تمت إضافة التقرير إلى طابور الإرسال." else "تعذر إرسال التقرير.")
        }
    }

    fun testReportTelegram(botToken: String, chatId: String) {
        val token = botToken.trim()
        val id = chatId.trim()
        if (token.isBlank() || id.isBlank()) {
            showMessage("أدخل Bot Token وChat ID لبوت التقارير.")
            return
        }
        settings.reportBotToken = token
        settings.reportChatId = id
        settings.reportTelegramVerified = false
        reportVerified = false
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                TelegramClient().testDestination(
                    token,
                    id,
                    "✅ ميزان: تم إعداد وجهة التقارير الخاصة بك."
                )
            }
            result.fold(
                { username ->
                    settings.reportTelegramVerified = true
                    reportVerified = true
                    OutboxWorker.schedule(context)
                    showMessage("تم التحقق من بوت التقارير الخاص باستخدام $username.")
                },
                { showMessage(it.message ?: "تعذر إرسال اختبار بوت التقارير.") }
            )
        }
    }

    fun testFriendTelegram(botToken: String, chatId: String, name: String) {
        val token = botToken.trim()
        val id = chatId.trim()
        if (token.isBlank() || id.isBlank()) {
            showMessage("أدخل Bot Token وChat ID.")
            return
        }
        settings.botToken = token
        settings.chatId = id
        settings.friendName = name.trim()
        friendName = name.trim()
        settings.telegramVerified = false
        friendVerified = false
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                TelegramClient().testDestination(token, id, "✅ ميزان: أنت صديق المحاسبة. ستصلك تنبيهات المحاسبة ورموز OTP.")
            }
            result.fold(
                { username ->
                    settings.telegramVerified = true
                    friendVerified = true
                    OutboxWorker.schedule(context)
                    showMessage("تم إرسال اختبار لصديقك باستخدام البوت $username.")
                },
                { showMessage(it.message ?: "تعذر إرسال الاختبار.") }
            )
        }
    }

    fun completeOnboarding(armNow: Boolean) {
        settings.onboardingDone = true
        onboardingDone = true
        scope.launch { syncInstalledApps(context, dao) }
        if (armNow) arm()
    }

    if (!onboardingDone) {
        OnboardingScreen(
            settings = settings,
            protection = protection,
            onUsageAccess = onUsageAccess,
            onAccessibility = onAccessibility,
            onOverlay = onOverlay,
            onAdmin = onAdmin,
            onBattery = onBattery,
            onRequestNotifications = onRequestNotifications,
            onTestFriend = { token, chat, name -> testFriendTelegram(token, chat, name) },
            friendVerified = friendVerified,
            onComplete = ::completeOnboarding
        )
        return
    }

    Scaffold(
        containerColor = MizanCanvas,
        bottomBar = {
            NavigationBar(containerColor = MizanCard) {
                val items = listOf(
                    Triple(TAB_HOME, "🏠", "الرئيسية"),
                    Triple(TAB_APPS, "📱", "التطبيقات"),
                    Triple(TAB_FOCUS, "⏰", "التركيز"),
                    Triple(TAB_SETTINGS, "⚙️", "الإعدادات")
                )
                items.forEach { (index, emoji, label) ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Text(emoji, fontSize = 18.sp) },
                        label = { Text(label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MizanEmerald,
                            selectedTextColor = MizanEmerald,
                            indicatorColor = MizanCard,
                            unselectedIconColor = MizanMuted,
                            unselectedTextColor = MizanMuted
                        )
                    )
                }
            }
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ميزان", color = MizanEmerald, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text("المحاسبة أولاً", color = MizanMuted, fontSize = 12.sp)
                }
                Text(
                    if (armed) "🛡️ مفعّل" else "⚠️ غير مفعّل",
                    color = if (armed) MizanEmerald else MizanGold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(12.dp))
            when (selectedTab) {
                TAB_HOME -> DashboardScreen(
                    armed = armed,
                    totalSeconds = totalSeconds,
                    distractingSeconds = distractingSeconds,
                    globalLimit = globalLimit,
                    friendName = friendName.ifBlank { AccountabilityMessages.friend(settings) },
                    friendVerified = friendVerified,
                    protection = protection,
                    stats = stats,
                    rules = rules,
                    schedules = schedules,
                    usages = usages,
                    pendingChanges = pendingChanges,
                    onArm = ::arm,
                    onOpenSettings = { selectedTab = TAB_SETTINGS },
                    onSendReport = ::sendManualReport,
                    onCancelPending = { change ->
                        scope.launch(Dispatchers.IO) { dao.setPendingStatus(change.id, "CANCELLED") }
                        androidx.work.WorkManager.getInstance(context).cancelUniqueWork("pending-rule-${change.id}")
                    }
                )
                TAB_APPS -> AppsScreen(
                    rules = rules,
                    onCategoryChange = { rule, category ->
                        if (rule.isSystemProtected) showMessage("هذا التطبيق أساسي ولا يمكن تغييره.")
                        else saveRuleChange(rule, rule.copy(category = category))
                    },
                    onRefresh = { scope.launch { syncInstalledApps(context, dao) { showMessage(it) } } }
                )
                TAB_FOCUS -> FocusScreen(
                    schedules = schedules,
                    onAdd = { schedule -> scope.launch(Dispatchers.IO) { dao.saveSchedule(schedule) } },
                    onToggle = ::saveScheduleChange,
                    onDelete = ::deleteSchedule
                )
                TAB_SETTINGS -> SettingsScreen(
                    settings = settings,
                    armed = armed,
                    protection = protection,
                    globalLimit = globalLimit,
                    alertOnLimit = alertOnLimit,
                    alertOnTamper = alertOnTamper,
                    alertOnProtectionLoss = alertOnProtectionLoss,
                    reportHour = reportHour,
                    reportMinute = reportMinute,
                    ownerName = ownerName,
                    friendName = friendName,
                    friendVerified = friendVerified,
                    reportVerified = reportVerified,
                    onLimitChange = ::saveGlobalLimit,
                    onAlertOnLimitChange = { setAlertToggle("alertOnLimit", alertOnLimit, it, "تنبيهات الحد") },
                    onAlertOnTamperChange = { setAlertToggle("alertOnTamper", alertOnTamper, it, "تنبيهات العبث") },
                    onAlertOnProtectionLossChange = {
                        setAlertToggle("alertOnProtectionLoss", alertOnProtectionLoss, it, "تنبيه انقطاع الحماية")
                    },
                    onReportTime = ::saveReportTime,
                    onOwnerNameChange = { ownerName = it; settings.ownerName = it },
                    onFriendNameChange = { friendName = it; settings.friendName = it },
                    onTestFriend = { token, chat -> testFriendTelegram(token, chat, friendName) },
                    onTestReport = ::testReportTelegram,
                    onUsageAccess = onUsageAccess,
                    onAccessibility = onAccessibility,
                    onOverlay = onOverlay,
                    onAdmin = onAdmin,
                    onBattery = onBattery,
                    onRequestNotifications = onRequestNotifications,
                    onArm = ::arm,
                    onDisarm = ::requestDisarm,
                    onSendReport = ::sendManualReport
                )
            }
        }
    }

    protectedEdit?.let { edit ->
        StrictLockDialog(
            description = edit.description,
            friendName = AccountabilityMessages.friend(settings),
            reason = editReason,
            code = otpCode,
            status = protectedStatus,
            codeRequested = otpRequested,
            onReasonChange = { editReason = it },
            onCodeChange = { otpCode = it },
            onRequestCode = { requestOtp(editReason) },
            onVerifyCode = ::verifyOtp,
            onDismiss = { protectedEdit = null }
        )
    }
}

private suspend fun syncInstalledApps(
    context: android.content.Context,
    dao: com.mizan.screenguard.data.MizanDao,
    onDone: (String) -> Unit = {}
) {
    withContext(Dispatchers.IO) {
        val packageManager = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val activities = packageManager.queryIntentActivities(launcher, 0)
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        val launcherPackage = packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        activities
            .distinctBy { it.activityInfo.packageName }
            .filterNot { it.activityInfo.packageName == context.packageName }
            .forEach { info ->
                val pkg = info.activityInfo.packageName
                if (dao.getRule(pkg) == null) {
                    val applicationInfo = packageManager.getApplicationInfo(pkg, 0)
                    val protected = pkg == context.packageName || pkg == launcherPackage ||
                        pkg in setOf(
                            "com.android.systemui", "com.android.phone", "com.android.dialer",
                            "com.google.android.dialer", "com.android.contacts", "com.google.android.contacts",
                            "com.google.android.deskclock", "com.android.deskclock"
                        )
                    val category = StarterAppClassifier.category(pkg, applicationInfo.category, protected)
                    dao.saveRule(
                        AppRuleEntity(
                            packageName = pkg,
                            appName = info.loadLabel(packageManager).toString(),
                            category = category,
                            dailyLimitMinutes = null,
                            sessionLimitMinutes = null,
                            cooldownMinutes = null,
                            isSystemProtected = protected
                        )
                    )
                }
            }
    }
    onDone("تمت مزامنة التطبيقات المثبّتة.")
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
