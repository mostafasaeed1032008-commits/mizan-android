# Mizan Android (ميزان للموبايل) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a standalone Arabic RTL Android APK (`com.mizan.screenguard`, named **ميزان**) that displays an always-on second-by-second floating counter, enforces mindful intent prompts and limits/schedules on distracting apps, protects against tampering via Settings Guard + Device Admin, locks rule relaxations via Friend OTP or online-gated cooldowns, and sends instant alerts and nightly reports to a trusted friend on Telegram.

**Architecture:** Single-module native Android project (`mizan-android/`) in Kotlin + Jetpack Compose (Material 3 RTL) backed by Room (SQLite) + DataStore, a `specialUse` `MonitorForegroundService` driving a 1-second screen-on ticker and `WindowManager` overlays, a `MizanAccessibilityService` for instant foreground detection and Settings Guard, a `MizanDeviceAdminReceiver` for uninstall protection and `lockNow()`, and `WorkManager`/`AlarmManager` for reliable offline Telegram outbox delivery, permission watchdogs, and nightly reports. Pure domain engines (`GuardEngine`, `StrictLockEngine`, `SettingsGuardMatcher`, `TelegramFormatter`, `ClockGuard`) are isolated from Android framework classes so every rule and failure mode is unit-tested on the JVM before building the APK.

**Tech Stack:** Kotlin 2.0.21, Android Gradle Plugin 8.5.2, Gradle 8.7, Jetpack Compose BOM 2024.09.03, Room 2.6.1 (KSP), WorkManager 2.9.1, DataStore Preferences 1.1.1, OkHttp 4.12.0, Kotlinx Serialization JSON 1.7.3, JUnit 4.13.2 + Kotlinx Coroutines Test 1.8.1.

**Spec:** `mizan-android/docs/superpowers/specs/2026-12-05-mizan-android-design.md`

---

## Global Constraints

- Standalone project at `mizan-android/` (no backend dependency on `accountability-app/`); `Application ID = com.mizan.screenguard`, `App Name = ميزان` (fallback `Mizan`).
- `minSdk = 26`, `targetSdk = 34`, `compileSdk = 34`, builds locally with JDK 17 and `%LOCALAPPDATA%\Android\Sdk` (`android-34`, `build-tools 34.0.0`).
- Brand identity reuses `accountability-app/public/logo.png` and dark RTL theme: `#0B0F17` canvas, `#111827` surface, `#162032` elevated card, `#10B981` emerald, `#F59E0B` gold/amber, `#EF4444` red.
- Telegram integration MUST use outbound `POST https://api.telegram.org/bot<token>/sendMessage` ONLY (never `getUpdates`, preventing HTTP 409 conflicts with webhook bots) and plain-text / safely escaped payloads.
- Settings Guard and Strict Lock stay disarmed (`protectionArmed == false`) until onboarding completes and the user arms protection; essential packages (`com.mizan.screenguard`, active launcher, Dialer/Phone/Telecom, Contacts, Clock, SystemUI) are `isSystemProtected = true` and never blocked or classified `DISTRACTING`; Developer Options stay accessible while Android Date & Time settings are guarded.

## Review Focus

1. **Overnight Focus Schedule weekday boundary (`isFocusScheduleActive`):** A schedule like `23:00`–`06:00` enabled only on Friday must evaluate active at Saturday `01:30` by checking yesterday's day-of-week mask for the post-midnight tail — pinned by test in Task 3.
2. **Monotonic clock survival across reboots and manual time rewind (`ClockGuard`):** Rewinding wall-clock time or rebooting mid-cooldown/pending-change must preserve remaining monotonic duration via `bootSessionId` + `elapsedRealtime()` deltas and emit a `TAMPER` alert on `> 2m` jumps — pinned by test in Task 3.
3. **Offline-held Online-Gated Cooldown (`evaluatePendingChanges`):** A pending relaxation whose cooldown timer expires while Airplane Mode is on MUST remain `PENDING` until its linked `COOLDOWN_NOTICE` outbox row reaches `SENT`, then apply on delivery — pinned by tests in Task 4 and Task 5.
4. **Telegram plain-text safety for special characters (`TelegramFormatter`):** App names or user OTP reasons containing `<`, `>`, `&`, `_`, `*`, or `[` must never break `sendMessage` payloads — pinned by test in Task 5.
5. **Settings Guard precision & safety (`SettingsGuardMatcher`):** Opening Developer Options or uninstalling an unrelated app must NOT trigger Settings Guard, while opening Mizan App Info/Uninstall/Accessibility/Usage/Overlay/Admin/Date & Time in Arabic or English MUST trigger `HOME` + `TAMPER` — pinned by test in Task 6.

---

## File Structure Overview

- `mizan-android/settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `app/build.gradle.kts`, `gradle/wrapper/*` — Gradle 8.7 + AGP 8.5.2 + Kotlin 2.0.21 build configuration.
- `mizan-android/app/src/main/AndroidManifest.xml`, `res/xml/accessibility_service_config.xml`, `res/xml/device_admin_policies.xml`, `res/mipmap-*`, `res/drawable/mizan_logo.png`, `res/values/*` — permissions, services, adaptive/legacy icons from `accountability-app/public/logo.png`, RTL strings.
- `mizan-android/app/src/main/java/com/mizan/screenguard/data/`
  - `Models.kt` — enums (`AppCategory`, `ChangeDirection`, `PendingChangeStatus`, `OutboxEventType`, `OutboxStatus`, `OtpStatus`, `GuardDecision`) & JSON payloads.
  - `Entities.kt`, `Daos.kt`, `MizanDatabase.kt` — all 9 Room tables + DAOs.
  - `MizanSettingsStore.kt` — DataStore Preferences wrapper for Telegram, protection arm state, global cap, pill position, nudge/nightly/unlock settings.
  - `StarterAppClassifier.kt` — launchable app discovery, social/video/game auto-classification, system-protected detection.
- `mizan-android/app/src/main/java/com/mizan/screenguard/guard/`
  - `ClockGuard.kt` — monotonic delta computation, reboot survival, `> 2m` wall-clock jump detection.
  - `GuardEngine.kt` — Focus Schedule matching, priority Hard Block evaluation, anti-cycling session & Quick Pass logic.
  - `StrictLockEngine.kt` — tighten vs relax detection, 6-digit SHA-256 OTP creation/verification/5-attempt lockout, 6h-floor / 24h online-gated cooldown scheduling & evaluation.
  - `SettingsGuardMatcher.kt` — pure node-text matcher for Mizan protection screens & Date & Time (excluding Developer Options and non-Mizan apps).
- `mizan-android/app/src/main/java/com/mizan/screenguard/telegram/`
  - `TelegramFormatter.kt` — safe plain-text Arabic formatters for tamper alerts, watchdog, new-app alerts, cooldown notices, OTP requests, and nightly report.
  - `TelegramApiClient.kt` — OkHttp `sendMessage` transport + error mapping.
  - `OutboxManager.kt` — Room enqueue, immediate send attempt, WorkManager scheduling, and `COOLDOWN_NOTICE -> SENT` pending-change hook.
- `mizan-android/app/src/main/java/com/mizan/screenguard/worker/`
  - `OutboxWorker.kt`, `WatchdogWorker.kt`, `NightlyReportWorker.kt`, `NightlyReportScheduler.kt`.
- `mizan-android/app/src/main/java/com/mizan/screenguard/service/`
  - `MonitorForegroundService.kt` — 1s screen-on ticker, `UsageStatsManager` cross-check, midnight rollover, 15s watchdog, nudge vibration trigger.
  - `MizanAccessibilityService.kt` — foreground window tracker, `SettingsGuardMatcher` enforcement, `GLOBAL_ACTION_HOME`/`LOCK_SCREEN`.
  - `MizanDeviceAdminReceiver.kt`, `SystemEventsReceiver.kt` — uninstall protection, `lockNow()`, boot/package-added/time-changed handling.
- `mizan-android/app/src/main/java/com/mizan/screenguard/overlay/`
  - `FloatingPillOverlay.kt`, `GuardOverlayController.kt` — `WindowManager` draggable edge-snapping live pill + full-screen Intent/Block/Unlock/Tamper overlays.
- `mizan-android/app/src/main/java/com/mizan/screenguard/ui/`
  - `theme/Theme.kt`, `MainActivity.kt`, `MainViewModel.kt`, `OnboardingWizardScreen.kt`, `DashboardScreen.kt`, `AppsLimitsScreen.kt`, `SchedulesSettingsScreen.kt`, `StrictLockDialog.kt`.

---

### Task 1: Standalone Gradle Project Scaffold, Brand Assets & Git Init

**Files:**
- Create: `mizan-android/.gitignore`
- Create: `mizan-android/settings.gradle.kts`
- Create: `mizan-android/build.gradle.kts`
- Create: `mizan-android/gradle.properties`
- Create: `mizan-android/local.properties`
- Create: `mizan-android/gradle/wrapper/gradle-wrapper.jar` & `gradle-wrapper.properties`, `gradlew`, `gradlew.bat`
- Create: `mizan-android/app/build.gradle.kts`
- Create: `mizan-android/app/src/main/AndroidManifest.xml`
- Create: `mizan-android/app/src/main/res/values/strings.xml`, `themes.xml`, `colors.xml`
- Create: `mizan-android/app/src/main/res/xml/accessibility_service_config.xml`, `device_admin_policies.xml`
- Create: `mizan-android/app/src/main/res/mipmap-*/ic_launcher*.png`, `res/mipmap-anydpi-v26/ic_launcher*.xml`, `res/drawable/mizan_logo.png`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/ui/theme/Theme.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/ui/MainActivity.kt`
- Test: `mizan-android/app/src/test/java/com/mizan/screenguard/BuildConfigSmokeTest.kt`

**Interfaces:**
- Produces: Buildable Gradle Android application (`com.mizan.screenguard`, `minSdk = 26`, `targetSdk = 34`, `compileSdk = 34`) with `MizanTheme` and `MizanColors` (`Canvas = #0B0F17`, `Surface = #111827`, `Elevated = #162032`, `Emerald = #10B981`, `Gold = #F59E0B`, `Red = #EF4444`) and placeholder `MainActivity`.

- [ ] **Step 1: Initialize standalone git repo and Gradle Wrapper 8.7**
  - Run `git init` inside `mizan-android/` and create `.gitignore` excluding `.gradle/`, `app/build/`, `build/`, `local.properties`, `.idea/`, `*.iml`, `*.apk` (or keep `*.apk` excluded from git while retaining `app/build/outputs/apk/`).
  - Download `gradle-8.7-bin.zip` into `%TEMP%`, unpack transiently, and run `gradle wrapper --gradle-version 8.7` inside `mizan-android/` to generate `gradlew`, `gradlew.bat`, and `gradle/wrapper/*`.
  - Write `local.properties` with `sdk.dir=C\:\\Users\\win10\\AppData\\Local\\Android\\Sdk`.

- [ ] **Step 2: Configure Gradle build scripts with SDK 34-compatible dependencies**
  - Root `build.gradle.kts`: plugins `com.android.application` `8.5.2`, `org.jetbrains.kotlin.android` `2.0.21`, `org.jetbrains.kotlin.plugin.compose` `2.0.21`, `org.jetbrains.kotlin.plugin.serialization` `2.0.21`, `com.google.devtools.ksp` `2.0.21-1.0.28` (`apply false`).
  - `app/build.gradle.kts`: `namespace = "com.mizan.screenguard"`, `applicationId = "com.mizan.screenguard"`, `compileSdk = 34`, `minSdk = 26`, `targetSdk = 34`, `jvmTarget = "17"`, Room KSP, Compose BOM `2024.09.03`, `core-ktx:1.13.1`, `activity-compose:1.9.2`, `lifecycle-runtime-ktx:2.8.6`, `lifecycle-viewmodel-compose:2.8.6`, `navigation-compose:2.8.2`, `room-runtime:2.6.1`, `room-ktx:2.6.1`, `work-runtime-ktx:2.9.1`, `datastore-preferences:1.1.1`, `okhttp:4.12.0`, `kotlinx-serialization-json:1.7.3`, test deps `junit:4.13.2`, `kotlinx-coroutines-test:1.8.1`.

- [ ] **Step 3: Generate Mizan launcher icons and adaptive icon from `accountability-app/public/logo.png`**
  - Run a short Python/Pillow script to export `accountability-app/public/logo.png` cleanly into `res/drawable/mizan_logo.png` (256x256), `mipmap-mdpi` (48), `hdpi` (72), `xhdpi` (96), `xxhdpi` (144), `xxxhdpi` (192) `ic_launcher.png` & `ic_launcher_round.png`, plus `ic_launcher_foreground.png` (padded inside safe zone on `#062E20` adaptive background `res/mipmap-anydpi-v26/ic_launcher.xml`).

- [ ] **Step 4: Write `AndroidManifest.xml`, XML metadata, `MizanTheme`, and smoke test**
  - Manifest declares `android:supportsRtl="true"`, `android:label="@string/app_name"` (`ميزان`), permissions (`PACKAGE_USAGE_STATS`, `SYSTEM_ALERT_WINDOW`, `INTERNET`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`, `VIBRATE`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `QUERY_ALL_PACKAGES`), plus stub declarations/commented or stubbed components once classes exist (in Task 1 declare `MainActivity` only; register services/receivers in Task 6 when their classes exist so Task 1 compiles immediately!).
  - Create `BuildConfigSmokeTest.kt` asserting `BuildConfig.APPLICATION_ID == "com.mizan.screenguard"`.

- [ ] **Step 5: Verify Gradle unit test and debug APK compilation**
  - Run: `.\gradlew.bat testDebugUnitTest assembleDebug` inside `mizan-android/`.
  - Expected: `BUILD SUCCESSFUL` and `app/build/outputs/apk/debug/app-debug.apk` produced.

- [ ] **Step 6: Commit**
  - `git add -A && git commit -m "chore: scaffold mizan-android gradle project and brand assets"`

---

### Task 2: Local Persistence Layer — Room Schema, DAOs, AppSettings & Starter Classifier

**Files:**
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/data/Models.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/data/Entities.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/data/Daos.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/data/MizanDatabase.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/data/MizanSettingsStore.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/data/StarterAppClassifier.kt`
- Test: `mizan-android/app/src/test/java/com/mizan/screenguard/data/StarterAppClassifierTest.kt`

**Interfaces:**
- Consumes: Task 1 project setup.
- Produces:
  - `enum class AppCategory { USEFUL, NEUTRAL, DISTRACTING }`
  - `enum class ChangeDirection { TIGHTEN, RELAX, NOOP }`
  - `enum class OutboxEventType { TAMPER, COOLDOWN_NOTICE, OTP_REQUEST, NIGHTLY_REPORT, WATCHDOG, NEW_APP_INSTALLED }`
  - `enum class OutboxStatus { PENDING, SENT }`
  - `enum class PendingChangeStatus { PENDING, APPLIED, CANCELLED }`
  - `enum class OtpStatus { ACTIVE, USED, LOCKED, EXPIRED }`
  - `@Serializable data class RuleChangePayload(...)`
  - All 9 Room entities (`AppRuleEntity`, `FocusScheduleEntity`, `DailyAppUsageEntity`, `DailySummaryStatsEntity`, `PendingRuleChangeEntity`, `OtpRequestEntity`, `AppSessionStateEntity`, `ClockAnchorEntity`, `TelegramOutboxEntity`) and DAOs (`AppRuleDao`, `FocusScheduleDao`, `UsageDao`, `PendingChangeDao`, `OtpDao`, `SessionStateDao`, `ClockAnchorDao`, `OutboxDao`).
  - `MizanSettingsStore` (`settingsFlow: Flow<MizanSettings>`, suspend setters for token/chatId, armed flag, global cap, intentOnUnlock, nudgeInterval, nightlyTime, pill state).
  - `StarterAppClassifier.classifyInitialApp(packageName: String, appName: String, isSystemProtected: Boolean, androidCategory: Int?): AppRuleEntity`

- [ ] **Step 1: Write failing unit test `StarterAppClassifierTest.kt`**

```kotlin
@Test
fun `protects system packages and classifies social apps as distracting`() {
    val self = StarterAppClassifier.classifyInitialApp("com.mizan.screenguard", "ميزان", true, null)
    assertTrue(self.isSystemProtected)
    assertEquals(AppCategory.NEUTRAL, self.category)

    val fb = StarterAppClassifier.classifyInitialApp("com.facebook.katana", "Facebook", false, null)
    assertEquals(AppCategory.DISTRACTING, fb.category)
    assertEquals(30, fb.dailyLimitMinutes)
    assertEquals(5, fb.sessionLimitMinutes)
    assertEquals(15, fb.cooldownMinutes)

    val unknownVideo = StarterAppClassifier.classifyInitialApp("com.example.clips", "Clips", false, 2 /* CATEGORY_VIDEO */)
    assertEquals(AppCategory.DISTRACTING, unknownVideo.category)

    val wa = StarterAppClassifier.classifyInitialApp("com.whatsapp", "WhatsApp", false, null)
    assertEquals(AppCategory.NEUTRAL, wa.category)
    assertNull(wa.dailyLimitMinutes)
}
```

- [ ] **Step 2: Run test to verify failure**
  - Run: `.\gradlew.bat testDebugUnitTest --tests "com.mizan.screenguard.data.StarterAppClassifierTest"`
  - Expected: FAIL (`Unresolved reference: StarterAppClassifier`).

- [ ] **Step 3: Implement `Models.kt`, `Entities.kt`, `Daos.kt`, `MizanDatabase.kt`, `MizanSettingsStore.kt`, and `StarterAppClassifier.kt`**
  - Include Room `@TypeConverter` for enums; enable `exportSchema = false`; include `MizanDatabase.getInstance(context)` singleton.
  - Ensure `StarterAppClassifier` handles `ApplicationInfo.CATEGORY_*` integer constants cleanly (`CATEGORY_GAME = 0`, `CATEGORY_VIDEO = 2`, `CATEGORY_SOCIAL = 4`, keeping JVM test compatibility without mocking Android Context).

- [ ] **Step 4: Run unit tests + compile**
  - Run: `.\gradlew.bat testDebugUnitTest compileDebugKotlin`
  - Expected: PASS (all tests green, Room KSP generates DAOs cleanly).

- [ ] **Step 5: Commit**
  - `git add -A && git commit -m "feat: add Room schema, DataStore settings, and starter app classifier"`

---

### Task 3: Pure-Kotlin Guard Engine — Schedules, Priority Blocking, Anti-Cycling & Clock Guard

**Files:**
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/guard/ClockGuard.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/guard/GuardEngine.kt`
- Test: `mizan-android/app/src/test/java/com/mizan/screenguard/guard/ClockGuardTest.kt`
- Test: `mizan-android/app/src/test/java/com/mizan/screenguard/guard/GuardEngineTest.kt`

**Interfaces:**
- Consumes: `AppRuleEntity`, `FocusScheduleEntity`, `DailyAppUsageEntity`, `DailySummaryStatsEntity`, `AppSessionStateEntity`, `ClockAnchorEntity` from Task 2.
- Produces:
  - `sealed class GuardDecision`: `AllowSystemOrNonDistracting`, `AllowActiveSession(remainingAllowanceSec: Int, isQuickPass: Boolean)`, `ShowIntentPrompt(appName: String, remainingDailySec: Int?, sessionLimitMinutes: Int?)`, `HardBlock(reasonAr: String, retryAfterEpochMs: Long?)`.
  - `ClockGuard.checkTimeJump(anchor: ClockAnchorEntity?, nowWallMs: Long, nowElapsedMs: Long, bootSessionId: String): ClockCheckResult(jumpDetected: Boolean, deltaSec: Long, elapsedDeltaSinceLastTickMs: Long, updatedAnchor: ClockAnchorEntity)`
  - `GuardEngine.isFocusScheduleActive(schedule: FocusScheduleEntity, now: LocalDateTime): Boolean`
  - `GuardEngine.evaluate(nowWallMs: Long, nowElapsedMs: Long, nowDateTime: LocalDateTime, rule: AppRuleEntity, sessionState: AppSessionStateEntity?, usage: DailyAppUsageEntity?, summary: DailySummaryStatsEntity?, globalDistractingCapMin: Int?, schedules: List<FocusScheduleEntity>): GuardDecision`
  - `GuardEngine.onSessionStarted(packageName: String, allowanceSec: Int?, isQuickPass: Boolean, nowElapsedMs: Long): AppSessionStateEntity`
  - `GuardEngine.onTickConsumed(state: AppSessionStateEntity, rule: AppRuleEntity, nowElapsedMs: Long, nowWallMs: Long): SessionTickOutcome(updatedState: AppSessionStateEntity, hitAllowanceLimit: Boolean)`
  - `GuardEngine.onAppExited(state: AppSessionStateEntity, nowElapsedMs: Long): AppSessionStateEntity`

- [ ] **Step 1: Write failing tests in `ClockGuardTest.kt` and `GuardEngineTest.kt`**

```kotlin
// ClockGuardTest
@Test
fun `detects wall-clock rewind jump on same boot and preserves reboot continuity`() {
    val anchor = ClockAnchorEntity(id = 1, lastWallClockMs = 1_000_000L, lastElapsedRealtimeMs = 10_000L, bootSessionId = "boot-1")
    val rewind = ClockGuard.checkTimeJump(anchor, nowWallMs = 1_000_000L - 10_800_000L, nowElapsedMs = 11_000L, bootSessionId = "boot-1")
    assertTrue(rewind.jumpDetected)
    assertEquals(-10_800L, rewind.deltaSec)

    val reboot = ClockGuard.checkTimeJump(anchor, nowWallMs = 1_300_000L, nowElapsedMs = 2_000L, bootSessionId = "boot-2")
    assertFalse(reboot.jumpDetected)
}

// GuardEngineTest
@Test
fun `overnight schedule on friday remains active saturday early morning`() {
    val friBit = 1 shl (DayOfWeek.FRIDAY.value - 1)
    val schedule = FocusScheduleEntity(1, "تركيز", startMinuteOfDay = 23 * 60, endMinuteOfDay = 6 * 60, daysOfWeekMask = friBit, enabled = true)
    assertTrue(GuardEngine.isFocusScheduleActive(schedule, LocalDateTime.of(2026, 12, 5, 1, 30))) // Saturday 01:30
    assertFalse(GuardEngine.isFocusScheduleActive(schedule, LocalDateTime.of(2026, 12, 5, 7, 0)))
}

@Test
fun `early exit retains consumed session seconds until cooldown elapses`() {
    val rule = AppRuleEntity("com.facebook.katana", "Facebook", AppCategory.DISTRACTING, dailyLimitMinutes = 30, sessionLimitMinutes = 5, cooldownMinutes = 15, isSystemProtected = false)
    val started = GuardEngine.onSessionStarted(rule.packageName, allowanceSec = 300, isQuickPass = false, nowElapsedMs = 10_000L)
    val ticked = GuardEngine.onTickConsumed(started.copy(activeSessionConsumedSec = 99), rule, nowElapsedMs = 110_000L, nowWallMs = 2_000_000L)
    assertFalse(ticked.hitAllowanceLimit)
    val exited = GuardEngine.onAppExited(ticked.updatedState, nowElapsedMs = 110_000L)
    val decisionQuickReturn = GuardEngine.evaluate(2_030_000L, 140_000L, LocalDateTime.of(2026, 12, 5, 12, 0), rule, exited, null, null, null, emptyList())
    assertEquals(GuardDecision.AllowActiveSession(remainingAllowanceSec = 200, isQuickPass = false), decisionQuickReturn)
}
```
  - Also assert in `GuardEngineTest`: `isSystemProtected = true` always returns `AllowSystemOrNonDistracting`; Focus Schedule beats Daily Limit beats Session Cooldown; global distracting budget blocks a second distracting app; Quick Pass `120s` hitting 0 sets `cooldownUntilElapsedMs` (`cooldownMinutes ?: 15` minutes) and triggers `HardBlock`.

- [ ] **Step 2: Run tests to verify failure**
  - Run: `.\gradlew.bat testDebugUnitTest --tests "com.mizan.screenguard.guard.*"`
  - Expected: FAIL (`Unresolved reference: ClockGuard`, `GuardEngine`).

- [ ] **Step 3: Implement `ClockGuard.kt` and `GuardEngine.kt`**
  - Use `java.time.LocalDateTime` / `DayOfWeek` bitmask (`1 shl (dayOfWeek.value - 1)`, Monday=bit 0 .. Sunday=bit 6) and explicitly check previous day's bit when `endMinuteOfDay < startMinuteOfDay` and `currentMinute < endMinuteOfDay`.
  - Use pure functions taking explicit timestamps so no `System.currentTimeMillis()` or `SystemClock` calls pollute unit tests.

- [ ] **Step 4: Run tests to verify pass**
  - Run: `.\gradlew.bat testDebugUnitTest --tests "com.mizan.screenguard.guard.*"`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add -A && git commit -m "feat: add ClockGuard and GuardEngine with overnight schedules and anti-cycling"`

---

### Task 4: Strict Lock Engine — Tighten/Relax Rules, Friend OTP & Online-Gated Cooldowns

**Files:**
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/guard/StrictLockEngine.kt`
- Test: `mizan-android/app/src/test/java/com/mizan/screenguard/guard/StrictLockEngineTest.kt`

**Interfaces:**
- Consumes: `RuleChangePayload`, `PendingRuleChangeEntity`, `OtpRequestEntity`, `OutboxStatus`, `AppCategory`, `ChangeDirection` from Task 2.
- Produces:
  - `StrictLockEngine.classifyAppRuleChange(oldRule: AppRuleEntity, newCategory: AppCategory, newDailyMin: Int?, newSessionMin: Int?, newCooldownMin: Int?): ChangeDirection`
  - `StrictLockEngine.classifyFocusScheduleChange(isDeleteOrDisable: Boolean, oldWindow: FocusScheduleEntity?, newWindow: FocusScheduleEntity?): ChangeDirection`
  - `StrictLockEngine.classifyGlobalSettingChange(settingKey: String, oldVal: Int?, newVal: Int?): ChangeDirection` (handles global cap, `intentOnUnlock`, `nudgeInterval`, `protectionArmed`, `telegramCredentials`)
  - `StrictLockEngine.createOtpChallenge(changeType: String, payloadJson: String, descriptionAr: String, reasonAr: String, nowWallMs: Long, nowElapsedMs: Long, rawOtp: String = generate6DigitOtp()): OtpChallengeCreation(entity: OtpRequestEntity, telegramMessageText: String)`
  - `StrictLockEngine.verifyOtpAttempt(request: OtpRequestEntity, candidateOtp: String, nowElapsedMs: Long): OtpVerificationResult`
  - `StrictLockEngine.scheduleCooldownChange(id: Long, changeType: String, payloadJson: String, descriptionAr: String, isHighSecurityChange: Boolean, nowWallMs: Long, zoneId: ZoneId, noticeOutboxId: Long): PendingRuleChangeEntity`
  - `StrictLockEngine.tickPendingChangesMonotonic(pending: List<PendingRuleChangeEntity>, elapsedDeltaMs: Long): List<PendingRuleChangeEntity>`
  - `StrictLockEngine.findReadyToApply(pending: List<PendingRuleChangeEntity>, outboxStatusById: Map<Long, OutboxStatus>, nowWallMs: Long): List<PendingRuleChangeEntity>`

- [ ] **Step 1: Write failing tests in `StrictLockEngineTest.kt`**

```kotlin
@Test
fun `online-gated cooldown respects 6h floor and blocks application while outbox pending`() {
    val zone = ZoneId.of("Africa/Cairo")
    val lateNightMs = ZonedDateTime.of(2026, 12, 5, 23, 55, 0, 0, zone).toInstant().toEpochMilli()
    val pending = StrictLockEngine.scheduleCooldownChange(
        id = 1L, changeType = "APP_RULE", payloadJson = "{}", descriptionAr = "زيادة حد فيسبوك",
        isHighSecurityChange = false, nowWallMs = lateNightMs, zoneId = zone, noticeOutboxId = 99L
    )
    assertTrue(pending.effectiveAtEpochMs >= lateNightMs + 6 * 3_600_000L)
    val ticked = StrictLockEngine.tickPendingChangesMonotonic(listOf(pending), elapsedDeltaMs = 7 * 3_600_000L)
    val stillBlockedOffline = StrictLockEngine.findReadyToApply(ticked, mapOf(99L to OutboxStatus.PENDING), lateNightMs + 7 * 3_600_000L)
    assertTrue(stillBlockedOffline.isEmpty())
    val readyOnceSent = StrictLockEngine.findReadyToApply(ticked, mapOf(99L to OutboxStatus.SENT), lateNightMs + 7 * 3_600_000L)
    assertEquals(1, readyOnceSent.size)
}
```
  - Also assert: `classifyAppRuleChange` marks `30 -> 20` as `TIGHTEN`, `30 -> 45` or `DISTRACTING -> NEUTRAL` as `RELAX`; `disarm`/`telegramCredentials` schedule `24h` cooldown; `verifyOtpAttempt` rejects expired (`> 15m` monotonic) and locks on 5th wrong guess.

- [ ] **Step 2: Run test to verify failure**
  - Run: `.\gradlew.bat testDebugUnitTest --tests "com.mizan.screenguard.guard.StrictLockEngineTest"`
  - Expected: FAIL (`Unresolved reference: StrictLockEngine`).

- [ ] **Step 3: Implement `StrictLockEngine.kt`**
  - Hash OTP with `MessageDigest.getInstance("SHA-256")` + request salt/timestamp; use `SecureRandom` for default 6-digit generation.

- [ ] **Step 4: Run test to verify pass**
  - Run: `.\gradlew.bat testDebugUnitTest --tests "com.mizan.screenguard.guard.StrictLockEngineTest"`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add -A && git commit -m "feat: add StrictLockEngine with OTP verification and online-gated cooldowns"`

---

### Task 5: Telegram Formatter, Outbound API Client, Offline Outbox & Nightly Report Builder

**Files:**
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/telegram/TelegramFormatter.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/telegram/TelegramApiClient.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/telegram/OutboxManager.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/telegram/PendingChangeApplier.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/worker/OutboxWorker.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/worker/NightlyReportWorker.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/worker/NightlyReportScheduler.kt`
- Test: `mizan-android/app/src/test/java/com/mizan/screenguard/telegram/TelegramFormatterTest.kt`
- Test: `mizan-android/app/src/test/java/com/mizan/screenguard/telegram/OutboxManagerTest.kt`

**Interfaces:**
- Consumes: DAOs + `MizanSettingsStore` (Task 2), `StrictLockEngine.findReadyToApply` (Task 4).
- Produces:
  - `TelegramFormatter`: `formatTamperAlert`, `formatWatchdogAlert`, `formatNewAppAlert`, `formatCooldownNotice`, `formatNightlyReport(summary, topApps, pendingCount, dateKey)`, `formatTestMessage`, `buildSendMessageJson(chatId, text)`.
  - `interface TelegramTransport { suspend fun sendMessage(botToken: String, chatId: String, text: String): TelegramSendResult }`
  - `OkHttpTelegramClient : TelegramTransport` (outbound `POST /bot<token>/sendMessage` plain text JSON, no `parse_mode` so zero markdown/HTML failures).
  - `OutboxManager` (depends on `OutboxDao`, `PendingChangeDao`, `MizanSettingsStore`, `TelegramTransport`, `PendingChangeApplier` — injectable for JVM tests): `enqueueAndTryFlush(...)`, `flushPendingOutbox()`.
  - `PendingChangeApplier`: applies `RuleChangePayload` JSON cleanly to Room/DataStore once unlocked (via OTP or online-gated cooldown).

- [ ] **Step 1: Write failing tests `TelegramFormatterTest.kt` and `OutboxManagerTest.kt`**

```kotlin
// TelegramFormatterTest
@Test
fun `formats plain text safely with special characters and full nightly stats`() {
    val msg = TelegramFormatter.formatNewAppAlert("Test & <Live> *App*_[1]", AppCategory.DISTRACTING, "14:22", "2026-12-05")
    assertTrue(msg.contains("Test & <Live> *App*_[1]"))
    val json = TelegramFormatter.buildSendMessageJson("12345", msg)
    assertFalse(json.contains("\"parse_mode\""))

    val report = TelegramFormatter.formatNightlyReport(
        summary = DailySummaryStatsEntity("2026-12-05", 7325, 1800, 1200, 4325, 29, 4, 960, "YouTube", 1, false),
        topApps = listOf("YouTube" to 2400, "Facebook" to 1925),
        pendingCount = 1,
        dateKey = "2026-12-05"
    )
    assertTrue(report.contains("02:02:05"))
    assertTrue(report.contains("29"))
    assertTrue(report.contains("YouTube"))
}

// OutboxManagerTest
@Test
fun `retains pending status offline and applies linked cooldown change once sent`() = runTest {
    // Fake transport fails first, then succeeds; assert OutboxStatus flips PENDING -> SENT and applier callback runs.
}
```

- [ ] **Step 2: Run tests to verify failure**
  - Run: `.\gradlew.bat testDebugUnitTest --tests "com.mizan.screenguard.telegram.*"`
  - Expected: FAIL.

- [ ] **Step 3: Implement `TelegramFormatter.kt`, `TelegramApiClient.kt`, `OutboxManager.kt`, `OutboxWorker.kt`, `NightlyReportWorker.kt`, `NightlyReportScheduler.kt`**
  - `OutboxWorker` uses `NetworkType.CONNECTED` constraint + exponential backoff.
  - `NightlyReportScheduler` schedules daily alarm via `AlarmManager.setAndAllowWhileIdle` (falling back safely if exact alarms aren't permitted) plus a daily periodic `WorkManager` safety net (`NightlyReportWorker`) checking `nightlyReportSent == false` after scheduled hour (including catch-up for yesterday if phone was off overnight!).

- [ ] **Step 4: Run tests to verify pass**
  - Run: `.\gradlew.bat testDebugUnitTest --tests "com.mizan.screenguard.telegram.*"`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add -A && git commit -m "feat: add Telegram plain-text formatter, offline outbox worker, and nightly report scheduler"`

---

### Task 6: Settings Guard Matcher, Android Services, Device Admin & System Receivers

**Files:**
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/guard/SettingsGuardMatcher.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/service/MizanDeviceAdminReceiver.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/service/MizanAccessibilityService.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/service/SystemEventsReceiver.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/service/MonitorForegroundService.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/worker/WatchdogWorker.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/service/PermissionStatusHelper.kt`
- Modify: `mizan-android/app/src/main/AndroidManifest.xml` (register `MonitorForegroundService` with `specialUse`, `MizanAccessibilityService`, `MizanDeviceAdminReceiver`, `SystemEventsReceiver` for `BOOT_COMPLETED` / `PACKAGE_ADDED` / `TIME_CHANGED` / `TIMEZONE_CHANGED`)
- Test: `mizan-android/app/src/test/java/com/mizan/screenguard/guard/SettingsGuardMatcherTest.kt`

**Interfaces:**
- Consumes: `GuardEngine`, `ClockGuard`, `StrictLockEngine`, `OutboxManager`, `StarterAppClassifier`, `NightlyReportScheduler`.
- Produces:
  - `SettingsGuardMatcher.detectTamperScreen(packageName: String, visibleTexts: List<String>): TamperMatch?` (returns `TamperMatch(reasonAr: String, targetKey: String)` or `null`).
  - `MizanAccessibilityService.triggerHome()` (used by `GuardOverlayController`).
  - `PermissionStatusHelper.snapshot(context): PermissionSnapshot(usageAccess, overlay, accessibility, deviceAdmin, notifications, batteryIgnored)`
  - Live `MonitorForegroundService` exposing `StateFlow<LiveMonitorUiState>` (today total seconds, active session seconds, active app name/category, pickups, selfControlSaves, activeGuardOverlayState) so `DashboardScreen` and overlays stay seamlessly synchronized.

- [ ] **Step 1: Write failing tests in `SettingsGuardMatcherTest.kt`**

```kotlin
@Test
fun `guards mizan settings and date-time while allowing developer options and unrelated uninstalls`() {
    assertNull(SettingsGuardMatcher.detectTamperScreen("com.android.settings", listOf("Developer options", "USB debugging")))
    assertNull(SettingsGuardMatcher.detectTamperScreen("com.android.settings", listOf("خيارات المطور", "تصحيح أخطاء USB")))
    assertNull(SettingsGuardMatcher.detectTamperScreen("com.google.android.packageinstaller", listOf("هل تريد إلغاء تثبيت واتساب؟", "إلغاء التثبيت")))

    assertNotNull(SettingsGuardMatcher.detectTamperScreen("com.android.settings", listOf("معلومات التطبيق", "ميزان", "إيقاف إجباري")))
    assertNotNull(SettingsGuardMatcher.detectTamperScreen("com.google.android.packageinstaller", listOf("Mizan", "Do you want to uninstall this app?")))
    assertNotNull(SettingsGuardMatcher.detectTamperScreen("com.android.settings", listOf("إمكانية الوصول", "ميزان")))
    assertNotNull(SettingsGuardMatcher.detectTamperScreen("com.android.settings", listOf("التاريخ والوقت", "تعيين الوقت تلقائياً")))
}
```

- [ ] **Step 2: Run test to verify failure**
  - Run: `.\gradlew.bat testDebugUnitTest --tests "com.mizan.screenguard.guard.SettingsGuardMatcherTest"`
  - Expected: FAIL.

- [ ] **Step 3: Implement `SettingsGuardMatcher.kt`, `PermissionStatusHelper.kt`, `MizanDeviceAdminReceiver.kt`, `MizanAccessibilityService.kt`, `SystemEventsReceiver.kt`, `MonitorForegroundService.kt`, `WatchdogWorker.kt`, and update `AndroidManifest.xml`**
  - In `MizanAccessibilityService`: extract up to 80 `AccessibilityNodeInfo` text/contentDesc items safely (recycling nodes or avoiding leaks on API 26–34), ignore transient IME/StatusBar/Dialog packages without clearing distracting session pass, throttle Settings Guard hits (`10s` per `targetKey`), execute `GLOBAL_ACTION_HOME`, show tamper banner, and call `OutboxManager.enqueueAndTryFlush(TAMPER, ...)`.
  - In `MonitorForegroundService`:
    - Runs `START_STICKY` foreground notification (`MIZAN_MONITOR_CHANNEL`).
    - 1-second loop while `PowerManager.isInteractive == true`: checks `ClockGuard`, cross-checks `UsageStatsManager.queryEvents` every 5s, increments Room/buffered usage counters, runs `GuardEngine.evaluate` & `GuardEngine.onTickConsumed`, fires vibration/pill pulse on `nudgeIntervalMinutes` multiples, evaluates midnight rollover + `PendingChangeApplier` + `PermissionStatusHelper` watchdog every 15s (only reporting permission loss once per drop while `protectionArmed == true`).
  - Register `WatchdogWorker` every 15m (`PeriodicWorkRequest`) to restart `MonitorForegroundService` if killed and alert on missing permissions.

- [ ] **Step 4: Run unit tests + compileDebugKotlin**
  - Run: `.\gradlew.bat testDebugUnitTest compileDebugKotlin`
  - Expected: PASS.

- [ ] **Step 5: Commit**
  - `git add -A && git commit -m "feat: add SettingsGuardMatcher, AccessibilityService, DeviceAdmin, and MonitorForegroundService"`

---

### Task 7: Floating Pill Overlay & Full-Screen Guard / Intent Overlays

**Files:**
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/overlay/FloatingPillOverlay.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/overlay/GuardOverlayController.kt`
- Modify: `mizan-android/app/src/main/java/com/mizan/screenguard/service/MonitorForegroundService.kt` (bind `FloatingPillOverlay` & `GuardOverlayController` lifecycle to ticker + screen on/off + accessibility callbacks)

**Interfaces:**
- Consumes: `GuardDecision`, `MizanSettingsStore` (`floatingPillX/Y/Compact`), `MonitorForegroundService` live state, `DevicePolicyManager.lockNow()`, `MizanAccessibilityService.triggerHome()`.
- Produces:
  - `FloatingPillOverlay`: `show()`, `hide()`, `update(sessionSeconds, todayTotalSeconds, category, limitRatio, isQuickPass, nudgePulse)`, draggable + snap-to-edge + persisted position, single-tap launches `MainActivity`, double-tap toggles Compact (`⏱ 04:38`) / Expanded (`⏱ 00:04:38 | اليوم 2س 14د`).
  - `GuardOverlayController`: `showHardBlock(reasonAr, retryTimeStr, onGoHome)`, `showDistractingIntentPrompt(appName, remainingDailySec, sessionLimitMinutes, onQuickPass, onNormalSession, onGoHome)`, `showUnlockIntentPrompt(onQuickTask, onFiveMinBrowse, onLockScreen)`, `showTamperBanner(messageAr)`, `dismiss()`. Intercepts hardware Back key cleanly while displayed.

- [ ] **Step 1: Implement `FloatingPillOverlay.kt`**
  - Uses `WindowManager.LayoutParams` (`TYPE_APPLICATION_OVERLAY`, `FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_IN_SCREEN`, `PixelFormat.TRANSLUCENT`) with programmatic RTL-safe rounded pill View/Canvas + emerald/slate/amber/red visual states and subtle scale/glow pulse on nudge ticks.
  - Handles `MotionEvent` drag vs single-tap vs double-tap (`GestureDetector`), snapping X to left or right screen edge on release and saving to `MizanSettingsStore`.

- [ ] **Step 2: Implement `GuardOverlayController.kt` and wire into `MonitorForegroundService.kt`**
  - Uses focusable full-screen `WindowManager` overlay (overriding `dispatchKeyEvent` for `KeyEvent.KEYCODE_BACK` so Back doesn't dismiss Hard Block or Intent Prompt!) styled in Mizan's `#0B0F17` + emerald/gold/red theme with clear Arabic copy.
  - Wire `MonitorForegroundService` to show/update/hide both overlays safely on the Android main `Looper` (`Handler(Looper.getMainLooper())`), verifying `Settings.canDrawOverlays(context)` before every `addView` call so missing overlay permission never crashes the service.

- [ ] **Step 3: Build & verify tests**
  - Run: `.\gradlew.bat testDebugUnitTest assembleDebug`
  - Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 4: Commit**
  - `git add -A && git commit -m "feat: add WindowManager FloatingPillOverlay and GuardOverlayController"`

---

### Task 8: Jetpack Compose Arabic RTL UI Screens & End-to-End APK Verification

**Files:**
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/ui/MainViewModel.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/ui/OnboardingWizardScreen.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/ui/DashboardScreen.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/ui/AppsLimitsScreen.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/ui/SchedulesSettingsScreen.kt`
- Create: `mizan-android/app/src/main/java/com/mizan/screenguard/ui/StrictLockDialog.kt`
- Modify: `mizan-android/app/src/main/java/com/mizan/screenguard/ui/MainActivity.kt`

**Interfaces:**
- Consumes: `MizanDatabase` DAOs, `MizanSettingsStore`, `MonitorForegroundService` live state + `StarterAppClassifier`, `StrictLockEngine`, `OutboxManager`, `TelegramApiClient`, `PermissionStatusHelper`, `NightlyReportScheduler`.
- Produces: Complete 4-screen Arabic RTL Compose app matching Mizan's dark emerald/gold identity with `mizan_logo` header, integrated `StrictLockDialog` on every protected edit, and final buildable APK (`mizan-android/app/build/outputs/apk/debug/app-debug.apk` + signed local APK copy).

- [ ] **Step 1: Implement `MainViewModel.kt` and `StrictLockDialog.kt`**
  - ViewModel exposes live `StateFlow`s from Room + `MizanSettingsStore` + `MonitorForegroundService`, handles permission snapshot refresh on `ON_RESUME`, handles starter app sync, Telegram live test send, tighten-vs-relax routing into `StrictLockDialog` (Friend OTP input/verify with error/lockout feedback OR Online-Gated Cooldown scheduling with instant notice enqueue).

- [ ] **Step 2: Implement `OnboardingWizardScreen.kt` (Permissions + Telegram Setup + Arm Lock)**
  - Displays Mizan logo + Arabic mission tagline, live status cards (`✅ مفعّل` / `❌ مطلوب`) + deep-link buttons for Usage Access, Overlay, Accessibility, Device Admin, Notifications, Battery Exemption.
  - Telegram Bot Token & Friend Chat ID fields + clear `@BotFather` / `@userinfobot` guidance + **"إرسال رسالة تجريبية لصاحبك"** button.
  - **"تفعيل القفل والحماية"** CTA enabled once core permissions + verified Telegram send are done (also allows entering dashboard in preview mode before arming, with clear banner).

- [ ] **Step 3: Implement `DashboardScreen.kt`, `AppsLimitsScreen.kt`, `SchedulesSettingsScreen.kt`, and `MainActivity.kt` navigation**
  - Enforce `LayoutDirection.Rtl` via `CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl)` across the entire Compose tree.
  - `DashboardScreen`: live ticking second-by-second total clock, pickups count, self-control saves, protection armed badge, Useful/Neutral/Distracting breakdown bar, top apps today with remaining daily balance bars, and pending rule changes banner with "إلغاء الطلب".
  - `AppsLimitsScreen`: search box, category filter tabs, global daily distracting budget editor, per-app category toggle + daily/session/cooldown editor routed through `StrictLockDialog` when armed & relaxed.
  - `SchedulesSettingsScreen`: Focus Windows CRUD (label, start/end time picker, weekday toggles including overnight support), Unlock Intent Prompt toggle, Nudge interval chips (`إيقاف / 2د / 5د / 10د`), Nightly Report time picker, Telegram credential editor (Strict Lock protected), and Disarm Protection button (Strict Lock protected).

- [ ] **Step 4: Run full unit test suite + Gradle Lint + Debug APK build**
  - Run: `.\gradlew.bat testDebugUnitTest lintDebug assembleDebug` inside `mizan-android/`.
  - Expected: All JVM unit tests pass, zero critical lint errors, and `app/build/outputs/apk/debug/app-debug.apk` builds cleanly. Also verify APK contents (`aapt2 dump badging` / `apkanalyzer` or `zipinfo` via `build-tools/34.0.0/aapt2.exe`) confirm `package: name='com.mizan.screenguard'`, `application-label:'ميزان'`, and `uses-permission` declarations!

- [ ] **Step 5: Commit**
  - `git add -A && git commit -m "feat: complete Mizan Android Compose RTL screens and verify APK build"`
