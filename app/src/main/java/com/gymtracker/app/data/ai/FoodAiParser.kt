package com.gymtracker.app.data.ai

import com.gymtracker.app.data.db.FoodLogSource
import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.data.db.SavedFoodDao
import com.gymtracker.app.data.db.SavedFoodEntity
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
    val mealType: MealType? = null,
    val source: FoodLogSource = FoodLogSource.AI_TEXT,
    val matchedSavedFoodId: Long? = null,
    val confidence: Double = 0.85
)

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
        savedFoodsOverride: List<SavedFoodEntity>? = null
    ): FoodParseResult {
        val trimmed = input.trim()
        if (trimmed.isBlank()) {
            return FoodParseResult(items = emptyList(), usedOfflineFallback = false)
        }

        val aiResult = aiModelRouter.generateText(
            role = AiTaskRole.FAST_TEXT,
            systemPrompt = TEXT_SYSTEM_PROMPT,
            userPrompt = "Parse this food entry into JSON items:\n$trimmed",
            jsonMode = true,
            temperature = 0.1,
            maxOutputTokens = 1024
        )

        if (aiResult.isSuccess) {
            val routed = aiResult.getOrThrow()
            val parsed = parseAiJson(
                rawText = routed.text,
                source = FoodLogSource.AI_TEXT,
                defaultMealType = defaultMealType
            )
            if (parsed.isNotEmpty()) {
                return FoodParseResult(
                    items = parsed,
                    usedOfflineFallback = false,
                    modelUsed = routed.modelUsed
                )
            }
        }

        // Offline / error fallback via fuzzy search over personal saved_foods catalog
        val catalog = savedFoodsOverride ?: savedFoodDao.getActiveOnce()
        val fallbackItems = offlineFuzzySearch(
            query = trimmed,
            savedFoods = catalog,
            defaultMealType = defaultMealType
        )
        return FoodParseResult(
            items = fallbackItems,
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

        val aiResult = aiModelRouter.generateVision(
            role = AiTaskRole.VISION_OCR,
            imageParts = imageParts,
            instruction = instruction,
            jsonMode = true
        )

        if (aiResult.isSuccess) {
            val routed = aiResult.getOrThrow()
            val parsed = parseAiJson(
                rawText = routed.text,
                source = FoodLogSource.AI_VISION,
                defaultMealType = defaultMealType
            )
            if (parsed.isNotEmpty()) {
                return FoodParseResult(
                    items = parsed,
                    usedOfflineFallback = false,
                    modelUsed = routed.modelUsed
                )
            }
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
                warning = aiResult.exceptionOrNull()?.message
            )
        }

        return FoodParseResult(
            items = emptyList(),
            usedOfflineFallback = true,
            warning = aiResult.exceptionOrNull()?.message ?: "Could not parse food from image"
        )
    }

    companion object {
        private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

        private val SEGMENT_SPLIT_REGEX = Regex("""[,;+\n]|\s+(?:і|та|and)\s+""", RegexOption.IGNORE_CASE)
        private val GRAMS_REGEX = Regex("""(\d+(?:[.,]\d+)?)\s*(?:g|gr|grams|г|гр|мл|ml)\b""", RegexOption.IGNORE_CASE)
        private val MULTIPLIER_REGEX = Regex("""^\s*(\d+(?:[.,]\d+)?)\s*[xх×*]\s*""", RegexOption.IGNORE_CASE)
        private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{Nd}\s]+""")

        private const val TEXT_SYSTEM_PROMPT = """You are a precise sports nutrition parser supporting Ukrainian and English.
Extract every food item from the user's input and estimate realistic cooked/as-eaten weight in grams and macronutrients.
Return ONLY valid JSON matching this exact schema (no markdown, no prose):
{
  "items": [
    {
      "name": "string (concise food name in the same language as input)",
      "grams": 150.0,
      "kcal": 248.0,
      "protein_g": 46.5,
      "fat_g": 5.4,
      "carbs_g": 0.0,
      "fiber_g": 0.0,
      "meal_type": "BREAKFAST|LUNCH|DINNER|SNACK or null",
      "confidence": 0.9
    }
  ]
}
Rules:
- All numeric fields must be non-negative numbers.
- grams must be > 0.
- Keep kcal consistent with 4*protein_g + 4*carbs_g + 9*fat_g (within ~15%)."""

        private const val VISION_INSTRUCTION = """Analyze the provided food photo or nutrition facts label (Ukrainian or English).
If it is a plated meal, identify each distinct food item and estimate portion grams and macros.
If it is a packaged nutrition label, extract the product name and macros for the serving size (or 100g if serving size is not stated).
Return ONLY valid JSON matching this exact schema:
{
  "items": [
    {
      "name": "string",
      "grams": 100.0,
      "kcal": 250.0,
      "protein_g": 20.0,
      "fat_g": 8.0,
      "carbs_g": 24.0,
      "fiber_g": 3.0,
      "meal_type": null,
      "confidence": 0.85
    }
  ]
}"""

        /**
         * Pure-Kotlin parser for Gemini JSON responses (tolerates markdown fences, bare arrays,
         * and snake_case or camelCase keys).
         */
        fun parseAiJson(
            rawText: String,
            source: FoodLogSource = FoodLogSource.AI_TEXT,
            defaultMealType: MealType? = null
        ): List<ParsedFoodItem> {
            val cleaned = rawText.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            if (cleaned.isBlank()) return emptyList()

            val element = runCatching {
                val candidate = extractJsonContainer(cleaned)
                lenientJson.parseToJsonElement(candidate)
            }.getOrNull() ?: return emptyList()

            val array: JsonArray = when (element) {
                is JsonArray -> element
                is JsonObject -> element["items"] as? JsonArray
                    ?: element["foods"] as? JsonArray
                    ?: return emptyList()
                else -> return emptyList()
            }

            return array.mapNotNull { node ->
                val obj = node as? JsonObject ?: return@mapNotNull null
                val name = obj.str("name")?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val grams = (obj.dbl("grams") ?: obj.dbl("weight_g") ?: 100.0).coerceAtLeast(1.0)
                val protein = (obj.dbl("protein_g") ?: obj.dbl("proteinG") ?: obj.dbl("protein") ?: 0.0).coerceAtLeast(0.0)
                val fat = (obj.dbl("fat_g") ?: obj.dbl("fatG") ?: obj.dbl("fat") ?: 0.0).coerceAtLeast(0.0)
                val carbs = (obj.dbl("carbs_g") ?: obj.dbl("carbsG") ?: obj.dbl("carbs") ?: 0.0).coerceAtLeast(0.0)
                val fiber = (obj.dbl("fiber_g") ?: obj.dbl("fiberG") ?: obj.dbl("fiber") ?: 0.0).coerceAtLeast(0.0)
                val rawKcal = obj.dbl("kcal") ?: obj.dbl("calories")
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
                    mealType = mealType,
                    source = source,
                    matchedSavedFoodId = null,
                    confidence = confidence
                )
            }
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
        ): List<ParsedFoodItem> {
            val active = savedFoods.filter { it.deletedAt == null }
            if (query.isBlank() || active.isEmpty()) return emptyList()

            val segments = SEGMENT_SPLIT_REGEX.split(query)
                .map { it.trim() }
                .filter { it.isNotBlank() }

            val results = mutableListOf<ParsedFoodItem>()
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
                    .map { food -> food to fuzzyScore(cleanedQuery, normalize(food.name)) }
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
                    results += ParsedFoodItem(
                        name = food.name,
                        grams = round1(grams),
                        kcal = round1(food.kcalPer100g * factor),
                        proteinG = round1(food.proteinPer100g * factor),
                        fatG = round1(food.fatPer100g * factor),
                        carbsG = round1(food.carbsPer100g * factor),
                        fiberG = round1(food.fiberPer100g * factor),
                        mealType = defaultMealType,
                        source = FoodLogSource.CATALOG,
                        matchedSavedFoodId = food.id,
                        confidence = round2(best.second.coerceIn(0.45, 0.99))
                    )
                }
            }
            return results
        }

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

        private fun JsonObject.str(key: String): String? =
            (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

        private fun JsonObject.dbl(key: String): Double? =
            (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull

        private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
        private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
    }
}
