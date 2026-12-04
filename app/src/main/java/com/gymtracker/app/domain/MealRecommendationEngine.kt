package com.gymtracker.app.domain

import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.data.db.SavedFoodEntity
import java.time.LocalTime
import kotlin.math.max
import kotlin.math.roundToInt

enum class MealHeadlineKind {
    DAY_ON_TARGET,
    PROTEIN_PRIORITY,
    LATE_NIGHT_LIGHT,
    TRAINING_FUEL,
    BALANCED_FILL
}

enum class MealSuggestionTag {
    HIGH_PROTEIN,
    TRAINING_CARBS,
    SLOW_PROTEIN,
    LIGHT_SNACK,
    FIBER_BOOST,
    FROM_CATALOG,
    AI_IDEA
}

data class MealRecommendationInput(
    val remainingKcal: Double,
    val remainingProteinG: Double,
    val remainingFatG: Double,
    val remainingCarbsG: Double,
    val remainingFiberG: Double,
    val targetKcal: Int = 2400,
    val targetProteinG: Int = 180,
    val currentTime: LocalTime = LocalTime.now(),
    val isTrainingDay: Boolean = false,
    val savedFoods: List<SavedFoodEntity> = emptyList()
)

data class MealSuggestion(
    val id: String,
    val nameUk: String,
    val nameEn: String,
    val reasonUk: String,
    val reasonEn: String,
    val grams: Double,
    val kcal: Double,
    val proteinG: Double,
    val fatG: Double,
    val carbsG: Double,
    val fiberG: Double,
    val mealType: MealType,
    val fromCatalog: Boolean = false,
    val savedFoodId: Long? = null,
    val isAiIdea: Boolean = false,
    val tags: List<MealSuggestionTag> = emptyList()
)

data class MealRecommendationPlan(
    val nextMealSlot: MealType,
    val isLateNight: Boolean,
    val isTrainingDay: Boolean,
    val headlineKind: MealHeadlineKind,
    val suggestions: List<MealSuggestion>
)

/**
 * Pure-Kotlin, offline-first meal recommendation engine ("What to eat next" / "Чим добрати день").
 * Inspects remaining daily macros (including linked Stack protein), time of day, training-day status,
 * and the user's personal `saved_foods` catalog to produce 2-3 concrete gram-portioned meal ideas.
 */
object MealRecommendationEngine {

    private data class BuiltInFood(
        val id: String,
        val nameUk: String,
        val nameEn: String,
        val defaultGrams: Double,
        val minGrams: Double,
        val maxGrams: Double,
        val kcalPer100g: Double,
        val proteinPer100g: Double,
        val fatPer100g: Double,
        val carbsPer100g: Double,
        val fiberPer100g: Double,
        val suitableLateNight: Boolean,
        val suitableTrainingCarbs: Boolean,
        val slowProtein: Boolean,
        val slots: Set<MealType>
    )

    private val builtInPool: List<BuiltInFood> = listOf(
        BuiltInFood(
            id = "builtin_chicken_breast",
            nameUk = "Куряче філе (запечене/варене)",
            nameEn = "Lean chicken breast",
            defaultGrams = 160.0,
            minGrams = 90.0,
            maxGrams = 260.0,
            kcalPer100g = 165.0,
            proteinPer100g = 31.0,
            fatPer100g = 3.6,
            carbsPer100g = 0.0,
            fiberPer100g = 0.0,
            suitableLateNight = false,
            suitableTrainingCarbs = false,
            slowProtein = false,
            slots = setOf(MealType.LUNCH, MealType.DINNER)
        ),
        BuiltInFood(
            id = "builtin_cottage_cheese",
            nameUk = "Сир кисломолочний 5% (казеїн)",
            nameEn = "5% cottage cheese (slow protein)",
            defaultGrams = 180.0,
            minGrams = 100.0,
            maxGrams = 250.0,
            kcalPer100g = 121.0,
            proteinPer100g = 17.2,
            fatPer100g = 5.0,
            carbsPer100g = 1.8,
            fiberPer100g = 0.0,
            suitableLateNight = true,
            suitableTrainingCarbs = false,
            slowProtein = true,
            slots = setOf(MealType.BREAKFAST, MealType.DINNER, MealType.SNACK)
        ),
        BuiltInFood(
            id = "builtin_greek_yogurt",
            nameUk = "Грецький йогурт 2%",
            nameEn = "Greek yogurt 2%",
            defaultGrams = 200.0,
            minGrams = 120.0,
            maxGrams = 280.0,
            kcalPer100g = 73.0,
            proteinPer100g = 10.0,
            fatPer100g = 2.0,
            carbsPer100g = 3.8,
            fiberPer100g = 0.0,
            suitableLateNight = true,
            suitableTrainingCarbs = false,
            slowProtein = true,
            slots = setOf(MealType.BREAKFAST, MealType.SNACK)
        ),
        BuiltInFood(
            id = "builtin_oats_berries",
            nameUk = "Вівсянка з ягодами",
            nameEn = "Oatmeal with berries",
            defaultGrams = 220.0,
            minGrams = 140.0,
            maxGrams = 320.0,
            kcalPer100g = 105.0,
            proteinPer100g = 3.6,
            fatPer100g = 1.9,
            carbsPer100g = 18.5,
            fiberPer100g = 3.4,
            suitableLateNight = false,
            suitableTrainingCarbs = true,
            slowProtein = false,
            slots = setOf(MealType.BREAKFAST, MealType.SNACK)
        ),
        BuiltInFood(
            id = "builtin_buckwheat_chicken",
            nameUk = "Гречка з курячим філе",
            nameEn = "Buckwheat & chicken bowl",
            defaultGrams = 280.0,
            minGrams = 180.0,
            maxGrams = 380.0,
            kcalPer100g = 135.0,
            proteinPer100g = 14.5,
            fatPer100g = 2.2,
            carbsPer100g = 14.0,
            fiberPer100g = 2.1,
            suitableLateNight = false,
            suitableTrainingCarbs = true,
            slowProtein = false,
            slots = setOf(MealType.LUNCH, MealType.DINNER)
        ),
        BuiltInFood(
            id = "builtin_rice_turkey",
            nameUk = "Рис із філе індички",
            nameEn = "Rice & lean turkey",
            defaultGrams = 280.0,
            minGrams = 180.0,
            maxGrams = 380.0,
            kcalPer100g = 138.0,
            proteinPer100g = 14.0,
            fatPer100g = 1.8,
            carbsPer100g = 16.5,
            fiberPer100g = 0.8,
            suitableLateNight = false,
            suitableTrainingCarbs = true,
            slowProtein = false,
            slots = setOf(MealType.LUNCH, MealType.DINNER)
        ),
        BuiltInFood(
            id = "builtin_banana_kefir",
            nameUk = "Банан + кефір 1%",
            nameEn = "Banana & 1% kefir",
            defaultGrams = 220.0,
            minGrams = 150.0,
            maxGrams = 300.0,
            kcalPer100g = 64.0,
            proteinPer100g = 2.2,
            fatPer100g = 0.7,
            carbsPer100g = 12.6,
            fiberPer100g = 1.3,
            suitableLateNight = false,
            suitableTrainingCarbs = true,
            slowProtein = false,
            slots = setOf(MealType.BREAKFAST, MealType.SNACK)
        ),
        BuiltInFood(
            id = "builtin_egg_whites_omelet",
            nameUk = "Омлет із яєць та овочів",
            nameEn = "Egg & veggie omelet",
            defaultGrams = 200.0,
            minGrams = 120.0,
            maxGrams = 280.0,
            kcalPer100g = 115.0,
            proteinPer100g = 10.5,
            fatPer100g = 6.8,
            carbsPer100g = 2.5,
            fiberPer100g = 1.2,
            suitableLateNight = false,
            suitableTrainingCarbs = false,
            slowProtein = false,
            slots = setOf(MealType.BREAKFAST, MealType.DINNER)
        ),
        BuiltInFood(
            id = "builtin_tuna_salad",
            nameUk = "Салат із тунцем та зеленню",
            nameEn = "Tuna & green salad",
            defaultGrams = 220.0,
            minGrams = 140.0,
            maxGrams = 300.0,
            kcalPer100g = 78.0,
            proteinPer100g = 13.5,
            fatPer100g = 1.2,
            carbsPer100g = 3.0,
            fiberPer100g = 2.2,
            suitableLateNight = true,
            suitableTrainingCarbs = false,
            slowProtein = false,
            slots = setOf(MealType.LUNCH, MealType.DINNER, MealType.SNACK)
        ),
        BuiltInFood(
            id = "builtin_veggie_salad_berries",
            nameUk = "Овочевий салат з оливковою олією",
            nameEn = "Fresh veggie salad (high fiber)",
            defaultGrams = 200.0,
            minGrams = 120.0,
            maxGrams = 280.0,
            kcalPer100g = 48.0,
            proteinPer100g = 1.5,
            fatPer100g = 2.2,
            carbsPer100g = 5.5,
            fiberPer100g = 3.2,
            suitableLateNight = true,
            suitableTrainingCarbs = false,
            slowProtein = false,
            slots = setOf(MealType.LUNCH, MealType.DINNER, MealType.SNACK)
        )
    )

    fun inferNextMealSlot(time: LocalTime): MealType = when (time.hour) {
        in 4..10 -> MealType.BREAKFAST
        in 11..15 -> MealType.LUNCH
        in 16..20 -> MealType.DINNER
        else -> MealType.SNACK
    }

    fun isLateNight(time: LocalTime): Boolean = time.hour >= 21 || time.hour < 4

    fun recommend(input: MealRecommendationInput): MealRecommendationPlan {
        val nextSlot = inferNextMealSlot(input.currentTime)
        val lateNight = isLateNight(input.currentTime)
        val remKcal = input.remainingKcal.coerceAtLeast(0.0)
        val remProtein = input.remainingProteinG.coerceAtLeast(0.0)
        val remCarbs = input.remainingCarbsG.coerceAtLeast(0.0)
        val remFat = input.remainingFatG.coerceAtLeast(0.0)
        val remFiber = input.remainingFiberG.coerceAtLeast(0.0)

        val dayOnTarget = remKcal <= 80.0 && remProtein <= 12.0
        val proteinDeficit = remProtein >= 25.0 && (
            remKcal <= 0.0 ||
                remProtein * 4.0 >= remKcal * 0.28 ||
                remProtein >= input.targetProteinG * 0.28
            )
        val trainingCarbsNeeded = input.isTrainingDay && !lateNight && remCarbs >= 35.0 && remKcal >= 200.0
        val fiberNeeded = remFiber >= 10.0

        val headlineKind = when {
            dayOnTarget -> MealHeadlineKind.DAY_ON_TARGET
            lateNight -> MealHeadlineKind.LATE_NIGHT_LIGHT
            proteinDeficit -> MealHeadlineKind.PROTEIN_PRIORITY
            trainingCarbsNeeded -> MealHeadlineKind.TRAINING_FUEL
            else -> MealHeadlineKind.BALANCED_FILL
        }

        // Meal kcal budget for a single concrete suggestion
        val mealKcalBudget = when {
            dayOnTarget -> 140.0
            lateNight -> remKcal.coerceIn(140.0, 320.0)
            nextSlot == MealType.SNACK -> remKcal.coerceIn(160.0, 360.0)
            else -> (remKcal * 0.55).coerceIn(240.0, 680.0)
        }
        val mealProteinGoal = when {
            dayOnTarget -> remProtein.coerceIn(8.0, 20.0)
            lateNight -> remProtein.coerceIn(18.0, 35.0)
            else -> remProtein.coerceIn(22.0, 48.0)
        }

        val suggestions = mutableListOf<MealSuggestion>()
        val usedNormalizedNames = mutableSetOf<String>()

        // 1. Prioritize user's personal saved_foods catalog first
        val activeCatalog = input.savedFoods
            .filter { it.deletedAt == null && it.kcalPer100g > 5.0 }

        val rankedCatalog = activeCatalog
            .map { food ->
                val score = scoreCatalogFood(
                    food = food,
                    proteinDeficit = proteinDeficit,
                    lateNight = lateNight,
                    trainingCarbsNeeded = trainingCarbsNeeded,
                    fiberNeeded = fiberNeeded,
                    dayOnTarget = dayOnTarget,
                    remFat = remFat
                )
                food to score
            }
            .filter { it.second > 0.0 }
            .sortedWith(
                compareByDescending<Pair<SavedFoodEntity, Double>> { it.second }
                    .thenByDescending { it.first.useCount }
            )

        val maxFromCatalog = 2
        for ((food, _) in rankedCatalog) {
            if (suggestions.size >= maxFromCatalog) break
            val norm = food.name.trim().lowercase()
            if (!usedNormalizedNames.add(norm)) continue

            val grams = computePortionGrams(
                defaultGrams = food.defaultGrams.coerceIn(40.0, 350.0),
                minGrams = (food.defaultGrams * 0.5).coerceIn(40.0, 150.0),
                maxGrams = (food.defaultGrams * 1.8).coerceIn(150.0, 360.0),
                kcalPer100g = food.kcalPer100g,
                proteinPer100g = food.proteinPer100g,
                carbsPer100g = food.carbsPer100g,
                mealKcalBudget = mealKcalBudget,
                mealProteinGoal = mealProteinGoal,
                remCarbs = remCarbs,
                proteinDeficit = proteinDeficit,
                trainingCarbsNeeded = trainingCarbsNeeded
            )
            val factor = grams / 100.0
            val kcal = round1(food.kcalPer100g * factor)
            val protein = round1(food.proteinPer100g * factor)
            val fat = round1(food.fatPer100g * factor)
            val carbs = round1(food.carbsPer100g * factor)
            val fiber = round1(food.fiberPer100g * factor)

            val tags = buildList {
                add(MealSuggestionTag.FROM_CATALOG)
                if (protein >= 20.0 || food.proteinPer100g >= 15.0) add(MealSuggestionTag.HIGH_PROTEIN)
                if (trainingCarbsNeeded && carbs >= 20.0) add(MealSuggestionTag.TRAINING_CARBS)
                if (lateNight && kcal <= 320.0) add(MealSuggestionTag.LIGHT_SNACK)
                if (fiber >= 4.0) add(MealSuggestionTag.FIBER_BOOST)
            }
            val (reasonUk, reasonEn) = buildCatalogReason(
                protein = protein,
                carbs = carbs,
                fiber = fiber,
                proteinDeficit = proteinDeficit,
                lateNight = lateNight,
                trainingCarbsNeeded = trainingCarbsNeeded
            )

            suggestions += MealSuggestion(
                id = "cat_${food.id}",
                nameUk = food.name,
                nameEn = food.name,
                reasonUk = reasonUk,
                reasonEn = reasonEn,
                grams = grams,
                kcal = kcal,
                proteinG = protein,
                fatG = fat,
                carbsG = carbs,
                fiberG = fiber,
                mealType = nextSlot,
                fromCatalog = true,
                savedFoodId = food.id,
                tags = tags
            )
        }

        // 2. Fill remaining slots up to 3 suggestions from curated offline pool
        val rankedBuiltIn = builtInPool
            .map { food ->
                val score = scoreBuiltInFood(
                    food = food,
                    nextSlot = nextSlot,
                    proteinDeficit = proteinDeficit,
                    lateNight = lateNight,
                    trainingCarbsNeeded = trainingCarbsNeeded,
                    fiberNeeded = fiberNeeded,
                    dayOnTarget = dayOnTarget,
                    remFat = remFat
                )
                food to score
            }
            .sortedByDescending { it.second }

        val targetCount = if (dayOnTarget) 2 else 3
        for ((food, _) in rankedBuiltIn) {
            if (suggestions.size >= targetCount) break
            val normEn = food.nameEn.lowercase()
            val normUk = food.nameUk.lowercase()
            if (usedNormalizedNames.any { it.contains(normEn.take(6)) || it.contains(normUk.take(6)) }) continue

            val grams = computePortionGrams(
                defaultGrams = food.defaultGrams,
                minGrams = food.minGrams,
                maxGrams = food.maxGrams,
                kcalPer100g = food.kcalPer100g,
                proteinPer100g = food.proteinPer100g,
                carbsPer100g = food.carbsPer100g,
                mealKcalBudget = mealKcalBudget,
                mealProteinGoal = mealProteinGoal,
                remCarbs = remCarbs,
                proteinDeficit = proteinDeficit,
                trainingCarbsNeeded = trainingCarbsNeeded
            )
            val factor = grams / 100.0
            val kcal = round1(food.kcalPer100g * factor)
            val protein = round1(food.proteinPer100g * factor)
            val fat = round1(food.fatPer100g * factor)
            val carbs = round1(food.carbsPer100g * factor)
            val fiber = round1(food.fiberPer100g * factor)

            val tags = buildList {
                if (food.slowProtein && lateNight) add(MealSuggestionTag.SLOW_PROTEIN)
                if (protein >= 20.0 || food.proteinPer100g >= 14.0) add(MealSuggestionTag.HIGH_PROTEIN)
                if (trainingCarbsNeeded && food.suitableTrainingCarbs) add(MealSuggestionTag.TRAINING_CARBS)
                if (lateNight && food.suitableLateNight) add(MealSuggestionTag.LIGHT_SNACK)
                if (fiber >= 4.0) add(MealSuggestionTag.FIBER_BOOST)
            }
            val (reasonUk, reasonEn) = buildBuiltInReason(
                food = food,
                protein = protein,
                carbs = carbs,
                fiber = fiber,
                lateNight = lateNight,
                proteinDeficit = proteinDeficit,
                trainingCarbsNeeded = trainingCarbsNeeded,
                dayOnTarget = dayOnTarget
            )

            suggestions += MealSuggestion(
                id = food.id,
                nameUk = food.nameUk,
                nameEn = food.nameEn,
                reasonUk = reasonUk,
                reasonEn = reasonEn,
                grams = grams,
                kcal = kcal,
                proteinG = protein,
                fatG = fat,
                carbsG = carbs,
                fiberG = fiber,
                mealType = nextSlot,
                fromCatalog = false,
                savedFoodId = null,
                tags = tags
            )
        }

        return MealRecommendationPlan(
            nextMealSlot = nextSlot,
            isLateNight = lateNight,
            isTrainingDay = input.isTrainingDay,
            headlineKind = headlineKind,
            suggestions = suggestions.take(3)
        )
    }

    private fun scoreCatalogFood(
        food: SavedFoodEntity,
        proteinDeficit: Boolean,
        lateNight: Boolean,
        trainingCarbsNeeded: Boolean,
        fiberNeeded: Boolean,
        dayOnTarget: Boolean,
        remFat: Double
    ): Double {
        val kcal = food.kcalPer100g.coerceAtLeast(1.0)
        val proteinShare = (food.proteinPer100g * 4.0) / kcal
        val carbShare = (food.carbsPer100g * 4.0) / kcal
        val fatShare = (food.fatPer100g * 9.0) / kcal

        var score = 20.0 + (food.useCount.coerceAtMost(10) * 1.2)

        if (dayOnTarget) {
            // Only suggest light items if day is already on target
            if (kcal > 160.0) return -1.0
            score += (160.0 - kcal) * 0.25 + proteinShare * 20.0
        }

        if (proteinDeficit) {
            score += proteinShare * 70.0
            if (food.proteinPer100g >= 15.0) score += 18.0
            if (proteinShare < 0.20) score -= 22.0
        }

        if (lateNight) {
            if (food.fatPer100g > 12.0 || food.kcalPer100g > 240.0) score -= 35.0
            if (food.carbsPer100g > 25.0) score -= 20.0
            if (food.proteinPer100g >= 10.0 && food.fatPer100g <= 6.0) score += 25.0
        }

        if (trainingCarbsNeeded) {
            score += carbShare * 45.0
            if (food.carbsPer100g >= 15.0) score += 15.0
        }

        if (fiberNeeded && food.fiberPer100g >= 2.5) {
            score += 14.0
        }

        if (remFat < 12.0 && fatShare > 0.45) {
            score -= 20.0
        }

        return score
    }

    private fun scoreBuiltInFood(
        food: BuiltInFood,
        nextSlot: MealType,
        proteinDeficit: Boolean,
        lateNight: Boolean,
        trainingCarbsNeeded: Boolean,
        fiberNeeded: Boolean,
        dayOnTarget: Boolean,
        remFat: Double
    ): Double {
        val kcal = food.kcalPer100g.coerceAtLeast(1.0)
        val proteinShare = (food.proteinPer100g * 4.0) / kcal
        val carbShare = (food.carbsPer100g * 4.0) / kcal

        var score = if (nextSlot in food.slots) 25.0 else 5.0

        if (dayOnTarget) {
            score += if (food.kcalPer100g <= 90.0) 40.0 else -25.0
            if (food.fiberPer100g >= 2.0) score += 15.0
        }

        if (lateNight) {
            if (food.suitableLateNight) score += 45.0 else score -= 40.0
            if (food.slowProtein) score += 30.0
        }

        if (proteinDeficit) {
            score += proteinShare * 70.0
            if (food.proteinPer100g >= 16.0) score += 20.0
        }

        if (trainingCarbsNeeded) {
            if (food.suitableTrainingCarbs) score += 40.0
            score += carbShare * 35.0
        }

        if (fiberNeeded && food.fiberPer100g >= 2.0) {
            score += 18.0
        }

        if (remFat < 12.0 && food.fatPer100g > 6.0) {
            score -= 15.0
        }

        return score
    }

    private fun computePortionGrams(
        defaultGrams: Double,
        minGrams: Double,
        maxGrams: Double,
        kcalPer100g: Double,
        proteinPer100g: Double,
        carbsPer100g: Double,
        mealKcalBudget: Double,
        mealProteinGoal: Double,
        remCarbs: Double,
        proteinDeficit: Boolean,
        trainingCarbsNeeded: Boolean
    ): Double {
        val rawGrams = when {
            proteinDeficit && proteinPer100g >= 12.0 -> {
                val forProtein = (mealProteinGoal / proteinPer100g) * 100.0
                val forKcal = if (kcalPer100g > 0.0) (mealKcalBudget / kcalPer100g) * 100.0 else defaultGrams
                minOf(forProtein, forKcal * 1.15)
            }
            trainingCarbsNeeded && carbsPer100g >= 12.0 -> {
                val targetMealCarbs = (remCarbs * 0.5).coerceIn(25.0, 65.0)
                val forCarbs = (targetMealCarbs / carbsPer100g) * 100.0
                val forKcal = if (kcalPer100g > 0.0) (mealKcalBudget / kcalPer100g) * 100.0 else defaultGrams
                minOf(forCarbs, forKcal * 1.15)
            }
            kcalPer100g > 0.0 -> {
                (mealKcalBudget / kcalPer100g) * 100.0
            }
            else -> defaultGrams
        }
        val clamped = rawGrams.coerceIn(minGrams, max(minGrams, maxGrams))
        // Round to clean 5g increments
        return ((clamped / 5.0).roundToInt() * 5).coerceAtLeast(10).toDouble()
    }

    private fun buildCatalogReason(
        protein: Double,
        carbs: Double,
        fiber: Double,
        proteinDeficit: Boolean,
        lateNight: Boolean,
        trainingCarbsNeeded: Boolean
    ): Pair<String, String> = when {
        lateNight ->
            "З твого каталогу • легкий варіант на вечір (+${protein.roundToInt()} г білка)" to
                "From your catalog • light evening option (+${protein.roundToInt()}g protein)"
        proteinDeficit ->
            "З твого каталогу • швидко закриває білок (+${protein.roundToInt()} г Б)" to
                "From your catalog • closes protein gap (+${protein.roundToInt()}g P)"
        trainingCarbsNeeded && carbs >= 18.0 ->
            "З твого каталогу • енергія під тренування (+${carbs.roundToInt()} г В)" to
                "From your catalog • training-day carbs (+${carbs.roundToInt()}g C)"
        fiber >= 4.0 ->
            "З твого каталогу • додає клітковину (+${fiber.roundToInt()} г)" to
                "From your catalog • boosts fiber (+${fiber.roundToInt()}g)"
        else ->
            "З твого каталогу • збалансовано під залишок дня" to
                "From your catalog • fits your remaining macros"
    }

    private fun buildBuiltInReason(
        food: BuiltInFood,
        protein: Double,
        carbs: Double,
        fiber: Double,
        lateNight: Boolean,
        proteinDeficit: Boolean,
        trainingCarbsNeeded: Boolean,
        dayOnTarget: Boolean
    ): Pair<String, String> = when {
        dayOnTarget ->
            "Норма майже закрита • легкий варіант без перебору ккал" to
                "Daily target nearly met • light option without overshooting kcal"
        lateNight && food.slowProtein ->
            "Повільний білок на ніч (+${protein.roundToInt()} г Б) без важкості" to
                "Slow-digesting protein before bed (+${protein.roundToInt()}g P)"
        lateNight ->
            "Легкий вечірній перекус без перевантаження на ніч" to
                "Light late-night option that stays easy on digestion"
        proteinDeficit ->
            "Пріоритет білка • +${protein.roundToInt()} г білка при мінімумі зайвих ккал" to
                "Protein priority • +${protein.roundToInt()}g lean protein"
        trainingCarbsNeeded && food.suitableTrainingCarbs ->
            "День тренування • +${carbs.roundToInt()} г вуглеводів для енергії та глікогену" to
                "Training day • +${carbs.roundToInt()}g carbs for energy & glycogen"
        fiber >= 4.0 ->
            "Закриває залишок макросів і додає ${fiber.roundToInt()} г клітковини" to
                "Balances remaining macros with +${fiber.roundToInt()}g fiber"
        else ->
            "Збалансована порція під твій залишок ккал і білка" to
                "Balanced portion tailored to your remaining kcal & protein"
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
}
