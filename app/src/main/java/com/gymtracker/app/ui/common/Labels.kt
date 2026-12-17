package com.gymtracker.app.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import com.gymtracker.app.R
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.FoodLogSource
import com.gymtracker.app.data.db.HcStatus
import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.OneRmFormula
import com.gymtracker.app.data.db.PrType
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.prefs.NutritionGoalMode
import com.gymtracker.app.domain.AdaptiveConfidence
import com.gymtracker.app.domain.AdaptiveEnergyStatus
import com.gymtracker.app.domain.MealHeadlineKind
import com.gymtracker.app.domain.MealSuggestionTag
import com.gymtracker.app.domain.StackRecommendationCategory
import com.gymtracker.app.domain.StackReminderSoundPreset
import com.gymtracker.app.ui.nutrition.NutritionAiErrorKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun isUkrainianLocale(): Boolean {
    val locales = LocalConfiguration.current.locales
    val primary = if (locales.isEmpty) Locale.getDefault() else locales[0]
    return primary.language == "uk"
}

fun ExerciseEntity.localizedName(isUk: Boolean): String = if (isUk) nameUk else nameEn

@StringRes
fun Muscle.labelRes(): Int = when (this) {
    Muscle.CHEST -> R.string.muscle_chest
    Muscle.BACK -> R.string.muscle_back
    Muscle.LATS -> R.string.muscle_lats
    Muscle.TRAPS -> R.string.muscle_traps
    Muscle.LOWER_BACK -> R.string.muscle_lower_back
    Muscle.FRONT_DELTS -> R.string.muscle_front_delts
    Muscle.SIDE_DELTS -> R.string.muscle_side_delts
    Muscle.REAR_DELTS -> R.string.muscle_rear_delts
    Muscle.BICEPS -> R.string.muscle_biceps
    Muscle.TRICEPS -> R.string.muscle_triceps
    Muscle.FOREARMS -> R.string.muscle_forearms
    Muscle.ABS -> R.string.muscle_abs
    Muscle.HIP_FLEXORS -> R.string.muscle_hip_flexors
    Muscle.QUADS -> R.string.muscle_quads
    Muscle.HAMSTRINGS -> R.string.muscle_hamstrings
    Muscle.GLUTES -> R.string.muscle_glutes
    Muscle.CALVES -> R.string.muscle_calves
    Muscle.CARDIO -> R.string.muscle_cardio
}

@StringRes
fun HcStatus.labelRes(): Int = when (this) {
    HcStatus.MATCHED -> R.string.hc_status_matched
    HcStatus.PENDING -> R.string.hc_status_pending
    HcStatus.HR_ONLY -> R.string.hc_status_hr_only
    HcStatus.NO_DATA -> R.string.hc_status_no_data
    HcStatus.NOT_ATTEMPTED -> R.string.hc_status_not_attempted
    HcStatus.ERROR -> R.string.hc_status_error
}

@StringRes
fun PrType.labelRes(): Int = when (this) {
    PrType.BEST_E1RM -> R.string.pr_best_e1rm
    PrType.MAX_WEIGHT -> R.string.pr_max_weight
    PrType.MAX_REPS_AT_WEIGHT -> R.string.pr_max_reps_weight
    PrType.MAX_SET_VOLUME -> R.string.pr_max_set_vol
    PrType.MAX_SESSION_VOLUME -> R.string.pr_max_session_vol
}

@StringRes
fun OneRmFormula.labelRes(): Int = when (this) {
    OneRmFormula.EPLEY -> R.string.formula_epley
    OneRmFormula.BRZYCKI -> R.string.formula_brzycki
    OneRmFormula.LOMBARDI -> R.string.formula_lombardi
}

@StringRes
fun SetType.labelRes(): Int = when (this) {
    SetType.WORK -> R.string.set_type_work
    SetType.WARMUP -> R.string.set_type_warmup
    SetType.DROP -> R.string.set_type_drop
    SetType.FAILURE -> R.string.set_type_failure
}

@StringRes
fun MealType.labelRes(): Int = when (this) {
    MealType.BREAKFAST -> R.string.nutrition_meal_breakfast
    MealType.LUNCH -> R.string.nutrition_meal_lunch
    MealType.DINNER -> R.string.nutrition_meal_dinner
    MealType.SNACK -> R.string.nutrition_meal_snack
}

@StringRes
fun FoodLogSource.labelRes(): Int = when (this) {
    FoodLogSource.AI_TEXT -> R.string.nutrition_source_ai_text
    FoodLogSource.AI_VISION -> R.string.nutrition_source_ai_vision
    FoodLogSource.CATALOG -> R.string.nutrition_source_catalog
    FoodLogSource.MANUAL -> R.string.nutrition_source_manual
}

@StringRes
fun NutritionGoalMode.labelRes(): Int = when (this) {
    NutritionGoalMode.CUT -> R.string.nutrition_goal_mode_cut
    NutritionGoalMode.RECOMP -> R.string.nutrition_goal_mode_recomp
    NutritionGoalMode.MAINTAIN -> R.string.nutrition_goal_mode_maintain
    NutritionGoalMode.BULK -> R.string.nutrition_goal_mode_bulk
}

@StringRes
fun AdaptiveEnergyStatus.labelRes(): Int = when (this) {
    AdaptiveEnergyStatus.INSUFFICIENT_DATA -> R.string.nutrition_adaptive_status_insufficient
    AdaptiveEnergyStatus.ON_TRACK -> R.string.nutrition_adaptive_status_on_track
    AdaptiveEnergyStatus.PLATEAU -> R.string.nutrition_adaptive_status_plateau
    AdaptiveEnergyStatus.RAPID_LOSS_LBM_RISK -> R.string.nutrition_adaptive_status_rapid_loss
    AdaptiveEnergyStatus.LOSING_TOO_SLOW -> R.string.nutrition_adaptive_status_losing_slow
    AdaptiveEnergyStatus.GAINING_TOO_FAST -> R.string.nutrition_adaptive_status_gaining_fast
    AdaptiveEnergyStatus.GAINING_TOO_SLOW -> R.string.nutrition_adaptive_status_gaining_slow
}

@StringRes
fun AdaptiveConfidence.labelRes(): Int = when (this) {
    AdaptiveConfidence.INSUFFICIENT_DATA -> R.string.nutrition_confidence_insufficient
    AdaptiveConfidence.MEDIUM -> R.string.nutrition_confidence_medium
    AdaptiveConfidence.HIGH -> R.string.nutrition_confidence_high
}

@StringRes
fun MealHeadlineKind.labelRes(): Int = when (this) {
    MealHeadlineKind.DAY_ON_TARGET -> R.string.nutrition_rec_headline_on_target
    MealHeadlineKind.PROTEIN_PRIORITY -> R.string.nutrition_rec_headline_protein
    MealHeadlineKind.LATE_NIGHT_LIGHT -> R.string.nutrition_rec_headline_late_night
    MealHeadlineKind.TRAINING_FUEL -> R.string.nutrition_rec_headline_training
    MealHeadlineKind.BALANCED_FILL -> R.string.nutrition_rec_headline_balanced
}

@StringRes
fun MealSuggestionTag.labelRes(): Int = when (this) {
    MealSuggestionTag.HIGH_PROTEIN -> R.string.nutrition_rec_tag_high_protein
    MealSuggestionTag.TRAINING_CARBS -> R.string.nutrition_rec_tag_training_carbs
    MealSuggestionTag.SLOW_PROTEIN -> R.string.nutrition_rec_tag_slow_protein
    MealSuggestionTag.LIGHT_SNACK -> R.string.nutrition_rec_tag_light_snack
    MealSuggestionTag.FIBER_BOOST -> R.string.nutrition_rec_tag_fiber
    MealSuggestionTag.FROM_CATALOG -> R.string.nutrition_rec_tag_catalog
    MealSuggestionTag.AI_IDEA -> R.string.nutrition_rec_tag_ai
}

@StringRes
fun StackRecommendationCategory.labelRes(): Int = when (this) {
    StackRecommendationCategory.ADD_CONSIDER -> R.string.stack_insights_cat_add
    StackRecommendationCategory.ADJUST_TIMING_DOSE -> R.string.stack_insights_cat_adjust
    StackRecommendationCategory.FIX_ADHERENCE_FOOD_FIRST -> R.string.stack_insights_cat_adherence_food
}

@StringRes
fun NutritionAiErrorKind.labelRes(): Int = when (this) {
    NutritionAiErrorKind.API_KEY_MISSING -> R.string.nutrition_ai_err_key_missing
    NutritionAiErrorKind.API_KEY_INVALID -> R.string.nutrition_ai_err_key_invalid
    NutritionAiErrorKind.RATE_LIMITED -> R.string.nutrition_ai_err_rate_limit
    NutritionAiErrorKind.NETWORK_TIMEOUT -> R.string.nutrition_ai_err_network
    NutritionAiErrorKind.INVALID_ARGUMENT -> R.string.nutrition_ai_err_invalid_arg
    NutritionAiErrorKind.SERVICE_UNAVAILABLE -> R.string.nutrition_ai_err_unavailable
    NutritionAiErrorKind.EMPTY_IDEAS -> R.string.nutrition_ai_err_empty_ideas
    NutritionAiErrorKind.GENERIC -> R.string.nutrition_ai_err_generic
}

@StringRes
fun StackReminderSoundPreset.labelRes(): Int = when (this) {
    StackReminderSoundPreset.WARM_MARIMBA -> R.string.stack_sound_preset_warm
    StackReminderSoundPreset.BRIGHT_CHIME -> R.string.stack_sound_preset_bright
    StackReminderSoundPreset.URGENT_MELODY -> R.string.stack_sound_preset_urgent
    StackReminderSoundPreset.SYSTEM_ALARM -> R.string.stack_sound_preset_system_alarm
}

fun formatInstantShort(instant: Instant): String {
    val dt = instant.atZone(ZoneId.systemDefault())
    return DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm").format(dt)
}

fun formatDateShort(date: LocalDate): String {
    return DateTimeFormatter.ofPattern("dd MMM yy").format(date)
}

fun formatDurationMinSec(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val rem = s % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, rem)
    else String.format(Locale.US, "%02d:%02d", m, rem)
}
