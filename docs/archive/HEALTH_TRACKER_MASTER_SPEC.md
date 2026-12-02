# Health Tracker Master Specification: Architecture Review, `PulseStages` + Trustworthy Readiness & `v2.0.0` Consolidation

> **Target Repository:** `com.gymtracker.app` (Health Tracker — Kotlin `2.1.0`, Hilt `2.55`, Compose BOM `2025.05.00`, `minSdk = 34`, `targetSdk = 35`, `compileSdk = 36`, Health Connect `1.1.0`).
> **Mission:** Transform Health Tracker into a clean, trustworthy, cross-module Health & Fitness OS by:
> 1. Running a **strict read-only Architecture, UX & `v1.9.0`/`v1.10.0` Review** first (`REVIEW_REPORT.md`) before refactoring anything.
> 2. Replacing the hand-rolled sleep-stage heuristic with a **PSG-validated `PulseStages` core port**, fixing wrist-PPG SpO2 noise, and anchoring the **Readiness / "Should I lift heavy today?"** engine on **direct, unguessed physiological signals** (overnight HR nadir timing, 3-day sleep debt, 14-day RHR baseline, and 14-day respiratory rate baseline).
> 3. Consolidating all 5 pillars (`Training`, `Sleep & Vitals`, `Body Composition`, `Supplement Stack`, `Blood Labs & EMR`) into a single `HolisticHealthSnapshot`, enforcing strict Gemini v2 JSON UI cards, overhauling `Insights` into 5-second human takeaways, building Jefit-style visual Training Goals, and eliminating duplicate UI buttons/entry points.

---

## Two-Stage Execution Protocol (CRITICAL)

- **Stage A — Review Only (Chat 1 / Read-Only):** Execute **Phase 0 ONLY**. Do **NOT** modify Kotlin, XML, or SQL production files. Write `REVIEW_REPORT.md` in the repo root and stop for user approval of the architecture fixes and UI deduplication list.
- **Stage B — Implementation (Chat 2):** Once the user approves `REVIEW_REPORT.md` (with any tweaks), execute **Phases 1 -> 8 strictly in order**.

---

## Global Non-Negotiable Project Guardrails

1. **Strict Zero-HRV Policy:** `0` references, permissions, strings, or tests mentioning `HeartRateVariabilityRmssdRecord` or `READ_HEART_RATE_VARIABILITY`.
2. **Installed-Device Database Safety (Zero Destructive Migrations):**
   - `fallbackToDestructiveMigration` is strictly forbidden.
   - **Check `GymTrackerDatabase` version on disk first:** Because `v1.10.0` sleep fields may already be installed on the user's phone (`version = 4`), **NEVER mutate an already-installed migration in place** (doing so causes Room schema-hash crashes on `adb install -r`). If `GymTrackerDatabase` is already on `version = 4`, ship any new columns via a clean, tested additive **`MIGRATION_4_5`** (`ALTER TABLE daily_vitals ADD COLUMN ... NULL`).
   - Never use `OnConflictStrategy.REPLACE` on parent entities. Store enriched goal metadata in `UserPreferencesRepository` (DataStore JSON) and compressed sleep segments in Room (`daily_vitals`), never in `filesDir`.
3. **Preserve Exactly 5 Bottom Tabs (`MainScreen`):** `Today`, `Gym`, `Stack`, `Health`, `Insights`. Never add a 6th bottom tab and never remove `Insights`.
4. **Read-Only Default Toward Health Connect Sleep:** Never auto-write `SleepSessionRecord` to Health Connect. Manual export stays behind an explicit button + warning dialog + opt-in `WRITE_SLEEP`.
5. **Hard `AiCoachMood` Clinical Boundary:** `AiCoachMood` (including `BRATISHKA_HARDCORE` and `RANDOM`) applies **exclusively** to gym motivation and workout recap tone. Readiness advice, supplement recommendations, blood lab interpretations, EMR/safety warnings, and numeric targets must remain **100% objective, clinical, and unaltered by mood**, with a concise non-medical-advice disclaimer.
6. **Zero-PII AI Payloads:** Never send user names, clinics, doctors, addresses, or raw attachment paths to Gemini.
7. **Theme, Chart, Accessibility & Localization Parity:**
   - Use `LocalAppSemanticColors.current` and `MaterialTheme.colorScheme` exclusively (`0` raw `Color(0x...)` or dark-only literals). Verify Dark and Light theme contrast.
   - Hoist `Path()` and `DateTimeFormatter` out of Canvas `onDraw`; wrap `pointerInput` state/callbacks in `rememberUpdatedState`.
   - Enforce `>= 48.dp` touch targets, localized `contentDescription`, `rememberSaveable` / `StateFlow` rotation safety, and modular UI files (`< 450` LOC per refactored file).
   - Maintain 100% key parity between `app/src/main/res/values/strings.xml` and `app/src/main/res/values-uk/strings.xml`, and pass explicit `Locale` to every `String.format(...)`.

---

## Phase 0: Read-Only Full App, Architecture & Feature Audit (`REVIEW_REPORT.md`)

> **STOP RULE:** Perform read-only inspection only. Do **NOT** edit source code in this phase. Write all findings into `REVIEW_REPORT.md`.

### 0.1 Architecture, Performance & Technical Debt Review
- [ ] **God-Files & State Safety:** List all UI files `> 500` LOC and ViewModels `> 450` LOC; flag missing `rememberSaveable` on open dialogs/sheets/tabs and unnecessary full-screen recomposition scopes.
- [ ] **Database & Sync Integrity:** Confirm current `GymTrackerDatabase` version and migrations (`1->2`, `2->3`, `3->4`); check for any remaining `OnConflictStrategy.REPLACE` on parent entities, full-table scans in Kotlin instead of targeted SQL, or columns missing from `CloudSyncManager.kt`, `BackupRepository.kt`, and `supabase/schema.sql`.
- [ ] **Security, Privacy & Resource Hygiene:** Verify encrypted token storage, biometric lock consistency, `0` hardcoded PII/defaults, `0` HRV leaks, `0` `String.format` without `Locale`, and `values/strings.xml` vs `values-uk/strings.xml` key parity.

### 0.2 `v1.9.0` & `v1.10.0` Implementation Verification
- [ ] Verify `GeminiApiClient`, `AiModelRouter` (4 roles, 16K TPM guard, RPD counter), and `AiCoachMood` isolation from EMR/OCR/Doctor Analysis.
- [ ] Verify `TrainingPeriodizationEngine` (4 phases, CNS budget, `BODYWEIGHT` support), `AiCoachRepository` rep-range filter (`1..30` + `BODYWEIGHT`), `WorkoutHealthSafetyEngine` (90d injuries, notes, EMR meds, labs, RR), and `ActiveWorkoutScreen` / `WorkoutSummaryScreen` / `ExerciseDetailScreen` AI hooks.
- [ ] Verify `OHealth` telemetry (`RespiratoryRateRecord` `10x` guard, watch-vs-phone step/calorie isolation, sleep-scoped `spo2MinNight`, `WatchActivityScreen` pace/cadence/elevation status).
- [ ] Verify existing tests pass (`.\gradlew.bat testDebugUnitTest assembleDebug --stacktrace`) and record baseline test count.

### 0.3 UI Duplication & Cross-Module Disconnection Map
- [ ] Produce an exact **Per-Tab Duplication Table** listing every duplicate button, sync trigger, goal/mesocycle dialog, or redundant card across `Today`, `Gym`, `Stack`, `Health`, `Insights`, and `Settings`, with proposed action (`Keep here` / `Move to X` / `Remove duplicate`).
- [ ] Document every cross-module gap where `SupplementLogs`, `LabMarkers`, `SleepMetrics`, or `BodyComposition` are omitted from `TrainingInsightsEngine`, `AiPayloadBuilder`, or periodic reports.
- [ ] Rank all findings into `P0 (Fix immediately)`, `P1 (Fix in v2.0.0 consolidation)`, and `P2 (Defer)`.

---

## Phase 1: Additive Database Migration, Cloud Sync & Backup Parity

### 1.1 Additive Schema Update (`Entities.kt`, `GymTrackerDatabase.kt`, `DatabaseModule.kt`)
- Add the following nullable columns to `DailyVitalsEntity` (`daily_vitals`) via **`MIGRATION_4_5`** (if Room is already at `version = 4` on disk; otherwise via `MIGRATION_3_4`):
  - `sleepHrNadirPct: Double? = null` *(normalized time in `[0.0, 1.0]` when the smoothed minimum overnight HR occurred — core "hammock curve" recovery signal)*
  - `sleepHrMinNight: Int? = null` *(smoothed minimum overnight HR in bpm)*
  - `sleepDebt3dMinutes: Int? = null` *(rolling 3-night sleep debt in minutes vs user target/baseline)*
- Ensure all `v1.9.0` and `v1.10.0` columns on `exercises`, `workouts`, and `daily_vitals` exist in `supabase/schema.sql`, `CloudSyncManager.kt` (incremental upload + restore), and `BackupRepository.kt` (backward-compatible ZIP export + restore).
- Fix any `P0` DAO/sync issues identified in `REVIEW_REPORT.md` (safe field-preserving upserts on `daily_vitals` without `OnConflictStrategy.REPLACE`).

---

## Phase 2: Upgrade Sleep Staging (`PulseStages` Core Port), SpO2 Filter & UI Polish

### 2.1 Replace Hand-Rolled Heuristic with PSG-Calibrated `PulseStages` Core (`domain/sleep/`)
- **Port `PulseStages` Heart-Rate Staging Core:** Research/inspect the open-source `PulseStages` (`waro7573/PulseStages` / `alien2003/PulseStages`) PSG-validated heart-rate sleep staging algorithm and port its pure-Kotlin feature extraction, detrended heart-rate normalization, calibrated stage probability model, and transition smoothing into `SleepStageEstimator.kt` (zero Android SDK dependencies, deterministic, `NaN`-safe).
- **Mandatory Downward-Slope & Spike Accuracy:**
  - Detrend overnight HR using a centered local rolling baseline (90–120 min) rather than a single flat nightly median so nights with elevated evening HR and a steady overnight drop never invert `DEEP` sleep into the early morning.
  - Detect transient `AWAKE` spikes relative to a short local baseline (`30 min`) + sharp HR rise (`hrDelta`) + `hasSpo2Gap`, with a gentle dampener in the first 25 minutes after `sleepStart` (OHealth already trims sleep-onset latency).
- **Bounded Respiratory Rate Refinement:** When `isRrTimeSeriesUsable == true` (after `OHealth 10x` guard), apply respiratory rate variance (`rrRollingStd` + `rrZ`) strictly as a **bounded secondary adjustment** (e.g., max `±15–20%` logit/probability nudge) to sharpen `DEEP` (steady low RR) vs `REM` (irregular RR) without overpowering the PSG-calibrated HR model.
- **Nocturnal HR Curve Metrics:** Compute `sleepHrNadirPct` (using a 20–30 min smoothed HR curve inside `[sleepStart, sleepEnd]` so single-point sensor dips don't skew the minimum) and `sleepHrMinNight`.

### 2.2 Fix Wrist-PPG SpO2 Noise & Sleep Screen UI Polish
- **`SleepQualityAnalyzer.kt`:** Trigger an `ODI-3` desaturation event **only** when `drop >= 3.0%` from local 30-min baseline **AND** `spo2 <= 94.0%` (eliminates false red pins from `98% -> 95%` single-point wrist-PPG jitter on healthy nights).
- **`SleepDetailScreen.kt` & `strings.xml` / `values-uk/strings.xml`:**
  - Fix double-percent typo: `Частка < 95%%` -> `Частка < 95%`.
  - Fix Ukrainian label: `Неспить` -> `Без сну`.
  - Replace hardcoded `h`/`m`/`min` units with localized string resources (`год`/`хв` in `uk`, `h`/`m`/`min` in `en`).
  - Add a clean **Overnight HR Recovery Curve** line/chip on the Night Summary Card showing when HR reached its minimum (e.g., *"HR lowest at 02:15 (38% of night) • Good recovery"* vs *"HR lowest late at 06:40 (86% of night) • Elevated stress"*).

---

## Phase 3: High-Trust `ReadinessEngine` & Actionable Gym Decision

> **Design Principle:** Estimated Deep/REM percentages from wrist PPG have ~65–75% accuracy and must **never** falsely talk the user out of a good workout or mask real fatigue. Readiness and gym-floor guidance must rely on **direct, high-trust physiological signals**.

### 3.1 Rebuilt `ReadinessEngine.kt` (Direct-Signal Weighting)
Keep honest `Unavailable` / nullable score when inputs are missing or `> 48h` stale. When data exists, weight readiness strictly on 4 verified direct signals:
1. **Sleep Quantity & 3-Day Rolling Sleep Debt (~35%):** Last night's duration + rolling 3-night deficit vs personal 14-day baseline / target (catches cumulative fatigue from consecutive short nights).
2. **Overnight HR Nadir Timing — "Hammock Curve" (~25%):**
   - `sleepHrNadirPct <= 0.55`: strong autonomic recovery (early drop).
   - `0.55 < sleepHrNadirPct <= 0.72`: moderate / slightly delayed recovery.
   - `sleepHrNadirPct > 0.72`: late HR nadir (body worked through stress, late food, or CNS fatigue all night — meaningful penalty).
3. **Resting HR Deviation vs 14-Day Personal Baseline (~20%):** Elevated RHR (`+3..+6 bpm` above baseline) + existing non-workout daytime HR deviation guard.
4. **Overnight Respiratory Rate vs 14-Day Personal Baseline (~20%):** Elevated RR (`>= +1.2..+1.5 br/min` above baseline) as an early illness / CNS overload warning, plus explicit safety alert if `spo2MinNight < 90%` or calibrated `odi3 >= 5.0`.
- **Estimated Sleep Stages (`Deep + REM %`):** Cap influence at **0–5% (informational context only)** so staging noise never flips a workout recommendation.

### 3.2 Practical 3-Tier Gym Decision Mode
Expose a clear `GymReadinessDecision` enum alongside the score:
- **`GREEN_PUSH`:** *"Recovered — train as planned and push target progressions."*
- **`AMBER_AUTOREGULATE`:** *"Mixed signals — warm up normally; if working weights feel heavier than usual, trim 10% load or 1 set without guilt."*
- **`RED_RECOVERY`:** *"High fatigue / late HR drop / sleep debt — swap heavy compounds for light technique, pump work, or a rest day."*
- Surface the 1–2 concrete drivers in plain language (e.g., *"HR dropped late (84% of night) • 1h 40m 3-day sleep debt"*) across `TodayScreen`, `MuscleRecoveryEngine`, and `WorkoutHealthSafetyEngine`.

---

## Phase 4: Unified Intelligence Core — `HolisticHealthSnapshot` & `SupplementLabGapEngine`

### 4.1 `HolisticHealthSnapshotBuilder` (`domain/holistic/HolisticHealthSnapshot.kt`)
Build one central domain aggregator assembling `7D`, `30D`, and `90D` snapshots across **all 5 pillars**:
1. **Training & Goals:** Workout count, tonnage, per-muscle working sets mapped to plain status (`UNDER_TARGET`, `OPTIMAL`, `OVERREACHED` + raw `MEV/MAV/MRV` kept as secondary data), PRs, e1RM slopes, plateaued exercises, active mesocycle phase, and all `ExerciseGoalConfig` states.
2. **Sleep, Recovery & Watch Telemetry:** Duration, 3-day sleep debt, `sleepHrNadirPct`, `sleepHrMinNight`, `Deep/REM %` (informational), efficiency, fragmentation, regularity, RHR vs 14d baseline, daytime HR, Respiratory Rate vs 14d baseline, calibrated `ODI-3` & `spo2MinNight`, daily steps.
3. **Body Composition (`Xiaomi Scale`):** Latest weight, `LBM`, `Body Fat %`, 30d deltas, relative strength (`e1RM / kg` and `e1RM / LBM`).
4. **Supplement Stack & Caffeine (Real Consumption):** Per active supplement (Protein, Creatine, Vitamin D3, Omega-3, Magnesium, Zinc, Pre-Workout, Medications, etc.): **actual adherence %** (`takenDays / scheduledDays`), **average daily dose taken** (canonical units `g / mg / mcg / IU`), missed-day streak, low-stock flags, and **late-caffeine incidents** (bedtime caffeine `> 50 mg` paired with that night's `sleepHrNadirPct` and sleep duration).
5. **Blood Labs, Pain Map & EMR Safety Context:** Latest lab markers normalized via `LabReferenceCatalog` against **Athlete Optimum** (`BELOW_OPT`, `OPTIMAL`, `ABOVE_OPT`, staleness `> 6–12m`), 90d injuries, pain zones (`>= 4/10`), active EMR meds, chronic cases, and allergies.

**Mandatory Wiring Rule:** `TrainingInsightsEngine`, `AiPayloadBuilder`, `AiCoachRepository` (Weekly/Monthly Reports & Pre/Post Workout Recaps), and `InsightsViewModel` **MUST** read from `HolisticHealthSnapshot`.

### 4.2 Deterministic `SupplementLabGapEngine` (`domain/holistic/SupplementLabGapEngine.kt`)
Pure Kotlin, offline-first, executed **before** Gemini:
1. **Adherence vs Outcome Audit (What You Already Take):**
   - Low biomarker (e.g., `25-OH Vitamin D`, `Magnesium`, `Zinc`) + adherence `< 70%` -> emit `ADHERENCE_GAP` (*"Taken 48% of days -- fix consistency before raising dose"*).
   - Connect consistent Creatine (`>= 80%`, `0.08–0.10 g/kg`) with 30d e1RM/tonnage trajectory; Protein intake against LBM target (`2.0–2.4 g/kg LBM`); Magnesium / late caffeine with `sleepHrNadirPct` and sleep quality.
2. **Evidence-Based Gap & Optimization Candidates (What Could Help):**
   - Low `25-OH Vitamin D` -> evaluate D3 dose vs body weight + cofactors (`K2 MK-7`, `Magnesium`).
   - Low `Ferritin` / `Iron` / `B12` -> lab-backed candidate (with doctor-review note for iron).
   - High `Triglycerides` / joint pain / high volume -> `Omega-3 (EPA+DHA)` or `Collagen + Vit C` timing.
   - Delayed HR nadir / poor sleep -> caffeine cutoff & `Magnesium Glycinate` timing (`Glycine` / `L-Theanine` optional).
   - Long-term `Zinc >= 25 mg` -> `Copper` balance checkup; high `Creatinine` + heavy lifting + Creatine -> `Cystatin C` guard.
3. **Mandatory Safety Gate:** Pass every candidate through `SupplementInteractionEngine` and `MedicalSafetyEngine` (EMR meds + allergies) and exclude items already taken at optimal dose/adherence. Emit typed `List<StackOptimizationItem>` with direct action hooks (`ADD_TO_STACK | ADJUST_DOSE | OPEN_LABS | OPEN_STACK`).

---

## Phase 5: Strict Structured Gemini v2 UI Contracts

Replace free-form Markdown prose with strict `@Serializable` JSON contracts (`responseMimeType = "application/json"`) rendered as clean native Material 3 cards.

### 5.1 `StructuredWorkoutRecap` (`workouts.aiRecapJson`, `schemaVersion = 2`)
```json
{
  "schemaVersion": 2,
  "verdict": "Single punchy sentence summarizing the session (max 22 words).",
  "moodUsed": "BRO_FRIEND",
  "goalImpact": {
    "exerciseName": "Barbell Bench Press",
    "summary": "Hit 135 kg e1RM -- 5 kg away from 140 kg goal."
  },
  "cards": [
    { "category": "PERFORMANCE", "title": "Top Wins & Progression", "bullets": ["Max 2-3 concise bullets with exact numbers, <= 16 words each."] },
    { "category": "CARDIO_SAFETY", "title": "Heart, CNS & Recovery", "bullets": ["HR zones / TRIMP / SpO2 / sleep or pain impact + 24-48h recovery."] },
    { "category": "NEXT_SESSION", "title": "Next Time Plan", "bullets": ["Concrete weight x rep target per key lift."] }
  ],
  "nextTargets": [
    { "exerciseSlug": "barbell_bench_press", "targetWeightKg": 117.5, "targetReps": "5x5", "note": "Keep 1 RIR" }
  ]
}
```
- Render `verdict` as a hero strip + mood pill, `goalImpact` as a highlighted progress bar, and `cards` as uniform `ObsidianCard` sections with semantic icons. Maintain graceful fallback parsing for legacy v1 / plain-text `aiRecapJson`.

### 5.2 `StructuredPeriodicReport` (`periodic_reports`, `schemaVersion = 2`)
Enforce a **mandatory 4-pillar JSON contract** backed by `HolisticHealthSnapshot` + `SupplementLabGapEngine`:
```json
{
  "schemaVersion": 2,
  "periodLabel": "Nov 24 - Nov 30",
  "overallScoreLabel": "Strong Week - Watch Chest Load",
  "executiveVerdict": "Max 2 sentences connecting training, recovery, stack, and labs.",
  "sections": [
    { "pillar": "TRAINING", "status": "GOOD | CAUTION | ATTENTION", "headline": "Short title", "bullets": ["Volume, PRs, goal progress."] },
    { "pillar": "SLEEP_RECOVERY", "status": "GOOD | CAUTION | ATTENTION", "headline": "Short title", "bullets": ["Sleep debt, HR nadir timing, RHR, RR, SpO2."] },
    { "pillar": "STACK_ADHERENCE", "status": "GOOD | CAUTION | ATTENTION", "headline": "Supplements, Protein & Creatine", "bullets": ["Actual adherence % for creatine/protein/vitamins + caffeine impact."] },
    { "pillar": "LABS_OPTIMIZATION", "status": "GOOD | CAUTION | ATTENTION", "headline": "Blood Labs & Safe Stack Adjustments", "bullets": ["Out-of-optimum markers + safety-verified stack adjustments."] }
  ],
  "actionPlan": [
    { "title": "Actionable step (<= 12 words)", "detail": "Why it matters (<= 20 words)", "targetRoute": "GYM_GOALS | STACK | LABS | SLEEP | RECOVERY" }
  ]
}
```
- **Deterministic Offline Fallback:** Without a Gemini API key or internet, construct a valid `StructuredPeriodicReport` locally from `HolisticHealthSnapshot` + `SupplementLabGapEngine` so Weekly/Monthly reports **always** cover Training, Sleep/Recovery, Stack (protein/creatine/vitamins), and Labs.

---

## Phase 6: Human-Readable `Insights` Overhaul & Jefit-Style Training Goals

### 6.1 `InsightsScreen` Redesign (`ui/insights/`, `< 450` LOC/file)
Design for a **5-second scan** top to bottom:
1. **3 Plain-Language Pillar Status Cards:**
   - **Gym** (Green/Amber/Red dot + 1 clear sentence, e.g. *"Chest volume high (21 sets/wk), back under target, Bench +2.5 kg"*).
   - **Sleep & Body** (e.g. *"7h 18m avg • Early HR drop • Weight stable at 102.4 kg"*).
   - **Stack & Labs** (e.g. *"Creatine 93% • D3 missed 3d • 2 lab markers to watch"*).
2. **"How Your Habits Connect" (Cross-Module Insights):**
   - Plain comparisons instead of raw `r` coefficients: *"Nights with late HR drop or < 6.5h sleep -> tonnage drops **11%** and avg workout HR rises **+8 bpm**."* / *"Late caffeine (>50 mg at bedtime, 3 nights) -> HR nadir delayed by **+95 min**."*
   - When paired sample count `< 5`, show an honest progress hint (*"Need 2 more synced nights to unlock Sleep <-> Strength link"*).
3. **"Stack & Labs Intelligence" Card:**
   - Weekly adherence summary for staples (Creatine, Protein, Vitamins/Minerals) + actionable `SupplementLabGapEngine` cards with **Safety Verified** badge and 1-tap **Add to Stack** (pre-filled sheet) or **Review Labs** + non-medical disclaimer footer.
4. **Structured Weekly / Monthly Report Section:**
   - `Weekly` | `Monthly` toggle, `Generate / Refresh`, native card rendering of `StructuredPeriodicReport`, clickable `actionPlan` chips routing straight to target screens.
5. **Collapsible «Under the Hood: Raw Metrics & Formulas» (collapsed by default):**
   - Houses detailed `MEV / MAV / MRV` bars (with plain legend: *"Under = too little to grow | Sweet spot = optimal | Over = recovery risk"*), plateau tables, and raw statistical numbers.

### 6.2 Jefit-Style Visual Training Goals
1. **Enriched DataStore Model (`UserPreferencesRepository`):**
   ```kotlin
   @Serializable
   data class ExerciseGoalConfig(
       val exerciseSlug: String,
       val targetWeightKg: Double,
       val baselineWeightKg: Double? = null,
       val targetDateEpochDay: Long? = null,
       val isPriorityLift: Boolean = false
   )
   ```
   Seamlessly migrate legacy `exerciseGoalsKg: Map<String, Double>` entries on read with zero data loss.
2. **"My Goals" Hero Section at Top of `Gym -> Progress`:**
   - Prominent cards + `+ Add Goal` showing Exercise Name, **Priority ★** badge, big **`140 kg -> 150 kg`** numbers (clearly labeled Current Best e1RM / Actual Max), high-contrast progress bar (`93%`) + `+10 kg to go` pill, optional deadline/pace chip, and **1-tap anywhere** opening `GoalEditorBottomSheet`.
3. **`GoalEditorBottomSheet`:**
   - Exercise picker, Current Best 1RM / Max reference, decimal-safe kg input + quick chips (`+2.5`, `+5`, `+10`, `+15 kg`), optional target date (`None`, `+1M`, `+3M`, `+6M`, custom picker), **"Prioritize in AI & Periodization"** toggle (auto-wires into `TrainingPeriodizationEngine` CNS budget), and `Save` / `Remove Goal` (with confirmation).
4. **Inline Visibility:**
   - **`ExerciseDetailScreen`:** Compact Goal Progress Strip above `StrengthProgressionChart` (synced with its Emerald goal line) with 1-tap `Edit Goal` / `+ Set Goal`.
   - **`ActiveWorkoutScreen`:** Subtle 1-line pill in the exercise header (`Goal: 150 kg (93%)`) when active.

---

## Phase 7: Global UI Deduplication ("Single Home Rule") & Architecture Cleanup

Apply all approved `P0`/`P1` architecture fixes from `REVIEW_REPORT.md` (god-file decomposition `< 450` LOC, `rememberSaveable` coverage, inset unification, dead-chip cleanup) and enforce strict tab ownership:

| Screen / Tab | Sole Ownership (Keep) | Consolidate / Remove Duplicates |
|---|---|---|
| **Today** | Operational **Daily Cockpit**: (1) Active Workout banner, (2) Compact Readiness + Gym Decision pill + clickable Sleep strip (`-> Routes.SLEEP_DETAIL`), (3) Planned Workout CTA (pre-workout toggle & brief), (4) Compact Today's Stack card (`-> Stack`), (5) Latest Steps/Activity strip (`-> WatchActivity`). | Remove full mesocycle/goal config dialogs, redundant HC sync buttons (keep 1 pull-to-refresh or TopBar sync icon), and dense diagnostic cards belonging in `Health` or `Insights`. |
| **Gym** | **Training & Goals Hub**: `Routines` (builder + splits), `Exercises` (3x4 BodyMap + catalog), `Progress` (Jefit-style **My Goals**, weekly KPIs, calendar, workout log, Muscle Recovery shortcut). | Remove duplicate report generators, duplicate HC setup banners, and redundant watch cards. |
| **Stack** | **Supplements, Meds & Caffeine**: `Today`, `My Stack` (badge when `SupplementLabGapEngine` has a safe suggestion), `History`, Bottle OCR, Web Search, Caffeine Sleep Guard. | Keep 1 clean action bar (`+ Add`, `Scan Bottle`, `Guide`); remove duplicate reminder banners. |
| **Health** | **Biometrics, Sleep, Body & Medical Hub**: `Vitals` (Sleep Architecture preview card `-> Routes.SLEEP_DETAIL`, HR, Resp. Rate, SpO2), `Labs` (link to Stack suggestions), `Journal/EMR`, `Body` (Xiaomi Scale 11-metric analytics). | Consolidate multiple sync/OHealth buttons into one TopBar pair (`Sync`, `Weigh-in`); unify medical disclaimers. |
| **Insights** | **Single Intelligence & Reporting Center**: Pillar Status Cards, Habit Connections, Stack & Labs Intelligence, Structured Weekly/Monthly Reports, Mesocycle status card (single home for periodization tuning), Collapsible Raw Metrics. | Route goal edits directly to `GoalEditorBottomSheet` instead of maintaining a separate goal dialog. |
| **Settings** | **Configuration Only**: Connected Devices (Watch/HC + Scale), Supabase Cloud Sync, AI Models & Coach Mood, PDF/JSON Export, Theme/Language, Security/Biometrics. | Keep device setup & full export centralized here, not scattered across operational tabs. |

---

## Phase 8: Comprehensive Test Suite & Final Verification Gate

### 8.1 Required New & Updated Tests (`app/src/test/...`)
1. **`SleepStageEstimatorTest` (`PulseStages` port):** Verifies downward-sloping HR night detects early `DEEP` (not inverted to morning) + sharp late `AWAKE` spikes; bounded RR refinement improves `DEEP`/`REM` separation without breaking HR-only fallback; zero crashes / zero `NaN`; deterministic output.
2. **`SleepQualityAnalyzerTest`:** Verifies `98% -> 95%` single-point PPG jitter is ignored (`ODI-3 == 0`), real `<= 94%` drops `>= 3%` are clustered properly, and `sleepHrNadirPct` accurately distinguishes early vs late HR minimum.
3. **`ReadinessEngineTest`:** Verifies 3-day sleep debt, late `sleepHrNadirPct > 0.72` penalty, 14-day RHR & RR deviations, `GREEN_PUSH / AMBER_AUTOREGULATE / RED_RECOVERY` mapping, minimal/zero distortion from estimated Deep/REM noise, and honest `Unavailable` when stale `> 48h`.
4. **Migration Test (`MIGRATION_4_5` or `MIGRATION_3_4`):** 100% lossless retention across existing user rows and all new nullable columns.
5. **`HolisticHealthSnapshotBuilderTest` & `SupplementLabGapEngineTest`:** Verifies 5-pillar aggregation, `ADHERENCE_GAP` vs `NEW_CANDIDATE`, EMR/Stack conflict blocking, and LBM-adjusted Protein/Creatine dosing.
6. **`StructuredAiParserTest`:** Verifies v2 `StructuredWorkoutRecap` and `StructuredPeriodicReport`, legacy v1 fallback, and deterministic offline periodic report always including `STACK_ADHERENCE` and `LABS_OPTIMIZATION`.
7. **`ExerciseGoalProgressTest` & updated `AiPayloadBuilderTest`:** Verifies `%` progress, legacy `exerciseGoalsKg` migration, priority-lift sync, and **0 PII** in updated AI payloads containing Stack + Labs + Sleep metrics.

### 8.2 Final Verification Gate (Windows PowerShell)
```powershell
.\gradlew.bat testDebugUnitTest assembleDebug --stacktrace
```
- **0 test failures**, clean debug APK build, lossless DB upgrade on installed device (`adb install -r` verified).
- **0 HRV references**, **0 `String.format(` without `Locale`**, **0 raw `Color(0x...)`** in new/modified UI files, **100% EN/UK `strings.xml` key parity**.
- Update `ROADMAP.md` and `CHANGELOG.md` for `v2.0.0`.