package com.gymtracker.app.data.ai

import android.util.Log
import com.gymtracker.app.data.db.FoodLogSource
import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.data.db.SavedFoodDao
import com.gymtracker.app.data.db.SavedFoodEntity
import com.gymtracker.app.domain.MealSuggestion
import com.gymtracker.app.domain.MealSuggestionTag
import com.gymtracker.app.domain.normalizeFoodName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Serializable
data class ParsedFoodItem(
    val name: String,
    val grams: Double,
    val kcal: Double,
    val proteinG: Double,
    val fatG: Double,
    val carbsG: Double,
    val fiberG: Double = 0.0,
    val caffeineMg: Int = 0,
    val nameUk: String = "",
    val nameEn: String = "",
    val mealType: MealType? = null,
    val source: FoodLogSource = FoodLogSource.AI_TEXT,
    val matchedSavedFoodId: Long? = null,
    val confidence: Double = 0.85
) {
    fun localizedName(isUk: Boolean): String =
        if (isUk) nameUk.ifBlank { name } else nameEn.ifBlank { name }
}

enum class FoodParseStage {
    CHECKING_CATALOG,
    CALCULATING_AI
}

data class FoodParseResult(
    val items: List<ParsedFoodItem>,
    val usedOfflineFallback: Boolean,
    val modelUsed: String? = null,
    val warning: String? = null
)

/**
 * AI + offline food parser supporting UK/EN natural language (`FAST_TEXT`) and meal/label photos (`VISION_OCR`),
 * with automatic offline fuzzy fallback over `saved_foods`.
 */
@Singleton
class FoodAiParser @Inject constructor(
    private val aiModelRouter: AiModelRouter,
    private val savedFoodDao: SavedFoodDao
) {

    suspend fun parseText(
        input: String,
        defaultMealType: MealType? = null,
        savedFoodsOverride: List<SavedFoodEntity>? = null,
        onStageChanged: ((FoodParseStage) -> Unit)? = null
    ): FoodParseResult {
        val trimmed = input.trim()
        if (trimmed.isBlank()) {
            return FoodParseResult(items = emptyList(), usedOfflineFallback = false)
        }

        // Stage 1: Deterministic local saved_foods catalog matching first
        onStageChanged?.invoke(FoodParseStage.CHECKING_CATALOG)
        val catalog = savedFoodsOverride ?: savedFoodDao.getActiveOnce()
        val (localMatched, unmatchedSegments) = matchLocalCatalogSegments(
            query = trimmed,
            savedFoods = catalog,
            defaultMealType = defaultMealType,
            minScore = LOCAL_FIRST_MIN_SCORE
        )

        if (localMatched.isNotEmpty() && unmatchedSegments.isEmpty()) {
            Log.d(TAG, "parseText resolved 100% locally via saved_foods (${localMatched.size} item(s)); skipping Gemini")
            return FoodParseResult(
                items = localMatched,
                usedOfflineFallback = false,
                modelUsed = LOCAL_CATALOG_MODEL
            )
        }

        // Stage 2: Call Gemini only for unmatched segments (or full input if nothing matched locally)
        onStageChanged?.invoke(FoodParseStage.CALCULATING_AI)
        val aiQuery = if (unmatchedSegments.isNotEmpty()) unmatchedSegments.joinToString(", ") else trimmed
        val aiResult = aiModelRouter.generateText(
            role = AiTaskRole.FAST_TEXT,
            systemPrompt = TEXT_SYSTEM_PROMPT,
            userPrompt = "Parse food:\n$aiQuery",
            jsonMode = true,
            temperature = 0.1,
            maxOutputTokens = 1024,
            minimalThinking = true
        )

        if (aiResult.isSuccess) {
            val routed = aiResult.getOrThrow()
            val parsed = parseAiJson(
                rawText = routed.text,
                source = FoodLogSource.AI_TEXT,
                defaultMealType = defaultMealType
            )
            if (parsed.isNotEmpty()) {
                Log.d(TAG, "parseText succeeded via ${routed.modelUsed}: ${localMatched.size} local + ${parsed.size} AI item(s)")
                return FoodParseResult(
                    items = localMatched + parsed,
                    usedOfflineFallback = false,
                    modelUsed = routed.modelUsed
                )
            }
            Log.w(TAG, "parseText JSON parsed 0 items from ${routed.modelUsed}; snippet=${routed.text.take(200)}")
        } else {
            Log.w(TAG, "parseText router failed: ${aiResult.exceptionOrNull()?.message}")
        }

        // Offline / error fallback via fuzzy search over personal saved_foods catalog
        val fallbackForUnmatched = if (unmatchedSegments.isNotEmpty()) {
            offlineFuzzySearch(
                query = unmatchedSegments.joinToString(", "),
                savedFoods = catalog,
                defaultMealType = defaultMealType
            )
        } else {
            offlineFuzzySearch(
                query = trimmed,
                savedFoods = catalog,
                defaultMealType = defaultMealType
            )
        }
        val combined = localMatched + fallbackForUnmatched
        return FoodParseResult(
            items = combined,
            usedOfflineFallback = true,
            warning = aiResult.exceptionOrNull()?.message
        )
    }

    suspend fun parseVision(
        imageParts: List<Pair<String, ByteArray>>,
        userHint: String? = null,
        defaultMealType: MealType? = null,
        savedFoodsOverride: List<SavedFoodEntity>? = null
    ): FoodParseResult {
        if (imageParts.isEmpty()) {
            return if (!userHint.isNullOrBlank()) {
                parseText(userHint, defaultMealType, savedFoodsOverride)
            } else {
                FoodParseResult(items = emptyList(), usedOfflineFallback = false, warning = "No image provided")
            }
        }

        val instruction = buildString {
            append(VISION_INSTRUCTION)
            if (!userHint.isNullOrBlank()) {
                append("\nUser note / portion hint: ").append(userHint.trim())
            }
        }

        val totalBytes = imageParts.sumOf { it.second.size }
        val mimes = imageParts.joinToString(",") { it.first }
        Log.d(TAG, "parseVision calling AiModelRouter(VISION_OCR): parts=${imageParts.size}, mimes=$mimes, bytes=$totalBytes")

        val aiResult = aiModelRouter.generateVision(
            role = AiTaskRole.VISION_OCR,
            imageParts = imageParts,
            instruction = instruction,
            jsonMode = true
        )

        var parseFailureReason: String? = null
        if (aiResult.isSuccess) {
            val routed = aiResult.getOrThrow()
            val parsed = parseAiJson(
                rawText = routed.text,
                source = FoodLogSource.AI_VISION,
                defaultMealType = defaultMealType
            )
            if (parsed.isNotEmpty()) {
                Log.d(TAG, "parseVision succeeded via ${routed.modelUsed}: ${parsed.size} item(s)")
                return FoodParseResult(
                    items = parsed,
                    usedOfflineFallback = false,
                    modelUsed = routed.modelUsed
                )
            }
            parseFailureReason = "AI (${routed.modelUsed}) returned no food items"
            Log.w(TAG, "parseVision JSON parsed 0 items from ${routed.modelUsed}; snippet=${routed.text.take(240)}")
        } else {
            val errMsg = aiResult.exceptionOrNull()?.message ?: "Vision AI request failed"
            parseFailureReason = errMsg
            Log.w(TAG, "parseVision router failed: $errMsg")
        }

        if (!userHint.isNullOrBlank()) {
            val catalog = savedFoodsOverride ?: savedFoodDao.getActiveOnce()
            val fallbackItems = offlineFuzzySearch(
                query = userHint,
                savedFoods = catalog,
                defaultMealType = defaultMealType
            )
            return FoodParseResult(
                items = fallbackItems,
                usedOfflineFallback = true,
                warning = parseFailureReason
            )
        }

        return FoodParseResult(
            items = emptyList(),
            usedOfflineFallback = true,
            warning = parseFailureReason ?: "Could not parse food from image"
        )
    }

    suspend fun suggestMealsWithAi(
        remainingKcal: Double,
        remainingProteinG: Double,
        remainingFatG: Double,
        remainingCarbsG: Double,
        remainingFiberG: Double,
        nextMealSlot: MealType,
        isTrainingDay: Boolean,
        isLateNight: Boolean,
        isUk: Boolean
    ): Result<List<MealSuggestion>> = runCatching {
        val lang = if (isUk) "Ukrainian" else "English"
        val userPrompt = buildString {
            appendLine("Suggest 3 concrete meal or snack ideas in $lang tailored to these remaining daily macros:")
            appendLine("- Remaining kcal: ${remainingKcal.coerceAtLeast(0.0).roundToInt()} kcal")
            appendLine("- Remaining protein: ${remainingProteinG.coerceAtLeast(0.0).roundToInt()} g")
            appendLine("- Remaining fat: ${remainingFatG.coerceAtLeast(0.0).roundToInt()} g")
            appendLine("- Remaining carbs: ${remainingCarbsG.coerceAtLeast(0.0).roundToInt()} g")
            appendLine("- Remaining fiber: ${remainingFiberG.coerceAtLeast(0.0).roundToInt()} g")
            appendLine("- Meal slot: ${nextMealSlot.name}")
            appendLine("- Training day: $isTrainingDay")
            appendLine("- Late night (>=21:00): $isLateNight")
            if (isLateNight) {
                appendLine("Keep options light, easy to digest, or slow-protein focused (<=320 kcal each).")
            }
        }

        val routed = aiModelRouter.generateText(
            role = AiTaskRole.FAST_TEXT,
            systemPrompt = MEAL_IDEAS_SYSTEM_PROMPT,
            userPrompt = userPrompt,
            jsonMode = true,
            temperature = 0.45,
            maxOutputTokens = 1024,
            minimalThinking = true
        ).getOrThrow()

        val ideas = parseAiMealIdeasJson(
            rawText = routed.text,
            defaultMealType = nextMealSlot,
            isUk = isUk
        )
        if (ideas.isEmpty()) {
            error(if (isUk) "ШІ не зміг підібрати ідеї страв. Спробуйте ще раз." else "AI returned no meal ideas. Please try again.")
        }
        ideas.take(3)
    }

    companion object {
        private const val TAG = "FoodAiParser"
        const val LOCAL_CATALOG_MODEL = "local_catalog"
        const val LOCAL_FIRST_MIN_SCORE = 0.80
        private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }
        private val NUMBER_TOKEN_REGEX = Regex("""-?\d+(?:[.,]\d+)?""")

        private val SEGMENT_SPLIT_REGEX = Regex("""[,;+\n]|\s+(?:і|та|and)\s+""", RegexOption.IGNORE_CASE)
        private val GRAMS_REGEX = Regex("""(\d+(?:[.,]\d+)?)\s*(?:g|gr|grams|г|гр|мл|ml)\b""", RegexOption.IGNORE_CASE)
        private val MULTIPLIER_REGEX = Regex("""^\s*(\d+(?:[.,]\d+)?)\s*[xх×*]\s*""", RegexOption.IGNORE_CASE)
        private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{Nd}\s]+""")

        private const val TEXT_SYSTEM_PROMPT = """Sports nutrition parser (UK/EN). Return ONLY compact JSON (no markdown):
{"items":[{"name":"string","name_uk":"Українська назва","name_en":"English name","grams":150,"kcal":248,"protein_g":46.5,"fat_g":5.4,"carbs_g":0,"fiber_g":0,"caffeine_mg":0,"meal_type":"BREAKFAST|LUNCH|DINNER|SNACK|null","confidence":0.9}]}
Rules: ALWAYS provide BOTH name_uk (natural Ukrainian) and name_en (natural English) even for English-only inputs. Set caffeine_mg to realistic integer mg for caffeinated drinks/foods (espresso ~64-75, americano ~95, cappuccino/latte ~75, black tea ~50, green tea ~30, cola 330ml ~33, energy drink 250ml ~80, dark chocolate 70% 25g ~20), or 0 for non-caffeinated foods. grams>0, macros>=0, kcal~=4*protein_g+4*carbs_g+9*fat_g."""

        private const val VISION_INSTRUCTION = """You are a precise sports nutrition vision parser supporting Ukrainian and English.
Analyze the provided image carefully and handle BOTH cases:
Case A — Cooked meal / plate / bowl / food / drink photo:
- Identify every distinct food/drink item visible and estimate realistic cooked/as-eaten weight in grams (or ml for drinks), macronutrients, and caffeine_mg.

Case B — Packaged food/drink product (front-of-package OR nutrition facts / КБЖУ / Поживна цінність label):
- Extract the product name AND ALWAYS provide BOTH "name_uk" (natural Ukrainian translation/adaptation) and "name_en" (English name), even when scanning English-only packaging!
- If a per-100g nutrition table (КБЖУ / на 100 г / per 100g) is visible, read exact kcal, protein_g, fat_g, carbs_g, fiber_g.
- If a net weight / package weight or serving size is also clearly visible, scale macros and caffeine_mg to that weight and set "grams" to that weight.
- If ONLY a per-100g table is visible and total net weight is NOT shown, set "grams": 100.0 and return the exact per-100g values (NEVER fail or return empty just because total grams is missing).
- If only the front of the package is visible without a nutrition table, identify the packaged food/drink product and estimate realistic macros and caffeine_mg for the visible net weight (or 100.0g if unknown).

Return ONLY valid JSON matching this exact schema (no markdown fences, no commentary):
{
  "items": [
    {
      "name": "string",
      "name_uk": "Українська назва продукту",
      "name_en": "English product name",
      "grams": 100.0,
      "kcal": 250.0,
      "protein_g": 20.0,
      "fat_g": 8.0,
      "carbs_g": 24.0,
      "fiber_g": 3.0,
      "caffeine_mg": 0,
      "meal_type": null,
      "confidence": 0.85
    }
  ]
}
Rules:
- ALWAYS populate both "name_uk" and "name_en" for every item.
- All numeric fields must be non-negative JSON numbers (default fiber_g to 0.0 and caffeine_mg to 0 if absent).
- Estimate realistic caffeine_mg for coffee, espresso, latte, tea, cola, energy drinks, pre-workouts, matcha, and dark chocolate; use 0 for non-caffeinated foods.
- grams must be > 0 (default to 100.0 if unknown)."""

        private const val MEAL_IDEAS_SYSTEM_PROMPT = """You are a practical sports nutrition assistant supporting Ukrainian and English.
Suggest 2 to 3 realistic, easy-to-prepare single-serving meals or snacks that fit the user's remaining macros and meal slot.
Keep strictly objective wellness tone, no medical advice.
Return ONLY valid JSON matching this exact schema (no markdown fences, no commentary):
{
  "ideas": [
    {
      "name": "string (concise meal name in requested language)",
      "reason": "string (short 1-sentence reason in requested language)",
      "grams": 220.0,
      "kcal": 340.0,
      "protein_g": 34.0,
      "fat_g": 8.0,
      "carbs_g": 32.0,
      "fiber_g": 4.0
    }
  ]
}
Rules:
- All numeric fields must be non-negative JSON numbers.
- grams must be > 0.
- Keep kcal consistent with 4*protein_g + 4*carbs_g + 9*fat_g."""

        fun parseAiMealIdeasJson(
            rawText: String,
            defaultMealType: MealType,
            isUk: Boolean
        ): List<MealSuggestion> {
            val cleaned = stripMarkdownFences(rawText)
            if (cleaned.isBlank()) return emptyList()

            val element = runCatching {
                val candidate = extractJsonContainer(cleaned)
                lenientJson.parseToJsonElement(candidate)
            }.getOrNull() ?: return emptyList()

            val nodes: List<JsonObject> = when (element) {
                is JsonArray -> element.mapNotNull { it as? JsonObject }
                is JsonObject -> {
                    val arr = element["ideas"] as? JsonArray
                        ?: element["items"] as? JsonArray
                        ?: element["meals"] as? JsonArray
                    arr?.mapNotNull { it as? JsonObject }.orEmpty()
                }
                else -> emptyList()
            }

            return nodes.mapIndexedNotNull { idx, obj ->
                val name = (obj.str("name") ?: obj.str("title"))
                    ?.let(::normalizeFoodName)
                    ?.takeIf { it.isNotBlank() }
                    ?: return@mapIndexedNotNull null
                val reason = (obj.str("reason") ?: obj.str("note") ?: obj.str("description"))?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: if (isUk) "Підібрано під залишок дня" else "Tailored to remaining daily macros"
                val grams = (obj.dbl("grams") ?: obj.dbl("weight_g") ?: 180.0).coerceAtLeast(10.0)
                val protein = (obj.dbl("protein_g") ?: obj.dbl("proteinG") ?: obj.dbl("protein") ?: 0.0).coerceAtLeast(0.0)
                val fat = (obj.dbl("fat_g") ?: obj.dbl("fatG") ?: obj.dbl("fat") ?: 0.0).coerceAtLeast(0.0)
                val carbs = (obj.dbl("carbs_g") ?: obj.dbl("carbsG") ?: obj.dbl("carbs") ?: 0.0).coerceAtLeast(0.0)
                val fiber = (obj.dbl("fiber_g") ?: obj.dbl("fiberG") ?: obj.dbl("fiber") ?: 0.0).coerceAtLeast(0.0)
                val rawKcal = obj.dbl("kcal") ?: obj.dbl("calories")
                val kcal = (rawKcal ?: (protein * 4.0 + carbs * 4.0 + fat * 9.0)).coerceAtLeast(0.0)

                MealSuggestion(
                    id = "ai_idea_$idx",
                    nameUk = name,
                    nameEn = name,
                    reasonUk = reason,
                    reasonEn = reason,
                    grams = round1(grams),
                    kcal = round1(kcal),
                    proteinG = round1(protein),
                    fatG = round1(fat),
                    carbsG = round1(carbs),
                    fiberG = round1(fiber),
                    mealType = defaultMealType,
                    fromCatalog = false,
                    savedFoodId = null,
                    isAiIdea = true,
                    tags = buildList {
                        add(MealSuggestionTag.AI_IDEA)
                        if (protein >= 20.0) add(MealSuggestionTag.HIGH_PROTEIN)
                    }
                )
            }
        }

        /**
         * Pure-Kotlin parser for Gemini JSON responses (tolerates markdown fences, bare arrays,
         * and snake_case or camelCase keys).
         */
        fun parseAiJson(
            rawText: String,
            source: FoodLogSource = FoodLogSource.AI_TEXT,
            defaultMealType: MealType? = null
        ): List<ParsedFoodItem> {
            val cleaned = stripMarkdownFences(rawText)
            if (cleaned.isBlank()) return emptyList()

            val element = runCatching {
                val candidate = extractJsonContainer(cleaned)
                lenientJson.parseToJsonElement(candidate)
            }.onFailure { err ->
                Log.w(TAG, "parseAiJson failed to parse JSON: ${err.message}")
            }.getOrNull() ?: return emptyList()

            val nodes: List<JsonObject> = when (element) {
                is JsonArray -> element.mapNotNull { it as? JsonObject }
                is JsonObject -> {
                    val arr = element["items"] as? JsonArray ?: element["foods"] as? JsonArray
                    when {
                        arr != null -> arr.mapNotNull { it as? JsonObject }
                        element.str("name") != null || element.str("product_name") != null || element.str("title") != null -> listOf(element)
                        else -> emptyList()
                    }
                }
                else -> emptyList()
            }

            return nodes.mapNotNull { obj ->
                val rawNameUk = (obj.str("name_uk") ?: obj.str("nameUk"))?.let(::normalizeFoodName)?.takeIf { it.isNotBlank() }
                val rawNameEn = (obj.str("name_en") ?: obj.str("nameEn"))?.let(::normalizeFoodName)?.takeIf { it.isNotBlank() }
                val fallbackName = (obj.str("name") ?: obj.str("product_name") ?: obj.str("title"))
                    ?.let(::normalizeFoodName)
                    ?.takeIf { it.isNotBlank() }
                val name = fallbackName ?: rawNameUk ?: rawNameEn ?: return@mapNotNull null
                val nameUk = rawNameUk ?: name
                val nameEn = rawNameEn ?: name
                val grams = (obj.dbl("grams") ?: obj.dbl("weight_g") ?: obj.dbl("serving_g") ?: obj.dbl("net_weight_g"))
                    ?.takeIf { it > 0.0 }
                    ?: 100.0
                val protein = (obj.dbl("protein_g") ?: obj.dbl("proteinG") ?: obj.dbl("protein") ?: obj.dbl("protein_per_100g") ?: 0.0)
                    .coerceAtLeast(0.0)
                val fat = (obj.dbl("fat_g") ?: obj.dbl("fatG") ?: obj.dbl("fat") ?: obj.dbl("fat_per_100g") ?: 0.0)
                    .coerceAtLeast(0.0)
                val carbs = (obj.dbl("carbs_g") ?: obj.dbl("carbsG") ?: obj.dbl("carbs") ?: obj.dbl("carbs_per_100g") ?: 0.0)
                    .coerceAtLeast(0.0)
                val fiber = (obj.dbl("fiber_g") ?: obj.dbl("fiberG") ?: obj.dbl("fiber") ?: obj.dbl("fiber_per_100g") ?: 0.0)
                    .coerceAtLeast(0.0)
                val caffeineMg = (obj.dbl("caffeine_mg") ?: obj.dbl("caffeineMg") ?: obj.dbl("caffeine") ?: 0.0)
                    .coerceIn(0.0, 2000.0)
                    .roundToInt()
                val rawKcal = obj.dbl("kcal") ?: obj.dbl("calories") ?: obj.dbl("kcal_per_100g")
                val kcal = (rawKcal ?: (protein * 4.0 + carbs * 4.0 + fat * 9.0)).coerceAtLeast(0.0)
                val mealType = (obj.str("meal_type") ?: obj.str("mealType"))
                    ?.uppercase()
                    ?.let { runCatching { MealType.valueOf(it) }.getOrNull() }
                    ?: defaultMealType
                val confidence = (obj.dbl("confidence") ?: 0.85).coerceIn(0.1, 1.0)

                ParsedFoodItem(
                    name = name,
                    grams = round1(grams),
                    kcal = round1(kcal),
                    proteinG = round1(protein),
                    fatG = round1(fat),
                    carbsG = round1(carbs),
                    fiberG = round1(fiber),
                    caffeineMg = caffeineMg,
                    nameUk = nameUk,
                    nameEn = nameEn,
                    mealType = mealType,
                    source = source,
                    matchedSavedFoodId = null,
                    confidence = confidence
                )
            }
        }

        /**
         * Splits [query] into segments and matches high-confidence hits against [savedFoods],
         * returning `(matchedItems, unmatchedRawSegments)`.
         */
        fun matchLocalCatalogSegments(
            query: String,
            savedFoods: List<SavedFoodEntity>,
            defaultMealType: MealType? = null,
            minScore: Double = LOCAL_FIRST_MIN_SCORE
        ): Pair<List<ParsedFoodItem>, List<String>> {
            val active = savedFoods.filter { it.deletedAt == null }
            val segments = SEGMENT_SPLIT_REGEX.split(query)
                .map { it.trim() }
                .filter { it.isNotBlank() }
            if (segments.isEmpty()) return emptyList<ParsedFoodItem>() to emptyList()
            if (active.isEmpty()) return emptyList<ParsedFoodItem>() to segments

            val matched = mutableListOf<ParsedFoodItem>()
            val unmatched = mutableListOf<String>()
            for (seg in segments) {
                val gramsMatch = GRAMS_REGEX.find(seg)
                val explicitGrams = gramsMatch?.groupValues?.getOrNull(1)
                    ?.replace(',', '.')
                    ?.toDoubleOrNull()
                    ?.takeIf { it > 0.0 }

                val multMatch = MULTIPLIER_REGEX.find(seg)
                val multiplier = multMatch?.groupValues?.getOrNull(1)
                    ?.replace(',', '.')
                    ?.toDoubleOrNull()
                    ?.takeIf { it > 0.0 }

                var cleanedQuery = seg
                if (gramsMatch != null) cleanedQuery = cleanedQuery.replace(gramsMatch.value, " ")
                if (multMatch != null) cleanedQuery = cleanedQuery.replace(multMatch.value, " ")
                cleanedQuery = normalize(cleanedQuery)
                if (cleanedQuery.isBlank()) continue

                val best = active
                    .map { food ->
                        val candidates = listOf(food.name, food.nameUk, food.nameEn)
                            .map(::normalize)
                            .filter { it.isNotBlank() }
                            .distinct()
                        val bestScore = candidates.maxOfOrNull { fuzzyScore(cleanedQuery, it) } ?: 0.0
                        food to bestScore
                    }
                    .maxWithOrNull(
                        compareBy<Pair<SavedFoodEntity, Double>> { it.second }
                            .thenBy { it.first.useCount }
                    )

                if (best != null && best.second >= minScore) {
                    val food = best.first
                    val grams = when {
                        explicitGrams != null -> explicitGrams
                        multiplier != null -> food.defaultGrams * multiplier
                        else -> food.defaultGrams
                    }.coerceAtLeast(1.0)
                    val factor = grams / 100.0
                    val primaryName = normalizeFoodName(food.name).ifBlank { food.name.trim() }
                    matched += ParsedFoodItem(
                        name = primaryName,
                        grams = round1(grams),
                        kcal = round1(food.kcalPer100g * factor),
                        proteinG = round1(food.proteinPer100g * factor),
                        fatG = round1(food.fatPer100g * factor),
                        carbsG = round1(food.carbsPer100g * factor),
                        fiberG = round1(food.fiberPer100g * factor),
                        caffeineMg = (food.caffeineMg * factor).roundToInt().coerceAtLeast(0),
                        nameUk = food.nameUk.ifBlank { primaryName },
                        nameEn = food.nameEn.ifBlank { primaryName },
                        mealType = defaultMealType,
                        source = FoodLogSource.CATALOG,
                        matchedSavedFoodId = food.id,
                        confidence = round2(best.second.coerceIn(0.45, 0.99))
                    )
                } else {
                    unmatched += seg
                }
            }
            return matched to unmatched
        }

        /**
         * Offline fuzzy search over the user's personal `saved_foods` catalog.
         * Splits multi-item natural language phrases, extracts gram quantities (e.g. "200г гречки, 150g chicken"),
         * and scales macros proportionally from `per100g`.
         */
        fun offlineFuzzySearch(
            query: String,
            savedFoods: List<SavedFoodEntity>,
            defaultMealType: MealType? = null,
            minScore: Double = 0.45
        ): List<ParsedFoodItem> = matchLocalCatalogSegments(
            query = query,
            savedFoods = savedFoods,
            defaultMealType = defaultMealType,
            minScore = minScore
        ).first

        internal fun fuzzyScore(queryNorm: String, candidateNorm: String): Double {
            if (queryNorm.isBlank() || candidateNorm.isBlank()) return 0.0
            if (queryNorm == candidateNorm) return 1.0
            if (candidateNorm.contains(queryNorm)) {
                return (0.82 + 0.15 * (queryNorm.length.toDouble() / candidateNorm.length)).coerceAtMost(0.97)
            }
            if (queryNorm.contains(candidateNorm)) {
                return (0.78 + 0.15 * (candidateNorm.length.toDouble() / queryNorm.length)).coerceAtMost(0.95)
            }

            val qTokens = queryNorm.split(' ').filter { it.length >= 2 }
            val cTokens = candidateNorm.split(' ').filter { it.length >= 2 }
            if (qTokens.isEmpty() || cTokens.isEmpty()) {
                return levenshteinSimilarity(queryNorm, candidateNorm)
            }

            val tokenScores = qTokens.map { qt ->
                cTokens.maxOf { ct ->
                    when {
                        ct == qt -> 1.0
                        ct.startsWith(qt) || qt.startsWith(ct) -> 0.88
                        else -> levenshteinSimilarity(qt, ct)
                    }
                }
            }
            val tokenAvg = tokenScores.average()
            val wholeSim = levenshteinSimilarity(queryNorm, candidateNorm)
            return max(tokenAvg, wholeSim)
        }

        private fun levenshteinSimilarity(a: String, b: String): Double {
            val maxLen = max(a.length, b.length)
            if (maxLen == 0) return 1.0
            val dist = levenshteinDistance(a, b)
            return (1.0 - dist.toDouble() / maxLen.toDouble()).coerceIn(0.0, 1.0)
        }

        private fun levenshteinDistance(a: String, b: String): Int {
            val m = a.length
            val n = b.length
            var prev = IntArray(n + 1) { it }
            var curr = IntArray(n + 1)
            for (i in 1..m) {
                curr[0] = i
                for (j in 1..n) {
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    curr[j] = min(
                        min(curr[j - 1] + 1, prev[j] + 1),
                        prev[j - 1] + cost
                    )
                }
                val tmp = prev
                prev = curr
                curr = tmp
            }
            return prev[n]
        }

        private fun normalize(raw: String): String =
            NON_ALNUM_REGEX.replace(raw.lowercase(), " ")
                .trim()
                .replace(Regex("\\s+"), " ")

        private fun extractJsonContainer(text: String): String {
            val objStart = text.indexOf('{')
            val arrStart = text.indexOf('[')
            val useArray = arrStart >= 0 && (objStart < 0 || arrStart < objStart)
            return if (useArray) {
                val end = text.lastIndexOf(']')
                if (end > arrStart) text.substring(arrStart, end + 1) else text
            } else if (objStart >= 0) {
                val end = text.lastIndexOf('}')
                if (end > objStart) text.substring(objStart, end + 1) else text
            } else {
                text
            }
        }

        private fun stripMarkdownFences(rawText: String): String {
            val trimmed = rawText.trim()
            val fenceRegex = Regex("""```(?:json)?\s*([\s\S]*?)```""", RegexOption.IGNORE_CASE)
            val fencedMatch = fenceRegex.find(trimmed)
            return (fencedMatch?.groupValues?.getOrNull(1) ?: trimmed).trim()
        }

        private fun JsonObject.str(key: String): String? =
            (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

        private fun JsonObject.dbl(key: String): Double? {
            val prim = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull } ?: return null
            prim.doubleOrNull?.let { return it }
            val raw = prim.contentOrNull?.trim().orEmpty()
            if (raw.isBlank()) return null
            return NUMBER_TOKEN_REGEX.find(raw)?.value?.replace(',', '.')?.toDoubleOrNull()
        }

        private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
        private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
    }
}
