package com.mizan.screenguard.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.mizan.screenguard.MizanApplication
import com.mizan.screenguard.data.AppCategory
import com.mizan.screenguard.data.AppRuleEntity
import com.mizan.screenguard.data.FocusWindow
import com.mizan.screenguard.data.RuleSnapshot
import com.mizan.screenguard.data.Settings
import com.mizan.screenguard.data.StarterAppClassifier
import com.mizan.screenguard.guard.GuardDecision
import com.mizan.screenguard.guard.GuardEngine
import com.mizan.screenguard.guard.SettingsGuardMatcher
import com.mizan.screenguard.notify.MizanNotifier
import com.mizan.screenguard.overlay.BlockScreenContent
import com.mizan.screenguard.overlay.GuardOverlayController
import com.mizan.screenguard.telegram.AccountabilityMessages
import com.mizan.screenguard.telegram.FriendReporter
import com.mizan.screenguard.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

class MizanAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: GuardOverlayController? = null
    private var foregroundPackage: String? = null
    private var activeBlockPackage: String? = null
    private val lastGuardEvaluation = mutableMapOf<String, Long>()
    private val lastTamperAlert = mutableMapOf<String, Long>()
    private var launcherPackage: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        overlay = GuardOverlayController(this)
        launcherPackage = defaultLauncherPackage()
        activeService = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val settings = Settings(this)
        if (!settings.armed) {
            overlay?.dismiss()
            activeBlockPackage = null
            return
        }
        val packageName = event.packageName?.toString() ?: return
        if (packageName == this.packageName) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            foregroundPackage = packageName
            if (activeBlockPackage != null &&
                packageName != activeBlockPackage &&
                isTrackable(packageName)
            ) {
                overlay?.dismiss()
                activeBlockPackage = null
            }
        }

        if (packageName in settingsPackages) {
            inspectForTamper(event, packageName)
            return
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            packageName !in ignoredPackages &&
            isTrackable(packageName)
        ) {
            evaluateDistraction(packageName)
        }
    }

    private fun inspectForTamper(event: AccessibilityEvent, packageName: String) {
        val texts = ArrayList<String>(80)
        event.text.mapNotNullTo(texts) { it?.toString() }
        event.source?.let {
            collectTexts(it, texts, 0)
            it.recycle()
        }
        val match = SettingsGuardMatcher.detect(packageName, texts) ?: return
        val now = System.currentTimeMillis()
        if (now - (lastTamperAlert[match.targetKey] ?: 0L) < 10_000L) return
        lastTamperAlert[match.targetKey] = now
        goHome()
        val settings = Settings(this)
        scope.launch {
            val dao = (application as MizanApplication).database.dao()
            dao.recordTamperAttempt(LocalDate.now().toString())
            if (settings.alertOnTamper) {
                FriendReporter.notifyFriend(
                    this@MizanAccessibilityService,
                    "TAMPER",
                    AccountabilityMessages.tamper(settings, match.reason)
                )
            }
        }
        MizanNotifier.alert(this, 200, "محاولة عبث مسجّلة", match.reason)
    }

    private fun evaluateDistraction(packageName: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - (lastGuardEvaluation[packageName] ?: 0L) < 900L) return
        lastGuardEvaluation[packageName] = now
        scope.launch {
            val dao = (application as MizanApplication).database.dao()
            val rule = dao.rule(packageName) ?: createRule(packageName)?.also { dao.saveRule(it) }
                ?: return@launch
            if (rule.isSystemProtected || rule.category != AppCategory.DISTRACTING) return@launch
            val settings = Settings(this@MizanAccessibilityService)
            if (!settings.armed) return@launch
            val dateKey = LocalDate.now().toString()
            val used = dao.distractingSeconds(dateKey) ?: 0L
            val windows = dao.schedules().map {
                FocusWindow(it.label, it.startMinuteOfDay, it.endMinuteOfDay, it.daysOfWeekMask, it.enabled)
            }
            val decision = GuardEngine.evaluate(
                rule = RuleSnapshot(rule.packageName, rule.appName, rule.category, rule.isSystemProtected),
                distractingUsedSeconds = used,
                dailyLimitMinutes = settings.dailyDistractingLimitMinutes,
                now = LocalDateTime.now(),
                windows = windows
            )
            if (decision !is GuardDecision.Block) return@launch
            handler.post {
                if (foregroundPackage != packageName || !Settings(this@MizanAccessibilityService).armed) return@post
                showBlock(packageName, rule, used, decision.reason)
            }
        }
    }

    private fun showBlock(packageName: String, rule: AppRuleEntity, usedSeconds: Long, reason: String) {
        if (activeBlockPackage == packageName && overlay?.isShowing() == true) return
        activeBlockPackage = packageName
        val settings = Settings(this)
        overlay?.showBlock(
            content = BlockScreenContent(
                appName = rule.appName,
                reason = reason,
                usedSeconds = usedSeconds,
                limitMinutes = settings.dailyDistractingLimitMinutes,
                friendName = AccountabilityMessages.friend(settings),
                ownerName = AccountabilityMessages.owner(settings)
            ),
            onReturn = {
                activeBlockPackage = null
                scope.launch {
                    (application as MizanApplication).database.dao()
                        .recordSelfControlSave(LocalDate.now().toString())
                }
                goHome()
            },
            onRequestException = {
                activeBlockPackage = null
                overlay?.dismiss()
                startActivity(
                    Intent(this, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(MainActivity.EXTRA_OPEN_SETTINGS, true)
                )
            }
        )
    }

    private suspend fun showBlockFromEnforcement(packageName: String, reason: String) {
        val dao = (application as MizanApplication).database.dao()
        val rule = dao.rule(packageName) ?: createRule(packageName) ?: return
        val used = dao.distractingSeconds(LocalDate.now().toString()) ?: 0L
        handler.post {
            if (foregroundPackage != packageName || !Settings(this@MizanAccessibilityService).armed) return@post
            showBlock(packageName, rule, used, reason)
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

    private fun goHome() {
        overlay?.dismiss()
        activeBlockPackage = null
        performGlobalAction(GLOBAL_ACTION_HOME)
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
        @Volatile
        private var activeService: MizanAccessibilityService? = null

        private val settingsPackages = setOf(
            "com.android.settings", "com.android.packageinstaller", "com.google.android.packageinstaller",
            "com.miui.securitycenter", "com.samsung.android.lool", "com.coloros.safecenter",
            "com.oplus.safecenter", "com.iqoo.secure", "com.samsung.android.settings"
        )
        private val ignoredPackages = setOf(
            "com.android.systemui", "com.android.launcher", "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard"
        )
        private val essentialPackages = setOf(
            "com.android.phone", "com.android.dialer", "com.google.android.dialer",
            "com.android.contacts", "com.google.android.contacts",
            "com.google.android.deskclock", "com.android.deskclock",
            "com.samsung.android.dialer", "com.samsung.android.contacts"
        )

        fun enforceBlock(packageName: String, reason: String) {
            val service = activeService ?: return
            service.scope.launch { service.showBlockFromEnforcement(packageName, reason) }
        }
    }
}
