package com.mizan.screenguard.service

import android.app.Notification
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings as AndroidSettings
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.mizan.screenguard.MizanApplication
import com.mizan.screenguard.R
import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.AppRuleEntity
import com.mizan.screenguard.data.FocusWindow
import com.mizan.screenguard.data.RuleSnapshot
import com.mizan.screenguard.data.Settings
import com.mizan.screenguard.data.StarterAppClassifier
import com.mizan.screenguard.guard.GuardDecision
import com.mizan.screenguard.guard.GuardEngine
import com.mizan.screenguard.notify.MizanNotifier
import com.mizan.screenguard.telegram.AccountabilityMessages
import com.mizan.screenguard.telegram.FriendReporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

class MonitorService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var settings: Settings

    private var pill: TextView? = null
    private var windowManager: WindowManager? = null
    private var foregroundPackage: String? = null
    private var currentRule: AppRuleEntity? = null
    private var today = LocalDate.now().toString()
    private var totalSecondsToday = 0L
    private var distractingSecondsToday = 0L
    private var sessionSeconds = 0L
    private var windows: List<FocusWindow> = emptyList()
    private var stateLoaded = false
    private val pendingWrites = mutableMapOf<String, Long>()
    private var lastFlushAt = 0L
    private var lastNotificationAt = 0L
    private var lastNotificationBody = ""
    private var lastPillText = ""
    private var lastWindowsRefreshAt = 0L
    private var lastAlertCheckAt = 0L
    private var lastBlockRequestAt = 0L
    private var lastBlockRequestPackage: String? = null
    private var launcherPackage: String? = null

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) {
                scope.launch {
                    (application as MizanApplication).database.dao()
                        .recordPickup(LocalDate.now().toString())
                }
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            val power = getSystemService(PowerManager::class.java)
            if (!power.isInteractive) {
                sessionSeconds = 0L
                foregroundPackage = null
                currentRule = null
                flushWritesAsync()
            } else {
                val date = LocalDate.now().toString()
                if (date != today) {
                    flushWritesAsync(previousDate = today)
                    today = date
                    totalSecondsToday = 0L
                    distractingSecondsToday = 0L
                    stateLoaded = false
                    loadState()
                }
                if (stateLoaded && ProtectionChecker.hasUsageAccess(this@MonitorService)) {
                    val (changed, packageName) = findForegroundPackage()
                    if (changed && packageName != foregroundPackage) {
                        flushWritesAsync()
                        sessionSeconds = 0L
                        foregroundPackage = packageName
                        onForegroundChanged(packageName)
                    }
                    foregroundPackage?.takeIf(::isTrackable)?.let { app ->
                        sessionSeconds++
                        totalSecondsToday++
                        val rule = currentRule
                        if (rule != null &&
                            rule.packageName == app &&
                            !rule.isSystemProtected &&
                            rule.category == AppCategory.DISTRACTING
                        ) {
                            distractingSecondsToday++
                            evaluateBlock(app, rule)
                        }
                        pendingWrites[app] = (pendingWrites[app] ?: 0L) + 1L
                    }
                    if (SystemClock.elapsedRealtime() - lastFlushAt >= 5_000L) flushWritesAsync()
                    if (SystemClock.elapsedRealtime() - lastWindowsRefreshAt >= 60_000L) refreshWindows()
                    updatePill()
                    updateLiveNotification()
                    checkLimitAlerts()
                } else {
                    updateLiveNotification(force = true)
                }
            }
            handler.postDelayed(this, 1_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        MizanNotifier.ensureChannels(this)
        launcherPackage = defaultLauncherPackage()
        isRunning = true
        startForeground(
            MizanNotifier.LIVE_NOTIFICATION_ID,
            buildLiveNotification()
        )
        ContextCompat.registerReceiver(
            this,
            unlockReceiver,
            IntentFilter(Intent.ACTION_USER_PRESENT),
            ContextCompat.RECEIVER_EXPORTED
        )
        if (settings.overlayEnabled && AndroidSettings.canDrawOverlays(this)) showPill()
        loadState()
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            handler.removeCallbacksAndMessages(null)
            runBlocking(Dispatchers.IO) { flushPendingWrites(today) }
            hidePill()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun loadState() {
        val date = today
        scope.launch {
            val dao = (application as MizanApplication).database.dao()
            val total = dao.totalSeconds(date) ?: 0L
            val distracting = dao.distractingSeconds(date) ?: 0L
            val schedules = dao.schedules()
            withContext(Dispatchers.Main) {
                if (today == date) {
                    totalSecondsToday = total
                    distractingSecondsToday = distracting
                    windows = schedules.map(::toWindow)
                    stateLoaded = true
                    updateLiveNotification(force = true)
                }
            }
        }
    }

    private fun refreshWindows() {
        lastWindowsRefreshAt = SystemClock.elapsedRealtime()
        scope.launch {
            val schedules = (application as MizanApplication).database.dao().schedules()
            withContext(Dispatchers.Main) { windows = schedules.map(::toWindow) }
        }
    }

    private fun toWindow(schedule: com.mizan.screenguard.data.FocusScheduleEntity) = FocusWindow(
        schedule.label,
        schedule.startMinuteOfDay,
        schedule.endMinuteOfDay,
        schedule.daysOfWeekMask,
        schedule.enabled
    )

    private fun onForegroundChanged(packageName: String?) {
        currentRule = null
        lastBlockRequestPackage = null
        val app = packageName ?: return
        if (!isTrackable(app)) return
        scope.launch {
            val dao = (application as MizanApplication).database.dao()
            val rule = dao.rule(app) ?: createRule(app)?.also { dao.saveRule(it) }
            if (rule == null) return@launch
            handler.post {
                if (foregroundPackage != app) return@post
                currentRule = rule
                if (!rule.isSystemProtected && rule.category == AppCategory.DISTRACTING) {
                    evaluateBlock(app, rule)
                }
            }
        }
    }

    private fun createRule(packageName: String): AppRuleEntity? {
        val info = try {
            packageManager.getApplicationInfo(packageName, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        }
        val protected = isEssentialPackage(packageName)
        return AppRuleEntity(
            packageName = packageName,
            appName = packageManager.getApplicationLabel(info).toString(),
            category = StarterAppClassifier.category(packageName, info.category, protected),
            dailyLimitMinutes = null,
            sessionLimitMinutes = null,
            cooldownMinutes = null,
            isSystemProtected = protected
        )
    }

    private fun evaluateBlock(packageName: String, rule: AppRuleEntity) {
        if (!settings.armed) return
        val now = SystemClock.elapsedRealtime()
        if (packageName == lastBlockRequestPackage && now - lastBlockRequestAt < 4_000L) return
        val decision = GuardEngine.evaluate(
            rule = RuleSnapshot(rule.packageName, rule.appName, rule.category, rule.isSystemProtected),
            distractingUsedSeconds = distractingSecondsToday,
            dailyLimitMinutes = settings.dailyDistractingLimitMinutes,
            now = LocalDateTime.now(),
            windows = windows
        )
        if (decision is GuardDecision.Block) {
            lastBlockRequestAt = now
            lastBlockRequestPackage = packageName
            MizanAccessibilityService.enforceBlock(packageName, decision.reason)
        } else {
            lastBlockRequestPackage = null
        }
    }

    private fun checkLimitAlerts() {
        if (!settings.armed) return
        val limit = settings.dailyDistractingLimitMinutes
        if (limit <= 0) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastAlertCheckAt < 1_000L) return
        lastAlertCheckAt = now
        val limitSeconds = limit * 60L
        val level = when {
            distractingSecondsToday >= limitSeconds -> 2
            distractingSecondsToday * 100L >= limitSeconds * 80L -> 1
            else -> 0
        }
        if (level <= settings.limitAlertLevel(today)) return
        settings.markLimitAlert(today, level)
        if (level == 1) {
            MizanNotifier.alert(
                this,
                80,
                "اقتربت من الحد اليومي",
                "استهلكت ${GuardEngine.formatClock(distractingSecondsToday)} من ${GuardEngine.formatMinutes(limit)}. " +
                    "المتبقي ${GuardEngine.formatClock(GuardEngine.remainingSeconds(distractingSecondsToday, limit))}."
            )
            if (settings.alertOnLimit) {
                scope.launch {
                    FriendReporter.notifyFriend(
                        this@MonitorService,
                        "LIMIT_WARNING",
                        AccountabilityMessages.limitWarning(settings, distractingSecondsToday)
                    )
                }
            }
        } else {
            MizanNotifier.alert(
                this,
                100,
                "نفد رصيد المشتّتات اليوم",
                "تم قفل التطبيقات المشتّتة حتى الغد. استهلكت ${GuardEngine.formatClock(distractingSecondsToday)} من ${GuardEngine.formatMinutes(limit)}."
            )
            if (settings.alertOnLimit) {
                scope.launch {
                    FriendReporter.notifyFriend(
                        this@MonitorService,
                        "LIMIT_REACHED",
                        AccountabilityMessages.limitReached(settings, distractingSecondsToday)
                    )
                }
            }
            foregroundPackage?.let { app ->
                currentRule?.takeIf {
                    it.packageName == app && it.category == AppCategory.DISTRACTING && !it.isSystemProtected
                }?.let { evaluateBlock(app, it) }
            }
        }
    }

    private fun updateLiveNotification(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        val body = if (settings.armed) {
            "المشتّتات ${GuardEngine.formatClock(distractingSecondsToday)} من ${GuardEngine.formatMinutes(settings.dailyDistractingLimitMinutes)}" +
                " · الشاشة ${GuardEngine.formatClock(totalSecondsToday)}"
        } else {
            "الحماية غير مفعّلة — أكمل الإعداد لتبدأ المحاسبة"
        }
        if (!force && body == lastNotificationBody && now - lastNotificationAt < 30_000L) return
        lastNotificationBody = body
        lastNotificationAt = now
        val manager = getSystemService(android.app.NotificationManager::class.java)
        manager.notify(MizanNotifier.LIVE_NOTIFICATION_ID, buildLiveNotification())
    }

    private fun buildLiveNotification(): Notification = MizanNotifier.liveNotification(
        this,
        distractingSecondsToday,
        settings.dailyDistractingLimitMinutes,
        totalSecondsToday,
        settings.armed
    )

    private fun flushWritesAsync(previousDate: String? = null) {
        if (pendingWrites.isEmpty()) {
            lastFlushAt = SystemClock.elapsedRealtime()
            return
        }
        val date = previousDate ?: today
        val snapshot = pendingWrites.toMap()
        pendingWrites.clear()
        lastFlushAt = SystemClock.elapsedRealtime()
        scope.launch { writeSnapshot(date, snapshot) }
    }

    private suspend fun writeSnapshot(date: String, snapshot: Map<String, Long>) {
        val dao = (application as MizanApplication).database.dao()
        snapshot.forEach { (packageName, seconds) ->
            runCatching { dao.recordSeconds(date, packageName, seconds) }
        }
    }

    private suspend fun flushPendingWrites(date: String) {
        if (pendingWrites.isEmpty()) return
        val snapshot = pendingWrites.toMap()
        pendingWrites.clear()
        writeSnapshot(date, snapshot)
    }

    private fun findForegroundPackage(): Pair<Boolean, String?> {
        val usage = getSystemService(Context.USAGE_STATS_SERVICE) as android.app.usage.UsageStatsManager
        val now = System.currentTimeMillis()
        val events = usage.queryEvents(now - 5_000L, now)
        val event = android.app.usage.UsageEvents.Event()
        var current: String? = null
        var changed = false
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val eventPackage = event.packageName ?: continue
            if (event.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND ||
                event.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED
            ) {
                current = eventPackage
                changed = true
            } else if (event.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_BACKGROUND ||
                event.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED
            ) {
                if (current == eventPackage || current == null) {
                    current = null
                    changed = true
                }
            }
        }
        return changed to current
    }

    private fun isTrackable(packageName: String): Boolean =
        packageName != this.packageName &&
            packageName != launcherPackage &&
            packageName !in ignoredPackages

    private fun isEssentialPackage(packageName: String): Boolean =
        packageName == this.packageName || packageName == launcherPackage ||
            packageName in essentialPackages

    private fun defaultLauncherPackage(): String? = try {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    } catch (_: Exception) {
        null
    }

    private fun updatePill() {
        val target = pill ?: return
        val text = "⏱ ${formatDuration(totalSecondsToday)} · 🚫 ${formatDuration(distractingSecondsToday)}/${settings.dailyDistractingLimitMinutes}د"
        if (text == lastPillText) return
        lastPillText = text
        target.text = text
    }

    private fun showPill() {
        if (pill != null) return
        val manager = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = manager
        val label = TextView(this).apply {
            text = getString(R.string.pill_initial)
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(20, 10, 20, 10)
            background = GradientDrawable().apply {
                setColor(Color.rgb(6, 78, 59))
                cornerRadius = 60f
                setStroke(2, Color.rgb(16, 185, 129))
            }
            setOnClickListener {
                startActivity(Intent(this@MonitorService, com.mizan.screenguard.ui.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 20
            y = 150
        }
        var startX = 0f
        var startY = 0f
        var initialX = 0
        var initialY = 0
        var moved = false
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        label.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    initialX = params.x
                    initialY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaX = (event.rawX - startX).toInt()
                    val deltaY = (event.rawY - startY).toInt()
                    if (kotlin.math.abs(deltaX) > touchSlop || kotlin.math.abs(deltaY) > touchSlop) moved = true
                    if (moved) {
                        params.x = initialX - deltaX
                        params.y = initialY + deltaY
                        manager.updateViewLayout(view, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) view.performClick()
                    true
                }
                else -> true
            }
        }
        runCatching { manager.addView(label, params); pill = label }
    }

    private fun hidePill() {
        pill?.let { runCatching { windowManager?.removeView(it) } }
        pill = null
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacks(tick)
        runBlocking(Dispatchers.IO) { runCatching { flushPendingWrites(today) } }
        runCatching { unregisterReceiver(unlockReceiver) }
        hidePill()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.mizan.screenguard.STOP_MONITOR"

        @Volatile
        var isRunning: Boolean = false
            private set

        private val ignoredPackages = setOf(
            "com.android.systemui",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard"
        )

        private val essentialPackages = setOf(
            "com.android.phone", "com.android.dialer", "com.google.android.dialer",
            "com.android.contacts", "com.google.android.contacts",
            "com.google.android.deskclock", "com.android.deskclock",
            "com.samsung.android.dialer", "com.samsung.android.contacts"
        )

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, MonitorService::class.java)
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MonitorService::class.java))
        }

        fun formatDuration(seconds: Long): String {
            val safe = seconds.coerceAtLeast(0)
            val hours = safe / 3600
            val minutes = (safe % 3600) / 60
            val remainder = safe % 60
            return if (hours > 0) String.format(Locale.US, "%dس %02dد", hours, minutes)
            else String.format(Locale.US, "%02d:%02d", minutes, remainder)
        }
    }
}

class BootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && Settings(context).armed) {
            MonitorService.start(context)
        }
    }
}
