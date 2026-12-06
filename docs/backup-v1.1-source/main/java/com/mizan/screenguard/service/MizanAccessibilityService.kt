package com.mizan.screenguard.service

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.mizan.screenguard.MizanApplication
import com.mizan.screenguard.data.FocusWindow
import com.mizan.screenguard.data.OutboxEntity
import com.mizan.screenguard.data.RuleSnapshot
import com.mizan.screenguard.data.Settings
import com.mizan.screenguard.data.AppRuleEntity
import com.mizan.screenguard.data.StarterAppClassifier
import com.mizan.screenguard.guard.GuardDecision
import com.mizan.screenguard.guard.GuardEngine
import com.mizan.screenguard.guard.SettingsGuardMatcher
import com.mizan.screenguard.overlay.GuardOverlayController
import com.mizan.screenguard.worker.OutboxWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId

class MizanAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lastAlertAt = mutableMapOf<String, Long>()
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: GuardOverlayController? = null
    private var foregroundPackage: String? = null
    private var activePromptPackage: String? = null
    private val lastGuardEvaluation = mutableMapOf<String, Long>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        overlay = GuardOverlayController(this)
        activeService = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (!Settings(this).armed) return
        val packageName = event.packageName?.toString() ?: return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            foregroundPackage = packageName
        }
        val texts = ArrayList<String>(80)
        if (packageName in settingsPackages) {
            event.text.mapNotNullTo(texts) { it?.toString() }
            event.source?.let {
                collectTexts(it, texts, 0)
                it.recycle()
            }
            val match = SettingsGuardMatcher.detect(packageName, texts)
            if (match != null) {
                val now = System.currentTimeMillis()
                if (now - (lastAlertAt[match.targetKey] ?: 0L) >= 10_000) {
                    lastAlertAt[match.targetKey] = now
                    goHome()
                    scope.launch {
                        val dao = (application as MizanApplication).database.dao()
                        dao.recordTamperAttempt(java.time.LocalDate.now().toString())
                        dao.enqueue(
                            OutboxEntity(message = "🚫 ${match.reason}\nالوقت: ${LocalDateTime.now()}")
                        )
                        OutboxWorker.schedule(applicationContext)
                    }
                }
                return
            }
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            packageName != this.packageName && packageName !in ignoredPackages
        ) {
            evaluateDistraction(packageName)
        }
    }

    private fun evaluateDistraction(packageName: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - (lastGuardEvaluation[packageName] ?: 0L) < 800) return
        lastGuardEvaluation[packageName] = now
        scope.launch {
            val dao = (application as MizanApplication).database.dao()
            val rule = dao.rule(packageName) ?: run {
                val info = try {
                    packageManager.getApplicationInfo(packageName, 0)
                } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                    return@launch
                }
                val protected = isEssentialPackage(packageName)
                AppRuleEntity(
                    packageName = packageName,
                    appName = packageManager.getApplicationLabel(info).toString(),
                    category = StarterAppClassifier.category(packageName, info.category, protected),
                    dailyLimitMinutes = if (protected) null else 30,
                    sessionLimitMinutes = if (protected) null else 5,
                    cooldownMinutes = if (protected) null else 15,
                    isSystemProtected = protected
                ).also { dao.saveRule(it) }
            }
            if (rule.isSystemProtected) return@launch
            val dateKey = java.time.LocalDate.now().toString()
            val windows = dao.schedules().map {
                FocusWindow(it.label, it.startMinuteOfDay, it.endMinuteOfDay, it.daysOfWeekMask, it.enabled)
            }
            val snapshot = RuleSnapshot(
                packageName = rule.packageName,
                appName = rule.appName,
                category = rule.category,
                dailyLimitMinutes = rule.dailyLimitMinutes,
                sessionLimitMinutes = rule.sessionLimitMinutes,
                cooldownMinutes = rule.cooldownMinutes,
                systemProtected = rule.isSystemProtected
            )
            val decision = GuardEngine.evaluate(
                snapshot,
                dao.usageFor(dateKey, packageName) ?: 0L,
                LocalDateTime.now(),
                windows,
                dao.sessionState(packageName),
                SystemClock.elapsedRealtime(),
                bootCount()
            )
            handler.post {
                if (foregroundPackage != packageName || !Settings(this@MizanAccessibilityService).armed) return@post
                when (decision) {
                    GuardDecision.Allow -> Unit
                    is GuardDecision.AllowSession -> activePromptPackage = null
                    is GuardDecision.Block -> {
                        activePromptPackage = null
                        showBlock(decision.reason)
                    }
                    is GuardDecision.IntentPrompt -> {
                        if (activePromptPackage != packageName) {
                            activePromptPackage = packageName
                            showIntent(packageName, decision.appName, decision.remainingDailySeconds, decision.sessionLimitMinutes)
                        }
                    }
                }
            }
        }
    }

    private fun showIntent(packageName: String, appName: String, remaining: Int?, sessionLimit: Int?) {
        overlay?.showIntent(
            appName = appName,
            remainingDailySeconds = remaining,
            sessionLimitMinutes = sessionLimit,
            onQuickPass = { beginSession(packageName, 120, true) },
            onUseAllowance = { beginSession(packageName, sessionLimit?.times(60) ?: Int.MAX_VALUE, false) },
            onReturn = {
                activePromptPackage = null
                scope.launch {
                    (application as MizanApplication).database.dao()
                        .recordSelfControlSave(java.time.LocalDate.now().toString())
                }
                goHome()
            }
        )
    }

    private fun beginSession(packageName: String, allowance: Int?, quickPass: Boolean) {
        activePromptPackage = null
        scope.launch {
            val state = GuardEngine.startSession(
                packageName,
                allowance,
                quickPass,
                SystemClock.elapsedRealtime(),
                bootCount()
            )
            (application as MizanApplication).database.dao().saveSessionState(state)
        }
    }

    private fun showBlock(reason: String) {
        overlay?.showBlock(reason) { activePromptPackage = null; goHome() }
    }

    private fun goHome() {
        overlay?.dismiss()
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun bootCount(): Int =
        android.provider.Settings.Global.getInt(contentResolver, android.provider.Settings.Global.BOOT_COUNT, 0)

    private fun isEssentialPackage(packageName: String): Boolean {
        val home = android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        val launcher = packageManager.resolveActivity(
            home,
            android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
        )?.activityInfo?.packageName
        return packageName == this.packageName || packageName == launcher ||
            packageName in setOf(
                "com.android.systemui", "com.android.phone", "com.android.dialer",
                "com.google.android.dialer", "com.android.contacts", "com.google.android.contacts",
                "com.google.android.deskclock", "com.android.deskclock"
            )
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        overlay?.dismiss()
        overlay = null
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    private fun collectTexts(node: AccessibilityNodeInfo, output: MutableList<String>, depth: Int) {
        if (output.size >= 80 || depth >= 12) return
        node.text?.toString()?.takeIf(String::isNotBlank)?.let(output::add)
        node.contentDescription?.toString()?.takeIf(String::isNotBlank)?.let(output::add)
        for (index in 0 until node.childCount) {
            if (output.size >= 80) break
            node.getChild(index)?.let { child ->
                collectTexts(child, output, depth + 1)
                child.recycle()
            }
        }
    }

    companion object {
        @Volatile private var activeService: MizanAccessibilityService? = null
        private val settingsPackages = setOf(
            "com.android.settings", "com.android.packageinstaller", "com.google.android.packageinstaller",
            "com.miui.securitycenter", "com.samsung.android.lool", "com.coloros.safecenter",
            "com.oplus.safecenter", "com.iqoo.secure"
        )
        private val ignoredPackages = setOf(
            "com.android.systemui", "com.android.launcher", "com.google.android.inputmethod.latin"
        )

        fun enforceBlock(packageName: String, reason: String) {
            val service = activeService ?: return
            service.handler.post {
                if (service.foregroundPackage == packageName) service.showBlock(reason)
            }
        }
    }
}
