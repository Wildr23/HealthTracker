# Health Tracker (`com.gymtracker.app`, v2.1.0) — Product, UX & Logic Audit

> **Audit Mode:** Read-only external audit (0 production files modified).  
> **Scope:** Full inspection across all 5 bottom-nav tabs (`Today`, `Gym`, `Stack` [Food + Stack], `Health`, `Insights`), secondary screens (`ActiveWorkout`, `WorkoutSummary`, `ExerciseDetail`, `MuscleRecovery`, `SleepDetail`, `WatchActivity`, `XiaomiScale`, `ConnectedDevices`, `Settings`), all ViewModels, Repositories, Room Schema/DAOs, Domain Engines, AI Router/Payloads, Health Connect, Xiaomi BLE Scale, Supabase Cloud Sync, and EN/UK localization.  
> **Target Device Profile:** Android 14/15 (`minSdk = 34`, `targetSdk = 35`), Samsung Galaxy S25 Ultra (tall 120Hz OLED, 12GB RAM — long-lived background process, aggressive One UI battery/FGS policies, one-handed daily use).  
> **Build Metadata Note:** `app/build.gradle.kts:27-28` still reports `versionCode = 16` / `versionName = "1.10.0"` despite `v2.1.0` nutrition & holistic features on disk.

---

## Executive Summary — Why Daily Use Feels Heavy

Health Tracker has an unusually deep feature set for a personal Android app (Jefit-grade gym logger, offline sleep staging, Xiaomi BLE scale, Health Connect, supplement half-life & compatibility engine, AI food/OCR parser, EMR medical vault, and holistic cross-module insights). However, rapid feature accretion across 5 tabs has produced **five structural problems** that make everyday use feel slower, denser, and less trustworthy than it should:

1. **Multi-level chrome & misleading IA:** The 5 bottom tabs hide **15+ sub-views** via nested `TabRow`s and secondary `FilterChip` switchers (e.g., `Stack` icon/label opens `Food` by default; `Health` hides 6 views behind 4 tabs + 2 sub-mode switchers; `Gym` hides 4 modes behind 3 tabs + edit toggles). Users routinely tap 3–4 levels deep for daily actions (logging pain, starting a weigh-in, editing calorie targets).
2. **No single source of truth for core health state:** Body weight has **4** conflicting precedence rules; illness/injury/pain is split across **4** unlinked systems (`prefs.injuredMuscles`, `BodyPainLogEntity`, `HealthEventEntity`, `MedicalCaseEntity`); Readiness computes with live HR on Today/Health but without live HR on Insights/ActiveWorkout; Energy Balance mixes `04:00` waking day with `00:00` calendar midnight.
3. **Silent data loss, state loss, and sync resurrection:** Zero `ModalBottomSheet`s guard against accidental swipe-down (wiping paid Gemini food/OCR scans and forms); several destructive deletes have zero confirmation; Supabase sync filters out tombstones before upload and swallows Health+/Food errors inside `runCatching` before marking everything `SYNCED`; Health Connect sync can double sleep hours and wipe existing workout HR/calories; JSON backup omits 18 of 29 Room tables.
4. **Main-thread ViewModel stalls & 7-minute AI worst-case hangs:** `TodayViewModel`, `GymViewModel`, `StackViewModel`, `NutritionViewModel`, `HealthViewModel`, and `InsightsViewModel` all run heavy multi-year Room `combine` pipelines **on `Dispatchers.Main.immediate`** (no `.flowOn(Dispatchers.Default)`), re-running full-history scans on every keystroke or chip tap. `AiModelRouter` retries 5–6 speculative models sequentially at 70s timeout each — even offline or on HTTP 400.
5. **Engineering & clinical jargon exposed on daily screens:** Daily cards surface raw enum names (`LEFT_SHOULDER`, `CAPSULE`, `BELOW_OPT`), raw vendor/model strings (`OHealth`, `gemini-3.5-flash-lite`, `0x181B`, `RR ×10 Fix`), untranslated Cyrillic/English leaks, and developer personal defaults (`105.0 kg`, `182 cm`, Odessa clinics).

---

# P0 — Logic Bugs & Data/State Loss

Issues in this section break user trust, corrupt metrics, lose user work/money (AI calls), or silently resurrect/wipe data.

---

## P0-1. Supabase Cloud Sync Resurrects Deleted Records & Silently Drops Edits
- **Files:**
  - `app/src/main/java/com/gymtracker/app/data/cloud/CloudSyncManager.kt:170, 242, 256, 272, 292, 360, 379, 439, 601-966`
  - `app/src/main/java/com/gymtracker/app/data/db/Daos.kt:78-79, 166-173, 248-255, 466-467, 957-979`
  - `app/src/main/java/com/gymtracker/app/data/repo/WorkoutRepository.kt:171-173, 301-306, 319, 324, 380-382, 399-403`
  - `app/src/main/java/com/gymtracker/app/data/repo/RoutineBuilderRepository.kt:294-297`
- **User Scenarios:**
  1. **Hard-delete resurrection:** User deletes a finished workout from `WorkoutSummaryScreen`, deletes a bad set, or removes an exercise from a routine day. Local rows are hard-deleted (`DELETE FROM ...`), while Supabase rows remain live (`deleted_at = null`) because `SupabaseHttpClient` has no HTTP `DELETE`. On next `restoreFromCloud()`, every deleted workout, set, and routine exercise **resurrects**.
  2. **Soft-delete tombstone drop:** User deletes a routine or routine day (`RoutineBuilderRepository.deleteRoutine/deleteRoutineDay` sets `deletedAt = now, syncState = PENDING_UPLOAD`). `CloudSyncManager` queries `getAllRoutinesOnce()` / `getAllDaysOnce()` / `getAllWorkoutsOnce()` / `getAllAsc()`, which ALL filter `WHERE deletedAt IS NULL`. Tombstones are never uploaded, and line `966` (`markAllSyncedUpTo(syncCutoff)`) flips those tombstones to `SYNCED` anyway!
  3. **Silent `runCatching` swallow:** Uploads for `supplement_schedules`, ALL Health+/EMR/Labs tables, `saved_foods`, and `food_logs` (`CloudSyncManager.kt:601-964`) are wrapped in bare `runCatching { ... }`, followed unconditionally by `markAllSyncedUpTo(syncCutoff)` (`:966`). Any transient 502/timeout/401 silently marks failed edits and deletes as `SYNCED` permanently.
  4. **Active-workout race:** During an active workout (`isInProgress = 1`), background sync skips uploading its `workout_exercises` and `workout_sets` (`:292, 361, 380`), **but `SyncStateDao.markWorkoutExercisesSynced` (`Daos.kt:972`) and `markWorkoutSetsSynced` (`:975`) omit `isInProgress = 0`**, marking un-uploaded sets as `SYNCED`.
  5. **Cloud-wins overwrite & missing triggers:** `restoreFromCloud()` never compares `updatedAt` or checks local `PENDING_UPLOAD` (overwriting newer local edits across all 22 tables), drops `WorkoutSetEntity.startedAt` and `DoctorVisitEntity.linkedLabReportId`, never restores `watch_activities`, and ignores v2.1.0 nutrition goals / v2 `exerciseGoalConfigs`. Mutations in `NutritionRepository`, `HealthJournalRepository`, `MedicalRecordsRepository`, `WorkoutRepository` (body weights/set edits), and `SupplementRepository` (`undoLogs`, `restock`) never enqueue `CloudSyncWorker.enqueueDebouncedIncremental()`.
- **Minimal, High-Impact Fix:**
  1. Convert workout/set/exercise/routine-day-exercise deletes to soft-deletes (`deletedAt = now, syncState = PENDING_UPLOAD`).
  2. Add dedicated `getAllIncludingDeletedOnce()` (or `getPendingSyncOnce()`) DAO queries for `CloudSyncManager` so tombstones are always uploaded.
  3. Track per-table upload success and call `mark<Table>Synced(syncCutoff)` **only** for tables whose batch upsert succeeded; add `AND workoutId IN (SELECT id FROM workouts WHERE isInProgress = 0)` to `markWorkoutExercisesSynced` / `markWorkoutSetsSynced`.
  4. In `restoreFromCloud()`, only overwrite a local row when `remote.updatedAt > local.updatedAt` (or `local.syncState == SYNCED`).

---

## P0-2. Self-Inflicted Sleep Duration Doubling & Destructive Health Connect Syncs
- **Files:**
  - `app/src/main/java/com/gymtracker/app/data/health/HealthConnectDataSource.kt:144-146, 260-306, 667-674, 731-732, 779, 847, 930-939, 1587`
  - `app/src/main/java/com/gymtracker/app/data/health/HealthSyncRepository.kt:221-264`
  - `app/src/main/java/com/gymtracker/app/data/db/Daos.kt:641-683`
  - `app/src/main/java/com/gymtracker/app/data/health/WatchActivityRepository.kt:132-178`
- **User Scenarios:**
  1. **7h sleep becomes 14h:** User enables/taps "Write Estimated Sleep to Health Connect" (`ht_est_sleep_*`). On next sync, `readDailyVitalsHistory` (`:930-939`) and `readTodaySummary` (`:667-674`) do **not** filter out `context.packageName` / `ht_est_sleep_*` (unlike `readOvernightSleepTelemetry` at `:144-146`) and sum every `SleepSessionRecord` without interval merging. Days 8–60 permanently double `sleepMinutes` (7h → 14h), corrupting 30d/90d charts and sleep debt.
  2. **Workout HR & Watch Calories wiped:** `HealthSyncRepository.syncWorkout()` (`:234-235`) deletes `hr_samples` and `calorie_buckets` **before** checking if HC returned data. Triggering 90-day Backfill without `READ_HEALTH_DATA_HISTORY` (or during an empty/revoked read) wipes previously synced or cloud-restored HR & calories and overwrites `hcStatus = NO_DATA`.
  3. **60-day dirty write storm on every sync:** `DailyVitalsDao.upsertMerged()` (`Daos.kt:676-679`) stamps `updatedAt = Instant.now()` and `syncState = PENDING_UPLOAD` **before** checking `if (merged != existing)`. Every HC sync rewrites all 60 SQLite rows and forces Supabase to re-upload 60 days.
  4. **Cache wipe & non-OHealth zero active kcal:** `WatchActivityRepository.kt:173-177` overwrites cached history even when a background sync returns empty (e.g., missing Android 14/15 `READ_HEALTH_DATA_IN_BACKGROUND`); `HealthConnectDataSource.kt:779, 847, 1587` hardcodes `OHEALTH_PACKAGE`, zeroing `activeKcal` for Galaxy Watch / Pixel Watch / Garmin users.
- **Minimal, High-Impact Fix:**
  1. Exclude `context.packageName` and `clientRecordId?.startsWith("ht_est_sleep_") == true` in `readDailyVitalsHistory()` and `readTodaySummary()`, and merge overlapping intervals per night.
  2. In `HealthSyncRepository.syncWorkout()`, only replace `hr_samples` / `calorie_buckets` when `finalHr.isNotEmpty()` / `calSlices.isNotEmpty()` (never erase existing telemetry on `NO_DATA` / `ERROR`).
  3. In `DailyVitalsDao.upsertMerged()`, compare data fields *first* (preserving `existing.updatedAt`/`syncState`), and only stamp `updatedAt = now, syncState = PENDING_UPLOAD` if data actually changed.
  4. Resolve daily active calories using `prefs.watchSourcePackage` with fallback to all non-ignored origins.

---

## P0-3. Accidental Swipe/Back Press Discards Paid AI/OCR Results & Unsaved Forms
- **Files:**
  - `app/src/main/java/com/gymtracker/app/ui/nutrition/NutritionSheets.kt:86-90, 369-384, 655, 832` (`NutritionPreviewSheet`, `FoodLogEditorDialog`, `NutritionGoalsDialog`)
  - `app/src/main/java/com/gymtracker/app/ui/stack/StackScreen.kt:472-543, 545-619, 2208-2227, 2390-2478` (Bottle Scan dialog, Web Search dialog, `AddEditSupplementSheet`)
  - `app/src/main/java/com/gymtracker/app/ui/gym/goals/GoalEditorBottomSheet.kt:85, 137-141`
  - `app/src/main/java/com/gymtracker/app/ui/workout/ActiveWorkoutScreen.kt:632-636, 658-679, 1679` (`SetEditBottomSheet`, Exercise Note dialog)
  - `app/src/main/java/com/gymtracker/app/ui/gym/RoutineBuilderDialogs.kt:70, 126, 215, 293` (`CreateCustomExerciseDialog`, etc.)
  - `app/src/main/java/com/gymtracker/app/ui/health/HealthScreen.kt:1194-1220, 1271-1371, 1875, 1924, 2356` (Lab Archive Preview, `LabReportEditorDialog`, Pain/Event/Weight dialogs)
  - `app/src/main/java/com/gymtracker/app/ui/health/EmrTabSection.kt:274-312, 624, 811-855` (`VisitEditorDialog`, Add Allergy, Deep Medical AI card)
- **User Scenarios:**
  1. **Paid Gemini Food/Photo/Bottle OCR wiped on swipe:** User photographs a meal or supplement bottle, waits for Gemini Vision, adjusts grams in `NutritionPreviewSheet`, and accidentally swipes down while scrolling the item list (or taps outside the Bottle Scan / Lab Archive Import / Web Search dialog). All AI results and manual edits vanish instantly with zero confirmation.
  2. **Rotation wipes full EMR/Lab/Food/Supplement forms:** `LabReportEditorDialog`, `VisitEditorDialog`, `AddEditSupplementSheet`, and `NutritionTab.editingLog` (`NutritionTab.kt:110`) store form state in plain `remember` instead of `rememberSaveable`. Rotating the phone or backgrounding to check a lab PDF wipes all typed entries.
  3. **Back-button dead-end in EMR/Lab editors:** `LabReportEditorDialog` (`HealthScreen.kt:1370-1371`) and `VisitEditorDialog` (`EmrTabSection.kt:854-855`) set `dismissOnBackPress = false` with **no `BackHandler`**, making Samsung One UI edge-back gesture silently do nothing.
  4. **Plates shortcut discards unsaved set edits:** In `ActiveWorkoutScreen.kt:632-636`, tapping "Plates" inside `SetEditBottomSheet` closes the sheet without saving the edited weight/reps first.
  5. **Orphaned vault files on cancel:** Cancelling OCR lab/visit/bottle scan drafts (`HealthViewModel.kt:769-773, 859-863`, `StackViewModel.kt:678`) never deletes copied private PDFs/images from `filesDir/emr_vault`.
- **Minimal, High-Impact Fix:**
  1. Introduce one shared `GuardedModalBottomSheet` helper (`confirmValueChange = { it != SheetValue.Hidden || !isDirty }`, `ModalBottomSheetProperties(shouldDismissOnBackPress = !isDirty)`, plus an explicit "Discard unsaved changes?" confirm dialog when dirty) and apply it to `NutritionPreviewSheet`, `AddEditSupplementSheet`, `GoalEditorBottomSheet`, and `SetEditBottomSheet`.
  2. Apply `DialogProperties(dismissOnClickOutside = !isDirty, dismissOnBackPress = !isDirty)` + `BackHandler` (which opens the discard confirmation dialog!) on `LabReportEditorDialog`, `VisitEditorDialog`, Scanned Bottle dialog, Web Search dialog, Lab Archive Preview, and `CreateCustomExerciseDialog`.
  3. Persist `emr_vault` temp files only on Save (delete on dismiss) and switch form states to `rememberSaveable` (or ViewModel draft state).

---

## P0-4. Unconfirmed Single-Tap Destructive Deletes & Orphaned Clinical Data
- **Files:**
  - `app/src/main/java/com/gymtracker/app/ui/insights/InsightsReportSection.kt:193-198` + `AiCoachRepository.kt:192-194` (Saved AI Reports — also misses `CloudSyncWorker` enqueue)
  - `app/src/main/java/com/gymtracker/app/ui/health/EmrTabSection.kt:392-394, 592-594` (Allergies & Prescriptions — tiny `28.dp` trash buttons!)
  - `app/src/main/java/com/gymtracker/app/data/repo/MedicalRecordsRepository.kt:164-175` (Orphaned prescriptions after visit delete)
  - `app/src/main/java/com/gymtracker/app/ui/health/HealthScreen.kt:1776-1778, 1848-1850` (Pain logs & Health Journal events)
  - `app/src/main/java/com/gymtracker/app/ui/gym/GymScreen.kt:295, 460, 570` (Routines, Routine Days, Routine Exercises)
  - `app/src/main/java/com/gymtracker/app/ui/workout/ActiveWorkoutScreen.kt:746, 1538, 1692` (Exercises & completed sets mid-workout)
  - `app/src/main/java/com/gymtracker/app/ui/nutrition/NutritionTab.kt:966` + `NutritionSheets.kt:593` (Food logs & Saved Foods)
  - `app/src/main/java/com/gymtracker/app/ui/stack/StackScreen.kt:2185, 2823` (Supplements & Intake History logs)
- **User Scenarios:**
  1. Trying to collapse a Monthly AI Report in `Insights` (`InsightsReportSection.kt:193`), a slight thumb miss hits the adjacent trash icon and permanently deletes the report with zero confirm/Undo.
  2. Tapping a `28.dp` trash icon in `EMR` deletes a life-critical **drug allergy** (e.g., Penicillin) or prescription immediately with no confirmation.
  3. Deleting a Doctor Visit (`MedicalRecordsRepository.kt:164-175`) soft-deletes the visit but **leaves its `MedicalPrescriptionEntity` rows active**; they vanish from the EMR UI (which only renders Rx nested under visits) yet keep firing phantom warnings in `DoctorBriefGenerator`, `rxSafetyAlerts`, and `WorkoutHealthSafetyEngine` forever!
  4. Deleting a whole Routine in `Gym` edit mode (`GymScreen.kt:295`) fires immediately on 1 tap with no confirmation.
- **Minimal, High-Impact Fix:**
  1. Require confirmation dialogs for high-impact deletes (Routines, Days, Supplements, Allergies, Prescriptions, AI Reports, Active Exercises with completed sets) and `Snackbar + Undo` for quick log deletes (Food logs, Saved foods, Pain logs, Health events, Intake history).
  2. Cascade soft-delete (or offer detach) to linked `MedicalPrescriptionEntity` rows inside `MedicalRecordsRepository.deleteVisit()`.

---

## P0-5. Logical `04:00` Waking-Day (`StackDayClock`) vs `00:00` Midnight & Frozen ViewModel Clocks
- **Files:**
  - `app/src/main/java/com/gymtracker/app/ui/today/TodayViewModel.kt:126, 142, 174, 220, 278-287`
  - `app/src/main/java/com/gymtracker/app/ui/stack/StackViewModel.kt:207-212, 229-234, 367-374`
  - `app/src/main/java/com/gymtracker/app/ui/insights/InsightsViewModel.kt:99, 106, 109`
  - `app/src/main/java/com/gymtracker/app/domain/holistic/HolisticHealthSnapshot.kt:439, 1059-1111, 1191-1193, 1503`
  - `app/src/main/java/com/gymtracker/app/work/StackReminderReceiver.kt:89-91, 144-145, 188-189`
  - `app/src/main/java/com/gymtracker/app/domain/CaffeineHalfLifeEngine.kt:69-81`
  - `app/src/main/java/com/gymtracker/app/ui/stack/StackScreen.kt:821, 841, 886, 956-993, 1067-1095, 2090-2096`
  - `app/src/main/java/com/gymtracker/app/domain/PreWorkoutFuelingEngine.kt:65-83`
  - `app/src/main/java/com/gymtracker/app/ui/summary/WorkoutSummaryViewModel.kt:91, 135-156`
- **User Scenarios:**
  1. **Frozen ViewModels overnight (Galaxy S25 Ultra 12GB RAM):** `TodayViewModel.kt:142`, `StackViewModel.kt:211`, `NutritionRepository.kt:77`, and `InsightsViewModel.kt:99` evaluate `StackDayClock.logicalToday()` / `LocalDate.now()` **once at ViewModel construction**. When the app stays alive in RAM past `04:00 AM`, `Today` keeps showing yesterday's food calories, `Stack` keeps showing yesterday's nutrition, and `Insights` silently drops all new-day meals because `logicalDate <= frozenEndDate`!
  2. **Fake +600 kcal overnight surplus on Today (`00:00–03:59`):** `TodayViewModel.kt:278-287` pulls `watchActiveKcal` for calendar `today` (0 kcal at 00:30 AM) while pulling `intakeKcal`, `bmrKcal`, and `todayGymDelta` for `stackLogicalToday` (yesterday). Today and Food tabs contradict each other by hundreds of kcal every night after midnight.
  3. **Caffeine contradiction & `24:00` cliff:** At 01:30 AM, `CaffeineHalfLifeEngine.totalTodayMg` (00:00 cutoff) displays `"Today: 75 mg"` directly above chips (`StackDayClock` 04:00 cutoff) summing `175 mg`. Worse, because bedtime `24:00` is stored as `0`, at `00:05 AM` `bedtimeLdt <= now` jumps `+1 day` (23h 55m away), instantly flipping status to `SAFE (~0 mg)` while the user is still wired!
  4. **Time-picker saves 23 hours in the future:** Tapping `-1г` at `00:30 AM` in `IntakeTimePickerDialog` or `CaffeineLogTimeDialog` sets `LocalTime = 23:30` on `baseDate = today`, saving a timestamp **23 hours in the future** (which `CaffeineHalfLifeEngine` ignores). Picking `00:30` for a bedtime dose on logical Dec 12 saves `Dec 12 00:30`, which `StackDayClock` shifts to Dec 11 — making the logged dose vanish from Dec 12!
  5. **Duplicate midnight reminders & broken notification landing tab:** `StackReminderReceiver.kt:90, 144, 188` uses `LocalDate.now()` instead of `StackDayClock`, firing duplicate snoozed bedtime reminders after 00:00. And tapping the notification opens `Routes.STACK` without setting `requestedStackTab = 1`, landing the user on the **Food** tab instead of **Stack**.
  6. **Insights 00:30 AM penalty:** `HolisticHealthSnapshotBuilder.build` (`:439`) uses calendar midnight, including tomorrow's unstarted waking day in `periodDates` while mapping 00:30 doses to yesterday — artificially dropping 7D Stack adherence by ~14% and forcing `missedDayStreak = 1`.
  7. **Pre-workout fueling blindspot:** Eating at 02:30 AM (assigned to yesterday under `04:00` cutoff) and training at 05:30 AM makes `PreWorkoutFuelingEngine.kt:71` report `recent4hCarbsG = 0` because it only scans `activeTodayFood`.
- **Minimal, High-Impact Fix:**
  1. Introduce a singleton `DayClockFlow` (`StateFlow<LocalDate>` refreshed on `ON_RESUME` and minute/day rollover) and use `flatMapLatest` for every date-scoped DAO query in `TodayViewModel`, `StackViewModel`, `NutritionRepository`, and `InsightsViewModel`.
  2. Standardize ALL daily windows (Today Energy Balance, `StackReminderReceiver`, `StackHistoryTab`, `CaffeineHalfLifeEngine.totalTodayMg`, `HolisticHealthSnapshotBuilder`, `WorkoutSummaryViewModel`, `PreWorkoutFuelingEngine` 4h cross-day scan) onto `StackDayClock`.
  3. Fix time-picker relative offsets (`Instant.now().minusSeconds(offset * 60)` directly, instead of `LocalTime` math on `baseDate`) and `CaffeineHalfLifeEngine` bedtime rollover (if `bedtimeMinutesOfDay < 240`, treat bedtime as belonging to the end of the current logical waking day).

---

## P0-6. Critical Domain Logic & Calculation Bugs
- **Files & Concrete Bugs:**
  1. **Protein & Kcal double-counting + historical calorie wipe (`NutritionRepository.kt:124, 281, 386-389`, `NutritionCatalogSeeder.kt:82-83`, `StackProteinEstimator.kt:55, 89-90, 131`):** Whey Protein is seeded in BOTH `saved_foods` AND Stack, yet `NutritionRepository` unconditionally sums `foodKcal + stackKcal` and `foodProtein + stackProtein` with zero deduplication (double-counting shakes in Food, Energy Balance, and Adaptive TDEE). Collagen (`SupplementCategory.PROTEIN`) is counted as complete protein despite the app's own interaction guide warning otherwise. Deleting a protein tub retroactively wipes past 14d Stack protein calories from historical Food summaries and TDEE!
  2. **Supplement Adherence & Streak broken by design (`SupplementScheduleEngine.kt:49-52, 79-83, 270-323`, `StackViewModel.kt:208, 336`):**
     - Adding a new supplement today retroactively marks it missed for the past 13 days, crashing an active streak to 0.
     - `BEFORE_WORKOUT` / `AFTER_WORKOUT` items default to `daysOfWeekMask = 0b1111111` and never check if a workout happened — **every rest day breaks your streak**.
     - Unscheduled/PRN items are forced as `expected = 1` daily; today's future evening slots penalize adherence from 04:00 AM; cycle-off days break streaks; streak is hard-capped at 14 days.
  3. **Manual weight wipes body fat & all 9 tape measurements; Outlier flag ignored on scale weights (`WorkoutRepository.kt:384-397`, `ScaleReadingsRepository.kt:107-131, 169`, `BodyMetricSeries.kt:59-75`, `NutritionRepository.kt:295`):**
     - Scale weigh-ins and manual entries share `(date, DataSource.APP)`. Logging a manual weight via `+ Log Weight` replaces the row without copying `fatPercent` or any of the 9 tape cm fields — silently erasing them.
     - Conversely, `BodyMetricSeries` and `AdaptiveEnergyEngine` prioritize `ScaleReadingSnapshot` (which has no outlier flag) over `BodyWeightEntity`, so flagging a bogus scale reading as **Outlier** in `BodyAnalyticsTab` does **not** remove it from charts, stats, or TDEE!
  4. **Unchecking a pain-derived injury permanently marks the muscle injured (`MuscleRecoveryViewModel.kt:63-70, 109`, `MuscleRecoveryScreen.kt:302-309`):** Pain >= 5 renders a checked injury box even when the muscle is not in `prefs.injuredMuscles`. Tapping to uncheck calls `toggleInjuredMuscle()`, which **inserts** it into `prefs.injuredMuscles` — keeping it permanently injured even after pain subsides! Also, `MuscleRecoveryEngine.kt:348, 395-412` never caps `recoveryPercent` for injured muscles, showing a green **100% Ready** badge on routine days targeting an injured muscle.
  5. **`SmartCheckupEngine` marks 18-marker annual checkup green from 1 glucose test (`SmartCheckupEngine.kt:68-79, 171-209, 223-242`):** `urgencyFor()` takes `dates.max()` across panel markers, so logging 1 `GLUCOSE` reading marks all 18 annual checkup markers `UP_TO_DATE` for 11 months. Capsule units (`1 CAPSULE` of 50mg Zinc / 5000 IU D3) evaluate as `1.0 mg` / `1.0 IU`, never triggering safety checkups. Overdue visit follow-ups stay red for 30 days even when the linked `MedicalCase` is `RESOLVED`.
  6. **Silent Creatine dose corruption (`StackViewModel.kt:499`):** `applyCreatineSplitRecommendation()` sets `defaultDose = 5.0` without updating `unit` — if stored in `MG` (`5000 mg`), tapping "Apply 2×5g" changes the dose to **5 mg**.
  7. **Incomplete sets inflate 1RM/Goals/Big3 (`GymViewModel.kt:202`, `InsightsViewModel.kt:192`):** Both omit `WorkoutSetFilter.isCompletedForStats(wf.workout, it)`.
  8. **Wrong-night sleep attribution in Insights correlations (`HolisticHealthSnapshot.kt:1206, 1463`, `TrainingInsightsEngine.kt:453, 730`):** `vitalsByDate[day.plusDays(1)] ?: vitalsByDate[day]` pairs today's late dinner/caffeine with *last night's* sleep before dinner even happened.
  9. **Broken Physiology keystroke clamping (`SettingsScreen.kt:282-323`, `UserPreferencesRepository.kt:527-537`):** Saving `hrMax` / `defaultRestSec` on every keystroke immediately clamps `"18"` → `120` and `"9"` → `15`, making it impossible to backspace and type `190` or `90`.
  10. **Broken "Enhance with Gemini" on manual attachments (`HealthScreen.kt:1434-1439`, `EmrTabSection.kt:934-939`, `HealthViewModel.kt:663, 679`):** Button displays enabled when attaching a file in a manual Lab/Visit editor, but silently returns early because `pendingLabPathFlow` / `pendingOcrPathFlow` is only set by the OCR scan entry flow.
  11. **Android 14/15 silent Xiaomi Scale weigh-in drop (`XiaomiScaleBleReceiver.kt:125-130`, `XiaomiScaleCaptureService.kt:83-100`):** When `startForeground()` throws `ForegroundServiceStartNotAllowedException` inside the service, `startedService` in the receiver was already `true`, so the receiver's fallback save never runs and the weigh-in is lost.
  12. **JSON Backup loses 18/29 Room tables & corrupts cloud sync (`BackupRepository.kt:94-169, 436-561`):** Excludes Supplements, Labs, Health Journal, EMR, Periodic Reports, HR/Calorie telemetry, Scale DataStore, and Preferences; duplicates every user-created routine on restore (`externalId == null`); strips body measurements and regenerates `remoteId` UUIDs, duplicating cloud rows on next sync.
- **Minimal, High-Impact Fix:**
  - Fix each defect locally in its domain engine/repo (see Sprint 1 checklist below). Highest leverage: add `createdAt` to `SupplementItemEntity` (or use `min(firstLogDate, updatedAt)`), gate `BEFORE/AFTER_WORKOUT` adherence on workout days, separate manual vs scale `DataSource.SCALE` in `body_weights` (or copy existing fields in `addManualBodyWeight` + honor `flaggedOutlier` in `BodyMetricSeries`), fix `SmartCheckupEngine` to require `>= 60%` panel coverage using `median/oldest` date, and remove `defaultDose = 5.0` unit clobber.

---

## P0-7. AI Router Latency Bomb, Speculative Model IDs & Silent Fallback Masquerading as Success
- **Files:**
  - `app/src/main/java/com/gymtracker/app/data/ai/AiModelRouter.kt:155, 164-202, 209-322`
  - `app/src/main/java/com/gymtracker/app/data/ai/GeminiApiClient.kt:24-30, 142-148, 220-221`
  - `app/src/main/java/com/gymtracker/app/data/prefs/UserPreferencesRepository.kt:144-159`
  - `app/src/main/java/com/gymtracker/app/data/repo/AiCoachRepository.kt:342-379`
  - `app/src/main/java/com/gymtracker/app/ui/insights/InsightsReportSection.kt:143-345`
- **User Scenarios:**
  1. **Up to 7-minute UI hang on flaky gym Wi-Fi or offline:** `GeminiApiClient` sets `connectTimeout = 20s` + `readTimeout = 50s` = **70s/attempt**. `AiModelRouter.executeChainWithFallback` catches **ALL `IOException`s** (including `UnknownHostException`, `ConnectException`, `SocketTimeoutException`) and **HTTP `400`** (`API_KEY_INVALID` / malformed request), looping sequentially through up to 6 models (`6 × 70s = 420s`) with no circuit breaker or cancel button.
  2. **Speculative model IDs & blocked real models:** Defaults and hardcoded chains target speculative IDs (`gemini-4-hydrogen`, `gemini-3.8-flash`, `gemini-3.6-flash`, `gemini-3.5-flash-lite`), while `DEPRECATED_GEMINI_REGEX` actively **blocks Gemini 2.0/2.5**. Before `/v1beta/models` sync, every call suffers cascading 404s. `FAST_TEXT` routes `gemma-4-*` *before* Gemini Flash Lite even when `jsonMode = true`, despite disabling `responseMimeType` for Gemma (`GeminiApiClient.kt:145`). Unconstrained thinking tokens on reasoning models also exhaust `maxOutputTokens = 1024`, truncating JSON.
  3. **Silent AI failure on Periodic Reports:** When Gemini fails, `generatePeriodicReport` (`AiCoachRepository.kt:354-379`) swallows the error, saves the deterministic offline template, and returns `Result.success`. `PeriodicReportV2Card` never renders `usedAi` or `modelUsed`, so the user waits minutes and assumes they got an AI analysis.
- **Minimal, High-Impact Fix:**
  1. Fast-fail immediately on `UnknownHostException`, `ConnectException`, `SSLException`, HTTP `401`/`403`, and HTTP `400` (`API_KEY_INVALID` / payload errors); add a 15-minute in-memory cooldown map for models that returned 404/429; cap chains to max 3 models with realistic timeouts (`connect = 10s`, `read = 25s` for `FAST_TEXT`, `40s` for `DEEP_ANALYSIS`).
  2. Never route `gemma-*` ahead of Gemini when `jsonMode = true`; auto-discover `/v1beta/models` lazily on first call if `aiDiscoveredModelsJson` is empty; remove `2.5` from `DEPRECATED_GEMINI_REGEX` and keep discovered stable Flash/Flash-Lite IDs as guaranteed fallback.
  3. Surface an explicit badge (`AI • <model>` vs `Offline Summary — AI unavailable: <reason>`) on `PeriodicReportV2Card` and add a `Cancel` action while generating.

---

## P0-8. Main-Thread ViewModel Stalls & Full-DB Scans on Every Tap/Keystroke
- **Files:**
  - `app/src/main/java/com/gymtracker/app/ui/insights/InsightsViewModel.kt:91-230` (16 flows, 3× full lifetime workout scans, Main thread)
  - `app/src/main/java/com/gymtracker/app/ui/gym/GymViewModel.kt:123-297` (Full-history 1RM + recovery scan on every search keystroke, Main thread)
  - `app/src/main/java/com/gymtracker/app/ui/health/HealthViewModel.kt:261-376` (17 flows incl. all completed workouts full, Main thread; 1.5s `ON_RESUME` 60d HC sync)
  - `app/src/main/java/com/gymtracker/app/ui/nutrition/NutritionViewModel.kt:236-357` (Every `quickInputText` keystroke scans all workouts + saved foods, Main thread)
  - `app/src/main/java/com/gymtracker/app/ui/workout/ActiveWorkoutViewModel.kt:129-234` (1-second chronometer tick re-runs full e1RM/pain/goal combine on Main thread)
  - `app/src/main/java/com/gymtracker/app/data/repo/WorkoutRepository.kt:195, 203, 288, 405-429` (Loads **entire multi-year workout DB** on every set checkmark, note edit, and add-set!)
  - `app/src/main/java/com/gymtracker/app/data/cloud/CloudSyncManager.kt:405-406` (Loads all `hr_samples` + `calorie_buckets` on every 45s incremental sync even with 0 pending workouts)
  - `app/src/main/java/com/gymtracker/app/data/db/Entities.kt` (Zero `@Index(value = ["remoteId"])` across 22 tables → O(N²) `restoreFromCloud()` table scans)
  - `app/src/main/java/com/gymtracker/app/data/repo/VitalsRepository.kt:99-101` (Synchronous Main-thread disk read in `@Singleton` `init`)
- **User Scenario:** Switching bottom tabs on Galaxy S25 Ultra drops frames (`WhileSubscribed(5000)` tears down and rebuilds 16-flow Room combines on the Main thread); typing in Exercise Search or Food Quick Input visibly stutters; checking off a set mid-workout lags as workout history grows.
- **Minimal, High-Impact Fix:**
  1. Add `.flowOn(Dispatchers.Default)` to every heavy `combine(...)` pipeline and decouple UI input/control flows (`searchQuery`, `quickInputText`, `elapsedSec`, `statusMsgFlow`, `generatingReportFlow`) from Room data combines so keystrokes/timers never re-run domain engines.
  2. Replace `WorkoutRepository.getCompletedWorkoutsOnceForExercise()` full-table loads with targeted DAO queries (`getSetsForExerciseDesc(exerciseId)`, `getWorkoutExerciseById(id)`, `getMaxSetIndexForWorkoutExercise(id)`).
  3. Increase `ON_RESUME` Health Connect sync debounce from `1.5s` to `5–10 minutes` (with manual TopBar Sync still immediate) and guard `CloudSyncManager.kt:405-406` behind `if (pendingWorkouts.isNotEmpty())`.
  4. Add `@Index(value = ["remoteId"])` in the next additive Room migration (`MIGRATION_6_7`).

---

# P1 — High-Friction Daily UX & Architectural Duplication

Issues in this section make the app feel bloated, confusing, or tedious in everyday use.

---

## P1-1. Misleading Tab Naming & 3–4 Level Navigation Nesting
- **Files:** `MainScreen.kt:71-77, 122-148`, `StackScreen.kt:194, 357-459`, `HealthScreen.kt:272-337, 2004-2020`, `GymScreen.kt:139-155, 249-325`
- **Concrete Friction:**
  - **Bottom Tab 3 says `"Stack"` with a pill icon (`Icons.Default.Medication`), yet defaults to `Food` (`selectedTab = 0`)!** TopAppBar still reads `"Stack"` while showing calories and meals. Meanwhile, the peer `History` tab (`selectedTab = 2`) shows *only* supplement logs (zero food logs).
  - **4-tier header stack inside `Stack`:** Bottom Bar → `Food | Stack | History` TabRow → `Today | My Stack` FilterChips → 4 action chips (`Add`, `Scan bottle`, `Web search`, `Guide`) → Date Switcher. Nearly 40% of the screen is chrome before the first supplement.
  - **6 views squeezed into `Health`:** 4 sub-tabs (`Vitals`, `Labs`, `EMR`, `Body`) + nested `FilterChip` switchers inside *both* `EMR` (`Visits` vs `Pain & Journal`) and `Body` (`Analytics` vs `Stats`). Logging a sore knee requires `Health` → `EMR` (biometric unlock!) → `Pain & Journal` → scrolling past a non-interactive body graphic to 15 chips.
  - **Buried daily actions & dead-end screens:**
    - Editing daily Calorie/Macro goals is hidden at the **bottom of Food** inside a **collapsed** `AdaptiveTdeeCard` (`NutritionTab.kt:235-241, 1220`).
    - `WatchActivityScreen` is unreachable from `Health` (only from `Today`).
    - `XiaomiScaleScreen` has no button inside `Health -> Body -> Analytics` (only a bare TopBar icon or `Settings -> Connected Devices`).
    - `birthYear` and `isMale` (used by BMR, BIA, Doctor Brief) can **only** be edited at the bottom of `XiaomiScaleScreen` (`:821-844`), nowhere in `Settings` or `Body Stats`!
    - `Discard Workout` and `Keep Screen Awake` are buried inside the non-scrollable `"All Exercises"` sheet (`ActiveWorkoutScreen.kt:685-708`), which clips off-screen for 8+ exercise workouts.
- **Minimal, High-Impact Fix:**
  1. Rename Tab 3 to **"Fuel"** or **"Food & Stack"** (with a dual/bolt/nutrition icon), remove the Stack-only `History` peer tab (move intake history to an overflow/section inside `Stack`), and collapse `Stack`'s 4 action chips into a single `+ Add` / `More` header button.
  2. Add a direct **Edit Goals** icon button on `DailyMacroSummaryCard`, a **Weigh-In** button on `Health -> Body`, a **Watch Activity** link on `Health -> Vitals`, and move `Height / Birth Year / Sex` into a single **Profile** card in `Settings` (linked from Scale & Body Stats).
  3. Make `All Exercises` bottom sheet a `LazyColumn` and move `Discard Workout` / `Keep Screen Awake` to `ActiveWorkoutScreen`'s TopAppBar overflow menu.

---

## P1-2. Broken & Asymmetric CRUD Across Core Entities
| Entity | Missing CRUD / Friction | File(s) |
|---|---|---|
| **Completed Workouts / Sets** | **No Edit after finish** (typo in weight/reps/notes requires deleting the whole workout), despite `WorkoutRepository` already supporting post-edit recompute. | `WorkoutSummaryScreen.kt` |
| **Custom Exercises** | **Create-only** — cannot edit name/muscle/type, archive (`isArchived` unused), or delete. | `GymScreen.kt:827-837` |
| **Saved Foods (`saved_foods`)** | **No Edit UI**; re-adding same normalized name silently ignores updated macros (`NutritionRepository.kt:320-335`). | `NutritionSheets.kt:360-593` |
| **Food Logs (`food_logs`)** | Editing `grams` in `FoodLogEditorDialog` does **not** rescale macros (unlike `NutritionPreviewSheet`); cannot edit date/time. | `NutritionSheets.kt:692-699` |
| **Body Weights & Tape Stats** | **No date picker, no delete, no history/edit** for past weights or body measurements. | `HealthScreen.kt:2038-2110, 2354-2378` |
| **EMR Doctor Visits** | **No Edit UI**; typo requires deleting & re-entering entire visit. | `EmrTabSection.kt:481-615` |
| **EMR Medical Cases** | **No Edit / Reopen / Existing-Case Picker** — `saveVisitWithPrescriptions` (`MedicalRecordsRepository.kt:93-105`) always creates a duplicate new case! | `EmrTabSection.kt:419-465, 1063` |
| **EMR Prescriptions & Allergies** | **No Edit**; manual Rx omits dose/unit/instructions; deleting Rx in Stack leaves stale `"In Stack"` lock in EMR (`EmrTabSection.kt:581`). | `EmrTabSection.kt:330-408, 547-612, 1085-1146` |
| **EMR / Lab Attachments** | **Cannot remove** an attached file once added in editor. | `EmrTabSection.kt:1004-1013`, `HealthScreen.kt:1507-1517` |
| **Health Journal & Pain Logs** | Journal has **no start date picker, no Edit, no symptoms/notes inputs**; Pain tab **hides logs > 72h** even though 90d recurrent pain still triggers workout warnings! | `HealthScreen.kt:1750-1781, 1918-1984` |
| **Supplements & Schedules** | Cannot edit `notes`/`endDate`/`cycleStartDate`; cannot remove last schedule for PRN; cannot edit logged dose; deleting a supplement turns history rows into `"0 mg"`. | `StackScreen.kt:2131, 2380-2864` |
| **Mesocycle Start Date** | Re-enabling a mesocycle reuses stale `cycleStartDateIso` forever with no "Restart Week 1" control. | `InsightsMesocycleCard.kt:217-224` |

- **Minimal, High-Impact Fix:** Prioritize the 5 highest-frequency daily CRUD gaps in Sprint 2: (1) auto-rescale macros on gram edit in `FoodLogEditorDialog` + edit `SavedFoodEntity`, (2) edit completed sets/notes in `WorkoutSummaryScreen`, (3) edit EMR Visits + pick existing Medical Case, (4) date picker + delete on Body Weight / Health Events + show >72h Pain history, (5) edit `notes`/PRN schedule on Supplements.

---

## P1-3. Cross-Tab Metric Duplication, Conflicting Sources of Truth & Broken Interactions
- **Today tab internal contradictions (`TodayScreen.kt:339-392, 529-578, 664-853`):**
  - `todayEnergyBalance` (`watchActiveKcal`, `smartGymDeltaKcal`, `estimatedTotalBurnKcal`) appears **twice** on `TodayScreen` (inside Nutrition card AND inside OHealth Watch card).
  - Routine cards flatten & interleave multiple routines with no routine name; **"AI Briefing"** chip can **never** target Day 2/Day 3 because `selectedBriefingDayId` only updates on routine card tap (which starts the workout immediately!).
  - `"+ Add Food"` pill inside Nutrition card does the exact same thing as tapping the card (switches tabs instead of opening Quick Add).
  - Starting a routine from `GymScreen` drops `tookPreWorkout` (`GymViewModel.kt:430`), unlike `TodayScreen`.
- **Same-phone metric disagreements across tabs:**
  - **Readiness:** Today/Health include live daytime HR; Insights/Periodic Reports/ActiveWorkout AI omit live HR (`liveHr = null`).
  - **Muscle Recovery %:** `GymScreen` omits pain logs, sleep, and SpO₂ that `MuscleRecoveryScreen` includes — tapping the recovery banner immediately changes the percentage!
  - **Body Weight:** 4 different precedence orders across `BodyMetricSeries`, `HealthViewModel`, `GymViewModel`/`MuscleRecoveryViewModel`, `TodayViewModel`, and `AiCoachRepository` (where Deep Medical Analysis sends hardcoded `prefs.defaultBodyWeightKg = 105.0`!).
  - **Illness/Injury:** Active `MedicalCaseEntity` in EMR does not lower `ReadinessEngine`; `HealthEventEntity` & `BodyPainLogEntity` are omitted from `DoctorBriefGenerator`; `StackViewModel` excludes `QUICK_CAFFEINE_TAG` from `SupplementInteractionEngine`, so Iron + Quick Coffee conflicts never fire.
  - **Insights Period & Status Mismatches:** Top `7D | 30D` chips don't control Habit Connections (90d), Adaptive TDEE (14d), or Report `Weekly | Monthly` chips; `"Generate / Refresh"` inserts duplicate report rows instead of refreshing; Pillar cards show a **RED** dot while their summary sentence only lists positive stats (omitting the regressing lift or late caffeine that caused the red status!).
  - **Gym Weekly KPIs & Calendar:** Week-to-date vs full prior 7-day week shows red negative deltas every Mon–Thu (`GymViewModel.kt:436-466`); toggling `"External HC cardio"` updates the list but not the calendar dots; tapping a calendar day with 2 workouts opens only the first.
  - **Edit Mode UX in `GymScreen.kt:283-293`:** Tapping the pencil icon spawns a **second identical pencil icon** right beside it (exit edit mode vs rename routine).
- **Minimal, High-Impact Fix:**
  1. Create a single shared `CanonicalBodyWeightResolver` and `UnifiedHealthStatusProvider` (combining `HealthEvent`, active `MedicalCase`, `BodyPainLog`, and `injuredMuscles`) injected across all ViewModels and domain engines.
  2. Pass `VitalsRepository` live HR into `HolisticHealthSnapshotBuilder` and `ActiveWorkout` AI plan so Readiness is identical everywhere.
  3. On `TodayScreen`, merge Energy Balance into one strip, remove the duplicate `watchActiveKcal` block, add a real day selector (or per-card briefing trigger) for AI Briefing, and pass `openFoodQuickAdd = true` from the `+ Add Food` pill.

---

## P1-4. Prompt Bloat & Fragmented AI Entry Points
- **Files:** `AiPayloadBuilder.kt:178-355`, `StructuredAiParser.kt:158-176`, `AiCoachRepository.kt:349, 796, 1321-1384`, `InsightsScreen.kt`, `SettingsScreen.kt:546-590`, `EmrTabSection.kt:241-270`
- **Concrete Friction:**
  - `AiPayloadBuilder` repeats `supplementCategories`/`stackAdherence`, `plainStatus`/`status`, and 3 duplicate nutrition fields; leaves `exerciseGoals`, `activePainZones`, `stackAdherence`, `flaggedLabMarkers`, and `stackOptimizations` unbounded; and `PeriodicReportEntity` saves & cloud-syncs multi-KB `metricsJson` that the UI never reads.
  - `generateDeepMedicalAnalysis` (`AiCoachRepository.kt:1345-1368`) dumps up to 3 full lab panels (~150–240 marker objects, 4k–6k tokens) while omitting allergies, medical cases, SpO₂, and actual body weight.
  - Report/export features are split across **5 screens** (`Insights` reports, `Settings` PDF/MD 30d/90d legacy `ComprehensiveReportBuilder`, `EMR` Doctor Brief + AI Analysis, `Today` Briefing, `Stack` Web Search). `ComprehensiveReportBuilder` even leaks `labName` despite claiming "anonymized" (`:37, 180`).
- **Minimal, High-Impact Fix:** Deduplicate and cap payload arrays (e.g., flagged + key summary markers, max 15 items), drop `metricsJson` bloat from cloud sync, set `maxOutputTokens` accurately (`3072` for reports, `2048` for workout plans), and surface PDF/MD export directly on `Insights` (reusing `HolisticHealthSnapshot`).

---

## P1-5. Localization Leaks, Jargon, Broken Inputs & Sub-48dp Touch Targets
- **EN/UK Leakage (despite 1175/1175 `strings.xml` key parity, code bypasses resources extensively):**
  - **Ukrainian leaked in EN locale:** `"-30м", "-1г", "-2г", "-3г"` (`StackScreen.kt:956, 1067`), `" • контроль ..."`, `"/д"`, `"файл(и) ✓"` (`EmrTabSection.kt:449, 568, 1009, 1163`), `" (активно)"` (`HealthScreen.kt:1843`), OCR errors (`HealthViewModel.kt:605-712`), all 25 seeded foods in `NutritionCatalogSeeder.kt:71-97`, Odessa clinic chips (`HealthScreen.kt:1504`, `EmrTabSection.kt:1001`).
  - **English leaked in UK locale:** All 18 `SettingsViewModel` status messages (`:147-371`), `"BodyMap"`, `"TUE"/"THU"/"SAT"/"ANY"` (hardcoded EN substring matching at `GymScreen.kt:742-750`!), `"Bench/Squat/Deadlift"`, `"< MEV (6)"`, `"MAV (10–18)"`, `"sess."` (`InsightsRawMetricsSection.kt:124-203`), `"bpm"`, `"h"`, `"(BW)"`, `"Peak HR"`, `"p. $pageNum"` in Ukrainian PDFs, and raw `FoodAiParser` errors.
  - **Raw Kotlin enums in UI/PDFs:** `LEFT_KNEE`, `LEFT_SHOULDER`, `CAPSULE`, `CHEST`, `BELOW_OPT`, `EPLEY` (`SupplementLabGapEngine.kt:679`, `PersonalizedDosingEngine.kt:361`, `WorkoutHealthSafetyEngine.kt:170`, `StackScreen.kt:493`, `ComprehensiveReportBuilder.kt:124-221`, `ExerciseDetailScreen.kt:568`).
- **Missing Loading/Error States & Input Glitches:**
  - `WorkoutSummaryScreen.kt:160` and `ExerciseDetailScreen.kt:168` render a **blank screen** while Room loads; `ActiveWorkoutScreen.kt:308` flashes the empty-workout UI before DB hydration.
  - `NutritionTab` ignores `isLoadingAdaptiveEnergy`, flashing `"Insufficient data"` while loading.
  - `CardioSetCard` (`ActiveWorkoutScreen.kt:1584-1646`) swallows decimal points mid-typing due to `remember(set.id, set.distanceKm)` echo.
  - `openAttachment()` failure (`HealthScreen.kt:313, 344`), `shareExportedFile()` failure (`SettingsViewModel.kt:366`), and `enhance*WithGeminiVision` progress (rendered *behind* the full-screen dialog!) give zero visible feedback.
- **Touch Targets & Layout Friction (Galaxy S25 Ultra):**
  - `6.dp` clickable progress bar (`ActiveWorkoutScreen.kt:266`), `28.dp` delete buttons (`EmrTabSection.kt:444, 592`), `32.dp` calendar/close buttons (`GymScreen.kt:1275`, `TodayScreen.kt:422`), `~26.dp` nested `+ Add food` pill (`TodayScreen.kt:554`), `44.dp` set check circles (`ActiveWorkoutScreen.kt:1494`), non-wrapping `Row` pills clipping on `WatchActivityScreen.kt:385-408`, and non-interactive `BodyMapCanvas` placed directly above `"Tap a zone"` (`HealthScreen.kt:1720-1730`).
- **Minimal, High-Impact Fix:** Move all inline strings/enum labels into `strings.xml` + `Labels.kt`, remove developer personal defaults (`105 kg`/`182 cm`/Odessa clinics gated or optional), buffer numeric inputs locally until `onFocusChanged`/Done, add loading skeletons/spinners to detail screens, and enforce `48.dp` minimum touch targets.

---

# P2 — De-cluttering & Simplification Candidates

Concrete candidates to **merge, collapse, relocate, or hide** so each of the 5 tabs has a crisp, 5-second daily purpose.

| Tab / Screen | Current Clutter / Redundancy | Proposed Simplification |
|---|---|---|
| **Today** (`TodayScreen.kt`) | 7 stacked cards duplicating Health (Readiness + Sleep), Food (Macros + Energy Balance), Stack (Checklist + Caffeine), Watch (Energy Balance *again* + RHR), and Gym (Last Workout). | **Turn Today into a true 4-block "Daily Command Center":** (1) Compact top strip: Readiness pill + Sleep pill + Watch Steps/RHR (tappable to Sleep/Watch), (2) Start/Resume Workout CTA (with clean routine picker + day-aware briefing), (3) Combined **Fuel & Stack** quick card (Kcal/Protein bar + 1-tap `+ Log Food` opening sheet directly + Stack `X/Y` + Bedtime Caffeine warning only if moderate/high), (4) Last Workout compact 2-line footer (optional/collapsible). Remove duplicate Energy Balance strip. |
| **Gym** (`GymScreen.kt`) | 3 tabs + nested Overview/Day Details toggle + fake clickable Watch Reminder chip + 5 heavy widgets above History on `Progress` tab + Big 3 hidden in List mode. | Remove fake `AssistChip` watch reminder (show once inside `ActiveWorkoutScreen` start). On `Progress`, collapse Monthly Calendar behind an icon toggle (show compact 7-day strip + Goals Hero + Muscle Recovery chip + History immediately visible). Replace dual pencil icons with explicit `Edit Routine` / `Done` text button. |
| **Stack & Food** (`StackScreen.kt`, `NutritionTab.kt`) | Tab labeled `"Stack"` with pill icon; 4-tier chrome; Stack-only `History` peer tab; 4 competing food entry buttons; 12+ cards on Stack Today; dead `SmartAdvicesCollapsibleCard` still computed in ViewModel. | Rename tab to **Food & Stack** (2 clean segments: `Food` \| `Stack`). On `Food`: collapse Quick Input to 1 text bar + camera icon + `+` menu (`My Foods` / `Manual`), put Edit Goals icon on top-right of Macro card, hide Meal Ideas when day is on target. On `Stack`: fold `My Stack` & `History` into a clean top-bar segmented control or overflow (`Manage Stack` / `History`), hide Caffeine card's chart behind tap-to-expand when caffeine = 0, and remove dead `smartAdvices` computation. |
| **Health** (`HealthScreen.kt`, `EmrTabSection.kt`) | 4 tabs + 2 nested sub-mode switchers (6 views); Intraday HR chart stacked directly on top of Vitals Trend chart (which also has HR); Readiness & Sleep duplicated from Today; non-interactive Pain BodyMap; raw `ODI-3`/`RR ×10 Fix` & `0x181B` GATT hex codes. | Flatten `Health` to **3 clear tabs**: `Vitals & Body` (Readiness summary + Sleep card + single unified Trends card + Body Weight/Weigh-in CTA), `Medical & Labs` (Labs + EMR Visits/Cases + Allergies, with unified biometric lock), and `Journal & Pain` (interactive BodyMap + Pain logs + Illness/Injury events — no biometric lock required to log a sore knee!). Move `Raw Data Inspector`, `HC 31-Type Audit`, GATT UUIDs/RSSI, and `Active Multi-Model Routing` under a hidden **Diagnostics** section in `Settings`. |
| **Insights** (`InsightsScreen.kt`) | 7 stacked sections (15–20+ nested cards), dual period selectors (`7D\|30D` vs `Weekly\|Monthly`), duplicate `Gemini AI ✓` Settings chip, duplicate Staple Adherence pills, unbounded saved report list pushing Mesocycle off-screen, jargon (`MEV/MAV/MRV`, `CNS budget`, `LBM`, `HR Nadir %`). | Remove duplicate Settings chip and duplicate Staple pills. Show only the **latest** report expanded with a `"View Report History (N)"` button so Mesocycle stays reachable. Sync `7D\|30D` with `Weekly\|Monthly` (1 unified period selector). Collapse `Habit Connections` & `Stack & Labs` to top 2–3 high-signal cards with `"Show all"`. Replace raw acronyms with plain labels + `(i)` info sheets, and add `Export PDF/MD` directly inside Reports. |
| **Settings** (`SettingsScreen.kt`, `ConnectedDevicesScreen.kt`) | Developer-facing `Supabase URL/Key`, `Multi-Model Routing`, `Web Search Grounding`, and 31-type HC Audit mixed with daily preferences; missing `Birth Year`/`Sex`; scroll-triggered HC IPC inside `LazyColumn`. | Group into 4 clean sections: **Profile & Physiology** (Height, Birth Year, Sex, HRmax, Rest, Goals), **Devices & Sync** (Watch/HC, Xiaomi Scale, Cloud Sync), **AI Coach** (API key, Mood, simple Fast/Balanced/Deep preset), and **Data & Diagnostics** (Export PDF/MD, Full Backup, Jefit Import, Advanced/Developer diagnostics collapsed). |

---

# Proposed 2–3 Sprint Simplification & Hardening Plan

Review and check off the sprints/items you want approved before any code changes begin.

---

## Sprint 1 — Trust, Data Integrity & Core Performance (All P0s)
*Goal: Eliminate silent data/state loss, sync corruption, 04:00 day drift, 7-minute AI hangs, and Main-thread jank.*

- [ ] **1.1 Sync & Backup Safety (`CloudSyncManager`, `Daos`, `WorkoutRepository`, `BackupRepository`)**
  - Convert workout/set/exercise/routine deletes to soft-deletes; add tombstone-inclusive DAO upload queries; mark tables `SYNCED` only after confirmed batch upload; fix `isInProgress = 0` guard on `markWorkoutExercisesSynced` / `markWorkoutSetsSynced`; add `updatedAt` guard in `restoreFromCloud()`; enqueue incremental sync from all repos; add `@Index("remoteId")` via additive Room migration; expand JSON backup to cover remaining tables/prefs & preserve `remoteId`.
- [ ] **1.2 Health Connect & Xiaomi Scale Integrity (`HealthConnectDataSource`, `HealthSyncRepository`, `Daos`, `ScaleReadingsRepository`, `XiaomiScaleBleReceiver`)**
  - Filter `context.packageName` / `ht_est_sleep_*` and merge intervals in `readDailyVitalsHistory` / `readTodaySummary`; stop wiping `hr_samples`/`calorie_buckets` on empty HC sync; fix `DailyVitalsDao.upsertMerged()` dirty check; replace hardcoded `OHEALTH_PACKAGE` with `watchSourcePackage` + fallback; preserve `fatPercent`/tape cm on manual weight update and honor `flaggedOutlier` in `BodyMetricSeries` & `AdaptiveEnergyEngine`; fix Android 14/15 FGS fallback save & duplicate foreground/background BLE scan race.
- [ ] **1.3 Guarded Sheets, Dialogs & Destructive Deletes (`NutritionSheets`, `StackScreen`, `GoalEditorBottomSheet`, `ActiveWorkoutScreen`, `HealthScreen`, `EmrTabSection`, `InsightsReportSection`)**
  - Create shared `GuardedModalBottomSheet` & `BackHandler`-enabled editor dialog wrapper; persist form state with `rememberSaveable`; clean up discarded `emr_vault` files; add confirm dialogs / Undo snackbars to all destructive deletes; cascade soft-delete from `deleteVisit()` to linked prescriptions.
- [ ] **1.4 Unified `04:00` Waking Day & Reactive Clocks (`StackDayClock`, `TodayViewModel`, `StackViewModel`, `InsightsViewModel`, `StackReminderReceiver`, `CaffeineHalfLifeEngine`, `HolisticHealthSnapshot`, `PreWorkoutFuelingEngine`)**
  - Introduce reactive `DayClockFlow` (`flatMapLatest`) to eliminate overnight frozen ViewModels; align Today Energy Balance, `StackReminderReceiver` (plus landing on Stack sub-tab), `CaffeineHalfLifeEngine`, `StackHistoryTab`, `HolisticHealthSnapshot`, and `PreWorkoutFuelingEngine` on `StackDayClock`; fix time-picker `-1h` midnight rollover and bedtime `24:00` jump.
- [ ] **1.5 AI Router Fast-Fail & Main-Thread Offloading (`AiModelRouter`, `GeminiApiClient`, `AiCoachRepository`, all 6 heavy ViewModels)**
  - Fast-fail on offline/HTTP 400/401/403; add 15-min model circuit breaker; fix speculative model defaults & Gemma JSON priority; display `AI vs Offline` provenance + Cancel button on reports.
  - Add `.flowOn(Dispatchers.Default)` to `Today`, `Gym`, `Stack`, `Nutrition`, `Health`, and `Insights` ViewModels; decouple keystrokes/timers from DB combines; replace `WorkoutRepository` full-DB scans on set tap; raise `ON_RESUME` HC sync debounce to 5–10 min.

---

## Sprint 2 — Domain Correctness & Asymmetric CRUD Completion (Remaining P0/P1 Logic)
*Goal: Make every metric agree across tabs and ensure anything the user creates can be cleanly edited or corrected.*

- [ ] **2.1 Single Sources of Truth (`CanonicalBodyWeightResolver`, `UnifiedHealthStatusProvider`, `ReadinessEngine`, `MuscleRecoveryEngine`)**
  - Unify Body Weight resolution across all modules; feed live HR into Insights/ActiveWorkout Readiness; unify `HealthEvent` + active `MedicalCase` + `BodyPainLog` + `injuredMuscles` across Readiness, Muscle Recovery, Active Workout safety, and Doctor Brief; fix pain-checkbox inversion bug & injured-muscle 100% readiness cap.
- [ ] **2.2 Stack, Nutrition & Checkup Engine Fixes (`SupplementScheduleEngine`, `NutritionRepository`, `AdaptiveEnergyEngine`, `SmartCheckupEngine`, `SmartCalorieEngine`)**
  - Fix Stack streak/adherence (respect supplement start date, exclude workout-triggered items on rest days, exclude future today slots & PRN items, remove 14-day cap); deduplicate Whey Protein / exclude Collagen from complete protein & preserve historical protein logs; exclude incomplete today intake from `AdaptiveEnergyEngine`; fix `SmartCheckupEngine` multi-marker coverage & capsule units; fix `applyCreatineSplitRecommendation()` unit bug; fix `WorkoutSetFilter` in `GymViewModel`/`InsightsViewModel`.
- [ ] **2.3 High-Frequency CRUD Completion**
  - `WorkoutSummaryScreen`: edit set weight/reps/notes post-workout.
  - `NutritionSheets`: auto-rescale macros when editing `grams` + add Edit UI for `SavedFoodEntity`.
  - `EmrTabSection`: add Visit Editor (edit existing visit) + existing `MedicalCase` picker + remove individual attachments + fix stale `"In Stack"` badge.
  - `HealthScreen`: add date picker & delete for Body Weight / Health Events + show >72h Pain history + fix broken "Enhance with Gemini" on manual attachments.
  - `StackScreen` & `GymScreen`: allow editing supplement `notes`/PRN schedule, custom exercise edit/archive, and Mesocycle "Restart Week 1".

---

## Sprint 3 — Navigation De-cluttering, Localization Hygiene & S25 Ultra Polish (P1/P2 UX)
*Goal: Cut daily tap counts in half, eliminate duplicated cards, and bring visual polish up to flagship Android standards.*

- [ ] **3.1 Streamlined 5-Tab Information Architecture**
  - **Today:** Consolidate to 4 high-signal blocks (remove duplicate Energy Balance strip, fix AI Briefing day picker, make `+ Add Food` open Quick Add directly).
  - **Gym:** Collapse calendar behind toggle on Progress, fix dual edit-pencil icons, remove fake Watch Reminder chip, make `All Exercises` sheet scrollable and move Discard/Awake to TopAppBar menu.
  - **Food & Stack:** Rename bottom tab to `Food & Stack`, remove Stack-only `History` peer tab, put Edit Goals shortcut on Macro card, simplify 4-tier chrome into 2 clean segments.
  - **Health:** Flatten 6 nested views into 3 tabs (`Vitals & Body`, `Medical & Labs`, `Journal & Pain` — no biometric gate for pain logging); add direct `Weigh-In` & `Watch Activity` links; make Pain BodyMap tappable.
  - **Insights & Settings:** Unify period selector, cap report list with `"View History"`, move PDF/MD export into Insights, centralize Profile (`Height`/`Birth Year`/`Sex`) in Settings, move developer diagnostics (`HC 31-Type Audit`, GATT hex, `Raw Data Inspector`, `Supabase URL/Key`) into collapsible **Diagnostics**.
- [ ] **3.2 Localization, Jargon & Everyday Polish**
  - Eliminate all hardcoded EN/UK strings and raw enum leaks (`LEFT_SHOULDER`, `CAPSULE`, `TUE/THU/SAT`, `-1г`, `SettingsViewModel` toasts); remove personal defaults (`105 kg`, Odessa clinics).
  - Fix `SettingsScreen` keystroke clamping & `CardioSetCard` decimal swallowing; add loading states to `WorkoutSummary`, `ExerciseDetail`, `ActiveWorkout`, and `AdaptiveTdeeCard`; enforce `48.dp` touch targets across all icon buttons, pills, and set checkboxes; trim AI payload bloat.
