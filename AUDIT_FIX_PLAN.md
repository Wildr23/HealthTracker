# GymTracker Comprehensive Audit Fix Plan

> **Purpose:** Agent-executable remediation runbook covering every defect, UX flaw, security gap, domain logic bug, architectural bottleneck, missing core workflow, and test gap identified in the full 6-lens audit (`100` Kotlin files, `35,731` LOC).
> **Target Repository:** `b:\Gym tracker` (`com.gymtracker.app`, Android Gradle Plugin `8.9.1`, Kotlin `2.1.0`, KSP `2.1.0-1.0.29`, Hilt `2.55`, Room `2.7.0`, Compose BOM `2025.05.00`, `minSdk = 34`, `targetSdk = 35`, `compileSdk = 36`, `versionCode = 11`, `versionName = "1.6.6"`).

---

## Operating Instructions & Hard Guardrails

### 1. Explicit Scope Exclusion — PRESERVE `Insights`
- **DO NOT REMOVE OR DISABLE `Insights`:** The `Insights` feature is planned for future implementation and **MUST REMAIN INTACT**.
  - Keep `app/src/main/java/com/gymtracker/app/ui/navigation/Routes.kt` (`const val INSIGHTS = "insights"` at `#L8`).
  - Keep `app/src/main/java/com/gymtracker/app/ui/navigation/MainScreen.kt` (`TopTab(Routes.INSIGHTS, R.string.tab_insights, Icons.Default.AutoAwesome)` at `#L68` and `composable(Routes.INSIGHTS) { InsightsScreen() }` at `#L210`).
  - Keep `app/src/main/java/com/gymtracker/app/ui/insights/InsightsScreen.kt` and `app/src/main/java/com/gymtracker/app/ui/insights/InsightsViewModel.kt`.
  - **Only permitted changes inside `Insights`:**
    1. Remove the unused `import androidx.compose.material3.Card` (`InsightsScreen.kt#L15`).
    2. Replace hardcoded `trackColor = CardElevated` (`InsightsScreen.kt#L70`) with the semantic theme surface token introduced in Phase 3 (`LocalAppSemanticColors.current.surfaceElevated` / `MaterialTheme.colorScheme.surfaceVariant`).

### 2. Data Safety, Schema & Git Hygiene
- **Workspace WIP Protection:** The workspace may contain uncommitted user work-in-progress edits. **Never** run `git reset`, `git checkout --`, or `git clean` on pre-existing user changes unless explicitly instructed.
- **Lossless Migrations Only:** Never use `fallbackToDestructiveMigration` in `GymTrackerDatabase`. Every Room schema change in Phase 5 must ship an explicit, tested `MIGRATION_2_3` plus exported schema JSONs if configured.
- **Privacy & Repository Hygiene:** Never commit secrets, personal health/medical exports, or raw debug artifacts. Keep `local.properties`, `Analyse/`, `*.csv`, and `Screenshots/` untracked/gitignored. Never hardcode personal biometric defaults (`182 cm`, `1993`, `105.0 kg`, `93..117 cm`, personal names/addresses) into production code, seeders, or parsers.
- **Strict Localization & Formatting Parity:** Every UI string must exist in **both** `app/src/main/res/values/strings.xml` (English) and `app/src/main/res/values-uk/strings.xml` (Ukrainian) with identical key sets. Every `String.format(...)` call must pass an explicit `Locale` (`Locale.US` for machine/numeric serialization, `Locale.getDefault()` or resolved app locale for display).

### 3. Execution & Checkbox Discipline
- Execute phases **in order (Phase 1 -> Phase 7)** unless a task explicitly states it has no cross-phase dependency.
- Before marking a `- [ ]` checkbox as `- [x]`, verify the code compiles cleanly and its corresponding unit/migration/regression checks pass.
- Work phase-by-phase: after each phase, run the verification commands below before starting the next phase.

### 4. Baseline Audit Metrics (Verified Codebase Snapshot)
- **Kotlin source:** `100` files, `35,731` LOC in `app/src/main/java`.
- **String resources:** `748` keys in `values/strings.xml` and `748` in `values-uk/strings.xml` (`54` unused keys).
- **Formatting / Styling / Safety Debt:** `45` `String.format(...)` calls without explicit `Locale`; `135` `contentDescription = null`; `57` raw `Color(0x...)` literals; `44` hardcoded `fontSize = ...sp`; `21` `!!` operators.
- **Monolithic UI files (`11,437` LOC across 7 files) & State Loss:** `StackScreen.kt` (`2,850` LOC, `0/43` `rememberSaveable`), `HealthScreen.kt` (`2,187` LOC, `4/43` `rememberSaveable`), `ActiveWorkoutScreen.kt` (`1,332` LOC, `0/18` `rememberSaveable`), `EmrTabSection.kt` (`1,099` LOC, `0/28` `rememberSaveable`), `XiaomiScaleScreen.kt` (`1,032` LOC), `GymScreen.kt` (`1,014` LOC), `ExerciseDetailScreen.kt` (`923` LOC).
- **Tests:** `20` unit test files (`62` `@Test` functions) in `app/src/test`; `0` instrumented tests (`app/src/androidTest` does not exist).

### 5. Build & Verification Commands (Windows PowerShell)
Run commands from `b:\Gym tracker` with Java/Android SDK configured:

```powershell
# Verify environment (adjust paths if different on your host)
$env:JAVA_HOME = if ($env:JAVA_HOME) { $env:JAVA_HOME } else { "C:\Program Files\Android\Android Studio\jbr" }
$env:ANDROID_HOME = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }

# Unit tests + debug build
.\gradlew.bat testDebugUnitTest assembleDebug

# Android Lint
.\gradlew.bat lintDebug

# Release R8 / shrink verification (Phase 2.6 & Phase 7)
.\gradlew.bat assembleRelease

# Connected instrumentation tests (if emulator/device attached)
.\gradlew.bat connectedDebugAndroidTest
```

> **Note for Sandbox Environments:** If `./gradlew.bat` fails on file locks inside an external Gradle user home (e.g., `B:\gradle-home\wrapper\dists\...\*.lck` access denied), run Gradle outside the restricted sandbox or pass a writable `-g` / `GRADLE_USER_HOME` path permitted by the environment.

---

## Phase 1: Critical Crashes, Android 14/15 Foreground Services, BLE & Background Reliability

**Goal:** Eliminate crashes on Android 14/15 (`targetSdk = 35`), fix background/foreground service violations, eliminate race conditions and battery drain in BLE scale capture and reminders, and prevent silent worker failures.

### 1.1 `WorkoutTimerService` Compliance, Chronometer & Rest Completion Feedback
- [ ] **Add required Android 14+ health FGS prerequisite permissions to `AndroidManifest.xml`**
  - **Files:** `app/src/main/AndroidManifest.xml#L24`, `#L123-L126`.
  - **Root Cause:** `WorkoutTimerService` declares `android:foregroundServiceType="health"`, which requires `FOREGROUND_SERVICE_HEALTH` **plus** an underlying health runtime permission or switching `foregroundServiceType` to an appropriate type if no activity-recognition permission is granted. Without a valid declared prerequisite permission/grant on Android 14/15 (`targetSdk = 35`), `startForeground(..., FOREGROUND_SERVICE_TYPE_HEALTH)` can throw `SecurityException`.
  - **Fix:** Audit whether `WorkoutTimerService` actually needs `health` vs `specialUse` / `shortService` or ensure all declared `FOREGROUND_SERVICE_HEALTH` prerequisites (e.g., `ACTIVITY_RECOGNITION` or `HIGH_SAMPLING_RATE_SENSORS` / Health Connect background, aligned with Play Policy & `WorkoutTimerService`'s actual role as an active workout + rest timer). Declare the exact prerequisite in `AndroidManifest.xml`, check runtime permission before passing `FOREGROUND_SERVICE_TYPE_HEALTH` (or fallback/use the compliant type), and wrap `startForeground` cleanly with exception handling.
- [ ] **Fix 1970-epoch elapsed time bug and replace 1-second `nm.notify()` loop**
  - **Files:** `app/src/main/java/com/gymtracker/app/work/WorkoutTimerService.kt#L36-L85`, `app/src/main/java/com/gymtracker/app/ui/gym/ActiveWorkoutViewModel.kt#L73, #L142-L153`, `app/src/main/java/com/gymtracker/app/ui/today/TodayScreen.kt#L127`.
  - **Root Cause:** When `workoutStartMillis == 0L`, `WorkoutTimerService` computes elapsed time from Jan 1, 1970; additionally, a `while(true)` loop calls `nm.notify()` every `1000ms`, waking the UI/notification shade continuously. Meanwhile, `workoutStartMillis` / `restEndMillis` are held in volatile/in-memory state rather than durable prefs, so process death loses rest timers and fails to resume `WorkoutTimerService`.
  - **Fix:**
    - Persist active `workoutId`, `workoutStartMillis`, and `restEndMillis` in `UserPreferencesRepository` (cleared on workout finish/discard).
    - Guard `workoutStartMillis <= 0L` (default to `System.currentTimeMillis()` or skip notification start).
    - Replace the `1000ms` `nm.notify()` polling loop with Android's native notification chronometer: `setUsesChronometer(true)` + `setWhen(workoutStartMillis)` for elapsed workout time, and `setUsesChronometer(true)` + `setChronometerCountDown(true)` + `setWhen(restEndMillis)` (API 24+, already >= `minSdk = 34`) when a rest countdown is active. Update the notification only on state transitions (rest started, rest paused/skipped/expired, exercise changed).
    - On app launch / `ActiveWorkoutViewModel` resume of an in-progress workout, restore `restEndMillis` if still in the future and restart `WorkoutTimerService` if needed.
- [ ] **Add rest-completion audio + haptic/vibration alert**
  - **Files:** `WorkoutTimerService.kt`, `ActiveWorkoutViewModel.kt`, `UserPreferencesRepository.kt`.
  - **Root Cause:** Rest timer expiration is silent when the phone is locked or in a pocket.
  - **Fix:** Schedule a single exact completion check (or alarm/delay inside `WorkoutTimerService` keyed to `restEndMillis`) that fires a high-priority/sound+vibration alert notification (respecting user preference toggle in Settings) when `restEndMillis` is reached, using `AudioAttributes.USAGE_NOTIFICATION_EVENT` / `VibrationEffect`.

### 1.2 Xiaomi Scale BLE Capture, Receiver Safety & Body Composition Curve
- [ ] **Guard `XiaomiScaleCaptureService.startForeground` and eliminate crashes on missing perms / BT off / background start**
  - **Files:** `app/src/main/java/com/gymtracker/app/data/scale/XiaomiScaleCaptureService.kt#L55-L85, #L107, #L130-L212`, `XiaomiScaleBleReceiver.kt#L43-L50, #L71, #L121`.
  - **Root Cause:** `startForeground` with `FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE` throws `SecurityException` if `BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT` are revoked, or `ForegroundServiceStartNotAllowedException` / `IllegalStateException` on OEM restrictions / background broadcast wakeups.
  - **Fix:** Verify `BLUETOOTH_SCAN` + `BLUETOOTH_CONNECT` grants and `BluetoothAdapter.isEnabled` before launching or promoting `XiaomiScaleCaptureService`. Wrap `startForeground` and `ContextCompat.startForegroundService` in `try { ... } catch (e: SecurityException / ForegroundServiceStartNotAllowedException / IllegalStateException)` and surface a clear status/notification when permissions are missing instead of crashing.
- [ ] **Make `goAsync()` broadcasts timeout-safe and crash-proof; lock down `XiaomiScaleBootReceiver`**
  - **Files:** `XiaomiScaleBleReceiver.kt#L43-L121`, `XiaomiScaleBootReceiver.kt#L25-L57`, `AndroidManifest.xml#L141-L152`.
  - **Root Cause:** `goAsync()` without `try/finally { pendingResult.finish() }` and `withTimeout` risks ANR (`Broadcast of Intent ... took >10s`) if Room/WorkManager stalls. `XiaomiScaleBootReceiver` is marked `android:exported="true"` without permission restriction or system-action validation beyond basic handling.
  - **Fix:**
    - Wrap all `goAsync()` coroutine bodies in `try { withTimeout(8_000L) { ... } } catch (t: Throwable) { ... } finally { pendingResult.finish() }`.
    - Restrict `XiaomiScaleBootReceiver` or explicitly validate allowed actions (`BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, etc.) and consider `android:exported="false"` / `permission="android.permission.RECEIVE_BOOT_COMPLETED"` where appropriate so arbitrary 3rd-party apps cannot spoof boot/init triggers.
- [ ] **Eliminate burst duplicate packets, shared-scale cross-user pollution & excessive battery drain**
  - **Files:** `XiaomiScaleCaptureService.kt`, `XiaomiScaleBleController.kt#L93-L202`, `ScaleScanWatchdogWorker.kt#L16-L39`, `XiaomiScaleViewModel.kt#L177-L210`.
  - **Root Cause:** Concurrent BLE advertisements trigger `handleBurstPacket` without synchronization (`Mutex`), risking duplicate scale rows. `recordScaleWake` can fire rapidly. Continuous aggressive scanning drains battery, continues running in background while foreground live scan is open, ignores BT state changes (`ACTION_STATE_CHANGED`), lacks UUID/MAC `ScanFilter`s, and leaves `ScaleScanWatchdogWorker` running even when scale auto-capture is disabled or no scale is bound. Auto-binding silently binds the first Xiaomi scale seen nearby (e.g., neighbor's scale or family member's weigh-in).
  - **Fix:**
    - Protect `handleBurstPacket` with a `Mutex` and deduplicate packets by `(mac, weightKg, impedanceOhm, timestampWindow)`.
    - Add a `45s` family-member/shared-scale cooldown or confirmation prompt if weight diverges significantly from the user's rolling baseline, and throttle `recordScaleWake` to `>= 60s`.
    - Use `ScanSettings.SCAN_MODE_LOW_POWER` with explicit MAC/service-UUID `ScanFilter`s in background capture.
    - Pause background capture while foreground `XiaomiScaleScreen` live scan is active; add `ScanFilter`s + `BluetoothAdapter.ACTION_STATE_CHANGED` listener to foreground `XiaomiScaleBleController`.
    - On `stopLiveScan()`, reset state cleanly so `WAITING_IMPEDANCE` spinner never remains stuck.
    - Require explicit user confirmation dialog before binding a newly discovered scale MAC address (remove silent auto-bind).
    - Cancel `ScaleScanWatchdogWorker` immediately whenever `scaleMac.isNullOrBlank()` or auto-capture preference is turned off.
- [ ] **Fix body composition impedance discontinuity cliff**
  - **Files:** `app/src/main/java/com/gymtracker/app/data/scale/XiaomiBodyCompositionCalculator.kt#L124` (or package location of `XiaomiBodyCompositionCalculator`).
  - **Root Cause:** Hard cutoff `fatRaw > 63.0 -> 75.0` creates a discontinuous 12% body-fat jump across a single raw threshold.
  - **Fix:** Replace the cliff with a monotonic continuous/clamped curve or smooth saturation (`coerceIn(5.0, 65.0)` or verified Mi Scale v2 piecewise smooth curve) and add unit tests covering boundary values around `62.9`, `63.0`, `63.1`.

### 1.3 Stack Reminder Receiver & Scheduler Fixes
- [ ] **Harden `StackReminderReceiver` against ANR, skipped reschedules & double-logging**
  - **Files:** `app/src/main/java/com/gymtracker/app/work/StackReminderReceiver.kt#L54-L285`, `app/src/main/java/com/gymtracker/app/work/StackReminderScheduler.kt#L41-L212`.
  - **Root Cause:** `rescheduleAll` is not guaranteed in `finally`; `goAsync()` lacks `withTimeout` + `try/finally { finish() }`; tapping `ACTION_MARK_TAKEN` twice (or from two notifications) creates duplicate `SupplementLogEntity` records; notification body omits dosage units; lockscreen visibility exposes sensitive supplement/medication names; snooze & `getNextScheduledReminder` mishandle `isCycleActiveOnDate` and `daysOfWeekMask`; locale lookup does not respect per-app `AppCompatDelegate.getApplicationLocales()`; `MAX_SLOTS = 16` silently drops slots beyond 16.
  - **Fix:**
    - Put `scheduler.rescheduleAll()` inside `try { withTimeout(8_000L) { ... } } finally { scheduler.rescheduleAll(); pendingResult.finish() }`.
    - Make `ACTION_MARK_TAKEN` idempotent using deterministic `(scheduleId, scheduledDate, scheduledSlot)` uniqueness check before inserting `SupplementLogEntity` and cancel the notification immediately.
    - Include formatted dose + unit (e.g., `"500 mg"`, `"2000 IU"`) in the notification body and set `NotificationCompat.VISIBILITY_PRIVATE` with generic public fallback text (`"Scheduled stack reminder"`).
    - Enforce `isCycleActiveOnDate(schedule, targetDate)` in both snooze target validation and `StackReminderScheduler`, and fix bitmask checks on `daysOfWeekMask` in `getNextScheduledReminder` (do not conflate day bits with mask truthiness).
    - Resolve localized strings using per-app `AppCompatDelegate.getApplicationLocales()` (`createConfigurationContext` with resolved locale).
    - Lift `MAX_SLOTS = 16` or validate & warn clearly in UI when a user attempts to configure more reminder slots than supported.

### 1.4 Health Connect `BackfillWorker` & `MergeWorker` Reliability
- [ ] **Fix notification leaks, foreground promotion, background permissions & hardcoded start date**
  - **Files:** `app/src/main/java/com/gymtracker/app/work/BackfillWorker.kt#L32-L110`, `app/src/main/java/com/gymtracker/app/work/MergeWorker.kt#L25-L43`.
  - **Root Cause:** Notifications created during backfill can leak if an exception occurs; `setForeground()` is missing/incomplete for long backfill work; `READ_HEALTH_DATA_IN_BACKGROUND` is not checked prior to background Health Connect reads; `BackfillWorker` uses a hardcoded `"2026-01-01"` fallback date and a generic/wrong notification icon.
  - **Fix:**
    - Wrap `doWork()` notification lifecycle in `try { ... } finally { nm.cancel(...) }` and promote long-running `BackfillWorker` with `setForeground(createForegroundInfo())` (with appropriate `foregroundServiceType` / `dataSync` or `shortService` fallback if Android 15 denies).
    - Check `PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND` before reading Health Connect in background workers; return `Result.failure()` or emit a non-crashing rationale status if denied.
    - Replace any generic icon with `R.drawable.ic_stat_health_tracker` (create monochrome vector icon if missing).
    - Replace hardcoded `"2026-01-01"` default with dynamic lookback (e.g., `LocalDate.now().minusDays(30)` or earliest recorded workout date minus buffer).

---

## Phase 2: Security, Privacy & Biometric Lock Hardening

**Goal:** Eliminate plaintext credential/PHI exposure via backups and Preferences DataStore, make the EMR biometric lock genuinely tamper-resistant, clean up orphaned sensitive files, enforce HTTPS, and turn on R8/minification for release builds.

### 2.1 Encrypt Supabase Session Tokens in `UserPreferencesRepository`
- [ ] **Move `supabaseAccessToken` and `supabaseRefreshToken` out of plaintext Proto/Preferences DataStore**
  - **Files:** `app/src/main/java/com/gymtracker/app/data/prefs/UserPreferencesRepository.kt#L25, #L118-L120, #L298-L323`.
  - **Root Cause:** `supabaseAccessToken` and `supabaseRefreshToken` are stored in plaintext XML/Preferences DataStore (`datastore/user_prefs.preferences_pb`), readable via ADB/root/backup.
  - **Fix:**
    - Encrypt tokens at rest using Android Keystore AES-GCM (e.g., `google-tink-android` `Aead` backing a dedicated `DataStore<ByteArray>` or Android Keystore `Cipher` AES/GCM/NoPadding + Base64 in a dedicated `secure_auth_prefs` DataStore/file with `Context.MODE_PRIVATE`). Do not use deprecated `androidx.security:security-crypto` (`EncryptedSharedPreferences`) if avoiding deprecated Jetpack APIs—prefer Tink AEAD or direct `AndroidKeyStore` AES-256-GCM helper with unit tests.
    - Add a one-time idempotent migration on startup/first read that moves any existing plaintext tokens into encrypted storage and **removes** the legacy plaintext DataStore keys immediately.

### 2.2 Disable Unencrypted Cloud/ADB Backup of Health & Medical Data
- [ ] **Configure `data_extraction_rules.xml` and `backup_rules.xml` in `AndroidManifest.xml`**
  - **Files:** `app/src/main/AndroidManifest.xml#L52`, new `app/src/main/res/xml/data_extraction_rules.xml`, new `app/src/main/res/xml/backup_rules.xml`.
  - **Root Cause:** `android:allowBackup="true"` with no exclusion rules leaks the entire Room database (`gym_tracker.db`), `emr_vault/` medical PDFs/images, and DataStore preferences (including tokens) to ADB `backup` and unencrypted Google cloud backups.
  - **Fix:** Either set `android:allowBackup="false"` **or** configure strict `android:dataExtractionRules="@xml/data_extraction_rules"` + `android:fullBackupContent="@xml/backup_rules"` explicitly excluding `database` (`gym_tracker.db*`), `files` (`emr_vault/`), and `datastore`/`shared_prefs` containing tokens or medical data. Given `BackupRepository` provides explicit user-controlled ZIP backup/restore, prefer `android:allowBackup="false"` **with** explicit empty/exclude `data_extraction_rules.xml` & `backup_rules.xml` so Android 12+ device-transfer and cloud backup never silently exfiltrate PHI.

### 2.3 Harden EMR Biometric Lock (Fail-Closed & Rotation/Background Safe)
- [ ] **Fix fail-open `BiometricHelper`, bypassable disable toggle, rotation loss, and `ACTION_SEND` bypass**
  - **Files:** `app/src/main/java/com/gymtracker/app/ui/common/BiometricHelper.kt#L8-L51`, `app/src/main/java/com/gymtracker/app/ui/health/HealthScreen.kt#L174, #L183-L207, #L245-L251`, `app/src/main/java/com/gymtracker/app/ui/health/EmrTabSection.kt#L117-L170`, `app/src/main/java/com/gymtracker/app/ui/settings/SettingsScreen.kt#L160-L182`, `app/src/main/java/com/gymtracker/app/MainActivity.kt`.
  - **Root Cause:**
    1. `BiometricHelper` fails open when biometrics aren't enrolled or hardware check returns non-success (`#L21-L25`).
    2. `SettingsScreen` allows toggling biometric lock OFF without first proving identity via biometric/device credential prompt.
    3. Unlock state lives in composable `remember { mutableStateOf(false) }`, losing unlocked state on screen rotation or keeping state inconsistent.
    4. Returning from background does not re-lock EMR after leaving the app.
    5. Incoming `ACTION_SEND` PDF/image intent routes directly into OCR/EMR import without respecting active biometric lock.
  - **Fix:**
    - In `BiometricHelper`, support `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` (`BiometricManager.Authenticators`) and **fail closed**: if `canAuthenticate(...) != BIOMETRIC_SUCCESS`, return an explicit `Unavailable` / `Error` result and never invoke `onSuccess()`.
    - Before **enabling** the lock in `SettingsScreen`, verify `canAuthenticate(...) == BIOMETRIC_SUCCESS` (show clear message linking to system security settings if no lock screen/biometric is enrolled).
    - Before **disabling** the lock in `SettingsScreen`, require passing a `BiometricPrompt` challenge.
    - Move `isEmrUnlocked` state into a scoped session holder / `HealthViewModel` (surviving configuration changes cleanly) paired with `ProcessLifecycleOwner` / `LifecycleEventObserver` `ON_STOP` timestamp tracking to automatically re-lock EMR after a short grace period (e.g., `30s` in background) or immediately on `ON_STOP` if grace is `0s`.
    - Gate `MainActivity` `ACTION_SEND` -> OCR/EMR flow behind the biometric lock check when EMR lock is enabled before rendering/parsing the document preview.

### 2.4 Attachment Storage Cleanup, MIME Fixes & Memory-Safe Limits
- [ ] **Clean up orphaned files in `emr_vault/` and harden file reads/MIME handling**
  - **Files:** `app/src/main/java/com/gymtracker/app/data/health/EmrAttachmentStorage.kt#L26-L91`, `app/src/main/java/com/gymtracker/app/data/repo/MedicalRecordsRepository.kt#L160-L174`, `LabsRepository` (search exact path in `data/repo/`).
  - **Root Cause:** Deleting or replacing lab reports, prescriptions, or doctor visits leaves orphaned PDF/image files in `emr_vault/` indefinitely. `.md` / `.txt` attachments get misclassified MIME types. Large shared files can cause OOM when read eagerly into memory.
  - **Fix:**
    - Add `EmrAttachmentStorage.deleteAttachment(relativePath: String?)` with path-traversal canonicalization check (`canonicalFile.startsWith(vaultDir.canonicalFile)`).
    - Invoke `deleteAttachment` when deleting or replacing an attachment on a lab report, prescription, or doctor visit, and when cancelling a draft upload after copying into `emr_vault/`.
    - Map `.txt` -> `"text/plain"` and `.md` -> `"text/markdown"` properly in attachment MIME resolver / `FileProvider` share intents.
    - Enforce a maximum attachment import size limit (e.g., `25 MB` for PDFs/images, `2 MB` for plain text) and stream text reads with bounded buffer rather than unbounded `readText()`.

### 2.5 Enforce HTTPS in `SupabaseHttpClient`
- [ ] **Reject cleartext `http://` and malformed URLs in `cleanUrl()`**
  - **Files:** `app/src/main/java/com/gymtracker/app/data/cloud/SupabaseHttpClient.kt#L259-L262`.
  - **Root Cause:** `cleanUrl()` accepts any string or `http://`, risking plaintext credential/health token transmission.
  - **Fix:** Trim, normalize trailing slashes, and require `https://` (`require(normalized.startsWith("https://"))` or return validated `Result.failure`). Add a `network_security_config.xml` disabling `cleartextTrafficPermitted="false"` globally and reference it in `AndroidManifest.xml`.

### 2.6 Enable R8 Minification & Resource Shrinking for Release Builds
- [ ] **Flip `isMinifyEnabled = true` and `isShrinkResources = true` and add keep rules**
  - **Files:** `app/build.gradle.kts#L45-L51`, `app/proguard-rules.pro`.
  - **Root Cause:** `release` build has `isMinifyEnabled = false`, shipping unobfuscated code, dead classes, and huge APK size.
  - **Fix:**
    - Enable `isMinifyEnabled = true` and `isShrinkResources = true` in `release`.
    - Add complete keep rules in `app/proguard-rules.pro` for: `kotlinx.serialization` / Gson / Moshi (whichever serializers are used across `Converters.kt`, `BackupRepository.kt`, `SupabaseHttpClient.kt`, `ExerciseCatalogSeeder.kt`), Room entities/DAOs, Hilt generated classes, `PdfBox` (`org.apache.pdfbox.**` / font resources), `Tesseract4Android` (`com.googlecode.tesseract.android.**`), and Health Connect classes.
    - Verify `./gradlew.bat assembleRelease` succeeds with zero missing-class warnings.

---

## Phase 3: UI, Visual Design, Light Mode, Insets, Charts & UX Polish

**Goal:** Fix broken light mode, double bottom-bar padding, stale chart touch handlers, broken numeric inputs, missing confirmations, dead UI chips, accessibility gaps, and locale formatting bugs — while keeping `Insights` completely intact aside from its semantic surface token fix.

### 3.1 Semantic Theme System & Light Mode Repair
- [ ] **Introduce `AppSemanticColors` / `LocalAppSemanticColors` and eliminate hardcoded dark hex colors**
  - **Files:** `app/src/main/java/com/gymtracker/app/ui/theme/Theme.kt`, `app/src/main/java/com/gymtracker/app/MainActivity.kt#L45-L58`, `app/src/main/java/com/gymtracker/app/data/health/PermissionsRationaleActivity.kt#L29`, `app/src/main/java/com/gymtracker/app/ui/components/BodyMap.kt`, `app/src/main/java/com/gymtracker/app/ui/recovery/MuscleRecoveryScreen.kt#L173-L176`, `app/src/main/java/com/gymtracker/app/ui/settings/JefitImportScreen.kt#L57, #L92, #L122`, `app/src/main/java/com/gymtracker/app/ui/insights/InsightsScreen.kt#L15, #L70`, plus all screens referencing `ObsidianBg`, `NavBarBg`, `CardSurface`, `CardElevated`, `HairlineBorder`, `MuscleInactive`, `MuscleOutline`, and raw `Color(0x...)` literals (`57` occurrences).
  - **Root Cause:** Light mode sets `ObsidianTheme` to a light `colorScheme`, yet screens and charts directly reference raw dark constants (`ObsidianBg`, `CardSurface`, `CardElevated`, `Color.White`, `Color(0x...)`), resulting in dark islands on white backgrounds or white-on-white unreadable text/tooltips. `MainActivity` sets fixed dark system bars instead of adaptive `SystemBarStyle`. `PermissionsRationaleActivity` lacks `ObsidianTheme`. `JefitImportScreen` uses raw `Card` instead of `ObsidianCard`. `MuscleRecoveryScreen` omits `RecoveryAmber` in the legend.
  - **Fix:**
    - Define `@Immutable data class AppSemanticColors(...)` provided via `CompositionLocalProvider(LocalAppSemanticColors provides ...)` inside `ObsidianTheme` for both Dark and Light palettes (`bg`, `navBar`, `card`, `cardElevated`, `hairlineBorder`, `muscleInactive`, `muscleOutline`, `electricBlue`, `deepMuscleBlue`, `emeraldRest`, `recoveryAmber`, `goldPr`, `coralEnergy`, `tealAccent`, `blueWatch`, `tooltipBg`, `tooltipText`, `chartGrid`, `chartText`, `statusOptimal`, `statusWarning`, `statusCritical`, etc.). Verify WCAG AA `>= 4.5:1` text/UI contrast in both modes.
    - Make raw top-level palette constants (`ObsidianBg`, `CardSurface`, `CardElevated`, etc.) `private` in `Theme.kt` so no screen can regress to hardcoded dark colors.
    - Update `MainActivity.kt#L45-L58` to call `enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(...), navigationBarStyle = SystemBarStyle.auto(...))` reactive to `isDarkTheme`.
    - Wrap `PermissionsRationaleActivity.kt#L29` in `ObsidianTheme`.
    - Standardize `JefitImportScreen.kt` cards on `ObsidianCard`.
    - Add `RecoveryAmber` swatch + label to `MuscleRecoveryScreen.kt#L173-L176` legend.
    - **In `InsightsScreen.kt` (ONLY allowed edit in `Insights`):** remove unused `import androidx.compose.material3.Card` (`#L15`) and replace `trackColor = CardElevated` (`#L70`) with `LocalAppSemanticColors.current.cardElevated`.

### 3.2 Eliminate Nested `Scaffold` Double Insets
- [ ] **Fix double bottom navigation padding and overlapping scroll insets**
  - **Files:** `app/src/main/java/com/gymtracker/app/ui/navigation/MainScreen.kt#L158-L162`, `app/src/main/java/com/gymtracker/app/ui/stack/StackScreen.kt#L275-L297`, plus all child screens (`TodayScreen`, `GymScreen`, `HealthScreen`, `XiaomiScaleScreen`, `InsightsScreen`, `SettingsScreen`).
  - **Root Cause:** `MainScreen` wraps `NavHost` inside a `Scaffold(bottomBar = ...)` and passes/applies `innerPadding`, while several tab screens render their own `Scaffold` consuming navigation bar / system bar insets a second time, creating dead gaps above the bottom bar or clipped FABs.
  - **Fix:** Let `MainScreen`'s outer `Scaffold` own `bottomBar` + outer `innerPadding` cleanly; set `contentWindowInsets = WindowInsets(0, 0, 0, 0)` (or pass top-bar/FAB via non-inset container) on child tab `Scaffold`s so bottom/navigation insets are consumed exactly once. Verify edge-to-edge scrolling on gesture nav and 3-button nav.

### 3.3 Interactive `Charts.kt` & `BodyMap.kt` Overhaul
- [ ] **Fix dark-hardcoded chart colors, stale touch closures, tap/crosshair accuracy & draw-pass allocations**
  - **Files:** `app/src/main/java/com/gymtracker/app/ui/components/Charts.kt#L56-L1187`, `app/src/main/java/com/gymtracker/app/ui/components/BodyMap.kt#L1-L896`.
  - **Root Cause:**
    1. Tooltips (`Charts.kt#L945-L947`, `#L1072-L1074`) and block shading (`#L438`) hardcode `Color.White` / dark fills that disappear in light mode.
    2. `pointerInput` blocks (`#L93`, `#L562`, `#L716`) capture stale state instead of using `rememberUpdatedState` (or updated data keys), causing wrong point selection or missed deselection after data changes.
    3. `LabMarkerTrendChart` ignores proportional X date spacing and omits `unit` in tooltips/labels.
    4. Y-axis padding uses `pad.coerceAtLeast(1.0)` (`#L979`, `#L1107`), ruining small-decimal biomarkers (e.g., TSH `0.4–4.0`, Free Testosterone, Creatinine `0.7–1.2`).
    5. Fixed `leftPad` clips multi-digit values (`> 999`); micro-labels drop below `10.sp`.
    6. `Path()` and `DateTimeFormatter` are instantiated inside `Canvas` `onDraw` (`Charts.kt` and `BodyMap.kt`), causing GC churn every frame.
  - **Fix:**
    - Replace all hardcoded colors in `Charts.kt` and `BodyMap.kt` with `LocalAppSemanticColors.current`.
    - Wrap callbacks/datasets inside `pointerInput` with `rememberUpdatedState` and include data keys in `pointerInput(points, ...)` so tap/drag crosshairs never go stale.
    - Add tap crosshair, proportional epoch-day X-axis placement, and `unit` formatting to `LabMarkerTrendChart`.
    - Replace `pad.coerceAtLeast(1.0)` with proportional range padding (`((maxY - minY) * 0.12).coerceAtLeast(maxOf(abs(maxY) * 0.05, 1e-4))`).
    - Measure widest formatted Y-axis tick label via `TextMeasurer` to compute dynamic `leftPad` and enforce minimum `11.sp` readable typography on chart labels.
    - Hoist `Path` instances (`remember { Path() }` + `.reset()`) and `DateTimeFormatter` companions out of `onDraw`.

### 3.4 Fix Broken Inputs, Touch Targets, Confirmation Dialogs, Empty/Error States & UX Flows
- [ ] **Fix broken Settings & ActiveWorkout numeric inputs and keyboard actions**
  - **Files:** `app/src/main/java/com/gymtracker/app/ui/settings/SettingsScreen.kt#L133, #L147, #L189, #L247-L289, #L316, #L494-L526`, `app/src/main/java/com/gymtracker/app/ui/gym/ActiveWorkoutScreen.kt#L229-L236, #L481, #L523-L606, #L1076-L1137, #L1254-L1260`.
  - **Root Cause:** Text fields immediately coerce/reformat on every keystroke (`toIntOrNull()`/`toDoubleOrNull()` rewriting `"1."` or `"0"` cursor positions, rejecting decimal separators `","` / `"."`, clearing field when backspacing), lack `ImeAction.Next`/`Done`, and have missing error feedback. In `ActiveWorkoutScreen`, resting/keyboard ergonomics break rapid gym logging.
  - **Fix:** Keep raw string draft state while editing, normalize both `.` and `,` decimal separators, validate bounds on commit/blur/`ImeAction.Done` with inline `isError` + supporting error text, add numeric `KeyboardType.Decimal` / `KeyboardType.Number`, and ensure auto-select-all on focus for weight/reps inputs.
- [ ] **Add confirmation dialogs for destructive & irreversible actions**
  - **Files:** `SettingsScreen.kt` (DB/cloud/reset/sign-out actions), `XiaomiScaleScreen.kt` (unpair scale, delete weigh-in, re-calibrate/assign), `EmrTabSection.kt` (delete lab report, prescription, doctor visit), `ActiveWorkoutScreen.kt` (discard workout, delete exercise/set).
  - **Fix:** Ensure every delete, unlink, sign-out, or workout-discard action shows an `AlertDialog` explaining scope before executing, and supports Undo snackbar where non-destructive soft-delete applies.
- [ ] **Remove dead no-op chips and unify status color semantics**
  - **Files:** `TodayScreen.kt#L232, #L616`, `GymScreen.kt#L195`, `WorkoutSummaryScreen.kt#L191, #L371`.
  - **Root Cause:** `AssistChip(onClick = {})` renders an interactive-looking chip that does nothing when tapped; `HcStatus` badge colors use ad-hoc hex values inconsistent between screens.
  - **Fix:** Convert non-interactive status pills into read-only `Surface`/badge components (not clickable `AssistChip`) or wire meaningful click actions (`ConnectedDevicesScreen` / sync details), and route `HcStatus` styling through `AppSemanticColors`.
- [ ] **Fix `MainActivity` `ACTION_SEND` single-consume on rotation & missing screen states**
  - **Files:** `MainActivity.kt`, `WorkoutSummaryScreen.kt#L147`, `ExerciseDetailScreen.kt#L163`, `StackScreen.kt#L222-L251`.
  - **Root Cause:** Rotating the device re-triggers an unconsumed `Intent.ACTION_SEND`; `WorkoutSummaryScreen` and `ExerciseDetailScreen` lack distinct Loading / Error / Empty states (flashing empty screen before Flow emits); `StackScreen` snackbar loop lacks `Restocked` handling and captures stale locale instead of `rememberUpdatedState`.
  - **Fix:**
    - Clear/mark `intent` consumed (or store single-shot event in `MainViewModel` `Channel` / `StateFlow` cleared on consume) so configuration changes do not re-open share import.
    - Wrap ViewModel UI states in sealed/explicit `isLoading` / `error` / `data` states on `WorkoutSummaryScreen` and `ExerciseDetailScreen` with retry/empty CTAs.
    - Handle `StackSnackbarEvent.Restocked` and wrap context/locale in `rememberUpdatedState` in `StackScreen.kt#L222-L251`.
- [ ] **Accessibility (`contentDescription` & `>= 48.dp` touch targets) + Typography cleanup**
  - **Files:** Across UI (`135` `contentDescription = null` icons, `44` hardcoded `fontSize = ...sp`, `GymScreen.kt#L927-L930`, `EmrTabSection.kt#L367, #L515`).
  - **Fix:**
    - Provide localized `contentDescription` on every interactive icon/button (keep `null` strictly on purely decorative icons paired with adjacent text inside the same clickable parent, annotated/verified).
    - Enforce `Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)` (or `IconButton`) on compact inline icons in `GymScreen` and `EmrTabSection`.
    - Replace hardcoded `fontSize = ...sp` with `MaterialTheme.typography.*` scaled styles so system font-size accessibility settings work without clipping (`maxLines` + `TextOverflow.Ellipsis` where needed).

### 3.5 Localization Hygiene, `Locale` on `String.format` & Unused String Pruning
- [ ] **Pass explicit `Locale` to all `45` `String.format(...)` calls**
  - **Files:** All Kotlin files returned by `rg -n "String\.format" app/src/main/java`.
  - **Fix:** Pass `Locale.US` for machine-readable formats (CSV, JSON, ISO dates, BLE/URL formatting, DB keys) and `Locale.getDefault()` (or app locale) for user-visible numbers.
- [ ] **Clean up `values/strings.xml` and `values-uk/strings.xml` unused keys & parity**
  - **Files:** `app/src/main/res/values/strings.xml`, `app/src/main/res/values-uk/strings.xml`.
  - **Fix:** Verify and remove the `54` genuinely unused keys from **both** `strings.xml` and `values-uk/strings.xml` (checking AndroidManifest, XML, and dynamic `getIdentifier` if any before deletion), and confirm 100% key parity between `en` and `uk`.

---

## Phase 4: Domain Logic, Biohacking/Clinical Math, Health Connect, Importer & OCR Fixes

**Goal:** Fix clinical calculation bugs (wrong units, gender blindness, substring false positives, missing-data hallucinations), workout/recovery/PR formula bugs, Health Connect duplicates, Jefit importer bugs, and OCR memory/PII issues.

### 4.1 `SupplementInteractionEngine` Exact Tag & Token Matching
- [ ] **Eliminate substring false positives (e.g., `"iron"` matching `"spironolactone"` or `"environment"`) and add override**
  - **Files:** `app/src/main/java/com/gymtracker/app/domain/SupplementInteractionEngine.kt#L112-L198`.
  - **Root Cause:** Substring `.contains(...)` triggers false drug/nutrient conflicts on unrelated compound names, and users have no way to acknowledge/dismiss an interaction warning they discussed with a physician.
  - **Fix:** Introduce normalized `Set<IngredientTag>` lookup + regex word-boundary (`\b...\b`) bilingual token matching (`en` + `uk`) for active ingredients; support user acknowledgement/override persisted per interaction rule pair if clinician-approved. Add exhaustive unit tests covering edge strings.

### 4.2 `PersonalizedDosingEngine` Unit Normalization, Sex & Workout Window
- [ ] **Fix unnormalized biomarker units, male/female assumptions, supplement dose units & stale workout checks**
  - **Files:** `app/src/main/java/com/gymtracker/app/domain/PersonalizedDosingEngine.kt#L51-L389`, `LabReferenceCatalog.kt`.
  - **Root Cause:** Raw numeric lab values are compared against fixed thresholds regardless of unit (`nmol/L` vs `ng/mL`, `pmol/L` vs `pg/mL`, `umol/L` vs `mg/dL`). Dosing rules ignore user sex (`isMale` for ferritin/iron/hormone targets). Supplement dose amounts ignore units (`mcg` vs `mg` vs `IU`) and frequency mask. Hard-training attenuation checks today's workouts rather than `[reportDate - 2 days, reportDate]` relative to the lab draw date.
  - **Fix:**
    - Convert every `LabBiomarkerEntity` value to canonical units via `LabReferenceCatalog` unit conversion table before evaluating dosing rules; return indeterminate/skip if unit is unrecognized rather than mis-dosing.
    - Pass `UserPreferences` biological sex (`isMale`) into ferritin/iron/zinc/hormonal targets.
    - Factor supplement unit (`mg`/`mcg`/`g`/`IU`) and active weekly days mask (`daysOfWeekMask`) into cumulative daily dose.
    - Check strenuous workout overlap in `[reportDate.minusDays(2), reportDate]` when evaluating CK/AST/ALT/creatinine lab elevation adjustments.

### 4.3 `SmartCheckupEngine` Coverage, Out-of-Range & Follow-up Dedup
- [ ] **Fix `LocalDate.now()` vs latest lab date, `ABOVE_OPT` exclusion & ID-based follow-up deduplication**
  - **Files:** `app/src/main/java/com/gymtracker/app/domain/SmartCheckupEngine.kt#L67-L237`.
  - **Root Cause:** Panel recency compares against `LocalDate.now()` instead of latest marker date (`dates.max()`); `ABOVE_OPT` values are dropped from follow-up triggers (missing high ferritin/B12/liver markers); trigger matching misses multi-dose compounds and ignores unit conversions; follow-ups are deduplicated by mutable localized text instead of stable rule/panel IDs.
  - **Fix:**
    - Anchor panel recency check per marker or latest panel date (`dates.maxOrNull()`).
    - Include both `BELOW_OPT`/`LOW` and `ABOVE_OPT`/`HIGH` out-of-range states where clinically relevant.
    - Normalize multi-dose supplement totals + units when evaluating checkup triggers.
    - Deduplicate recommended follow-ups by deterministic `panelId` / `biomarkerKey` rather than display title strings.

### 4.4 `MedicalSafetyEngine` Drug Class Coverage & Non-Clinical Disclaimer
- [ ] **Replace naive substring matching with tokenized INN/bilingual aliases and add medical disclaimer**
  - **Files:** `app/src/main/java/com/gymtracker/app/domain/MedicalSafetyEngine.kt#L25-L130`, EMR safety UI banner in `EmrTabSection.kt` / `HealthScreen.kt`.
  - **Root Cause:** Substring checks miss Ukrainian/brand equivalents or misfire; critical drug classes (anticoagulants/antiplatelets, SSRIs/SNRIs/MAOIs with 5-HTP/St. John's Wort, thyroid levothyroxine + Ca/Fe/Mg timing, statins, PPIs, beta-blockers, ACEi/ARBs + potassium) are incomplete; screen lacks clear non-clinical educational disclaimer.
  - **Fix:** Build an INN + English/Ukrainian/brand alias dictionary with word-boundary tokenization, expand safety rules with clear severity tiers, and surface a concise non-medical-advice disclaimer banner in the safety alert UI (`values/strings.xml` + `values-uk/strings.xml`).

### 4.5 `ReadinessEngine` No-Data Honesty (No Hallucinated `70` Score)
- [ ] **Return `NO_DATA` / nullable score when inputs are missing or stale (`> 48h`)**
  - **Files:** `app/src/main/java/com/gymtracker/app/domain/ReadinessEngine.kt#L62-L214`, `TodayViewModel.kt`, `TodayScreen.kt`.
  - **Root Cause:** When sleep, HRV, and resting HR are absent or weeks old, `ReadinessEngine` falls back to default midpoints producing a fake ~`70/100` "Good" readiness score.
  - **Fix:** Add explicit recency filter (`<= 48h` window for biometric recovery inputs) and return a structured result `ReadinessResult.Unavailable` (`score: Int? = null`) when required signals are absent/stale; update `TodayScreen` readiness card to show a clean `"Connect watch / log sleep for readiness"` state rather than a fabricated number.

### 4.6 Exercise Science, Recovery, PR & Supplement Schedule Math
- [ ] **Fix calorie double-counting / weight mismatch, recovery, PR & supplement schedule math**
  - **Files:**
    - `app/src/main/java/com/gymtracker/app/domain/SmartCalorieEngine.kt#L110-L152`
    - `app/src/main/java/com/gymtracker/app/data/repo/WorkoutMetricsRecomputer.kt#L41, #L120-L128`
    - `app/src/main/java/com/gymtracker/app/domain/MuscleRecoveryEngine.kt#L256-L464`
    - `app/src/main/java/com/gymtracker/app/domain/PrEngine.kt#L75-L80, #L277-L285, #L334`
    - `app/src/main/java/com/gymtracker/app/data/repo/WorkoutRepository.kt#L58-L59, #L331-L344`
    - `app/src/main/java/com/gymtracker/app/data/repo/SupplementRepository.kt#L47, #L366-L400`
    - `app/src/main/java/com/gymtracker/app/domain/SupplementScheduleEngine.kt#L270-L323`
  - **Fixes:**
    - `SmartCalorieEngine`: validate bodyweight fallback against scale/user prefs (`> 0`), avoid inflating active kcal when workout duration is `0` or already includes watch HR calories, and use active set timestamps/work duration cleanly.
    - `WorkoutMetricsRecomputer`: align `userWeightKg` lookup with workout date (latest valid weigh-in `<= workoutDate`), handle missing `startedAt` on `WorkoutSetEntity` gracefully, and fix duration edge cases (`#L41`, `#L120-L128`).
    - `MuscleRecoveryEngine`: audit secondary muscle decay weights, sleep/HRV modifier bounds, and cap/smooth multi-session fatigue accumulation (`#L256-L464`).
    - `PrEngine`: fix `Brzycki`/`Epley` `1RM` edge case at `reps == 1` vs `reps >= 37` (Brzycki denominator `37 - reps <= 0` causes negative/Inf `1RM`!), filter warmup/incomplete sets cleanly, and fix volume/rep PR tie-breaking (`#L75-L80`, `#L277-L285`, `#L334`).
    - `WorkoutRepository`: eliminate stale frozen date caches and ensure set/workout mutations run atomically inside `db.withTransaction`.
    - `SupplementRepository` & `SupplementScheduleEngine`: fix cycle on/off modulo boundary, timezone/day-of-week mask shifts, and inventory decrement/restock atomicity (`stockCount.coerceAtLeast(0.0)` inside transaction).

### 4.7 Health Connect Multi-App Dedup & Test-Only Fake Cleanup
- [ ] **Prevent multi-source watch calorie/sleep duplication & move `FakeHealthDataSource` out of `main`**
  - **Files:** `app/src/main/java/com/gymtracker/app/data/health/HealthConnectDataSource.kt#L90-L521`, `HealthSyncRepository.kt#L111, #L149-L157, #L208-L233`, `ConnectedDevicesScreen.kt#L142-L197`, `FakeHealthDataSource.kt`, `HealthModule.kt`.
  - **Root Cause:** Syncing steps/active calories/sleep across multiple Health Connect writer apps (e.g., OHealth + Mi Fitness + Samsung Health) double-counts overlapping sessions unless aggregated via `AggregateRequest` or priority/source deduplication; `FakeHealthDataSource` ships inside `src/main` instead of `src/test`.
  - **Fix:**
    - Prefer Health Connect `aggregate(...)` APIs for daily totals (steps, active/total calories) so Health Connect performs built-in overlap deduplication; for sessions (`ExerciseSessionRecord`, `SleepSessionRecord`), prioritize trusted/selected data origin or merge overlapping intervals cleanly.
    - Track incremental `changesToken` safely with `TokenExpiredException` fallback re-sync.
    - Move `FakeHealthDataSource.kt` to `app/src/test/java/...` and remove debug/fake bindings from production `HealthModule.kt` (or isolate behind `debug` sourceSet if needed for local previews).

### 4.8 Jefit CSV Importer Accuracy, Speed & Concurrency
- [ ] **Fix unit conversions, timezone, quote splitting, catalog map & picker lock**
  - **Files:** `JefitCsvParser.kt`, `JefitImportRepository.kt`, `JefitImportViewModel.kt`, `JefitImportScreen.kt` (under `data/importexport` or `ui/settings`).
  - **Root Cause:** Miles stored raw without `* 1.609344`; `logsRaw` misses `LBS_TO_KG` conversion; exercise mapping count reports total rows instead of `distinctEidsMapped`; UTC timestamps vs `ZoneId.systemDefault()` shift workout dates near midnight; section splitter breaks on commas inside quoted fields; `O(N*M)` linear exercise catalog lookup; UI lets user tap Pick/Import twice concurrently; import overwrites `remoteId`.
  - **Fix:**
    - Convert `distance_mi * 1.609344`, apply `LBS_TO_KG` (`0.45359237`) uniformly to `logsRaw`, and track `distinctEidsMapped`.
    - Parse/bucket local workout timestamps with `ZoneId.systemDefault()` and use dynamic earliest imported date for backfill range.
    - Use quote-aware CSV field/section parsing (RFC 4180 compliant).
    - Pre-index exercise catalog into `HashMap` by normalized name/alias (`O(1)` lookup).
    - Disable file-picker/import CTA while `isImporting == true` in `JefitImportViewModel` / `JefitImportScreen`.
    - Preserve existing `remoteId` (or generate stable UUID `remoteId` on new rows without clobbering synced entities).

### 4.9 PDF/Image OCR Memory Safety, Concurrency & PII Scrubbing
- [ ] **Stream OCR 1 page at a time, check EXIF rotation, serialize downloads & strip hardcoded PII**
  - **Files:** `app/src/main/java/com/gymtracker/app/data/health/MedicalDocumentOcrEngine.kt#L87-L196`, `app/src/main/java/com/gymtracker/app/domain/LabDocumentTextParser.kt#L35-L43`.
  - **Root Cause:** Rendering all PDF pages at high DPI concurrently causes OOM on multi-page lab PDFs; camera images ignore EXIF orientation tags; parallel Tesseract traineddata downloads race without a lock or integrity check; `PDFBoxResourceLoader.init` isn't synchronized; `LabDocumentTextParser.kt` contains hardcoded personal Ukrainian test strings (`лукашевич ольга`, `чегоринська` or similar hardcoded names/streets) in production parser code.
  - **Fix:**
    - Process PDF pages sequentially (1 page bitmap rendered, OCR'd, `.recycle()`d inside `try/finally`), cap max pages with a clear truncated-pages warning returned to the UI.
    - Read `ExifInterface` orientation on image URIs and rotate bitmap upright prior to OCR.
    - Guard `tessdata` download with a singleton `Mutex`, atomic temp-file write + rename, and SHA-256 checksum verification; synchronize `PDFBoxResourceLoader.init(context)` once in a thread-safe guard.
    - **Immediately strip** all hardcoded personal patient/street/lab PII strings from `LabDocumentTextParser.kt` and replace any boilerplate filtering with generic structural/header regex rules (e.g., generic `ПІБ:` / `Пацієнт:` / `Адреса:` field labels). Move personal test fixtures out of production assets/code.

---

## Phase 5: Room v3 Migration, DB/Performance Hygiene & Unified Reliable Sync/Backup

**Goal:** Eliminate silent `OnConflictStrategy.REPLACE` cascade data loss, migrate file/prefs-backed scale & watch data into Room cleanly via lossless `MIGRATION_2_3`, fix UI recomposition storms and full-table scans, and make Supabase sync + local backups rock-solid and conflict-safe.

### 5.1 Additive Lossless `MIGRATION_2_3` (`GymTrackerDatabase` v2 -> v3)
- [ ] **Upgrade Room schema from `version = 2` to `version = 3` with tested `MIGRATION_2_3`**
  - **Files:** `app/src/main/java/com/gymtracker/app/data/db/GymTrackerDatabase.kt#L1-L151`, `Entities.kt#L1-L657`, `Daos.kt#L1-L723`, `Converters.kt#L1-L101`, `ExerciseCatalogSeeder.kt#L1-L80`, `DatabaseModule.kt#L1-L39`.
  - **Checklist of additive/cleanup schema & DAO fixes:**
    1. Ensure `remoteId` columns across synced entities have unique partial/standard indices (`@Index(value = ["remoteId"], unique = true)` or `CREATE UNIQUE INDEX IF NOT EXISTS ...`).
    2. Add missing foreign-key/query index `index_supplement_logs_linkedWorkoutId` on `supplement_logs(linkedWorkoutId)`.
    3. Add `scheduleId` (nullable FK/indexed) and `createdAt` to `supplement_logs` (or whichever entity tracks supplement schedule linkage) and `startedAt` to `workout_sets` (`Long? = null`) to align with rest/set timing & Supabase parity.
    4. Migrate `scale_readings`, `watch_daily_activity`, and `watch_activities` from flat JSON/prefs/ad-hoc files into proper Room `@Entity` tables (`ScaleReadingEntity`, `WatchDailyActivityEntity`, `WatchActivityEntity`) with DAOs, plus one-time non-destructive import from existing JSON/DataStore records during migration/startup.
    5. Add `linkedLabReportRemoteId: String?` on `DoctorVisitEntity` (alongside/replacing broken `bigint` local ID cross-device links).
    6. **Eliminate `OnConflictStrategy.REPLACE` on parent entities** (`Daos.kt`): replace with `@Upsert` or `INSERT IGNORE` + explicit `@Update` / field-preserving upsert so parent updates never trigger `ON DELETE CASCADE` wiping child `WorkoutSetEntity` / `LabBiomarkerEntity` / `SupplementScheduleEntity` rows!
    7. Add `isDeleted: Boolean = false` (or `deletedAt: Long?`) soft-delete support on workouts/routines/EMR synced entities with DAO queries filtering `deletedAt IS NULL`, plus filtered `@Relation` / projection queries so soft-deleted child records never resurrect in UI.
    8. Implement proper `equals()` / `hashCode()` on `WorkoutMetricsEntity` (especially if holding array/list/float fields) so `StateFlow` / Compose diffing doesn't misfire.
    9. Harden `Converters.kt` against malformed JSON/enum strings (safe fallback instead of crashing Room cursor reads).
    10. Wrap `ExerciseCatalogSeeder` seeding inside `db.withTransaction { ... }` and switch `UserPreferencesRepository` `exerciseGoalsKg` keys from localized/mutable display names to stable exercise `slug` keys (with migration from old names -> slugs).
    11. Remove hardcoded user metrics (`182`, `1993`, `105.0`, `93..117`) from prefs/defaults—use `null` / "Not set" until entered by user or read from Health Connect/scale.
    12. Write Room `MigrationTestHelper` (or Robolectric/SQLite `SupportSQLiteOpenHelper` schema verification test) proving v2 -> v3 preserves 100% of existing rows, indices, and foreign keys.

### 5.2 Eliminate Full-Table Scans, Recomposition Storms & Frozen Timestamps
- [ ] **Fix reactive DB queries, 1s ticker blast radius, and day-rollover staleness**
  - **Files:** `WorkoutRepository.kt#L192, #L200, #L276, #L355-L358`, `ScaleReadingsRepository.kt`, `ActiveWorkoutViewModel.kt`, `ActiveWorkoutScreen.kt`, `TodayViewModel.kt`, `TodayScreen.kt#L267, #L588`.
  - **Fixes:**
    - Add targeted SQL queries in `Daos.kt` (`observeLatestValid()` for scale weigh-in, `observeLastWorkoutStartedAt()`, date-bounded `ORDER BY ... DESC LIMIT N`) instead of loading entire history tables into Kotlin to call `.maxByOrNull` / `.firstOrNull`.
    - Isolate `ActiveWorkoutViewModel`'s 1-second timer tick into its own narrow `StateFlow<WorkoutTimerUiState>` collected **only** inside a small `WorkoutTimerHeader` leaf composable, eliminating full-screen `ActiveWorkoutScreen` recompositions every second.
    - Replace frozen `LocalDate.now()` initialized once inside ViewModels with a `todayFlow` ticker emitting on midnight rollover / `ON_RESUME` piped via `flatMapLatest` so leaving the app open past midnight updates Today, Stack, and Recovery screens automatically.
    - Add a `>= 5 minutes` debounce to `ON_RESUME` Health Connect sync triggers so switching back from another app doesn't spam Health Connect.
    - Wrap expensive sorting/filtering/mapping in `TodayScreen.kt#L267, #L588` inside `remember(key)` or move into ViewModel `Flow.map` on `Dispatchers.Default`.

### 5.3 Cloud Sync & Local Backup Overhaul (`Supabase` + ZIP Snapshots)
- [ ] **Fix auth refresh races, pagination limits, FK sync order, tombstones & ZIP backup fidelity**
  - **Files:** `app/src/main/java/com/gymtracker/app/data/cloud/SupabaseHttpClient.kt#L1-L263`, `CloudSyncManager.kt#L1-L1200`, `app/src/main/java/com/gymtracker/app/work/CloudSyncWorker.kt#L1-L75`, `app/src/main/java/com/gymtracker/app/data/repo/BackupRepository.kt#L1-L410`, `supabase/schema.sql#L1-L538`.
  - **Architectural Decision Note:** Evaluate whether multi-device bidirectional 25-table row sync via custom `CloudSyncManager` (`1,200` LOC) is required vs an encrypted Supabase Storage ZIP snapshot for single-user backup/restore. **Unless preserving multi-device row-level sync explicitly**, keep incremental sync working cleanly *or* clearly isolate sync behind a single transactional engine with:
    1. **Single-flight token refresh `Mutex`** in `SupabaseHttpClient` so concurrent `401` responses trigger one `/auth/v1/token?grant_type=refresh_token` call and retry cleanly (stopping refresh loops on `400`/`401` invalid_grant by marking session signed-out).
    2. **PostgREST pagination (`Range: offset-limit` loop)** on all `PULL` queries so `> 1,000` sets/logs/scale readings are never silently truncated.
    3. **Strict topological dependency push order:** push parents (`exercises`, `workouts`, `routines`, `supplements`, `lab_reports`, `doctor_visits`) -> resolve/preserve UUID `remoteId` -> push children (`workout_sets`, `routine_exercises`, `supplement_schedules`, `supplement_logs`, `lab_biomarkers`), and handle `doctor_visits.linked_lab_report_remote_id` in `supabase/schema.sql` (`uuid` instead of raw local `bigint`).
    4. **Atomic tombstones (`deleted_at`):** propagate deletes across devices using `deleted_at` timestamps and last-write-wins `updated_at` checks instead of silently resurrecting deleted items on next pull.
    5. **Align `supabase/schema.sql`** with Room v3 columns (`workout_sets.started_at`, `supplement_logs.schedule_id` / `created_at`, `scale_readings`, `watch_activities`, `doctor_visits.linked_lab_report_remote_id`).
    6. **`CloudSyncWorker` constraints & uniqueness:** enqueue with `NetworkType.CONNECTED` + `ExistingWorkPolicy.KEEP` / `APPEND_OR_REPLACE`, backoff policy, and non-silent failure surfacing in `SettingsScreen`.
    7. **`BackupRepository` ZIP safety:** wrap restore in `db.withTransaction`, include `scale_readings` / `watch_*` / `emr_vault/` attachments cleanly with path-traversal protection (`!entry.name.contains("..")`), stream large entries, and support optional passphrase/Keystore-backed ZIP encryption (`Zip4j` or AES-GCM envelope) or clear unencrypted-warning UI.

---

## Phase 6: Missing Core Gym Workflows & God-File Decomposition

**Goal:** Deliver the core everyday gym features missing from the tracker (routine builder, custom exercises, post-workout edit, fast inline logging), fix EMR delete cascades & meal links, and break up `11,437` LOC across 7 monolithic screens + `819` LOC `HealthViewModel`.

### 6.1 Routine & Routine Day Builder
- [ ] **Build full CRUD for workout routines, days, target exercises, sets/reps & ordering**
  - **Files:** `GymScreen.kt`, `GymViewModel` (under `ui/gym/`), `WorkoutRepository.kt`, new `ui/gym/RoutineBuilderScreen.kt` (or sheets/route in `Routes.kt` + `MainScreen.kt`).
  - **Requirements:** Create routine -> add/rename/reorder days -> pick exercises from catalog -> configure target sets, rep range, rest duration -> save atomically via `WorkoutRepository` -> start workout directly from any routine day, plus edit/duplicate/delete routines.

### 6.2 Custom Exercise Creation & Editing
- [ ] **Allow users to create and edit custom exercises in-app**
  - **Files:** `GymScreen.kt`, `ExercisePickerDialog` / `ExerciseDetailScreen.kt`, `WorkoutRepository.kt`, new `ui/gym/CreateExerciseDialog.kt`.
  - **Requirements:** Name, category/equipment, primary muscle + secondary muscles (mapped cleanly to `MuscleRecoveryEngine` muscle groups), tracking type (weight+reps, bodyweight, duration/distance), custom slug generation (`custom_<sanitized>_<shortHash>`) marked `isCustom = true` so `ExerciseCatalogSeeder` never overwrites user exercises.

### 6.3 Completed Workout Editing
- [ ] **Support editing sets, weights, reps, timestamps & notes on past completed workouts**
  - **Files:** `WorkoutSummaryScreen.kt`, `WorkoutSummaryViewModel` (under `ui/gym/`), `WorkoutRepository.kt`, `WorkoutMetricsRecomputer.kt`.
  - **Requirements:** Edit or delete existing sets, add missed sets/exercises, adjust start/end times or workout notes, then invoke `WorkoutMetricsRecomputer.recomputeWorkoutId(workoutId)` + `PrEngine` recomputation inside a transaction so volume, estimated 1RM, muscle recovery, calorie estimate, and PR badges remain 100% consistent.

### 6.4 Streamlined Inline Set Logging in `ActiveWorkoutScreen`
- [ ] **Remove redundant taps per set and support fast gym ergonomics**
  - **Files:** `app/src/main/java/com/gymtracker/app/ui/gym/ActiveWorkoutScreen.kt` (decomposed), `ActiveWorkoutViewModel.kt`.
  - **Requirements:** Pre-fill new/next set weight & reps from the previous set or last session's performance (`Previous: 80x8` ghost hint + one-tap check button to complete set and auto-start exercise rest timer), `+1.25 / +2.5 / +5` quick plate steppers or instant keyboard entry, set type badge (`Warmup`, `Working`, `Drop`, `Failure`), and swipe/confirm delete set without nested modal hoops.

### 6.5 EMR Cascading Cleanup & Meal Relation Fidelity
- [ ] **Fix orphaned attachments/records on EMR delete & meal-to-supplement timing accuracy**
  - **Files:** `app/src/main/java/com/gymtracker/app/data/repo/MedicalRecordsRepository.kt#L160-L174, #L258-L287`, `SupplementRepository.kt`.
  - **Fix:** Inside `db.withTransaction`, delete/unlink dependent `LabBiomarkerEntity` rows, update/clear `DoctorVisitEntity.linkedLabReportId` / `linkedLabReportRemoteId`, delete attached files via `EmrAttachmentStorage.deleteAttachment`, and verify meal-linked `SupplementLogEntity` relations preserve accurate meal timing/metadata rather than broken or hardcoded links.

### 6.6 Decompose Monolithic UI Files, Preserve Drafts Across Rotation & Declutter `TodayScreen`
- [ ] **Decompose `StackScreen` (`2,850` LOC -> modular package)**
  - **Target package:** `app/src/main/java/com/gymtracker/app/ui/stack/`
  - Extract into focused files (`< 350–450` LOC each): `StackScreen.kt` (shell + tabs), `StackScheduleTab.kt`, `StackCatalogTab.kt`, `StackInsightsTab.kt`, `SupplementFormSheet.kt`, `CaffeineTrackerCard.kt`, `ProtocolPresetSheet.kt`. Lift open sheet/dialog/form drafts into `rememberSaveable` or `StackViewModel`.
- [ ] **Decompose `HealthScreen` (`2,187` LOC) + `EmrTabSection` (`1,099` LOC) + `HealthViewModel` (`819` LOC)**
  - **Target package:** `app/src/main/java/com/gymtracker/app/ui/health/`
  - Split UI into `HealthScreen.kt` (tabs + biometric gate container), `LabsOverviewTab.kt`, `BiomarkerDetailSheet.kt`, `EmrTabSection.kt`, `EmrVisitsSection.kt`, `EmrPrescriptionsSection.kt`, `EmrLabReportsSection.kt`, `MedicalOcrReviewDialog.kt`.
  - Split `HealthViewModel` collaborators cleanly (`LabsUiStateDelegate` / `EmrUiStateDelegate` / `CheckupEngineRunner` or feature-scoped ViewModels for Labs vs EMR) and hold modal/draft states across rotation.
- [ ] **Decompose `ActiveWorkoutScreen` (`1,332` LOC), `GymScreen` (`1,014` LOC), `ExerciseDetailScreen` (`923` LOC), `XiaomiScaleScreen` (`1,032` LOC)**
  - Split each screen cleanly into TopBar/Header, Exercise/Set cards, Dialogs/Pickers, and History/Chart subcomponents; convert all surviving form/dialog flags to `rememberSaveable` (`0/43` -> `100%` rotation-safe across `StackScreen`, `EmrTabSection`, `ActiveWorkoutScreen`, `HealthScreen`).
- [ ] **Declutter `TodayScreen`**
  - **Files:** `app/src/main/java/com/gymtracker/app/ui/today/TodayScreen.kt#L1-L665`, `TodayViewModel.kt#L1-L258`.
  - **Fix:** Replace stacked dense diagnostic cards with a focused hierarchy: (1) Active Workout Banner (when running), (2) Readiness & Recovery Summary (honest state when no watch/sleep data), (3) Today's Planned Workout CTA, (4) Today's Supplement Checklist summary (expandable/navigable), (5) Recent Highlights (latest PR / weigh-in). Move secondary metrics behind expandable sections or their dedicated tabs.

---

## Phase 7: Test Suite & Final Release Verification

**Goal:** Raise unit & migration test coverage to catch every regression fixed in Phases 1–6, add Compose UI/navigation smoke tests, verify release R8 build, lint, localization parity, and confirm `Insights` preservation.

### 7.1 Unit, Domain, Security & DB Migration Tests (`app/src/test`)
- [ ] **Domain & Clinical Engine Tests**
  - `SupplementInteractionEngineTest`: exact word boundaries (`iron` vs `spironolactone`), Ukrainian aliases, manual override persistence.
  - `PersonalizedDosingEngineTest`: unit conversions (`nmol/L` <-> `ng/mL`, `pmol/L` <-> `pg/mL`, `umol/L` <-> `mg/dL`), sex-specific ferritin targets, supplement unit scaling, `[reportDate - 2d, reportDate]` training window.
  - `SmartCheckupEngineTest`: `dates.max()`, `ABOVE_OPT` triggers, ID deduplication.
  - `MedicalSafetyEngineTest`: new drug class rules & bilingual INN matching.
  - `ReadinessEngineTest`: `Unavailable` / `null` score when empty or `> 48h` stale.
  - `PrEngineTest` & `SmartCalorieEngineTest` & `MuscleRecoveryEngineTest`: Brzycki `reps = 1`, `reps >= 37` safety, historical user weight lookup, zero-duration workout safety.
  - `XiaomiBodyCompositionCalculatorTest`: smooth monotonic curve across `62.9`, `63.0`, `63.1` with no discontinuity cliff.
- [ ] **Parser, Importer & Security Tests**
  - `JefitCsvParserTest`: miles->km, `logsRaw` lbs->kg, `distinctEidsMapped`, quoted commas inside exercise notes, midnight timezone handling.
  - `LabDocumentTextParserTest`: confirm zero hardcoded PII patterns; clean parsing of bilingual lab PDFs.
  - `BiometricHelperTest` / `TokenEncryptionTest` / `SupabaseHttpClientTest`: fail-closed biometric decision logic, AEAD token encrypt/decrypt + legacy plaintext migration, `cleanUrl()` rejects `http://`, single-flight `401` refresh `Mutex`.
- [ ] **Room v2 -> v3 Migration & Repository Transaction Tests**
  - `GymTrackerMigrationTest`: build v2 SQLite schema, insert representative rows (workouts, sets, supplements, schedules, logs, labs, visits, scale JSON, prefs goals), run `MIGRATION_2_3`, verify 100% lossless retention, new columns, unique `remoteId` indices, and soft-delete filtering.
  - `WorkoutRepositoryTest` & `MedicalRecordsRepositoryTest` & `BackupRepositoryTest`: parent upsert preserves children (no `REPLACE` cascade wipe), `recomputeWorkoutId`, EMR attachment cleanup, ZIP restore rollback/path-traversal rejection.

### 7.2 Compose UI & Navigation Smoke Tests (`app/src/androidTest` or Robolectric Compose)
- [ ] **Create initial Compose UI test suite (currently `0` `androidTest` files)**
  - **Tests to add:**
    - `MainNavigationSmokeTest`: verify all **5 bottom tabs** render and navigate cleanly, explicitly asserting **`Insights` tab (`Routes.INSIGHTS`) exists, is clickable, and renders `InsightsScreen` without crash**.
    - `ThemeContrastSmokeTest`: render key screens in both Light and Dark mode without crash.
    - `ActiveWorkoutFlowTest`: start workout -> log set -> verify rest timer state -> survive rotation (`StateRestorationTester`) -> edit & finish workout.
    - `EmrLockRotationTest`: verify EMR locked screen remains locked on rotation and unlocks/re-locks cleanly on lifecycle change.

### 7.3 Final Release Verification Gate
- [ ] Run `./gradlew.bat testDebugUnitTest` — **0 failures, 0 skipped tests**.
- [ ] Run `./gradlew.bat lintDebug` — **0 errors** (review and resolve critical warnings on `MissingPermission`, `NewApi`, `UnusedResources`).
- [ ] Run `./gradlew.bat assembleRelease` — succeeds cleanly with `isMinifyEnabled = true` and `isShrinkResources = true`.
- [ ] Verify string parity: `values/strings.xml` and `values-uk/strings.xml` have identical key sets and `0` unused keys.
- [ ] Verify grep sanity checks across `app/src/main/java`:
  - `Insights` files and `Routes.INSIGHTS` tab still present and intact.
  - `String.format` without explicit `Locale`: `0` occurrences.
  - `http://` cleartext endpoints or hardcoded personal PII defaults (`182`, `1993`, `105.0`, personal names): `0` occurrences in production code.
  - `OnConflictStrategy.REPLACE` on parent Room entities: `0` occurrences.
  - Unencrypted token keys in plaintext DataStore: `0` occurrences.
- [ ] Update checkboxes `[x]` in this document as each phase finishes and attach final command outputs/test counts in your completion report.
