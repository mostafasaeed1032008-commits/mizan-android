package com.mizan.screenguard.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.mizan.screenguard.MizanApplication
import com.mizan.screenguard.R
import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.FocusWindow
import com.mizan.screenguard.data.Settings
import com.mizan.screenguard.data.RuleSnapshot
import com.mizan.screenguard.guard.GuardDecision
import com.mizan.screenguard.guard.GuardEngine
import com.mizan.screenguard.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

class MonitorService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pill: TextView? = null
    private var foregroundPackage: String? = null
    private var sessionSeconds = 0L
    private var totalSeconds = 0L
    private var lastDate = LocalDate.now().toString()
    private var windowManager: WindowManager? = null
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
            if (power.isInteractive && hasUsageAccess()) {
                val today = LocalDate.now().toString()
                if (today != lastDate) {
                    lastDate = today
                    totalSeconds = 0L
                    sessionSeconds = 0L
                }
                findForegroundPackage().let { (changed, packageName) ->
                    if (changed) {
                        if (foregroundPackage != packageName) sessionSeconds = 0L
                        foregroundPackage = packageName
                    }
                }
                foregroundPackage?.takeIf { it != packageName }?.let { app ->
                    sessionSeconds++
                    totalSeconds++
                    scope.launch {
                        val dao = (application as MizanApplication).database.dao()
                        val date = LocalDate.now().toString()
                        val previous = dao.rule(app)
                        val rule = previous ?: run {
                            val info = packageManager.getApplicationInfo(app, 0)
                            val label = packageManager.getApplicationLabel(info).toString()
                            com.mizan.screenguard.data.AppRuleEntity(
                                app, label,
                                com.mizan.screenguard.data.StarterAppClassifier.category(app, info.category),
                                30, 5, 15, isEssentialPackage(app)
                            ).also { dao.saveRule(it) }
                        }
                        if (Settings(this@MonitorService).armed && !rule.isSystemProtected &&
                            rule.category == AppCategory.DISTRACTING
                        ) {
                            val snapshot = RuleSnapshot(
                                rule.packageName, rule.appName, rule.category, rule.dailyLimitMinutes,
                                rule.sessionLimitMinutes, rule.cooldownMinutes, rule.isSystemProtected
                            )
                            val session = dao.sessionState(app)
                            val decision = GuardEngine.evaluate(
                                snapshot,
                                dao.usageFor(date, app) ?: 0L,
                                java.time.LocalDateTime.now(),
                                dao.schedules().map {
                                    FocusWindow(it.label, it.startMinuteOfDay, it.endMinuteOfDay, it.daysOfWeekMask, it.enabled)
                                },
                                session,
                                android.os.SystemClock.elapsedRealtime(),
                                android.provider.Settings.Global.getInt(
                                    contentResolver, android.provider.Settings.Global.BOOT_COUNT, 0
                                )
                            )
                            when (decision) {
                                is GuardDecision.Block -> MizanAccessibilityService.enforceBlock(app, decision.reason)
                                is GuardDecision.AllowSession -> {
                                    if (session != null) {
                                        val (updated, hitLimit) = GuardEngine.consumeSecond(
                                            session, snapshot, android.os.SystemClock.elapsedRealtime(),
                                            android.provider.Settings.Global.getInt(
                                                contentResolver, android.provider.Settings.Global.BOOT_COUNT, 0
                                            )
                                        )
                                        dao.saveSessionState(updated)
                                        if (hitLimit) {
                                            MizanAccessibilityService.enforceBlock(
                                                app, "انتهى وقت الجلسة. خذ فترة الراحة قبل العودة."
                                            )
                                        }
                                    }
                                }
                                else -> Unit
                            }
                        }
                        dao.recordSecond(date, app)
                    }
                }
                updatePill()
            } else if (!power.isInteractive) {
                sessionSeconds = 0L
                foregroundPackage = null
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForeground(23, buildNotification())
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            unlockReceiver,
            IntentFilter(Intent.ACTION_USER_PRESENT),
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED
        )
        if (Settings(this).overlayEnabled && android.provider.Settings.canDrawOverlays(this)) showPill()
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            handler.removeCallbacksAndMessages(null)
            hidePill()
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, "mizan_monitor")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.monitor_notification))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun hasUsageAccess(): Boolean {
        val usage = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        return usage.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 60_000, now).isNotEmpty()
    }

    private fun findForegroundPackage(): Pair<Boolean, String?> {
        val usage = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val events = usage.queryEvents(now - 10_000, now)
        val event = UsageEvents.Event()
        var current: String? = null
        var changed = false
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND ||
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                current = event.packageName
                changed = true
            } else if (event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND ||
                event.eventType == UsageEvents.Event.ACTIVITY_PAUSED) {
                if (current == event.packageName || current == null) {
                    current = null
                    changed = true
                }
            }
        }
        return changed to current
    }

    private fun showPill() {
        if (pill != null) return
        val manager = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = manager
        val label = TextView(this).apply {
            text = getString(R.string.pill_initial)
            textSize = 14f
            setTextColor(android.graphics.Color.WHITE)
            setPadding(22, 12, 22, 12)
            background = GradientDrawable().apply {
                setColor(android.graphics.Color.rgb(6, 78, 59))
                cornerRadius = 60f
                setStroke(2, android.graphics.Color.rgb(16, 185, 129))
            }
            setOnClickListener {
                startActivity(Intent(this@MonitorService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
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
            y = 160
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
                    startX = event.rawX; startY = event.rawY
                    initialX = params.x; initialY = params.y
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

    private fun updatePill() {
        pill?.text = getString(R.string.pill_time, formatDuration(sessionSeconds), formatDuration(totalSeconds))
    }

    private fun hidePill() {
        pill?.let { runCatching { windowManager?.removeView(it) } }
        pill = null
    }

    private fun isEssentialPackage(packageName: String): Boolean =
        packageName == this.packageName ||
            packageName in setOf(
                "com.android.systemui", "com.android.phone", "com.android.dialer",
                "com.google.android.dialer", "com.android.contacts", "com.google.android.contacts",
                "com.google.android.deskclock", "com.android.deskclock"
            )

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        runCatching { unregisterReceiver(unlockReceiver) }
        hidePill()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.mizan.screenguard.STOP_MONITOR"
        fun formatDuration(seconds: Long): String {
            val hours = seconds / 3600
            val minutes = (seconds % 3600) / 60
            val remainder = seconds % 60
            return if (hours > 0) String.format(Locale.US, "%dس %02dد", hours, minutes)
            else String.format(Locale.US, "%02d:%02d", minutes, remainder)
        }
    }
}

class BootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && Settings(context).armed) {
            androidx.core.content.ContextCompat.startForegroundService(
                context, Intent(context, MonitorService::class.java)
            )
        }
    }
}
