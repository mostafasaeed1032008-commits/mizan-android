# ميزان للموبايل (Mizan Screen Guard) — Android APK Design Specification

**Date:** 2026-12-05  
**Target Path:** `mizan-android/` (standalone Android project alongside `accountability-app/`)  
**Application ID:** `com.mizan.screenguard`  
**App Display Name:** `ميزان` (Arabic) / `Mizan` (fallback)  
**Brand & Visual Identity:** Reuses the `accountability-app` logo (`accountability-app/public/logo.png`) and dark emerald/gold palette (`#0B0F17` canvas, `#111827` surface, `#162032` elevated card, `#10B981` emerald, `#F59E0B` gold/amber, `#EF4444` red, Arabic RTL UI).

---

## 1. Intent & Why

The user wants a **standalone Android APK** that keeps them constantly conscious of the value of every passing second while holding their phone. Whenever they are away from their laptop, the phone stays in their hand continuously; underestimating single seconds causes seconds to quietly compound into wasted minutes and hours.

The app solves this through four reinforcing pillars:
1. **Continuous Second-by-Second Visibility:** An always-on floating pill counter visible above every app while the screen is unlocked, counting the active session second-by-second alongside today's total screen time and changing color when entering distracting apps.
2. **Mindful Friction Before Entering Distractions:** An intent check when opening distracting apps (asking whether it is a 2-minute quick task, bounded browsing, or a decision to put the phone down), plus periodic nudges during continuous distracting use.
3. **Hard Limits & Time-Window Blocking:** Per-app daily limits, optional shared distracting budget, per-session limits with mandatory cooldown breaks, and scheduled Focus Windows when distracting apps are completely blocked regardless of remaining daily balance.
4. **Tamper-Proof Friend Accountability via Telegram:** Direct outbound Telegram alerts to a trusted friend when the user attempts to open Android protection/uninstall/date-time settings or revoke permissions, strict locking on rule relaxations (requiring either a Friend OTP sent over Telegram or an online-verified cooldown), an offline outbox queue so disabling internet cannot suppress alerts or unlock cooldowns, and an automated nightly Telegram summary report.

---

## 2. Goals, Non-Goals, and Anti-Goals

### Goals
- Build a standalone, installable debug/release-signed `.apk` locally using the machine's existing JDK 17 and Android SDK 34 (`C:\Users\win10\AppData\Local\Android\Sdk`).
- Provide accurate foreground screen time tracking (`UsageStatsManager` + `AccessibilityService` + 1-second foreground service clock) and daily phone pickup counting.
- Classify installed launchable apps into **مفيد (Useful)**, **محايد (Neutral)**, and **مشتّت (Distracting)**, keeping Useful apps free of distraction penalties and blocking/nudging Distracting apps.
- Render a compact, draggable, edge-snapping floating overlay pill (`SYSTEM_ALERT_WINDOW`) that stays out of the way of touches outside its bounds while displaying live seconds and total daily time.
- Enforce **Settings Guard** (`AccessibilityService`) + **Device Admin** (`DeviceAdminReceiver`) so casual attempts to force-stop, revoke permissions, or uninstall Mizan fail and notify the friend on Telegram immediately (or upon reconnect if offline).
- Protect rule relaxations (increasing limits, removing apps from Distracting, disabling Focus Windows, disabling Intent Prompt, disarming protection, changing Telegram credentials) via **Friend OTP** or **Online-Gated Cooldown** (next-day with 6h floor, or 24h for disarm/Telegram swaps), while keeping rule tightening immediate.
- Dispatch a nightly Arabic summary report to the friend's Telegram chat.

### Non-Goals
- **No integration with `accountability-app` backend:** This APK operates 100% independently on the device and talks directly to `https://api.telegram.org/bot<TOKEN>/sendMessage`.
- **No ADB Device Owner or root requirement:** Installation and setup work via normal APK sideloading and standard Android permissions.
- **No iOS support or Play Store publishing setup.**
- **No in-app DOM/feed scraping (e.g., hiding only YouTube Shorts inside YouTube):** Per-session limits, 2-minute quick passes, and interval nudges handle short-video spirals cleanly without breaking on app updates.

### Anti-Goals (Failure Modes to Actively Prevent)
- **Silent background death by Android OEM battery killers:** Must run as a `ForegroundService` with an ongoing notification, `START_STICKY`, `BOOT_COMPLETED` auto-restart, battery optimization exemption onboarding, and a `WorkManager` watchdog that detects missing permissions/stopped service and alerts the friend.
- **Locking out critical phone functions or initial setup:** Dialer, Phone, Contacts, SystemUI, Emergency, Clock, the active Launcher, and Mizan itself must never be blocked or classified as Distracting. Settings Guard must remain disarmed until initial permission onboarding is completed and the user clicks **"تفعيل القفل والحماية"**.
- **Telegram 409 Conflict with existing bots:** Mizan Web (`accountability-app`) uses `setWebhook` on its Telegram bot. Therefore, the Android app's core accountability flow MUST rely exclusively on **outbound `sendMessage` calls** (never polling `getUpdates` in production), allowing the user to reuse the same bot token or create a dedicated bot without conflict.
- **Permission loophole via Telegram settings swap:** Changing the Bot Token or Friend Chat ID after initial setup is treated as a protected relaxation requiring verification/alert to the *currently configured* friend chat first.

---

## 3. Constraints

- **Build Environment:** Windows 10/11, OpenJDK 17 (`17.0.21`), Android SDK `platforms/android-34` and `build-tools/34.0.0` installed at `%LOCALAPPDATA%\Android\Sdk`. No Flutter SDK installed.
- **Android OS Platform Constraints:**
  - `minSdk = 26` (Android 8.0+), `targetSdk = 34`, `compileSdk = 34`.
  - Android 13+ requires `POST_NOTIFICATIONS` runtime permission for the foreground service notification.
  - Android 14 (`targetSdk = 34`) requires declaring `foregroundServiceType="specialUse"` (or `dataSync` / `specialUse` with `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" .../>` in `AndroidManifest.xml`) for an always-on monitoring overlay service.
  - An Android app cannot execute code *after* it is uninstalled; therefore anti-uninstall relies on: (1) `DeviceAdminReceiver` preventing direct one-tap uninstall while active, (2) `AccessibilityService` Settings Guard blocking entry into Mizan's App Info, Device Admin deactivation, and permission revocation screens before deactivation/uninstall occurs, and (3) immediate Telegram alert (and outbox persistence) triggered at the moment of attempt.
- **Connectivity:** User may turn off Wi-Fi/mobile data before tampering; alerts must queue durably in SQLite/Room and flush automatically once connectivity returns.

---

## 4. Approaches Considered & Selected

### Approach 1: Native Android (Kotlin + Jetpack Compose + Room + WorkManager) — **Selected**
- **How it works:** Pure Kotlin single-module Gradle project using Jetpack Compose (Material 3, RTL layout) for screens, Android `ForegroundService` + `WindowManager` for overlays, `UsageStatsManager` + `AccessibilityService` for monitoring/blocking/Settings Guard, `DeviceAdminReceiver` for uninstall protection, `Room` for local persistence & Telegram outbox, and `WorkManager` + `AlarmManager` for reliable outbox delivery, watchdog checks, and nightly reports.
- **Trade-offs:** Android-only codebase, but matches the exact APK requirement, has the lowest battery and RAM overhead for an always-on service, avoids JS-bridge synchronization bugs across services/overlays, and compiles directly with the installed JDK 17 + Android SDK 34.

### Approach 2: Hybrid (Capacitor / React Native + Native Kotlin Background Services) — **Rejected**
- **Why rejected:** All core capabilities (floating overlay, AccessibilityService Settings Guard, UsageStats, DeviceAdmin, BootReceiver, WorkManager) would still have to be written in native Kotlin, while bundling a JS/WebView runtime increases APK size, memory pressure (increasing OEM background kill risk), and state-sync complexity.

### Approach 3: Flutter + Kotlin Platform Channels — **Rejected**
- **Why rejected:** Same native-Kotlin service burden as Approach 2, plus Flutter SDK is not installed on this machine.

---

## 5. Detailed Design

### 5.1 Project Layout & Assets
- Standalone directory: `mizan-android/` at workspace root (`c:\Users\win10\Downloads\Productivity Station\مذاكرة\mizan-android`).
- Gradle Wrapper (`gradle/wrapper/gradle-wrapper.jar` & `gradle-wrapper.properties`) + `local.properties` pointing to `C\:\\Users\\win10\\AppData\\Local\\Android\\Sdk` (not hardcoded in source code; generated cleanly for local builds).
- App Icon: Derived directly from `accountability-app/public/logo.png` into standard `mipmap-*` launcher icons + adaptive icon with `#062E20` background, plus embedded as the header emblem inside the app.

### 5.2 Core Data Model (Room Database)
1. **`app_rules`** (`packageName` PK, `appName`, `category` [`USEFUL` | `NEUTRAL` | `DISTRACTING`], `dailyLimitMinutes` nullable, `sessionLimitMinutes` nullable, `cooldownMinutes` nullable, `isSystemProtected` boolean).
   - First-launch seeding inspects installed launchable apps (`PackageManager.queryIntentActivities`) and auto-marks common social/video apps if installed (e.g., Facebook, Instagram, TikTok, YouTube, X/Twitter, Reddit, Snapchat, Threads, Twitch) as `DISTRACTING` with sensible starter defaults (e.g., 30m daily, 5m session, 15m cooldown) that the user can adjust freely during initial setup before arming Strict Lock.
   - Essential packages (`com.mizan.screenguard`, active default launcher, Dialer/Telecom, Contacts, Clock, SystemUI) are flagged `isSystemProtected = true` and excluded from distraction blocking.
2. **`focus_schedules`** (`id` PK, `label`, `startMinuteOfDay`, `endMinuteOfDay`, `daysOfWeekMask` bitmask, `enabled` boolean).
   - Supports overnight ranges (e.g., `23:00` -> `06:00` where `endMinuteOfDay < startMinuteOfDay`).
3. **`daily_app_usage`** (`dateKey` [`YYYY-MM-DD`], `packageName`, `foregroundSeconds`, `sessionsCount`, `blockedAttemptsCount`, composite PK `(dateKey, packageName)`).
4. **`daily_summary_stats`** (`dateKey` PK, `totalScreenSeconds`, `usefulSeconds`, `neutralSeconds`, `distractingSeconds`, `pickupsCount`, `selfControlSavesCount`, `longestContinuousSeconds`, `longestSessionAppName`, `tamperAttemptsCount`, `nightlyReportSent` boolean).
5. **`pending_rule_changes`** (`id` PK, `changeType`, `payloadJson`, `descriptionAr`, `createdAtEpochMs`, `effectiveAtEpochMs` [`max(nextMidnight, +6h)` or `+24h`], `remainingMonotonicMs`, `noticeOutboxId`, `status` [`PENDING` | `APPLIED` | `CANCELLED`]).
6. **`otp_requests`** (`id` PK, `changeType`, `payloadJson`, `otpHash`, `createdAtWallMs`, `createdAtElapsedMs`, `expiresAfterElapsedMs` [15 min monotonic], `failedAttempts`, `status`).
7. **`app_session_state`** (`packageName` PK, `activeSessionAllowanceSec` nullable, `activeSessionConsumedSec`, `isQuickPass` boolean, `lastActiveAtElapsedMs`, `lastExitAtElapsedMs`, `cooldownUntilElapsedMs`, `cooldownUntilWallMs`). *(Our call: per-package state prevents cycling exits without locking unrelated apps.)*
8. **`clock_anchor`** (singleton row: `lastWallClockMs`, `lastElapsedRealtimeMs`, `bootSessionId`) for detecting manual clock manipulation across ticks and reboots.
9. **`telegram_outbox`** (`id` PK, `eventType` [`TAMPER` | `COOLDOWN_NOTICE` | `OTP_REQUEST` | `NIGHTLY_REPORT` | `WATCHDOG` | `NEW_APP_INSTALLED`], `messageText`, `relatedPendingChangeId` nullable, `createdAtEpochMs`, `sentAtEpochMs` nullable, `attemptCount`, `status` [`PENDING` | `SENT`]).
10. **App Settings (DataStore / SharedPreferences):**
   - `botToken`, `friendChatId`, `telegramVerified` boolean
   - `protectionArmed` boolean (starts `false` during initial onboarding; flips `true` when user arms protection)
   - `globalDistractingDailyLimitMinutes` nullable (optional combined daily cap across all `DISTRACTING` apps)
   - `intentOnUnlockEnabled` boolean (default `false`; intent prompt always active on opening `DISTRACTING` apps)
   - `nudgeIntervalMinutes` int (default `2`, `0` = off)
   - `nightlyReportHour`, `nightlyReportMinute` (default `23:30`)
   - `floatingPillX`, `floatingPillY`, `floatingPillCompact` boolean

### 5.3 Live Second-by-Second Tracking & Floating Pill (`MonitorForegroundService`)
- **Ticker & Screen State:**
  - Registers `BroadcastReceiver` for `ACTION_SCREEN_ON`, `ACTION_SCREEN_OFF`, `ACTION_USER_PRESENT` (unlock), `ACTION_TIME_CHANGED`, `ACTION_TIMEZONE_CHANGED`, `ACTION_PACKAGE_ADDED`, and `ACTION_SHUTDOWN`.
  - Runs a 1-second coroutine ticker only while `PowerManager.isInteractive` is `true` (pauses completely while screen is off to save battery).
  - On `ACTION_USER_PRESENT`: increments `pickupsCount` for today's `dateKey`, resets `currentUnlockSessionSeconds = 0`, shows the Floating Pill, and if `intentOnUnlockEnabled` is `true` — **provided the unlocked foreground app is NOT already `DISTRACTING` and NOT an active Phone/Dialer call** *(our call: avoids stacking two overlays)* — presents the **Unlock Intent Prompt**:
    - `"مهمة سريعة / شغل / مكالمة"` -> dismisses cleanly.
    - `"تصفح عام (تذكير بعد 5 دقائق)"` -> arms a gentle 5-minute pill reminder pulse.
    - `"هسيب الموبايل — اقفل الشاشة"` -> immediately locks the screen via `DevicePolicyManager.lockNow()` and increments self-control saves *(our call)*.
  - On `ACTION_SCREEN_OFF`: finalizes active continuous session (updates `longestContinuousSeconds` if beaten), flushes buffered seconds to Room immediately, and hides the pill.
- **New App Installations (`ACTION_PACKAGE_ADDED`):**
  - Ignoring package replacements/updates (`EXTRA_REPLACING == true`), whenever a new launchable app is installed while `protectionArmed == true`:
    - Automatically classifies as `DISTRACTING` (starter defaults: `30m` daily, `5m` session, `15m` cooldown) if it matches the known social/video/game list OR Android `ApplicationInfo.category` is `CATEGORY_GAME` / `CATEGORY_SOCIAL` / `CATEGORY_VIDEO`; otherwise classifies as `NEUTRAL`.
    - Immediately enqueues a `NEW_APP_INSTALLED` Telegram alert to the friend reporting the app name and initial classification (`"📲 تثبيت تطبيق جديد في ميزان: [الاسم] — التصنيف المبدئي: [مشتّت/محايد]"`).
- **Foreground App Detection:**
  - `MizanAccessibilityService` pushes `onForegroundAppChanged(packageName)` immediately on `TYPE_WINDOW_STATE_CHANGED` (ignoring system transient overlays/IME/notifications).
  - Every 5 seconds (and on tick fallback), cross-checks foreground package via `UsageStatsManager.queryEvents` so even if Accessibility lags or misses a transition, usage attribution remains accurate.
  - Every tick increments `totalScreenSeconds`, the active category bucket (`usefulSeconds` / `neutralSeconds` / `distractingSeconds`), the app's `foregroundSeconds`, `currentUnlockSessionSeconds`, and `currentAppContinuousSeconds`.
  - On local midnight rollover (`dateKey` change while screen is on), flushes yesterday's row, applies any `pending_rule_changes` whose `effectiveAtEpochMs <= now`, ensures yesterday's nightly report was enqueued if missed, and resets today's counters cleanly.
- **Floating Pill Overlay (`WindowManager`):**
  - Attached using `TYPE_APPLICATION_OVERLAY` + `FLAG_NOT_FOCUSABLE | FLAG_LAYOUT_IN_SCREEN` (so touches anywhere outside the pill pass straight through to the underlying app).
  - Draggable with touch-slop detection + smooth edge-snapping; persists `(x, y)` coordinates.
  - **Compact / Expanded toggle on double-tap** (single tap opens Mizan Dashboard):
    - Expanded (default): `⏱ 00:04:38  |  اليوم 2س 14د` (and shows current app indicator color dot).
    - Compact: `⏱ 04:38` (small edge badge if user needs minimal screen occlusion).
  - **Color Semantics:**
    - `USEFUL` app: Deep emerald background/border (`#064E3B` / `#10B981`).
    - `NEUTRAL` app: Dark slate (`#162032` / `#94A3B8` border).
    - `DISTRACTING` app: Amber (`#F59E0B`) while `< 75%` of limit, shifting to Red (`#EF4444`) at `>= 75%` or during a 2-minute Quick Pass.
  - **Time Nudges:** When `currentAppContinuousSeconds` hits multiples of `nudgeIntervalMinutes * 60` inside a `DISTRACTING` app, triggers a short subtle vibration (`VibrationEffect`) and a 1.5s highlight pulse on the pill.

### 5.4 Rule Evaluation, Intent Prompt & Hard Blocking (`GuardEngine` + `GuardOverlay`)
Evaluated immediately whenever a `DISTRACTING` app enters the foreground AND every second while a `DISTRACTING` app remains in the foreground:
1. **Hard Block Conditions (in priority order):**
   - **Focus Schedule active:** Current day/time falls inside any enabled `focus_schedules` window.
   - **Daily Limit reached:** App's `foregroundSeconds >= dailyLimitMinutes * 60` OR (if `globalDistractingDailyLimitMinutes` is set) `distractingSeconds >= globalDistractingDailyLimitMinutes * 60`.
   - **Session Cooldown active:** Previous session for **this specific package** hit its session allowance (either `sessionLimitMinutes` or 2-minute Quick Pass) and `nowElapsedMs < app_session_state.cooldownUntilElapsedMs` *(our call: per-package cooldown tracked monotonically via `elapsedRealtime()` + wall-clock anchor so clock tweaks cannot bypass cooldowns).*
   - **Action on Hard Block:** Shows full-screen focusable overlay (`GuardOverlay`) over the app explaining the exact block reason (e.g., `"انتهى رصيدك اليومي لـ فيسبوك (30د)"` or `"وقت تركيز نشط: وقت المذاكرة حتى 18:00"` or `"فترة راحة إجبارية متبقية: 12:40"`) with one button **"ارجع للتركيز"** which triggers `GLOBAL_ACTION_HOME`. Back button is intercepted on this overlay.
2. **Intent Prompt & Anti-Cycling Session State (`app_session_state`, per package):**
   - Shown as a full-screen overlay when a `DISTRACTING` app is allowed and currently has no active unexhausted session pass:
     - Displays app name + today's remaining daily balance for that app.
     - **"حاجة سريعة (دقيقتين بس)"** -> sets `activeSessionAllowanceSec = 120`, `isQuickPass = true`; when `activeSessionConsumedSec >= 120`, immediately **triggers Hard Block + mandatory per-app cooldown** (`app_rules.cooldownMinutes` or default `15m` if null) so back-to-back Quick Passes cannot be chained *(our call)*.
     - **"تصفح من رصيدي (بحد X دقايق للجلسة)"** (or `"تصفح ضمن الرصيد اليومي"` when `sessionLimitMinutes == null`) -> sets `activeSessionAllowanceSec = sessionLimitMinutes?.times(60)` (nullable = daily limit only), `isQuickPass = false`.
     - **"ارجع — مش وقته دلوقتي"** -> triggers `GLOBAL_ACTION_HOME` immediately and increments a positive "مرات ضبط النفس" counter shown on the dashboard.
   - **Early-Exit Anti-Cycling Rule *(our call)*:** Switching briefly to an IME/permission dialog inside the same distracting app does not interrupt the session. Leaving the distracting app for `> 5s` (or locking the screen) pauses the active session **while retaining `activeSessionConsumedSec`** so re-entering before `cooldownMinutes` has elapsed since `lastExitAtElapsedMs` resumes only the remaining seconds of that allowance (without gifting a fresh `120s` or `sessionLimitMinutes` pass). Once `cooldownMinutes` (or `15m` if `cooldownMinutes == null`) elapses cleanly after an exit, `activeSessionConsumedSec` resets to `0` and the next entry shows the Intent Prompt fresh.

### 5.5 Anti-Tamper Settings Guard, Clock Protection & Watchdog
Active only when `protectionArmed == true`:
- **Settings Guard (`MizanAccessibilityService`):**
  - Inspects `TYPE_WINDOW_STATE_CHANGED` and `TYPE_WINDOW_CONTENT_CHANGED` when foreground package belongs to Android Settings / OEM Security / Package Installer (`com.android.settings`, `com.android.packageinstaller`, `com.google.android.packageinstaller`, `com.miui.securitycenter`, `com.samsung.android.lool`, `com.coloros.safecenter`, `com.oplus.safecenter`, `com.iqoo.secure`).
  - Recursively scans visible window `AccessibilityNodeInfo` text/contentDescriptions (capped safely at a reasonable node count per event to keep CPU negligible) for:
    - Mizan identifiers (`"ميزان"`, `"Mizan"`, `"com.mizan.screenguard"`) combined with sensitive contexts or screens:
      - App Info / Uninstall / Force Stop / Clear Data (`"إلغاء التثبيت"`, `"إيقاف إجباري"`, `"Uninstall"`, `"Force stop"`, `"Clear storage"`, `"Clear data"`, `"معلومات التطبيق"`, `"App info"`).
      - Accessibility service toggle page mentioning `ميزان`.
      - Usage Access / Display over other apps / Battery optimization / Device Admin deactivation screens mentioning `ميزان`.
    - **Date & Time Settings screens** (`"التاريخ والوقت"`, `"Date & time"`, `"Date and time"`, `"Set time"`, `"Set date"`, `"Automatic date & time"`, `"تعيين الوقت"`, `"تعيين التاريخ"`).
    - **Developer Options (`خيارات المطور` / `Developer options`)**: intentionally **left accessible** (not blocked by Settings Guard) so the user's own laptop ADB / Android SDK workflow remains usable *(confirmed policy)*.
  - **Immediate Reaction:**
    1. Executes `performGlobalAction(GLOBAL_ACTION_HOME)` to kick the user out of Settings.
    2. Shows a brief full-screen warning banner (`"🚫 ممنوع العبث بإعدادات ميزان — تم إرسال تنبيه لصاحبك"`).
    3. Debounced (e.g., 10s per target screen to avoid spamming 20 identical messages for one tap) -> logs `tamperAttemptsCount++` and inserts a `TAMPER` entry in `telegram_outbox`, immediately triggering outbox flush.
- **Monotonic Clock Anchor & Time-Jump Detection:**
  - `clock_anchor` updates continuously while ticking; if `ACTION_TIME_CHANGED`, `ACTION_TIMEZONE_CHANGED`, or a tick detects a wall-clock jump `> 2 minutes` relative to `SystemClock.elapsedRealtime()` delta, immediately logs `tamperAttemptsCount++` and enqueues a `TAMPER` Telegram alert (`"🕒 تم رصد تغيير يدوي في وقت/تاريخ الجهاز!"`).
  - Cooldowns, OTP expiries, and pending-change minimum waits rely on monotonic `elapsedRealtime()` deltas (across reboots via `bootSessionId` + persisted remaining durations) so wall-clock jumps cannot prematurely expire any lock.
- **Device Admin (`MizanDeviceAdminReceiver`):**
  - Registered in `AndroidManifest.xml` so Android refuses direct uninstall while Device Admin is active.
  - Even if `onDisableRequested()` fires (should Settings Guard ever be bypassed via Safe Mode or fast navigation), `onDisableRequested()` immediately logs a `TAMPER` outbox alert and attempts immediate flush.
- **Permission Watchdog:**
  - Every 15 seconds inside `MonitorForegroundService` (while armed) and every 15 minutes via `WorkManager`, verifies that `AccessibilityService`, `UsageStats`, `Overlay`, and `DeviceAdmin` are all still granted. If any drops while `protectionArmed == true`, immediately logs and sends a `WATCHDOG` Telegram alert naming which permission was lost (once per drop until restored).

### 5.6 Strict Lock (Friend OTP & Online-Verified Cooldown)
- **Tightening vs. Relaxing Rule:**
  - **Immediate (no lock):** Adding an app to `DISTRACTING`, lowering daily/session limits, raising cooldown duration, adding/enabling a Focus Schedule, enabling `intentOnUnlockEnabled`, shortening `nudgeIntervalMinutes`, arming protection.
  - **Locked (when `protectionArmed == true`):** Increasing daily/session limit, lowering cooldown, changing app from `DISTRACTING` -> `NEUTRAL`/`USEFUL`, deleting/disabling a Focus Schedule, disabling `intentOnUnlockEnabled`, disabling nudges (`0`), disarming protection (`protectionArmed = false`), or changing Telegram `botToken` / `friendChatId`.
- **Two Unlock Paths presented when the user requests a Locked change:**
  1. **كود موافقة فوري من صاحبك (Friend OTP):**
     - User types a brief reason (required, min 3 chars).
     - App generates a random 6-digit OTP, stores its SHA-256 hash + 15-minute monotonic expiry (`expiresAfterElapsedMs`) + requested change payload in `otp_requests`, and immediately sends to the *currently configured* Friend Chat ID:
       `"🔐 طلب تعديل في ميزان\nالتعديل: [الوصف]\nالسبب: [السبب]\nكود الموافقة (صالح 15 دقيقة): 123456"`
     - Note: If the device is offline, sending the OTP clearly reports `"لازم نت لإرسال كود الموافقة لصاحبك — أو استخدم التأجيل بعد إشعار صاحبك"`.
     - Entering the matching 6-digit code verifies against hash + monotonic expiry and applies the change immediately (max 5 failed attempts locks that OTP).
  2. **تأجيل مقيّد بإرسال الإشعار أونلاين (Online-Gated Cooldown):**
     - Creates a `pending_rule_changes` entry + a linked `COOLDOWN_NOTICE` outbox message sent to the *currently configured* Friend Chat ID:
       - **Standard rule relaxations:** `effectiveAtEpochMs = max(nextLocalMidnight, now + 6 hours)` *(our call: 6h floor avoids the 23:55 -> 00:00 five-minute loophole)*.
       - **Disarming protection (`protectionArmed = false`) or changing `botToken` / `friendChatId`:** `effectiveAtEpochMs = now + 24 hours` (plus monotonic 24h counter).
     - **Strict Online Delivery Gate:** No `pending_rule_changes` item may transition to `APPLIED` until BOTH (a) its cooldown timer has elapsed AND (b) its linked `telegram_outbox` `COOLDOWN_NOTICE` row has `status == SENT`. Turning off Wi-Fi/data simply freezes activation until the friend has actually received the Telegram notice online! (User may still cancel a pending change anytime; if a Bot Token was permanently revoked and friend unreachable, physical recovery remains Android Safe Mode / ADB.)

### 5.7 Telegram Integration, Offline Outbox, and Nightly Report
- **API Transport:** Direct HTTPS `POST` to `https://api.telegram.org/bot<token>/sendMessage` (using `HttpURLConnection` or `OkHttp`, `parse_mode` plain text or carefully escaped HTML so arbitrary app names/reasons never cause Telegram 400 markdown parse errors!).
- **Telegram Setup Screen:**
  - Inputs for `Bot Token` and `Friend Chat ID` + step-by-step Arabic instructions (making a bot with `@BotFather` or using an existing bot token, and getting Friend Chat ID via `@userinfobot` or Mizan Web).
  - **"إرسال رسالة تجريبية لصاحبك"** button: calls `sendMessage` live and confirms delivery (`ok: true`) before allowing the user to save/arm protection.
- **Offline Outbox (`OutboxWorker`):**
  - Every outgoing message is persisted in `telegram_outbox` before attempting network delivery.
  - Immediate coroutine dispatch tries sending right away; if offline or HTTP fails, a `WorkManager` `OneTimeWorkRequest` with `Constraints(requiredNetworkType = NetworkType.CONNECTED)` and exponential backoff guarantees delivery as soon as internet reconnects, preserving the original event timestamp in the message body (`[وقت الحدث: HH:mm - YYYY-MM-DD]`). Whenever a `COOLDOWN_NOTICE` outbox row flips to `SENT`, immediately check if its `relatedPendingChangeId` has also completed its monotonic/wall cooldown and apply it if ready.
- **Nightly Summary Report (`NightlyReportScheduler`):**
  - Scheduled daily via `AlarmManager` (`setAndAllowWhileIdle` / `WorkManager` periodic catch-up) at `nightlyReportHour:nightlyReportMinute` (default `23:30`).
  - Formats a concise, readable Arabic Telegram message covering:
    - Date
    - Total screen time (`HH:MM:SS`) & pickups count
    - Breakdown: Useful vs Neutral vs Distracting
    - Longest continuous session (+ which app)
    - Self-control saves ("مرات الرجوع عن المشتتات") & blocked attempts
    - Top 3 time-consuming apps
    - Tamper attempts count (and pending cooldown changes if any)

### 5.8 UI Screens (Jetpack Compose, Arabic RTL)
1. **شاشة الإعداد والحماية (Onboarding / Permissions Wizard):** Shown until core permissions + Telegram test are set up, or accessible from settings; guides through each Android permission with live status badges (`✅ مفعّل` / `❌ مطلوب`) and ends with **"تفعيل الحماية والقفل"**.
2. **الرئيسية (Dashboard):**
   - Today's live second-by-second total clock, pickups count, self-control saves, protection armed badge.
   - Category breakdown bar (`مفيد` / `محايد` / `مشتّت`).
   - Top apps today with remaining daily balance bars.
   - Pending next-day rule changes banner (with **"إلغاء الطلب"** button).
3. **التطبيقات والحدود (Apps & Limits):**
   - Searchable list of installed user apps; toggle category (`مفيد` / `محايد` / `مشتّت`), set per-app daily limit, session cap, and cooldown; plus global daily distracting budget setting.
   - Locked edits automatically route through the **Strict Lock dialog** (Friend OTP or Next-Day Cooldown).
4. **أوقات التركيز والتنبيهات (Schedules & Settings):**
   - CRUD list of Focus Windows (label, time range, weekdays).
   - Toggle "سؤال النية عند فتح الموبايل نفسه", Nudge interval (`0 / 2 / 5 / 10 د`), Nightly report time, Telegram Bot Token / Friend Chat ID (with Strict Lock once armed).

---

## 6. Left to the Builder

The builder has full autonomy over:
- Exact Gradle version, Kotlin version, Compose BOM, Room, WorkManager, and DataStore library versions compatible with `compileSdk = 34` and JDK 17.
- Package structure inside `com.mizan.screenguard` (`data/`, `service/`, `guard/`, `telegram/`, `ui/`, `worker/`).
- Exact spacing, card corner radii, animations, and typography styling within the dark emerald/gold RTL theme.
- Implementing unit tests (JVM JUnit) for rule evaluation, focus schedule overnight matching, midnight rollover, OTP hashing/expiry/rate-limiting, strict vs relax detection, and Telegram message formatting.
- Generating launcher icons from `accountability-app/public/logo.png` and verifying `./gradlew assembleDebug` (and/or `assembleRelease` if signed with debug/local keystore) produces a valid `.apk` cleanly.
