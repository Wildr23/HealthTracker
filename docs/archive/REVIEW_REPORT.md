# Health Tracker — Phase 0 Read-Only Architecture & UX Audit (`REVIEW_REPORT.md`)

> **Audit Mode:** Read-only static inspection (0 production files modified; baseline pre-verified green at **110 tests / 35 suites, 0 failures**).  
> **Scope:** Verification of `HEALTH_TRACKER_MASTER_SPEC.md` guardrails, `v1.9.0` & `v1.10.0` implementation status, per-tab UI duplication, cross-module intelligence gaps, and top architectural/hygiene risks.

---

## Section 1: Database Version & `v1.9.0` / `v1.10.0` Verification

### Exact Current Room Database State
- **Current `GymTrackerDatabase` version:** **`version = 4`** (`GymTrackerDatabase.kt:39`)
- **Registered Migrations (`DatabaseModule.kt:25-27`):** `MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`
- **`fallbackToDestructiveMigration`:** **0 occurrences** (PASS)
- **Phase 1 Action Required:** Because `version = 4` is already live on disk, Phase 1 **MUST** add `sleepHrNadirPct`, `sleepHrMinNight`, and `sleepDebt3dMinutes` via a new additive **`MIGRATION_4_5`** (never mutate `MIGRATION_3_4` in place).

### `v1.9.0` & `v1.10.0` Implementation Status Table

| Feature / Guardrail | Status | Evidence & Notes |
|---|---|---|
| **Zero-HRV Policy** | **PASS** (1 stale comment) | `0` `HeartRateVariabilityRmssdRecord` / `READ_HEART_RATE_VARIABILITY` / string leaks. Only a stale comment at `HealthScreen.kt:752` (`// 2. Vitals Trend Chart Card (Sleep / RHR / HRV / SpO2 / Skin Temp)`). |
| **`GeminiApiClient` & `AiModelRouter`** | **PASS** | `GeminiApiClient.kt` (272 LOC) + `AiModelRouter.kt` (329 LOC) with 4 `AiTaskRole` chains, model discovery, and fallback routing. |
| **`AiCoachMood` Clinical Boundary** | **PARTIAL** | OCR (`L917`), Web Search (`L1005`), and Deep Medical Analysis (`L1045`) are strictly clinical. However, `generatePeriodicReport` (`L278-299`) and `generatePreWorkoutBriefing` (`L422-441`) still inject `AiCoachMood` + `relaxedSafety` into recovery/supplement/lab summaries. |
| **`TrainingPeriodizationEngine`** | **PASS** | 4 phases (`RAMP_UP`, `ACCUMULATION`, `INTENSIFICATION`, `DELOAD`), CNS budget, and `BODYWEIGHT` scaling verified (`TrainingPeriodizationEngine.kt`). |
| **Rep-Range Filter (`1..30` + `BODYWEIGHT`)** | **PASS** | Verified in `AiCoachRepository.kt:383`. |
| **`WorkoutHealthSafetyEngine`** | **PASS** | 515 LOC; assesses injuries, EMR meds, labs, RR, and computes safe alternatives (`WorkoutHealthSafetyEngine.kt`). |
| **Workout & Exercise AI Hooks** | **PARTIAL** | `ActiveWorkoutScreen`, `WorkoutSummaryScreen`, and `ExerciseDetailScreen` wire `aiPlan`, `aiTarget`, `techniqueGuide`, and `aiRecap`, but outputs still use v1 Markdown/semi-structured text instead of v2 strict JSON UI cards (Phase 5). |
| **OHealth Telemetry & Sleep Read-Only Default** | **PASS** | `HealthConnectDataSource.kt` enforces OHealth origin selection, `SleepBiometricsSanitizer.normalizeRrSample` 10x guard, sleep-scoped `spo2MinNight`, and opt-in `WRITE_SLEEP` (no auto-write). |
| **Sleep Staging & SpO2 ODI-3 Accuracy** | **PARTIAL** | Current `SleepStageEstimator.kt` (323 LOC) uses hand-rolled heuristic (Phase 2 ports PSG-calibrated `PulseStages` + nocturnal HR nadir curve); `SleepQualityAnalyzer.kt` (289 LOC) needs `<= 94%` floor to stop wrist-PPG `98% -> 95%` false ODI-3 pins. |
| **`WatchActivityScreen`** | **PASS** | 409 LOC; displays distance and computed pace/speed (`formatPaceOrSpeed`). |
| **Schema / CloudSync / Backup Parity** | **PASS** (verify minor fields) | `supabase/schema.sql` contains all v1.9.0 (`technique_json_uk/en`, `ai_plan_json`, `ai_recap_json`, `spo2_min_night`) and v1.10.0 (`sleep_start_epoch_ms`..`spo2_median_night`) columns. `CloudSyncManager.kt` & `BackupRepository.kt` map `aiRecapJson` + sleep fields; Phase 1 should verify full parity for `techniqueJsonUk/En` and new `MIGRATION_4_5` columns. |
| **Strings Parity & `Locale` Formatting** | **PARTIAL** | **100% EN/UK key parity** (909 EN / 909 UK) and **0** `String.format(` calls without `Locale`. Minor UI bugs to fix in Phase 2: `sleep_spo2_below95` double-percent (`< 95%% Share` / `Частка < 95%%`), Ukrainian `Неспить` (`values-uk/strings.xml:955,973,974`), and hardcoded `h`/`m` in `SleepDetailCards.kt:363`. |
| **Unified `HolisticHealthSnapshot` & `SupplementLabGapEngine`** | **MISSING** | Scheduled for Phase 4. |
| **Jefit-Style Visual Goals (`ExerciseGoalConfig`)** | **MISSING** | Currently plain `exerciseGoalsKg` map edited inside `TodayScreen` mesocycle dialog; scheduled for Phase 6.2. |

---

## Section 2: Per-Tab UI Duplication Map ("Single Home Rule")

| Tab / Screen | Duplicate / Misplaced Element (Location) | Action | Target Home & Priority |
|---|---|---|---|
| **Today** (`TodayScreen.kt`) | **Training Cycle & Priority Goal Card + `AlertDialog`** (`L237-418`, `saveTrainingCycleConfig`) | **Move** | Move mesocycle config to **Insights**; move goal editing to **Gym -> Progress** (`GoalEditorBottomSheet`). (**P1**) |
| **Today** (`TodayScreen.kt`) | **Import Jefit CSV button** (`OutlinedButton(onClick = onOpenJefitImport)` at `L848`) | **Remove duplicate** | Already lives in **Settings** (`SettingsScreen.kt:518`). (**P1**) |
| **Today** (`TodayScreen.kt`) | **Muscle Recovery Card** (`onOpenMuscleRecovery` at `L762`) | **Keep compact / Deduplicate** | Keep only compact Readiness + Gym Decision pill on Today; keep full Muscle Recovery shortcut in **Gym -> Progress** (`L1019`). (**P1**) |
| **Today** (`TodayScreen.kt`) | **HC Permission + Pending Sync banners** (`L194-231`) | **Consolidate** | Collapse into 1 slim TopBar sync action / single status chip; keep full device setup in **Settings -> Connected Devices**. (**P1**) |
| **Gym** (`GymScreen.kt`) | **Watch Activity Card** in `ProgressTab` (`ObsidianCard(onClick = onOpenWatchActivity)` at `L1066`) | **Remove duplicate** | Already surfaced on **Today** (`L536`) as the daily Steps/Activity strip. (**P1**) |
| **Gym** (`GymScreen.kt`) | *(Gap)* Missing **"My Goals"** hero section at top of `ProgressTab` | **Add (Phase 6.2)** | Single home for Jefit-style visual goals + `GoalEditorBottomSheet`. (**P1**) |
| **Stack** (`StackScreen.kt`) | **Duplicate Compatibility Guide & Bedtime Picker triggers** across `StackTodayTab` (`L1131, L1191, L1313`) and `StackInventoryTab` (`L1805, L1818`) | **Consolidate** | Keep 1 clean TopBar/header action bar (`+ Add`, `Scan Bottle`, `Guide`) and 1 bedtime setting in Caffeine Guard. (**P1**) |
| **Stack** (`StackScreen.kt`) | **Permission/Exact Alarm banners** duplicated in `StackTodayTab` (`L1155-1175`) and `StackInventoryTab` (`L1771`) | **Consolidate** | Show a single unified reminder permission banner in `StackTodayTab` only. (**P2**) |
| **Health** (`HealthScreen.kt`) | **Multiple Xiaomi Scale / Weigh-in entry points**: `MainScreen` TopBar icon (`MainScreen.kt:107`) + `BodyAnalyticsTab` `OutlinedButton(onClick = onOpenXiaomiScale)` (`HealthScreen.kt:2276`) + `BodyHubTab` (`L1998`) | **Consolidate** | Unify into one TopBar pair (`Sync`, `Weigh-in`) on `Health` and remove redundant inline scale buttons. (**P1**) |
| **Health** (`HealthScreen.kt`) | **Standalone `Open OHealth` button** inside Readiness Hero Card (`L521-535`) | **Consolidate** | Fold into the unified Health TopBar `Sync` action; keep OHealth setup in **Settings -> Connected Devices**. (**P1**) |
| **Insights** (`InsightsScreen.kt`) | **Export Doctor/Coach PDF 30d & 90d buttons** (`L502, L510`) | **Remove duplicate** | Already centralized in **Settings** (`SettingsScreen.kt:557-584`, with both PDF & Markdown options). (**P1**) |
| **Insights** (`InsightsScreen.kt`) | **Pre-Workout AI Briefing generator** (`L187-220`) | **Relocate / Link** | Pre-workout briefing belongs operationally on **Today** (Planned Workout CTA); keep **Insights** focused on Pillar Status, Habit Connections, Stack & Labs Intelligence, Weekly/Monthly Reports, and Mesocycle status. (**P1**) |
| **Settings** (`SettingsScreen.kt`) | **Single Home Verified:** Connected Devices (`L226`), Jefit Import (`L518`), JSON Backup (`L527-536`), Doctor/Coach Report Export (`L557-584`), AI Models & Mood (`L392-484`), Supabase Cloud Sync (`L679-721`). | **Keep here** | Keep all device setup and full exports strictly centralized here. |

---

## Section 3: Cross-Module Intelligence Gaps

| Module / Consumer | Currently Included | Missing / Disconnected Pillars | Impact & Phase Fix |
|---|---|---|---|
| **`TrainingInsightsEngine.analyze`** (`L128-145`) | `completedWorkouts`, `vitals`, `scaleReadings`, `bodyWeights`, `supplementLogs`, `supplementStack`, `activePainLogs` | **Blood Labs (`LabReportWithMarkers`)** completely omitted; no `sleepHrNadirPct` / `sleepDebt3dMinutes` correlation; no deterministic adherence-vs-biomarker gap audit. | Insights tab cannot connect low labs (e.g., Vitamin D, Ferritin, Mg) to actual supplement adherence or training fatigue. **Fix: Phase 4 (`HolisticHealthSnapshot` + `SupplementLabGapEngine`).** |
| **`AiPayloadBuilder.buildPeriodicMetricsJson`** (`L41-60`) | `snapshot`, `vitals`, `recovery`, `labs`, `stack` (scheduled definitions only), body comp (`weightKg`, `fatPercent`, `lbmKg`) | **`supplementLogs` (actual adherence %, missed-day streaks, average daily taken dose, bedtime caffeine >50 mg)** completely omitted; **`sleepHrNadirPct`**, **`sleepHrMinNight`**, **`sleepDebt3dMinutes`** omitted. | Weekly/Monthly AI reports only see what is *scheduled*, not whether the user actually took Creatine/Protein/D3 or had late caffeine. **Fix: Phase 4 & 5 (`StructuredPeriodicReport` v2).** |
| **`AiPayloadBuilder.buildPreWorkoutPayloadJson`** (`L195-212`) | `day`, `recovery`, `latestVitals`, `activePainLogs`, `exerciseBestE1rms` | **Stack & Caffeine (`supplementLogs` / `stack`)**, **Blood Labs (`labs`)**, **Body Composition (`weightKg`/`lbmKg`)**, and **3-day sleep debt / HR nadir** all omitted. | Pre-workout briefings ignore pre-workout/caffeine timing, iron/vitamin deficiencies, and cumulative sleep debt. **Fix: Phase 4.** |
| **`ReadinessEngine.computeReadiness`** (`L90`) | Single-night sleep, RHR, daytime HR, SpO2, RR | Missing **3-day rolling sleep debt**, **overnight HR nadir timing (`sleepHrNadirPct`)**, and actionable **`GymReadinessDecision`** (`GREEN_PUSH` / `AMBER_AUTOREGULATE` / `RED_RECOVERY`). | Cannot detect late-night autonomic stress ("hammock curve" delay) or cumulative multi-night sleep debt without being distorted by estimated sleep stages. **Fix: Phase 3.** |
| **`PeriodicReportEntity` & `WorkoutEntity` AI Contracts** | Free-form `aiSummaryMarkdown` & v1 `aiRecapJson` | No strict 4-pillar JSON schema (`TRAINING`, `SLEEP_RECOVERY`, `STACK_ADHERENCE`, `LABS_OPTIMIZATION`) and no deterministic offline fallback covering Stack + Labs. | Reports vary in structure and omit Stack/Labs when offline or when Gemini trims bullets. **Fix: Phase 5.** |

---

## Section 4: Top 5 Architectural & Code-Hygiene Risks

1. **`P0` — `OnConflictStrategy.REPLACE` on Relational/Parent Entities (`Daos.kt`, 11 occurrences):**  
   `Daos.kt:266` uses `OnConflictStrategy.REPLACE` on `WorkoutExerciseEntity` (alongside `RoutineDayExerciseEntity` at `L153, L174` and 8 child/metrics DAOs). Because `Entities.kt` defines `onDelete = ForeignKey.CASCADE` on child tables (`WorkoutSetEntity`, `ExerciseBlockMetricsEntity`, etc.), SQLite `REPLACE` executes `DELETE` + `INSERT`, risking silent cascade-deletion of logged sets on conflict. Replace parent upserts with `@Upsert` or field-preserving `@Update`/`@Insert(IGNORE)`.
2. **`P0` — `AiCoachMood` & `relaxedSafety` Leaking into Clinical/Recovery Periodic Reports (`AiCoachRepository.kt:278-299, 422-441`):**  
   `generatePeriodicReport` and `generatePreWorkoutBriefing` inject `AiCoachMood` (including `BRATISHKA_HARDCORE` with `relaxedSafety = true`) into prompts that cover sleep, recovery, blood labs, and supplements. Enforce the Hard Clinical Boundary: mood applies strictly to gym motivation / workout recap tone; all health, lab, supplement, and safety sections must remain 100% objective and clinical.
3. **`P1` — Severe UI & Data God-Files (`12` UI files > 500 LOC, `5` ViewModels > 450 LOC):**  
   Largest monoliths: `StackScreen.kt` (**3,049 LOC**), `HealthScreen.kt` (**2,454 LOC**), `ActiveWorkoutScreen.kt` (**1,847 LOC**), `CloudSyncManager.kt` (**1,789 LOC**), `HealthConnectDataSource.kt` (**1,628 LOC**), `Charts.kt` (**1,610 LOC**), `GymScreen.kt` (**1,329 LOC**), `EmrTabSection.kt` (**1,228 LOC**), `AiCoachRepository.kt` (**1,193 LOC**), `XiaomiScaleScreen.kt` (**1,121 LOC**), `ExerciseDetailScreen.kt` (**1,044 LOC**), `HealthViewModel.kt` (**1,009 LOC**), `TodayScreen.kt` (**936 LOC**), `WorkoutSummaryScreen.kt` (**889 LOC**), `SettingsScreen.kt` (**809 LOC**), `InsightsScreen.kt` (**713 LOC**), `StackViewModel.kt` (**662 LOC**). Decompose modified screens to `< 450` LOC/file in Phases 6–7.
4. **`P1` — Rotation & Process-Death State Loss (`37` Non-Saveable Dialog/Sheet/Tab States):**  
   37 `show*Dialog` / `show*Sheet` / `selectedTab` / `editing*` states use `remember { mutableStateOf(...) }` instead of `rememberSaveable` (worst offenders: `EmrTabSection.kt` 7, `StackScreen.kt` 7, `HealthScreen.kt` 6, `ActiveWorkoutScreen.kt` 6, `GymScreen.kt` 5, `WorkoutSummaryScreen.kt` 2, `TodayScreen.kt` 1, `ExerciseDetailScreen.kt` 1), causing open dialogs/tabs to reset on rotation.
5. **`P2` — Raw `Color(0x...)` Literals (`31` occurrences outside Theme) & Minor Sleep UI/Localization Hygiene:**  
   Hardcoded hex colors remain in `MuscleRecoveryScreen.kt` (8), `ReadinessWatchWidget.kt` (7), `StackTodayWidget.kt` (6), `BodyMap.kt` (6), and `BodyWeightWidget.kt` (4). Pair cleanup with Phase 2 fixes for `sleep_spo2_below95` (`< 95%%` -> `< 95%`), Ukrainian `Неспить` -> `Без сну`, hardcoded `h`/`m` in `SleepDetailCards.kt:363`, and removing the stale HRV comment at `HealthScreen.kt:752`.
