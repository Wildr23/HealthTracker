# Health Tracker (`v2.2.0`)

All-in-one Android fitness & health intelligence app (`com.gymtracker.app`), **offline-first** by design with optional **Gemini AI** coaching/analysis and **Supabase** incremental cloud sync. Built for daily strength training, OnePlus Watch 3 (`OHealth` via Health Connect), Xiaomi Smart Scale (`XMTZC05HM` BLE), supplement/medication tracking, and personal Blood Labs & EMR.

---

## 5-Tab Architecture

| Tab | Focus & Key Capabilities |
|---|---|
| **1. Today** | 4-block daily command center combining unified **Readiness** + `GymReadinessDecision` ("Should I lift heavy today?"), overnight **Sleep** summary, **Planned Workout** + Pre-Workout AI Briefing (with `PreWorkoutFuelingEngine`), combined **Fuel & Stack** quick card (direct `+ Add Food`, Stack adherence, Bedtime Caffeine guard), and Watch daily activity. |
| **2. Gym** | Custom Routine Builder & Jefit CSV import, active workout tracker (supersets, bodyweight load, PR/1RM `1–30` reps, post-workout set editing), anatomical muscle recovery, and Jefit-style visual **Training Goals** (`ExerciseGoalConfig`) synced with 4-phase **Training Periodization** (`Ramp-Up` → `Accumulation` → `Intensification` → `Deload`). |
| **3. Food & Stack** | **Food** segment (`04:00` logical waking day via reactive `DayClockFlow`, macro/fiber/caffeine logging, AI meal & food-label OCR with Samsung HEIC/SAF decoding, seeded bilingual 25-staple catalog, `DailyEnergyBalance` + `AdaptiveEnergyEngine` TDEE harmonization) alongside **Stack** (supplements & medications schedule, workout-day-only & multi-dose adherence, unified **Caffeine Guard**, bottle OCR, web-grounded research, and 30+ safety checks). |
| **4. Health** | Streamlined 3-tab hub: **Vitals & Body** (Watch telemetry via Health Connect, offline-first HMM **Sleep Architecture** + nocturnal HR nadir + 3-day sleep debt, **Xiaomi Scale** BLE body composition + Health Connect write-back), biometric-locked **Medical & Labs** (42+ biomarkers, EMR visits/cases/allergies, offline PDF/Tesseract OCR), and **Journal & Pain** (interactive tappable Pain `BodyMap`, pain history, illness/injury events). |
| **5. Insights** | Unified holistic `HolisticHealthSnapshot` (`Training`, `Sleep & Vitals`, `Body Composition`, `Nutrition & Energy`, `Supplement Stack`, `Blood Labs & EMR`) with unified period selector, deterministic `SupplementLabGapEngine`, cross-module habit connections, structured **Gemini v2** Weekly/Monthly reports (with AI/Offline provenance & history), and direct PDF/Markdown export. |

---

## Tech Stack & Engineering Guardrails

- **Core Stack:** Kotlin `2.1.0`, Jetpack Compose (Material 3, Compose BOM `2025.05.00`), Dagger Hilt `2.55`, Room `2.7.0`, DataStore, WorkManager, Android Health Connect `1.1.0`, Jetpack Glance `1.1.1` home screen widgets, and Supabase Postgres + RLS incremental cloud sync (`minSdk = 34`, `targetSdk = 35`, `compileSdk = 36`).
- **Lossless Room Migrations (`version = 8`):** Explicit, tested additive migrations (`MIGRATION_1_2` through `MIGRATION_7_8`) with exported schemas in `app/schemas/` — `fallbackToDestructiveMigration` is strictly forbidden.
- **Strict Zero-HRV Policy:** Zero references, permissions, strings, or tests using `HeartRateVariabilityRmssdRecord` / `READ_HEART_RATE_VARIABILITY`. Readiness and sleep analytics rely exclusively on direct, reliable watch signals (overnight HR nadir timing, 3-day sleep debt, 14-day RHR & RR baselines, SpO₂).
- **Zero-PII AI Payloads:** User names, clinics, doctors, addresses, and local attachment paths are never sent to Gemini.
- **Hard Clinical Boundary for `AiCoachMood`:** Coaching tone moods apply exclusively to gym motivation and workout recaps; readiness advice, supplement/lab interpretations, EMR analysis, and numeric targets remain 100% objective and clinical.
- **Localization & Verification:** 100% English (`values/`) and Ukrainian (`values-uk/`) string parity with explicit `Locale` formatting, backed by **215 unit tests**.

---

## Project Structure

```text
.
├── app/
│   ├── schemas/                  # Exported Room database schemas (v1–v8)
│   └── src/
│       ├── main/java/com/gymtracker/app/
│       │   ├── data/             # Room DB/DAOs, repositories, Health Connect, BLE scale, Supabase sync, Gemini AI client/router
│       │   ├── domain/           # Readiness, Sleep HMM, Periodization, Safety, DailyEnergyBalance, AdaptiveEnergy, CanonicalBodyWeightResolver, UnifiedHealthStatusProvider, HolisticHealthSnapshot
│       │   ├── ui/               # 5-tab Jetpack Compose screens, ViewModels, charts, theme, navigation
│       │   ├── widget/           # Jetpack Glance home screen widgets (Stack, Readiness/Watch, Weight)
│       │   └── work/             # WorkManager jobs (incremental sync, backfill, scale watchdog)
│       └── test/                 # 215 JVM & Robolectric unit/migration tests
├── supabase/
│   └── schema.sql                # Postgres tables & RLS policies for cloud sync
├── docs/                         # Documentation index & archived specs/audits
├── CHANGELOG.md                  # Release history
└── local.properties.example      # Template for local SDK & optional Supabase/signing keys
```

---

## Local Setup & Build

### 1. Configure `local.properties`
Copy `local.properties.example` to `local.properties` (gitignored — **never commit real keys**):

```properties
sdk.dir=B\:\\android-sdk

# Optional: Supabase cloud sync
supabase.url=https://your-project-ref.supabase.co
supabase.publishableKey=sb_publishable_your_key_here

# Optional: Local release signing
# release.storeFile=path/to/release.jks
# release.storePassword=...
# release.keyAlias=...
# release.keyPassword=...
```

> **Note:** Gemini API keys (BYOK) are entered inside **Settings** on-device and stored encrypted via `AndroidKeyStore` AES-256-GCM.

### 2. Run Unit Tests & Debug Build

```bash
./gradlew testDebugUnitTest assembleDebug
```

On Windows PowerShell (set `GRADLE_USER_HOME` to an ASCII path if your Windows username contains non-ASCII characters):

```powershell
$env:GRADLE_USER_HOME = "B:\gradle-home"
.\gradlew.bat testDebugUnitTest assembleDebug
```

Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`.

### 3. Sideload & First-Time Phone Setup

1. Install via ADB: `adb install -r app/build/outputs/apk/debug/app-debug.apk`
2. *(Optional)* **Settings → Import from Jefit CSV** to migrate historical workouts.
3. *(Optional)* **Settings → Cloud Database (Supabase)** to sign in and enable incremental sync.
4. **Settings → Connected Devices (Health Connect):** Grant read permissions (including History >30 days & Background Read) and select **OHealth** as the watch source. Revoke JEFIT's Health Connect access if migrating from Jefit to prevent duplicate sessions.

---

## Documentation

- [Documentation Index (`docs/README.md`)](docs/README.md) — links to archived master specifications, phase plans, and audits in `docs/archive/`.
- [Changelog (`CHANGELOG.md`)](CHANGELOG.md) — detailed version history.
