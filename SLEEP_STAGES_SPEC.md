# Specification: `v1.9.0` Verification + Local Sleep Stage Estimation, Hypnogram & Nocturnal SpO₂/RR Analytics (`v1.10.0`)

> **Target Repository:** `com.gymtracker.app` (Health Tracker — current baseline `v1.9.0`, Room `version = 3`, Kotlin `2.1.0`, Hilt `2.55`, Compose BOM `2025.05.00`, `minSdk = 34`, `targetSdk = 35`, `compileSdk = 36`, Health Connect `1.1.0`).
> **Execution Order for Agent:**
> 1. **Execute Phase 0 first (`v1.9.0` Audit):** Inspect every checklist item against the actual codebase, output a concise status report (`PASS / PARTIAL / MISSING` with file paths), and fix any critical `v1.9.0` gaps (especially `v3` column sync/backup, `RR ×10` guard, and `MIGRATION_2_3` tests) **before** creating `MIGRATION_3_4`.
> 2. **Then execute Phases 1–6:** Implement the local sleep staging module (`v1.10.0`) while strictly adhering to all project guardrails below.

---

## Non-Negotiable Project Guardrails

- **Strict Zero-HRV Policy:** Do **NOT** reference, request, or mention `HeartRateVariabilityRmssdRecord` or `READ_HEART_RATE_VARIABILITY` anywhere in code, manifests, UI, or tests.
- **Additive Room Migrations Only:** `fallbackToDestructiveMigration` is forbidden. All `v1.10.0` schema changes must ship via a tested `MIGRATION_3_4` (`ALTER TABLE daily_vitals ADD COLUMN ... NULL`). Never use `OnConflictStrategy.REPLACE` on parent entities.
- **No 6th Bottom Navigation Tab:** Preserve the existing 5-tab `MainScreen` layout (`Today`, `Gym`, `Stack`, `Health`, `Insights`). Expose the detailed sleep screen via `Routes.SLEEP_DETAIL`, entered from `Health → Vitals` and `TodayScreen`.
- **Read-Only Default Toward Health Connect Sleep:** Do **not** automatically write `SleepSessionRecord` back to Health Connect (prevents duplicating `OHealth` sessions). Export must remain behind an explicit manual user button with a warning dialog and opt-in permission request.
- **Theme, Charts & Accessibility Parity:** Use `LocalAppSemanticColors.current` and `MaterialTheme.colorScheme` exclusively (`0` hardcoded `Color(0x...)` or dark-only literals). Hoist `Path()` and `DateTimeFormatter` out of Canvas `onDraw`, wrap `pointerInput` state/callbacks in `rememberUpdatedState`, enforce `>= 48.dp` touch targets, and provide localized `contentDescription` on interactive controls.
- **100% EN/UK Localization & `Locale` Parity:** Add every new string key to both `app/src/main/res/values/strings.xml` and `app/src/main/res/values-uk/strings.xml` with identical key sets. Pass an explicit `Locale` (`Locale.US` for serialization/keys, resolved app locale for display) to every `String.format(...)`.
- **Zero-PII AI & No External Cache Files:** Persist compressed sleep stage JSON inside Room (`daily_vitals`), never in `filesDir`. Never include PII (names, clinics, addresses) in `AiPayloadBuilder`.

---

## Phase 0: `v1.9.0` Implementation Audit & Verification (Pre-Flight Check)

Before modifying the database schema, inspect the codebase against every `v1.9.0` deliverable below. Produce a status table (`PASS / PARTIAL / MISSING`) and remediate critical gaps prior to Phase 1.

### 0.1 Database `MIGRATION_2_3`, Cloud Sync & Backup
- [ ] `GymTrackerDatabase` is on `version = 3`, both `MIGRATION_1_2` and `MIGRATION_2_3` are registered in `DatabaseModule`, and `fallbackToDestructiveMigration` is absent.
- [ ] All `v1.9.0` columns (`exercises.techniqueJsonUk/En`, `workouts.aiPlanJson/aiRecapJson`, `daily_vitals.respiratoryRateAvg/spo2MinNight`) are wired into:
  - `CloudSyncManager.kt` (incremental upload + restore),
  - `BackupRepository.kt` (ZIP export + backward-compatible restore),
  - `supabase/schema.sql`.
- [ ] A passing unit/Robolectric migration test exists for `MIGRATION_2_3` verifying 100% lossless retention from `v2` → `v3`.

### 0.2 Multi-Model Gemini Router & `AiCoachMood`
- [ ] `GeminiApiClient.kt` supports `GET /v1beta/models` auto-discovery, `responseMimeType = "application/json"`, `tools = [{"google_search": {}}]`, `groundingMetadata` parsing, typed HTTP `429`/`503`/`404` handling, and `safetySettings` for `BRATISHKA_HARDCORE`.
- [ ] `AiModelRouter.kt` implements all 4 roles (`FAST_TEXT` with 16K TPM guard, `VISION_OCR`, `WEB_SEARCH`, `DEEP_ANALYSIS`), fallback chains, and the daily per-model RPD counter in `SettingsScreen`.
- [ ] **Hard `AiCoachMood` Boundary:** Verify that `RANDOM` (rolled once per workout + profanity toggle) and all 6 moods apply **strictly** to gym coaching (in-workout banners + post-workout recap), while EMR, OCR, and Doctor Analysis remain 100% clinical and numeric targets/safety bans are never altered by tone.

### 0.3 Periodization, Health Safety Contour & Workout UX
- [ ] `TrainingPeriodizationEngine.kt`: 4-phase mesocycles (`RAMP_UP` → `ACCUMULATION` → `INTENSIFICATION` → `DELOAD` + auto-deload), priority lift CNS budget, double progression, and full `BODYWEIGHT` support (`EffectiveLoadCalculator`).
- [ ] `AiCoachRepository.kt`: confirm the legacy `WEIGHTED` / `1..15` rep filter has been removed or updated to support `BODYWEIGHT` and `1..30` reps.
- [ ] Mesocycle & priority-goal widget/dialog is accessible on both `TodayScreen` and `InsightsScreen`.
- [ ] `WorkoutHealthSafetyEngine.kt`: aggregates 90-day injuries, recurrent pain, notes from the last 1–3 sessions of the exercise (`WorkoutExerciseEntity.note`), 7-day Return-to-Train Bridge, active EMR meds (`NSAIDs`, `fluoroquinolones`, `beta-blockers`), chronic EMR cases, blood labs (`ferritin`, `CRP`), readiness, and **respiratory rate**.
- [ ] `ActiveWorkoutScreen` / `WorkoutSummaryScreen` / `ExerciseDetailScreen`:
  - Native target banners with 1-tap `Apply` / `Swap`, cached in `workouts.aiPlanJson`, plus a compact pre-start card on `TodayScreen`;
  - Cached **AI Workout Recap** card in `WorkoutSummaryScreen` (`workouts.aiRecapJson`) with manual Refresh after watch HR/SpO₂ sync;
  - Cached **AI Exercise Technique Guide** (`exercises.techniqueJsonUk/En`) in `ExerciseDetailScreen` (Guide tab) + 1-tap `ℹ️` bottom sheet during active workouts.

### 0.4 AI in Stack, Medical Card (EMR) & Periodic Reports
- [ ] `StackScreen`: **Scan Bottle (AI)** (`VISION_OCR` JSON pre-fill) and **Web Search** (`WEB_SEARCH` with clickable grounding sources).
- [ ] `EmrTabSection` / `HealthViewModel`: manual **Enhance with Flagship** (`DEEP_ANALYSIS`) button on OCR review draft + **AI Doctor Analysis**.
- [ ] `InsightsScreen`: periodic reports route through `DEEP_ANALYSIS` and include active mesocycle, priority goal, and injury context.

### 0.5 `OHealth` Telemetry Audit (`v1.9.0` Stage 7)
- [ ] `RespiratoryRateRecord`: verify whether the `OHealth ×10` bug guard (`rate > 50.0 -> rate / 10.0`) is present, whether the **Resp. Rate** tab in `Health → Vitals` plots a 14-day baseline, and whether RR feeds into `ReadinessEngine`, `WorkoutHealthSafetyEngine`, and `AiPayloadBuilder`.
- [ ] Calories & dual-source isolation: verify both the `TotalCaloriesBurnedRecord` fallback **and** proper separation of watch (`OHealth`) vs phone (`com.android.healthconnect.phone`) steps/distance.
- [ ] `spo2MinNight`: verify overnight nadir is computed strictly within the sleep window rather than picking up daytime motion artifacts.
- [ ] `WatchActivityScreen`: check whether pace (`SpeedRecord`), cadence (`StepsCadenceRecord`), and elevation/floors (`ElevationGainedRecord`, `FloorsClimbedRecord`) are implemented; if missing, log them in the Phase 0 report (implement or defer cleanly without blocking the sleep module).
- [ ] Sleep regularity and fragmentation — covered in Phases 1–5 below.

### 0.6 `v1.9.0` Tests & Documentation
- [ ] Confirm passing tests exist for: `TrainingPeriodizationEngineTest`, `WorkoutHealthSafetyEngineTest`, `AiModelRouterTest`, updated `ReadinessEngineTest`, and `MIGRATION_2_3`.
- [ ] Verify the baseline passes `.\gradlew.bat testDebugUnitTest assembleDebug --stacktrace` before starting `v1.10.0` edits.
- [ ] Update `ROADMAP.md` to reflect `v1.9.0` completion status.

---

## Context for the Sleep Module (`v1.10.0`)

OnePlus Watch 3 (`OHealth`, `com.heytap.health.international`) writes to Health Connect:
- `SleepSessionRecord` — **session boundaries only** (`startTime`..`endTime`), `stages = emptyList()`;
- `HeartRateRecord` — dense samples (~2-minute intervals overnight);
- `RespiratoryRateRecord` — ~53 samples/day (~1,590 / 30 days), subject to an occasional `OHealth ×10` scaling bug;
- `OxygenSaturationRecord` — ~445 samples/day.

**Goal:** Build a 100% local, offline-first Sleep Architecture module that estimates sleep stages (`AWAKE`, `LIGHT`, `DEEP`, `REM`) from **heart rate**, refined by **respiratory rate variance** (when dense enough) and **SpO₂ measurement gaps** (wrist-movement proxy) — **never** feeding raw SpO₂ percentages into the stage classifier — plus a separate **Nocturnal SpO₂ / ODI-3** overlay, interactive hypnogram, **Raw Data Inspector**, and integration into `ReadinessEngine`, `MuscleRecoveryEngine`, `WorkoutHealthSafetyEngine`, and `AiPayloadBuilder`.

---

## Phase 1: Database (`MIGRATION_3_4`), DAO, Supabase Sync & Backup

### 1.1 Additive Room Schema (`Entities.kt`, `GymTrackerDatabase.kt`, `DatabaseModule.kt`)
Bump `GymTrackerDatabase` from `version = 3` to `version = 4` via `MIGRATION_3_4`.
Add the following nullable columns to `DailyVitalsEntity` (`daily_vitals`):
- `sleepStartEpochMs: Long? = null`
- `sleepEndEpochMs: Long? = null`
- `sleepAwakeMinutes: Int? = null`
- `sleepLightMinutes: Int? = null`
- `sleepDeepMinutes: Int? = null`
- `sleepRemMinutes: Int? = null`
- `sleepEfficiencyPct: Double? = null`
- `sleepStagesSource: String? = null` *(`NATIVE_HC`, `ESTIMATED_HR_RR`, `ESTIMATED_HR_ONLY`, `NONE`)*
- `sleepStagesJson: String? = null` *(compact JSON of merged segments + diagnostic metadata, e.g. `[{"s":"DEEP","a":0,"b":24},...]` using minute offsets from `sleepStartEpochMs`; `< 1.5 KB`/night)*
- `sleepFragmentCount: Int? = null`
- `spo2Odi3: Double? = null` *(`>= 3%` desaturation events per sleep hour)*
- `spo2Odi4: Double? = null` *(`>= 4%` desaturation events per sleep hour)*
- `spo2DesatRemCount: Int? = null` *(desaturation events occurring during `REM`)*
- `spo2MedianNight: Double? = null`

### 1.2 Safe DAO, Supabase & ZIP Backup Alignment
- **`Daos.kt` (`DailyVitalsDao`):** Ensure upserts by `date` merge fields cleanly without wiping `steps`, `activeKcal`, `restingHr`, or `remoteId`, and without `OnConflictStrategy.REPLACE` side effects.
- **`supabase/schema.sql`, `CloudSyncManager.kt`, `SyncStateDao`, `BackupRepository.kt`:** Add matching nullable snake_case columns on `daily_vitals` and guarantee backward-compatible null defaults when restoring older backups.

---

## Phase 2: Health Connect Ingestion & Sanitization (`SleepBiometricsSanitizer`)

### 2.1 Permissions & Overnight Telemetry Reader (`HealthConnectDataSource.kt`, `VitalsRepository.kt`, `AndroidManifest.xml`)
- Preserve 29-day window clamping when `PERMISSION_READ_HEALTH_DATA_HISTORY` is not granted.
- Add `readOvernightSleepTelemetry(targetWakeDate: LocalDate): OvernightSleepRawData?`:
  1. Query `SleepSessionRecord` overlapping `[targetWakeDate.minusDays(1) 18:00, targetWakeDate 14:00]` (`ZoneId.systemDefault()`).
  2. **Source Priority & Multi-Segment Handling:** Prefer `OHealth` (`com.heytap.health.international`), unless another data origin provides valid non-empty native `stages` (e.g., a future Smart Ring). If a night is split across multiple sessions separated by `<= 90 minutes`, merge them into a single nocturnal envelope `[firstStart, lastEnd]`, pin inter-session gaps to `AWAKE`, and increment `sleepFragmentCount`.
  3. If the selected session already contains non-empty native `stages`, preserve them (`isNativeStages = true`) while allowing on-demand local estimation for side-by-side comparison in the UI.
  4. Query supporting biometric series across `[sleepStart - 15 min, sleepEnd + 15 min]` (edge buffer for centered rolling windows):
     - `HeartRateRecord` → flatten `record.samples` into sorted deduplicated `(Instant, Double bpm)`;
     - `RespiratoryRateRecord` → sorted `(Instant, Double rpm)`;
     - `OxygenSaturationRecord` → sorted `(Instant, Double pct)`.
- **Optional Write-Back:** Request `HealthPermission.getWritePermission(SleepSessionRecord::class)` **only** when the user explicitly taps the manual Export button on the sleep detail screen.
- Graceful degradation: when RR or SpO₂ permissions/records are absent, sleep staging runs cleanly on `SleepSessionRecord` + `HeartRateRecord`.

### 2.2 Biometric Sanitizer & Epoch Grid (`domain/sleep/SleepBiometricsSanitizer.kt`)
Pure Kotlin (zero Android SDK dependencies):
- **Heart Rate:** Filter artifacts outside `[30.0, 220.0]` bpm.
- **Respiratory Rate (`OHealth ×10` Bug Guard):**
  - If `rate > 50.0`, normalize `rate /= 10.0` and set `wasRrScaledDown = true`.
  - Filter values outside `[6.0, 40.0]` breaths/min.
  - Set `isRrTimeSeriesUsable = (inSleepCount >= 6 && rrMedianIntervalMin <= 15.0)`. If false (e.g., single nightly average), keep RR for summary stats only—do not feed into stage scoring.
- **SpO₂:**
  - Filter values outside `[70.0, 100.0]`.
  - Set `isSpo2GapProxyUsable = (inSleepCount >= 8 && spo2MedianIntervalMin <= 15.0)`.
- **Uniform 2-Minute Epoch Grid (`[sleepStart, sleepEnd]`):**
  - `hrBpm`: median/mean within each 2-min bucket; linearly interpolate short gaps `<= 6 min`; mark longer gaps `hrMissing = true`.
  - `rrRpm`: nearest/interpolated point within `<= 15 min` when `isRrTimeSeriesUsable == true`.
  - `hasSpo2Gap`: `true` when `isSpo2GapProxyUsable == true` and nearest SpO₂ sample is farther than `1.8 * spo2MedianIntervalMin` (wrist movement proxy; raw % is NOT used here).

---

## Phase 3: Pure-Kotlin Domain Engines (`com.gymtracker.app.domain.sleep`)

Pure Kotlin without Android SDK dependencies.

### 3.1 `SleepStageEstimator.kt` + `SleepEstimatorConfig.kt`
Expose all weights, thresholds, and HMM transition probabilities inside an immutable `SleepEstimatorConfig` data class.
1. **Robust Nightly Baselines (median + IQR):**
   - `hrMed`, `hrIqr = max(iqr(hr), 3.0)` → `hrZ = (hrBpm - hrMed) / hrIqr`, centered rolling `hrRollingStd` (**10–14 min** / 5–7 epochs), `hrDelta`, `tNorm` in `[0.0, 1.0]`.
   - When `isRrTimeSeriesUsable == true`: `rrMed`, `rrIqr = max(iqr(rr), 0.8)` → `rrZ`, centered rolling `rrRollingStd` (10–14 min).
2. **4-State Emission Scoring (`AWAKE`, `LIGHT`, `DEEP`, `REM`):**
   - **`AWAKE`:** `hrZ > +1.0` or sharp `hrDelta >= +8.0 bpm` with elevated variance; boosted by `hasSpo2Gap == true` or elevated irregular RR. Explicit inter-session gaps are pinned to `AWAKE`.
   - **`DEEP`:** `hrZ < -0.35` and low `hrRollingStd`; moderate circadian prior in first half of night (`tNorm < 0.55`); **strong RR boost** when `rrZ <= 0.0` and `rrRollingStd` is low.
   - **`REM`:** moderate `hrZ` (`-0.2..+0.8`) with elevated `hrRollingStd` (without sustained awake HR plateau); moderate prior after first hour (`tNorm > 0.35`); **strong RR boost** when `rrRollingStd` is high without meeting `AWAKE` criteria.
   - **`LIGHT`:** default baseline state for moderate HR/RR values and transitions.
   - Missing HR epochs (`hrMissing == true`): neutral flat emission probabilities (zero `NaN`).
3. **Viterbi (HMM) Smoothing & Artifact Pruning:**
   - Decode the optimal state sequence in log-space with high self-transition probabilities and penalties for abrupt non-physiological jumps (`AWAKE -> DEEP`, `DEEP -> REM` without `LIGHT`).
   - Merge contiguous identical epochs into `List<SleepStageSegment>`.
   - Absorb isolated single-epoch (2-min) `DEEP`/`REM` glitches into adjacent stages; retain short `AWAKE` spikes only when backed by a clear HR surge or explicit session gap.

### 3.2 `SleepQualityAnalyzer.kt` (Separate SpO₂, Breathing & Regularity Layer)
Raw SpO₂ percentages are analyzed **only here**, layered on top of the finalized hypnogram:
- **SpO₂ & Desaturations:** `spo2Median`, `spo2Min` (strictly within the sleep window), `spo2Avg`, share `< 95%` and `< 90%`; detect **ODI-3** (`>= 3.0%` drop below nightly median or 30-min rolling baseline) and **ODI-4** (`>= 4.0%` drop), clustering adjacent drop points within `<= 3 min` into single events; map each event to its dominant stage (`REM` vs `NREM`/`AWAKE`) and compute `desatRemCount`.
- **Respiratory Metrics:** `rrAvg`, `rrMin`, `rrMax`, `rrNightlyStd` (post `×10` fix).
- **Architecture & Regularity:** `timeInBedMin`, `actualSleepMin` (excluding `AWAKE`), `sleepEfficiencyPct`, minutes & `%` per stage, `minNightHr`, `avgNightHr`, and bedtime/wake-time deviation (min) vs the 14-day median in `daily_vitals`.

---

## Phase 4: Cross-Module Integration (`v1.9.0` Ecosystem)

1. **`ReadinessEngine.kt`:** Preserve honest `Unavailable` / nullable score when inputs are missing or `> 48h` stale; when sleep architecture is available, adjust the sleep component using **Sleep Efficiency** (`< 82%` mild penalty) and **Restorative Share (`Deep + REM %`)** (`< 30%` penalty, `>= 40%` small bonus), and surface severe desaturation alerts (`odi3 >= 5.0` or `spo2MinNight < 90%`).
2. **`MuscleRecoveryEngine.kt` & `WorkoutHealthSafetyEngine.kt`:** Factor poor restorative sleep or elevated `ODI-3` into recovery modifiers and mild CNS caution banners before heavy compound lifts.
3. **`AiPayloadBuilder.kt` (Zero-PII):** Append compact sleep architecture fields (`deepPct`, `remPct`, `efficiencyPct`, `odi3`, `sleepStagesSource`, `fragmentCount`) to AI coach payloads (`FAST_TEXT` and `DEEP_ANALYSIS`).
4. **`TodayScreen.kt` & `ReadinessWatchWidget.kt`:** Keep `TodayScreen` decluttered—add a single compact clickable sleep pill (e.g., `7h 24m • 89% • Deep 19%`) routing directly to `Routes.SLEEP_DETAIL`.

---

## Phase 5: UI, Interactive Hypnogram & Raw Data Inspector

### 5.1 Navigation (`Routes.kt`, `MainScreen.kt`, `HealthScreen.kt`)
- Add `Routes.SLEEP_DETAIL` (`"sleep_detail?date={date}"`).
- Add a **Sleep Architecture Preview Card** inside `Health → Vitals` (under the Sleep tab/card) showing last night's segmented stage bar, efficiency %, and a `Details →` button opening `Routes.SLEEP_DETAIL`.

### 5.2 `SleepDetailScreen.kt`, `SleepDetailViewModel.kt` (`ui/health/sleep/`) & `SleepCharts.kt`
Keep files modular (`< 450` LOC/file), rotation-safe (`rememberSaveable` / `StateFlow`), with explicit `Loading / Empty / Error / Content` states:
1. **TopAppBar + Date Switcher:** Previous/Next night arrows (`>= 48.dp`), localized date, manual Health Connect refresh action.
2. **Night Summary Card (`ObsidianCard`):** Bedtime–Wake time, Actual Sleep vs Time in Bed, Efficiency %, fragmentation count, horizontal proportional stage bar + legend (`Deep`, `Light`, `REM`, `Awake` in min & %), source badge (`Native HC` / `Estimated HR + Resp. Rate` / `Estimated HR only`), and a comparison toggle when native stages exist.
3. **Interactive Hypnogram (`SleepHypnogramChart`):**
   - 4-level stepped Canvas graph (`Awake` top → `REM` → `Light` → `Deep` bottom) using `LocalAppSemanticColors.current` (high contrast in both OLED Dark and Light themes).
   - Overlay toggle chips (`FlowRow`): **Heart Rate**, **Resp. Rate**, **SpO₂ Drops (≥3%)**.
   - Tap/scrub vertical crosshair (`rememberUpdatedState` inside `pointerInput`) showing a themed tooltip: timestamp, stage, HR, RR, and SpO₂.
   - Hoist all `Path()` instances and `DateTimeFormatter` out of `onDraw`.
4. **Breathing & Blood Oxygen Card:** SpO₂ median, overnight minimum (nadir), `% < 95%`, `ODI-3`, `REM desaturations` count (with a brief non-diagnostic informational note when `ODI-3 >= 5` or nadir `< 90%`), plus RR avg/min/max vs 14-day baseline.
5. **Collapsible «Raw Data Inspector» Card (collapsed by default):**
   - Sample counts and median intervals (min) for `HR`, `RR`, and `SpO₂`.
   - Modifier status chips: `RR Series: Active / Skipped`, `RR ×10 Fix: Triggered / No`, `SpO₂ Gap Proxy: Active / Skipped`.
   - Original `SleepSessionRecord` `packageName`.
   - Manual button **«Write Stages to Health Connect»** (requests `WRITE_SLEEP` only on tap → confirmation dialog warning to disable OHealth sleep writes if avoiding duplicates → idempotent write using `clientRecordId = "ht_est_sleep_${sleepStartEpochSec}"`).

---

## Phase 6: Unit Tests, Migration Test & Final Verification Gate

### 6.1 Required Tests (`app/src/test/...`)
1. `SleepBiometricsSanitizerTest`: `175.0 -> 17.5` (`wasRrScaledDown == true`) vs `16.4 -> 16.4`, `isRrTimeSeriesUsable` (1 point vs dense series), `hasSpo2Gap` detection, and outlier filtering.
2. `SleepStageEstimatorTest`: synthetic 8-hour night with clear `DEEP`, `REM`, and `AWAKE` regimes; absence of 2-min flickering after Viterbi; zero crashes / zero `NaN` with empty `RR`/`SpO₂` and 20-min `HR` gaps; deterministic output.
3. `SleepQualityAnalyzerTest`: `ODI-3`/`ODI-4` calculation, 3-min event clustering, `REM`/`NREM` stage mapping, efficiency %, and empty-SpO₂ fallback.
4. `GymTrackerMigration3To4Test`: verifies 100% lossless retention of `v3` data (including `v1.9.0` columns) across `MIGRATION_3_4`.
5. Updated `ReadinessEngineTest` and `AiPayloadBuilderTest` (sleep stage & ODI-3 impact without breaking `Unavailable` empty-data behavior; zero PII verified).

### 6.2 Final Verification Gate (Windows PowerShell)
```powershell
.\gradlew.bat testDebugUnitTest assembleDebug --stacktrace