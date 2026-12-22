package com.gymtracker.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gymtracker.app.BuildConfig
import com.gymtracker.app.data.db.OneRmFormula
import com.gymtracker.app.domain.ActiveStackReminderSession
import com.gymtracker.app.domain.StackReminderPolicy
import com.gymtracker.app.domain.StackReminderSoundPreset
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "gym_tracker_prefs")

enum class AppLanguage(val tag: String?) {
    SYSTEM(null),
    EN("en"),
    UK("uk")
}

enum class AppThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

enum class AiCoachMood {
    RANDOM,
    SUPPORTIVE,
    BRO_FRIEND,
    BRATISHKA_HARDCORE,
    METICULOUS,
    DRILL_SERGEANT
}

enum class TrainingCycleFocus {
    STRENGTH_PEAK,
    HYPERTROPHY,
    RECOMP_CUT,
    GENERAL_FITNESS
}

enum class NutritionGoalMode {
    CUT,
    RECOMP,
    MAINTAIN,
    BULK
}

enum class ScaleSourceMode {
    XIAOMI_BLE,
    HEALTH_CONNECT
}

@Serializable
data class TrainingCycleConfig(
    val enabled: Boolean = false,
    val focus: TrainingCycleFocus = TrainingCycleFocus.STRENGTH_PEAK,
    val priorityExerciseId: Long? = null,
    val cycleStartDateIso: String? = null,
    val cycleWeeks: Int = 6
)

@Serializable
data class ExerciseGoalConfig(
    val exerciseSlug: String,
    val targetWeightKg: Double,
    val baselineWeightKg: Double? = null,
    val targetDateEpochDay: Long? = null,
    val isPriorityLift: Boolean = false
)

data class UserPreferences(
    val language: AppLanguage = AppLanguage.SYSTEM,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val watchSourcePackage: String? = null,
    val hrMax: Int = 185,
    val estSecPerRep: Int = 3,
    val defaultRestSec: Int = 90,
    val preferredFormula: OneRmFormula = OneRmFormula.EPLEY,
    val keepScreenAwake: Boolean = true,
    val showExternalCardioInHistory: Boolean = false,
    val defaultBodyWeightKg: Double = 105.0,
    val heightCm: Int = 182,
    val birthYear: Int = 1993,
    val isMale: Boolean = true,
    val scaleSourceMode: ScaleSourceMode = ScaleSourceMode.XIAOMI_BLE,
    val hasCompletedOnboarding: Boolean = false,
    val scaleMacAddress: String? = null,
    val scaleName: String? = null,
    val scaleBackgroundEnabled: Boolean = true,
    val scaleMinWeightKg: Double? = null,
    val scaleMaxWeightKg: Double? = null,
    val scaleLastAutoEpochSec: Long = 0L,
    val scaleLastAutoHadImpedance: Boolean = false,
    val scaleLastWakeEpochSec: Long = 0L,
    val scaleIgnoredFamilyCount: Int = 0,
    val dailyStepGoal: Int = 10000,
    val bedtimeMinutesOfDay: Int = 0, // 0 = 24:00 (00:00)
    val caffeineHalfLifeHours: Double = 5.0,
    val caffeineSleepThresholdMg: Int = 50,
    val stackRemindersEnabled: Boolean = true,
    val stackReminderNagEnabled: Boolean = StackReminderPolicy.DEFAULT_NAG_ENABLED,
    val stackReminderNagIntervalMin: Int = StackReminderPolicy.DEFAULT_NAG_INTERVAL_MIN,
    val stackReminderNagMaxMin: Int = StackReminderPolicy.DEFAULT_NAG_MAX_MIN,
    val stackReminderSnoozeMin: Int = StackReminderPolicy.DEFAULT_SNOOZE_MIN,
    val stackReminderSoundPreset: StackReminderSoundPreset = StackReminderPolicy.DEFAULT_SOUND_PRESET,
    val stackReminderUseAlarmVolume: Boolean = StackReminderPolicy.DEFAULT_USE_ALARM_VOLUME,
    val stackReminderInsistentRing: Boolean = StackReminderPolicy.DEFAULT_INSISTENT_RING,
    val activeStackReminders: Map<Int, ActiveStackReminderSession> = emptyMap(),
    val supabaseUrl: String = BuildConfig.SUPABASE_URL,
    val supabasePublishableKey: String = BuildConfig.SUPABASE_PUBLISHABLE_KEY,
    val supabaseUserEmail: String? = null,
    val supabaseUserId: String? = null,
    val supabaseAccessToken: String? = null,
    val supabaseRefreshToken: String? = null,
    val supabaseAccessExpiresAtSec: Long = 0L,
    val supabaseLastSyncEpochSec: Long = 0L,
    val supabaseAutoSyncEnabled: Boolean = true,
    val exerciseGoalsKg: Map<Long, Double> = emptyMap(),
    val exerciseGoalConfigs: Map<String, ExerciseGoalConfig> = emptyMap(),
    val injuredMuscles: Map<String, String> = emptyMap(),
    val stackLogScheduleMap: Map<Long, Long> = emptyMap(),
    val emrBiometricLockEnabled: Boolean = false,
    val geminiApiKey: String? = null,
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val aiCoachMood: AiCoachMood = AiCoachMood.RANDOM,
    val aiAllowProfanityInRandom: Boolean = true,
    val aiDiscoveredModelsJson: String? = null,
    val aiUsageDateIso: String? = null,
    val aiUsageCounts: Map<String, Int> = emptyMap(),
    val trainingCycleConfig: TrainingCycleConfig = TrainingCycleConfig(),
    val bwMetricsBackfillDone: Boolean = false,
    val nutritionGoalMode: NutritionGoalMode = NutritionGoalMode.MAINTAIN,
    val targetKcal: Int = 2400,
    val targetProteinG: Int = 180,
    val targetFatG: Int = 75,
    val targetCarbsG: Int = 250,
    val targetFiberG: Int = 30,
    val targetWeightKg: Double? = null,
    val targetWeeklyWeightDeltaKg: Double = 0.0,
    val nutritionCatalogSeededV1: Boolean = false,
    val savedFoodsNormalizedV1: Boolean = false
) {
    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite"

        private val DEPRECATED_GEMINI_REGEX = Regex("^gemini-(1\\.|2\\.(0|5)|4-argon)", RegexOption.IGNORE_CASE)

        fun isDeprecatedGeminiModel(model: String?): Boolean {
            val trimmed = model?.trim().orEmpty()
            return trimmed.isNotBlank() && DEPRECATED_GEMINI_REGEX.containsMatchIn(trimmed)
        }

        fun normalizeGeminiModel(model: String?): String {
            val trimmed = model?.trim().orEmpty()
            if (trimmed.isBlank() || isDeprecatedGeminiModel(trimmed)) {
                return DEFAULT_GEMINI_MODEL
            }
            return trimmed
        }
    }
}

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("app_language")
        val THEME_MODE = stringPreferencesKey("app_theme_mode")
        val WATCH_PKG = stringPreferencesKey("watch_source_package")
        val HR_MAX = intPreferencesKey("hr_max")
        val EST_SEC_PER_REP = intPreferencesKey("est_sec_per_rep")
        val DEFAULT_REST_SEC = intPreferencesKey("default_rest_sec")
        val FORMULA = stringPreferencesKey("preferred_formula")
        val KEEP_SCREEN_AWAKE = booleanPreferencesKey("keep_screen_awake")
        val SHOW_EXTERNAL_CARDIO = booleanPreferencesKey("show_external_cardio")
        val DEFAULT_BW_KG = doublePreferencesKey("default_bw_kg")
        val HEIGHT_CM = intPreferencesKey("height_cm")
        val BIRTH_YEAR = intPreferencesKey("birth_year")
        val IS_MALE = booleanPreferencesKey("is_male")
        val SCALE_SOURCE_MODE = stringPreferencesKey("scale_source_mode")
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
        val SCALE_MAC = stringPreferencesKey("scale_mac_address")
        val SCALE_NAME = stringPreferencesKey("scale_device_name")
        val SCALE_BG_ENABLED = booleanPreferencesKey("scale_background_enabled")
        val SCALE_MIN_KG = doublePreferencesKey("scale_min_weight_kg")
        val SCALE_MAX_KG = doublePreferencesKey("scale_max_weight_kg")
        val SCALE_LAST_AUTO_SEC = longPreferencesKey("scale_last_auto_epoch_sec")
        val SCALE_LAST_AUTO_IMP = booleanPreferencesKey("scale_last_auto_had_imp")
        val SCALE_LAST_WAKE_SEC = longPreferencesKey("scale_last_wake_epoch_sec")
        val SCALE_IGNORED_FAMILY = intPreferencesKey("scale_ignored_family_count")
        val DAILY_STEP_GOAL = intPreferencesKey("daily_step_goal")
        val BEDTIME_MINUTES = intPreferencesKey("bedtime_minutes_of_day")
        val CAFFEINE_HALF_LIFE_H = doublePreferencesKey("caffeine_half_life_hours")
        val CAFFEINE_SLEEP_THRESH_MG = intPreferencesKey("caffeine_sleep_threshold_mg")
        val STACK_REMINDERS_ENABLED = booleanPreferencesKey("stack_reminders_enabled")
        val STACK_REMINDER_NAG_ENABLED = booleanPreferencesKey("stack_reminder_nag_enabled")
        val STACK_REMINDER_NAG_INTERVAL_MIN = intPreferencesKey("stack_reminder_nag_interval_min")
        val STACK_REMINDER_NAG_MAX_MIN = intPreferencesKey("stack_reminder_nag_max_min")
        val STACK_REMINDER_SNOOZE_MIN = intPreferencesKey("stack_reminder_snooze_min")
        val STACK_REMINDER_SOUND_PRESET = stringPreferencesKey("stack_reminder_sound_preset")
        val STACK_REMINDER_USE_ALARM_VOLUME = booleanPreferencesKey("stack_reminder_use_alarm_volume")
        val STACK_REMINDER_INSISTENT_RING = booleanPreferencesKey("stack_reminder_insistent_ring")
        val ACTIVE_STACK_REMINDERS_JSON = stringPreferencesKey("active_stack_reminders_json")
        val SUPABASE_URL = stringPreferencesKey("supabase_url")
        val SUPABASE_KEY = stringPreferencesKey("supabase_publishable_key")
        val SUPABASE_EMAIL = stringPreferencesKey("supabase_user_email")
        val SUPABASE_USER_ID = stringPreferencesKey("supabase_user_id")
        val SUPABASE_ACCESS_TOKEN = stringPreferencesKey("supabase_access_token")
        val SUPABASE_REFRESH_TOKEN = stringPreferencesKey("supabase_refresh_token")
        val SUPABASE_EXPIRES_AT_SEC = longPreferencesKey("supabase_expires_at_sec")
        val SUPABASE_LAST_SYNC_SEC = longPreferencesKey("supabase_last_sync_sec")
        val SUPABASE_AUTO_SYNC = booleanPreferencesKey("supabase_auto_sync")
        val EXERCISE_GOALS_JSON = stringPreferencesKey("exercise_goals_json")
        val EXERCISE_GOAL_CONFIGS_JSON = stringPreferencesKey("exercise_goal_configs_json")
        val INJURED_MUSCLES_JSON = stringPreferencesKey("injured_muscles_json")
        val STACK_LOG_SCHEDULE_MAP_JSON = stringPreferencesKey("stack_log_schedule_map_json")
        val EMR_BIOMETRIC_LOCK = booleanPreferencesKey("emr_biometric_lock_enabled")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key_enc")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val AI_COACH_MOOD = stringPreferencesKey("ai_coach_mood")
        val AI_ALLOW_PROFANITY_RANDOM = booleanPreferencesKey("ai_allow_profanity_random")
        val AI_DISCOVERED_MODELS_JSON = stringPreferencesKey("ai_discovered_models_json")
        val AI_USAGE_DATE_ISO = stringPreferencesKey("ai_usage_date_iso")
        val AI_USAGE_COUNTS_JSON = stringPreferencesKey("ai_usage_counts_json")
        val TRAINING_CYCLE_JSON = stringPreferencesKey("training_cycle_config_json")
        val BW_METRICS_BACKFILL_DONE = booleanPreferencesKey("bw_metrics_backfill_done")
        val NUTRITION_GOAL_MODE = stringPreferencesKey("nutrition_goal_mode")
        val TARGET_KCAL = intPreferencesKey("nutrition_target_kcal")
        val TARGET_PROTEIN_G = intPreferencesKey("nutrition_target_protein_g")
        val TARGET_FAT_G = intPreferencesKey("nutrition_target_fat_g")
        val TARGET_CARBS_G = intPreferencesKey("nutrition_target_carbs_g")
        val TARGET_FIBER_G = intPreferencesKey("nutrition_target_fiber_g")
        val TARGET_WEIGHT_KG = doublePreferencesKey("nutrition_target_weight_kg")
        val TARGET_WEEKLY_WEIGHT_DELTA_KG = doublePreferencesKey("nutrition_target_weekly_weight_delta_kg")
        val NUTRITION_CATALOG_SEEDED_V1 = booleanPreferencesKey("nutrition_catalog_seeded_v1")
        val SAVED_FOODS_NORMALIZED_V1 = booleanPreferencesKey("saved_foods_normalized_v1")
    }

    private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

    val preferences: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        val rawLegacyGoalsMap = prefs[Keys.EXERCISE_GOALS_JSON]?.let { raw ->
            runCatching { lenientJson.decodeFromString<Map<String, Double>>(raw) }.getOrNull()
        } ?: emptyMap()
        val goalsMap = rawLegacyGoalsMap.mapNotNull { (k, v) -> k.toLongOrNull()?.let { it to v } }.toMap()

        val rawGoalConfigs = prefs[Keys.EXERCISE_GOAL_CONFIGS_JSON]?.let { raw ->
            runCatching { lenientJson.decodeFromString<Map<String, ExerciseGoalConfig>>(raw) }.getOrNull()
                ?: runCatching {
                    lenientJson.decodeFromString<List<ExerciseGoalConfig>>(raw).associateBy { it.exerciseSlug }
                }.getOrNull()
        } ?: emptyMap()

        val cycleCfg = prefs[Keys.TRAINING_CYCLE_JSON]?.let { raw ->
            runCatching {
                lenientJson.decodeFromString<TrainingCycleConfig>(raw)
            }.getOrNull()
        } ?: TrainingCycleConfig()

        val migratedGoalConfigs = com.gymtracker.app.domain.ExerciseGoalEngine.migrateRawLegacyMap(
            rawLegacyMap = rawLegacyGoalsMap,
            existingConfigs = rawGoalConfigs,
            priorityExerciseId = cycleCfg.priorityExerciseId
        )

        val injuredMap = prefs[Keys.INJURED_MUSCLES_JSON]?.let { raw ->
            runCatching { Json.decodeFromString<Map<String, String>>(raw) }.getOrNull()
        } ?: emptyMap()

        val logScheduleMap = prefs[Keys.STACK_LOG_SCHEDULE_MAP_JSON]?.let { raw ->
            runCatching { Json.decodeFromString<Map<String, Long>>(raw) }.getOrNull()
        }?.mapNotNull { (k, v) -> k.toLongOrNull()?.let { it to v } }?.toMap() ?: emptyMap()

        val activeStackReminders = prefs[Keys.ACTIVE_STACK_REMINDERS_JSON]?.let { raw ->
            runCatching { lenientJson.decodeFromString<Map<String, ActiveStackReminderSession>>(raw) }.getOrNull()
        }?.mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v } }?.toMap() ?: emptyMap()

        val todayIso = java.time.LocalDate.now().toString()
        val storedUsageDate = prefs[Keys.AI_USAGE_DATE_ISO]
        val usageCountsMap = if (storedUsageDate == todayIso) {
            prefs[Keys.AI_USAGE_COUNTS_JSON]?.let { raw ->
                runCatching { Json.decodeFromString<Map<String, Int>>(raw) }.getOrNull()
            } ?: emptyMap()
        } else {
            emptyMap()
        }

        UserPreferences(
            language = prefs[Keys.LANGUAGE]?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
                ?: AppLanguage.SYSTEM,
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                ?: AppThemeMode.DARK,
            watchSourcePackage = prefs[Keys.WATCH_PKG]?.takeIf { it.isNotBlank() },
            hrMax = prefs[Keys.HR_MAX] ?: 185,
            estSecPerRep = prefs[Keys.EST_SEC_PER_REP] ?: 3,
            defaultRestSec = prefs[Keys.DEFAULT_REST_SEC] ?: 90,
            preferredFormula = prefs[Keys.FORMULA]?.let { runCatching { OneRmFormula.valueOf(it) }.getOrNull() }
                ?: OneRmFormula.EPLEY,
            keepScreenAwake = prefs[Keys.KEEP_SCREEN_AWAKE] ?: true,
            showExternalCardioInHistory = prefs[Keys.SHOW_EXTERNAL_CARDIO] ?: false,
            defaultBodyWeightKg = prefs[Keys.DEFAULT_BW_KG] ?: 105.0,
            heightCm = prefs[Keys.HEIGHT_CM] ?: 182,
            birthYear = prefs[Keys.BIRTH_YEAR] ?: 1993,
            isMale = prefs[Keys.IS_MALE] ?: true,
            scaleSourceMode = prefs[Keys.SCALE_SOURCE_MODE]
                ?.let { runCatching { ScaleSourceMode.valueOf(it) }.getOrNull() }
                ?: ScaleSourceMode.XIAOMI_BLE,
            hasCompletedOnboarding = prefs[Keys.HAS_COMPLETED_ONBOARDING] ?: false,
            scaleMacAddress = prefs[Keys.SCALE_MAC]?.takeIf { it.isNotBlank() },
            scaleName = prefs[Keys.SCALE_NAME]?.takeIf { it.isNotBlank() },
            scaleBackgroundEnabled = prefs[Keys.SCALE_BG_ENABLED] ?: true,
            scaleMinWeightKg = prefs[Keys.SCALE_MIN_KG],
            scaleMaxWeightKg = prefs[Keys.SCALE_MAX_KG],
            scaleLastAutoEpochSec = prefs[Keys.SCALE_LAST_AUTO_SEC] ?: 0L,
            scaleLastAutoHadImpedance = prefs[Keys.SCALE_LAST_AUTO_IMP] ?: false,
            scaleLastWakeEpochSec = prefs[Keys.SCALE_LAST_WAKE_SEC] ?: 0L,
            scaleIgnoredFamilyCount = prefs[Keys.SCALE_IGNORED_FAMILY] ?: 0,
            dailyStepGoal = prefs[Keys.DAILY_STEP_GOAL] ?: 10000,
            bedtimeMinutesOfDay = prefs[Keys.BEDTIME_MINUTES] ?: 0,
            caffeineHalfLifeHours = prefs[Keys.CAFFEINE_HALF_LIFE_H] ?: 5.0,
            caffeineSleepThresholdMg = prefs[Keys.CAFFEINE_SLEEP_THRESH_MG] ?: 50,
            stackRemindersEnabled = prefs[Keys.STACK_REMINDERS_ENABLED] ?: true,
            stackReminderNagEnabled = prefs[Keys.STACK_REMINDER_NAG_ENABLED] ?: StackReminderPolicy.DEFAULT_NAG_ENABLED,
            stackReminderNagIntervalMin = (prefs[Keys.STACK_REMINDER_NAG_INTERVAL_MIN]
                ?: StackReminderPolicy.DEFAULT_NAG_INTERVAL_MIN).coerceIn(3, 30),
            stackReminderNagMaxMin = (prefs[Keys.STACK_REMINDER_NAG_MAX_MIN]
                ?: StackReminderPolicy.DEFAULT_NAG_MAX_MIN).coerceIn(15, 180),
            stackReminderSnoozeMin = (prefs[Keys.STACK_REMINDER_SNOOZE_MIN]
                ?: StackReminderPolicy.DEFAULT_SNOOZE_MIN).coerceIn(5, 120),
            stackReminderSoundPreset = StackReminderSoundPreset.fromNameOrDefault(prefs[Keys.STACK_REMINDER_SOUND_PRESET]),
            stackReminderUseAlarmVolume = prefs[Keys.STACK_REMINDER_USE_ALARM_VOLUME]
                ?: StackReminderPolicy.DEFAULT_USE_ALARM_VOLUME,
            stackReminderInsistentRing = prefs[Keys.STACK_REMINDER_INSISTENT_RING]
                ?: StackReminderPolicy.DEFAULT_INSISTENT_RING,
            activeStackReminders = activeStackReminders,
            supabaseUrl = prefs[Keys.SUPABASE_URL]?.takeIf { it.isNotBlank() } ?: BuildConfig.SUPABASE_URL,
            supabasePublishableKey = prefs[Keys.SUPABASE_KEY]?.takeIf { it.isNotBlank() }
                ?: BuildConfig.SUPABASE_PUBLISHABLE_KEY,
            supabaseUserEmail = prefs[Keys.SUPABASE_EMAIL]?.takeIf { it.isNotBlank() },
            supabaseUserId = prefs[Keys.SUPABASE_USER_ID]?.takeIf { it.isNotBlank() },
            supabaseAccessToken = SecureTokenCipher.decrypt(prefs[Keys.SUPABASE_ACCESS_TOKEN]),
            supabaseRefreshToken = SecureTokenCipher.decrypt(prefs[Keys.SUPABASE_REFRESH_TOKEN]),
            supabaseAccessExpiresAtSec = prefs[Keys.SUPABASE_EXPIRES_AT_SEC] ?: 0L,
            supabaseLastSyncEpochSec = prefs[Keys.SUPABASE_LAST_SYNC_SEC] ?: 0L,
            supabaseAutoSyncEnabled = prefs[Keys.SUPABASE_AUTO_SYNC] ?: true,
            exerciseGoalsKg = goalsMap,
            exerciseGoalConfigs = migratedGoalConfigs,
            injuredMuscles = injuredMap,
            stackLogScheduleMap = logScheduleMap,
            emrBiometricLockEnabled = prefs[Keys.EMR_BIOMETRIC_LOCK] ?: false,
            geminiApiKey = SecureTokenCipher.decrypt(prefs[Keys.GEMINI_API_KEY])?.takeIf { it.isNotBlank() },
            geminiModel = UserPreferences.normalizeGeminiModel(prefs[Keys.GEMINI_MODEL]),
            aiCoachMood = prefs[Keys.AI_COACH_MOOD]?.let { runCatching { AiCoachMood.valueOf(it) }.getOrNull() }
                ?: AiCoachMood.RANDOM,
            aiAllowProfanityInRandom = prefs[Keys.AI_ALLOW_PROFANITY_RANDOM] ?: true,
            aiDiscoveredModelsJson = prefs[Keys.AI_DISCOVERED_MODELS_JSON]?.takeIf { it.isNotBlank() },
            aiUsageDateIso = storedUsageDate,
            aiUsageCounts = usageCountsMap,
            trainingCycleConfig = cycleCfg,
            bwMetricsBackfillDone = prefs[Keys.BW_METRICS_BACKFILL_DONE] ?: false,
            nutritionGoalMode = prefs[Keys.NUTRITION_GOAL_MODE]
                ?.let { runCatching { NutritionGoalMode.valueOf(it) }.getOrNull() }
                ?: NutritionGoalMode.MAINTAIN,
            targetKcal = prefs[Keys.TARGET_KCAL] ?: 2400,
            targetProteinG = prefs[Keys.TARGET_PROTEIN_G] ?: 180,
            targetFatG = prefs[Keys.TARGET_FAT_G] ?: 75,
            targetCarbsG = prefs[Keys.TARGET_CARBS_G] ?: 250,
            targetFiberG = prefs[Keys.TARGET_FIBER_G] ?: 30,
            targetWeightKg = prefs[Keys.TARGET_WEIGHT_KG],
            targetWeeklyWeightDeltaKg = prefs[Keys.TARGET_WEEKLY_WEIGHT_DELTA_KG] ?: 0.0,
            nutritionCatalogSeededV1 = prefs[Keys.NUTRITION_CATALOG_SEEDED_V1] ?: false,
            savedFoodsNormalizedV1 = prefs[Keys.SAVED_FOODS_NORMALIZED_V1] ?: false
        )
    }

    suspend fun getOnce(): UserPreferences = preferences.first()

    suspend fun setLanguage(lang: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = lang.name }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setHeightCm(cm: Int) {
        context.dataStore.edit { it[Keys.HEIGHT_CM] = cm.coerceIn(100, 240) }
    }

    suspend fun setBirthYear(year: Int) {
        context.dataStore.edit { it[Keys.BIRTH_YEAR] = year.coerceIn(1920, 2020) }
    }

    suspend fun setIsMale(isMale: Boolean) {
        context.dataStore.edit { it[Keys.IS_MALE] = isMale }
    }

    suspend fun setDefaultBodyWeightKg(kg: Double) {
        if (!kg.isFinite()) return
        context.dataStore.edit { it[Keys.DEFAULT_BW_KG] = kg.coerceIn(25.0, 300.0) }
    }

    suspend fun setScaleSourceMode(mode: ScaleSourceMode) {
        context.dataStore.edit { it[Keys.SCALE_SOURCE_MODE] = mode.name }
    }

    suspend fun setHasCompletedOnboarding(completed: Boolean) {
        context.dataStore.edit { it[Keys.HAS_COMPLETED_ONBOARDING] = completed }
    }

    suspend fun setScaleDevice(macAddress: String, name: String?) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SCALE_MAC] = macAddress.uppercase()
            if (name.isNullOrBlank()) prefs.remove(Keys.SCALE_NAME) else prefs[Keys.SCALE_NAME] = name
        }
    }

    suspend fun clearScaleDevice() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.SCALE_MAC)
            prefs.remove(Keys.SCALE_NAME)
        }
    }

    suspend fun setScaleBackgroundEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SCALE_BG_ENABLED] = enabled }
    }

    suspend fun setScaleWeightRange(minKg: Double?, maxKg: Double?) {
        context.dataStore.edit { prefs ->
            if (minKg == null || maxKg == null) {
                prefs.remove(Keys.SCALE_MIN_KG)
                prefs.remove(Keys.SCALE_MAX_KG)
            } else {
                val lo = minOf(minKg, maxKg).coerceIn(20.0, 240.0)
                val hi = maxOf(minKg, maxKg).coerceIn(20.0, 240.0)
                prefs[Keys.SCALE_MIN_KG] = lo
                prefs[Keys.SCALE_MAX_KG] = hi
            }
        }
    }

    suspend fun recordScaleAutoCapture(epochSec: Long, hadImpedance: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SCALE_LAST_AUTO_SEC] = epochSec
            prefs[Keys.SCALE_LAST_AUTO_IMP] = hadImpedance
        }
    }

    suspend fun recordScaleWake(epochSec: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SCALE_LAST_WAKE_SEC] = epochSec
        }
    }

    suspend fun incrementScaleIgnoredFamily() {
        context.dataStore.edit { prefs ->
            val cur = prefs[Keys.SCALE_IGNORED_FAMILY] ?: 0
            prefs[Keys.SCALE_IGNORED_FAMILY] = cur + 1
        }
    }

    suspend fun setDailyStepGoal(goal: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DAILY_STEP_GOAL] = goal.coerceIn(1000, 50000)
        }
    }

    suspend fun setBedtimeMinutesOfDay(minutes: Int) {
        val normalized = ((minutes % 1440) + 1440) % 1440
        context.dataStore.edit { prefs ->
            prefs[Keys.BEDTIME_MINUTES] = normalized
        }
    }

    suspend fun setCaffeineHalfLifeHours(hours: Double) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CAFFEINE_HALF_LIFE_H] = hours.coerceIn(3.0, 9.0)
        }
    }

    suspend fun setStackRemindersEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.STACK_REMINDERS_ENABLED] = enabled
        }
    }

    suspend fun setStackReminderNagEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.STACK_REMINDER_NAG_ENABLED] = enabled
        }
    }

    suspend fun setStackReminderNagIntervalMin(minutes: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.STACK_REMINDER_NAG_INTERVAL_MIN] = minutes.coerceIn(3, 30)
        }
    }

    suspend fun setStackReminderNagMaxMin(minutes: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.STACK_REMINDER_NAG_MAX_MIN] = minutes.coerceIn(15, 180)
        }
    }

    suspend fun setStackReminderSnoozeMin(minutes: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.STACK_REMINDER_SNOOZE_MIN] = minutes.coerceIn(5, 120)
        }
    }

    suspend fun setStackReminderSoundPreset(preset: StackReminderSoundPreset) {
        context.dataStore.edit { prefs ->
            prefs[Keys.STACK_REMINDER_SOUND_PRESET] = preset.name
        }
    }

    suspend fun setStackReminderUseAlarmVolume(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.STACK_REMINDER_USE_ALARM_VOLUME] = enabled
        }
    }

    suspend fun setStackReminderInsistentRing(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.STACK_REMINDER_INSISTENT_RING] = enabled
        }
    }

    suspend fun upsertActiveStackReminder(session: ActiveStackReminderSession) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.ACTIVE_STACK_REMINDERS_JSON]?.let { raw ->
                runCatching { lenientJson.decodeFromString<Map<String, ActiveStackReminderSession>>(raw) }.getOrNull()
            }?.toMutableMap() ?: mutableMapOf()
            current[session.minuteOfDay.toString()] = session
            prefs[Keys.ACTIVE_STACK_REMINDERS_JSON] = lenientJson.encodeToString(current)
        }
    }

    suspend fun removeActiveStackReminder(minuteOfDay: Int) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.ACTIVE_STACK_REMINDERS_JSON]?.let { raw ->
                runCatching { lenientJson.decodeFromString<Map<String, ActiveStackReminderSession>>(raw) }.getOrNull()
            }?.toMutableMap() ?: return@edit
            if (current.remove(minuteOfDay.toString()) != null) {
                if (current.isEmpty()) {
                    prefs.remove(Keys.ACTIVE_STACK_REMINDERS_JSON)
                } else {
                    prefs[Keys.ACTIVE_STACK_REMINDERS_JSON] = lenientJson.encodeToString(current)
                }
            }
        }
    }

    suspend fun replaceActiveStackReminders(sessions: Map<Int, ActiveStackReminderSession>) {
        context.dataStore.edit { prefs ->
            if (sessions.isEmpty()) {
                prefs.remove(Keys.ACTIVE_STACK_REMINDERS_JSON)
            } else {
                val stringKeyed = sessions.mapKeys { it.key.toString() }
                prefs[Keys.ACTIVE_STACK_REMINDERS_JSON] = lenientJson.encodeToString(stringKeyed)
            }
        }
    }

    suspend fun clearActiveStackReminders() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.ACTIVE_STACK_REMINDERS_JSON)
        }
    }

    suspend fun getActiveStackRemindersOnce(): Map<Int, ActiveStackReminderSession> =
        getOnce().activeStackReminders

    suspend fun setSupabaseConfig(url: String, publishableKey: String) {
        context.dataStore.edit { prefs ->
            val trimmedUrl = url.trim().trimEnd('/')
            val trimmedKey = publishableKey.trim()
            if (trimmedUrl.isEmpty()) prefs.remove(Keys.SUPABASE_URL) else prefs[Keys.SUPABASE_URL] = trimmedUrl
            if (trimmedKey.isEmpty()) prefs.remove(Keys.SUPABASE_KEY) else prefs[Keys.SUPABASE_KEY] = trimmedKey
        }
    }

    suspend fun setSupabaseSession(
        userId: String,
        email: String?,
        accessToken: String,
        refreshToken: String?,
        expiresAtSec: Long
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SUPABASE_USER_ID] = userId
            if (email.isNullOrBlank()) prefs.remove(Keys.SUPABASE_EMAIL) else prefs[Keys.SUPABASE_EMAIL] = email
            prefs[Keys.SUPABASE_ACCESS_TOKEN] = SecureTokenCipher.encrypt(accessToken)
            if (refreshToken.isNullOrBlank()) prefs.remove(Keys.SUPABASE_REFRESH_TOKEN)
            else prefs[Keys.SUPABASE_REFRESH_TOKEN] = SecureTokenCipher.encrypt(refreshToken)
            prefs[Keys.SUPABASE_EXPIRES_AT_SEC] = expiresAtSec
        }
    }

    suspend fun clearSupabaseSession() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.SUPABASE_USER_ID)
            prefs.remove(Keys.SUPABASE_EMAIL)
            prefs.remove(Keys.SUPABASE_ACCESS_TOKEN)
            prefs.remove(Keys.SUPABASE_REFRESH_TOKEN)
            prefs.remove(Keys.SUPABASE_EXPIRES_AT_SEC)
        }
    }

    suspend fun setSupabaseLastSync(epochSec: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SUPABASE_LAST_SYNC_SEC] = epochSec
        }
    }

    suspend fun setSupabaseAutoSyncEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SUPABASE_AUTO_SYNC] = enabled
        }
    }

    suspend fun applyCloudSyncedPrefs(
        heightCm: Int,
        birthYear: Int,
        isMale: Boolean,
        dailyStepGoal: Int,
        hrMax: Int,
        preferredFormula: OneRmFormula,
        exerciseGoalsJson: String,
        injuredMusclesJson: String,
        scaleMinKg: Double?,
        scaleMaxKg: Double?
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.HEIGHT_CM] = heightCm.coerceIn(100, 240)
            prefs[Keys.BIRTH_YEAR] = birthYear.coerceIn(1920, 2020)
            prefs[Keys.IS_MALE] = isMale
            prefs[Keys.DAILY_STEP_GOAL] = dailyStepGoal.coerceIn(1000, 50000)
            prefs[Keys.HR_MAX] = hrMax.coerceIn(120, 230)
            prefs[Keys.FORMULA] = preferredFormula.name
            prefs[Keys.EXERCISE_GOALS_JSON] = exerciseGoalsJson
            prefs[Keys.INJURED_MUSCLES_JSON] = injuredMusclesJson
            if (scaleMinKg != null && scaleMaxKg != null) {
                prefs[Keys.SCALE_MIN_KG] = minOf(scaleMinKg, scaleMaxKg)
                prefs[Keys.SCALE_MAX_KG] = maxOf(scaleMinKg, scaleMaxKg)
            }
        }
    }

    suspend fun setWatchSourcePackage(pkg: String?) {
        context.dataStore.edit {
            if (pkg.isNullOrBlank()) it.remove(Keys.WATCH_PKG) else it[Keys.WATCH_PKG] = pkg
        }
    }

    suspend fun setHrMax(hrMax: Int) {
        context.dataStore.edit { it[Keys.HR_MAX] = hrMax.coerceIn(120, 230) }
    }

    suspend fun setEstSecPerRep(sec: Int) {
        context.dataStore.edit { it[Keys.EST_SEC_PER_REP] = sec.coerceIn(1, 10) }
    }

    suspend fun setDefaultRestSec(sec: Int) {
        context.dataStore.edit { it[Keys.DEFAULT_REST_SEC] = sec.coerceIn(15, 600) }
    }

    suspend fun setPreferredFormula(formula: OneRmFormula) {
        context.dataStore.edit { it[Keys.FORMULA] = formula.name }
    }

    suspend fun setKeepScreenAwake(keep: Boolean) {
        context.dataStore.edit { it[Keys.KEEP_SCREEN_AWAKE] = keep }
    }

    suspend fun setShowExternalCardio(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_EXTERNAL_CARDIO] = show }
    }

    suspend fun setEmrBiometricLockEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.EMR_BIOMETRIC_LOCK] = enabled }
    }

    suspend fun setGeminiApiKey(apiKey: String?) {
        context.dataStore.edit { prefs ->
            val trimmed = apiKey?.trim().orEmpty()
            if (trimmed.isEmpty()) {
                prefs.remove(Keys.GEMINI_API_KEY)
            } else {
                prefs[Keys.GEMINI_API_KEY] = SecureTokenCipher.encrypt(trimmed)
            }
        }
    }

    suspend fun setGeminiModel(model: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.GEMINI_MODEL] = UserPreferences.normalizeGeminiModel(model)
        }
    }

    suspend fun setAiCoachMood(mood: AiCoachMood) {
        context.dataStore.edit { it[Keys.AI_COACH_MOOD] = mood.name }
    }

    suspend fun setAiAllowProfanityInRandom(allow: Boolean) {
        context.dataStore.edit { it[Keys.AI_ALLOW_PROFANITY_RANDOM] = allow }
    }

    suspend fun setAiDiscoveredModelsJson(rawJson: String?) {
        context.dataStore.edit { prefs ->
            if (rawJson.isNullOrBlank()) prefs.remove(Keys.AI_DISCOVERED_MODELS_JSON)
            else prefs[Keys.AI_DISCOVERED_MODELS_JSON] = rawJson
        }
    }

    suspend fun incrementAiUsage(modelId: String, todayIso: String) {
        context.dataStore.edit { prefs ->
            val prevDate = prefs[Keys.AI_USAGE_DATE_ISO]
            val current = if (prevDate == todayIso) {
                prefs[Keys.AI_USAGE_COUNTS_JSON]?.let { raw ->
                    runCatching { Json.decodeFromString<Map<String, Int>>(raw) }.getOrNull()
                }?.toMutableMap() ?: mutableMapOf()
            } else {
                mutableMapOf()
            }
            current[modelId] = (current[modelId] ?: 0) + 1
            prefs[Keys.AI_USAGE_DATE_ISO] = todayIso
            prefs[Keys.AI_USAGE_COUNTS_JSON] = Json.encodeToString(current)
        }
    }

    suspend fun setTrainingCycleConfig(config: TrainingCycleConfig, priorityExerciseSlug: String? = null) {
        context.dataStore.edit { prefs ->
            prefs[Keys.TRAINING_CYCLE_JSON] = Json.encodeToString(config)
            // Keep ExerciseGoalConfig priority flag in sync when changed from mesocycle config
            val existingConfigs = prefs[Keys.EXERCISE_GOAL_CONFIGS_JSON]?.let { raw ->
                runCatching { lenientJson.decodeFromString<Map<String, ExerciseGoalConfig>>(raw) }.getOrNull()
            }
            if (existingConfigs != null && existingConfigs.isNotEmpty()) {
                val priorityLegacyKey = config.priorityExerciseId?.let {
                    com.gymtracker.app.domain.ExerciseGoalEngine.legacyKeyForId(it)
                }
                val updatedConfigs = existingConfigs.mapValues { (k, cfg) ->
                    val isPrio = when {
                        config.priorityExerciseId == null -> false
                        priorityExerciseSlug != null -> cfg.exerciseSlug == priorityExerciseSlug || k == priorityExerciseSlug
                        else -> k == priorityLegacyKey || cfg.exerciseSlug == priorityLegacyKey
                    }
                    cfg.copy(isPriorityLift = isPrio)
                }
                prefs[Keys.EXERCISE_GOAL_CONFIGS_JSON] = Json.encodeToString(updatedConfigs)
            }
        }
    }

    suspend fun saveExerciseGoalConfig(
        exerciseId: Long,
        config: ExerciseGoalConfig
    ) {
        if (config.targetWeightKg <= 0.0 || !config.targetWeightKg.isFinite()) return
        context.dataStore.edit { prefs ->
            val rawLegacy = prefs[Keys.EXERCISE_GOALS_JSON]?.let { raw ->
                runCatching { lenientJson.decodeFromString<Map<String, Double>>(raw) }.getOrNull()
            }?.toMutableMap() ?: mutableMapOf()
            val rawConfigs = prefs[Keys.EXERCISE_GOAL_CONFIGS_JSON]?.let { raw ->
                runCatching { lenientJson.decodeFromString<Map<String, ExerciseGoalConfig>>(raw) }.getOrNull()
            } ?: emptyMap()
            val curCycle = prefs[Keys.TRAINING_CYCLE_JSON]?.let { raw ->
                runCatching { lenientJson.decodeFromString<TrainingCycleConfig>(raw) }.getOrNull()
            } ?: TrainingCycleConfig()

            val mergedBase = com.gymtracker.app.domain.ExerciseGoalEngine.migrateRawLegacyMap(
                rawLegacyMap = rawLegacy,
                existingConfigs = rawConfigs,
                priorityExerciseId = curCycle.priorityExerciseId
            )
            val updatedMap = com.gymtracker.app.domain.ExerciseGoalEngine.applyGoalSave(
                existing = mergedBase,
                updated = config,
                legacyExerciseId = exerciseId
            )
            prefs[Keys.EXERCISE_GOAL_CONFIGS_JSON] = Json.encodeToString(updatedMap)

            // Keep legacy map in sync for HolisticHealthSnapshot, AiCoachRepository & CloudSyncManager
            rawLegacy[exerciseId.toString()] = config.targetWeightKg
            prefs[Keys.EXERCISE_GOALS_JSON] = Json.encodeToString(rawLegacy)

            // Sync priority lift with TrainingCycleConfig (CNS budget in TrainingPeriodizationEngine)
            val nextCycle = when {
                config.isPriorityLift -> curCycle.copy(
                    priorityExerciseId = exerciseId,
                    cycleStartDateIso = curCycle.cycleStartDateIso ?: java.time.LocalDate.now().toString()
                )
                curCycle.priorityExerciseId == exerciseId -> curCycle.copy(priorityExerciseId = null)
                else -> curCycle
            }
            if (nextCycle != curCycle) {
                prefs[Keys.TRAINING_CYCLE_JSON] = Json.encodeToString(nextCycle)
            }
        }
    }

    suspend fun removeExerciseGoalConfig(exerciseId: Long, exerciseSlug: String) {
        context.dataStore.edit { prefs ->
            val rawLegacy = prefs[Keys.EXERCISE_GOALS_JSON]?.let { raw ->
                runCatching { lenientJson.decodeFromString<Map<String, Double>>(raw) }.getOrNull()
            }?.toMutableMap() ?: mutableMapOf()
            rawLegacy.remove(exerciseId.toString())
            rawLegacy.remove(exerciseSlug)
            prefs[Keys.EXERCISE_GOALS_JSON] = Json.encodeToString(rawLegacy)

            val rawConfigs = prefs[Keys.EXERCISE_GOAL_CONFIGS_JSON]?.let { raw ->
                runCatching { lenientJson.decodeFromString<Map<String, ExerciseGoalConfig>>(raw) }.getOrNull()
            } ?: emptyMap()
            val updatedMap = com.gymtracker.app.domain.ExerciseGoalEngine.removeGoal(
                existing = rawConfigs,
                exerciseSlug = exerciseSlug,
                legacyExerciseId = exerciseId
            )
            prefs[Keys.EXERCISE_GOAL_CONFIGS_JSON] = Json.encodeToString(updatedMap)

            val curCycle = prefs[Keys.TRAINING_CYCLE_JSON]?.let { raw ->
                runCatching { lenientJson.decodeFromString<TrainingCycleConfig>(raw) }.getOrNull()
            }
            if (curCycle != null && curCycle.priorityExerciseId == exerciseId) {
                prefs[Keys.TRAINING_CYCLE_JSON] = Json.encodeToString(curCycle.copy(priorityExerciseId = null))
            }
        }
    }

    suspend fun setExerciseGoal(exerciseId: Long, goalKg: Double?, exerciseSlug: String? = null) {
        if (goalKg == null || goalKg <= 0.0) {
            removeExerciseGoalConfig(
                exerciseId = exerciseId,
                exerciseSlug = exerciseSlug ?: com.gymtracker.app.domain.ExerciseGoalEngine.legacyKeyForId(exerciseId)
            )
            return
        }
        val slug = exerciseSlug ?: com.gymtracker.app.domain.ExerciseGoalEngine.legacyKeyForId(exerciseId)
        val existing = getOnce().let { p ->
            p.exerciseGoalConfigs[slug]
                ?: p.exerciseGoalConfigs[com.gymtracker.app.domain.ExerciseGoalEngine.legacyKeyForId(exerciseId)]
        }
        saveExerciseGoalConfig(
            exerciseId = exerciseId,
            config = (existing ?: ExerciseGoalConfig(exerciseSlug = slug, targetWeightKg = goalKg))
                .copy(exerciseSlug = slug, targetWeightKg = goalKg)
        )
    }

    suspend fun toggleInjuredMuscle(groupKey: String, dateIso: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.INJURED_MUSCLES_JSON]?.let { raw ->
                runCatching { Json.decodeFromString<Map<String, String>>(raw) }.getOrNull()
            }?.toMutableMap() ?: mutableMapOf()

            if (groupKey in current) {
                current.remove(groupKey)
            } else {
                current[groupKey] = dateIso
            }
            prefs[Keys.INJURED_MUSCLES_JSON] = Json.encodeToString(current)
        }
    }

    suspend fun getLogScheduleMapOnce(): Map<Long, Long> = getOnce().stackLogScheduleMap

    suspend fun recordLogScheduleMapping(logId: Long, scheduleId: Long) {
        recordLogScheduleMappings(listOf(logId to scheduleId))
    }

    suspend fun recordLogScheduleMappings(pairs: List<Pair<Long, Long>>) {
        if (pairs.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.STACK_LOG_SCHEDULE_MAP_JSON]?.let { raw ->
                runCatching { Json.decodeFromString<Map<String, Long>>(raw) }.getOrNull()
            }?.toMutableMap() ?: mutableMapOf()
            for ((logId, schedId) in pairs) {
                current[logId.toString()] = schedId
            }
            val trimmed = if (current.size > 200) {
                current.entries
                    .sortedByDescending { it.key.toLongOrNull() ?: 0L }
                    .take(200)
                    .associate { it.key to it.value }
            } else {
                current
            }
            prefs[Keys.STACK_LOG_SCHEDULE_MAP_JSON] = Json.encodeToString(trimmed)
        }
    }

    suspend fun removeLogScheduleMappings(logIds: Collection<Long>) {
        if (logIds.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.STACK_LOG_SCHEDULE_MAP_JSON]?.let { raw ->
                runCatching { Json.decodeFromString<Map<String, Long>>(raw) }.getOrNull()
            }?.toMutableMap() ?: return@edit
            var changed = false
            for (logId in logIds) {
                if (current.remove(logId.toString()) != null) changed = true
            }
            if (changed) {
                prefs[Keys.STACK_LOG_SCHEDULE_MAP_JSON] = Json.encodeToString(current)
            }
        }
    }

    suspend fun setBwMetricsBackfillDone(done: Boolean = true) {
        context.dataStore.edit { it[Keys.BW_METRICS_BACKFILL_DONE] = done }
    }

    suspend fun setNutritionGoalMode(mode: NutritionGoalMode) {
        context.dataStore.edit { it[Keys.NUTRITION_GOAL_MODE] = mode.name }
    }

    suspend fun setTargetKcal(kcal: Int) {
        context.dataStore.edit { it[Keys.TARGET_KCAL] = kcal.coerceIn(1000, 8000) }
    }

    suspend fun setNutritionTargets(
        goalMode: NutritionGoalMode,
        targetKcal: Int,
        targetProteinG: Int,
        targetFatG: Int,
        targetCarbsG: Int,
        targetFiberG: Int,
        targetWeightKg: Double? = null,
        targetWeeklyWeightDeltaKg: Double = 0.0
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.NUTRITION_GOAL_MODE] = goalMode.name
            prefs[Keys.TARGET_KCAL] = targetKcal.coerceIn(1000, 8000)
            prefs[Keys.TARGET_PROTEIN_G] = targetProteinG.coerceIn(30, 500)
            prefs[Keys.TARGET_FAT_G] = targetFatG.coerceIn(20, 300)
            prefs[Keys.TARGET_CARBS_G] = targetCarbsG.coerceIn(0, 1200)
            prefs[Keys.TARGET_FIBER_G] = targetFiberG.coerceIn(0, 120)
            if (targetWeightKg == null || !targetWeightKg.isFinite()) {
                prefs.remove(Keys.TARGET_WEIGHT_KG)
            } else {
                prefs[Keys.TARGET_WEIGHT_KG] = targetWeightKg.coerceIn(30.0, 250.0)
            }
            prefs[Keys.TARGET_WEEKLY_WEIGHT_DELTA_KG] = targetWeeklyWeightDeltaKg.coerceIn(-2.0, 2.0)
        }
    }

    suspend fun setNutritionCatalogSeededV1(done: Boolean = true) {
        context.dataStore.edit { it[Keys.NUTRITION_CATALOG_SEEDED_V1] = done }
    }

    suspend fun setSavedFoodsNormalizedV1(done: Boolean = true) {
        context.dataStore.edit { it[Keys.SAVED_FOODS_NORMALIZED_V1] = done }
    }
}
