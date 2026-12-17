package com.gymtracker.app.ui.nutrition

import com.gymtracker.app.data.ai.GeminiHttpException
import com.gymtracker.app.data.ai.ParsedFoodItem
import com.gymtracker.app.data.db.FoodLogSource
import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.data.db.SavedFoodEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.SocketTimeoutException
import java.time.LocalTime

class NutritionViewModelTest {

    @Test
    fun `draft scaledToGrams scales all macros proportionally`() {
        val draft = NutritionDraftItem(
            name = "Chicken breast",
            grams = 100.0,
            kcal = 165.0,
            proteinG = 31.0,
            fatG = 3.6,
            carbsG = 0.0,
            fiberG = 0.0,
            mealType = MealType.LUNCH,
            source = FoodLogSource.AI_TEXT
        )

        val scaled = draft.scaledToGrams(200.0)
        assertEquals(200.0, scaled.grams, 0.01)
        assertEquals(330.0, scaled.kcal, 0.01)
        assertEquals(62.0, scaled.proteinG, 0.01)
        assertEquals(7.2, scaled.fatG, 0.01)
        assertEquals(0.0, scaled.carbsG, 0.01)
    }

    @Test
    fun `scaleSavedFoodMacros computes accurate gram scaling from per 100g`() {
        val saved = SavedFoodEntity(
            id = 7L,
            name = "Buckwheat",
            defaultGrams = 150.0,
            kcalPer100g = 110.0,
            proteinPer100g = 4.2,
            fatPer100g = 1.1,
            carbsPer100g = 21.3,
            fiberPer100g = 2.7
        )

        val preview = NutritionViewModel.scaleSavedFoodMacros(saved, 250.0)
        assertEquals(250.0, preview.grams, 0.01)
        assertEquals(275.0, preview.kcal, 0.01)
        assertEquals(10.5, preview.proteinG, 0.01)
        assertEquals(2.8, preview.fatG, 0.1)
        assertEquals(53.3, preview.carbsG, 0.1)
        assertEquals(6.8, preview.fiberG, 0.1)
    }

    @Test
    fun `defaultMealTypeForTime maps waking day windows cleanly`() {
        assertEquals(MealType.BREAKFAST, NutritionViewModel.defaultMealTypeForTime(LocalTime.of(8, 30)))
        assertEquals(MealType.LUNCH, NutritionViewModel.defaultMealTypeForTime(LocalTime.of(13, 0)))
        assertEquals(MealType.DINNER, NutritionViewModel.defaultMealTypeForTime(LocalTime.of(19, 15)))
        assertEquals(MealType.SNACK, NutritionViewModel.defaultMealTypeForTime(LocalTime.of(22, 45)))
        assertEquals(MealType.SNACK, NutritionViewModel.defaultMealTypeForTime(LocalTime.of(1, 30)))
    }

    @Test
    fun `draft round-trip with ParsedFoodItem preserves meal fallback and source`() {
        val parsed = ParsedFoodItem(
            name = "  Oatmeal  ",
            grams = 80.0,
            kcal = 296.0,
            proteinG = 10.4,
            fatG = 5.2,
            carbsG = 52.0,
            fiberG = 8.0,
            mealType = null,
            source = FoodLogSource.AI_VISION,
            matchedSavedFoodId = 42L
        )
        val draft = NutritionDraftItem.fromParsed(parsed, fallbackMealType = MealType.BREAKFAST)
        assertEquals(MealType.BREAKFAST, draft.mealType)
        val back = draft.toParsedFoodItem()
        assertEquals("Oatmeal", back.name)
        assertEquals(MealType.BREAKFAST, back.mealType)
        assertEquals(FoodLogSource.AI_VISION, back.source)
        assertEquals(42L, back.matchedSavedFoodId)
    }

    @Test
    fun `decimal input helpers tolerate comma and dot`() {
        assertEquals(125.5, parseDoubleOrNull("125,5")!!, 0.001)
        assertEquals(-0.5, parseDoubleOrNull("-0.5")!!, 0.001)
        assertNull(parseDoubleOrNull("abc"))
        assertEquals("100", formatNumInput(100.0))
        assertEquals("12.5", formatNumInput(12.5))
        assertEquals("+0.25", formatSignedDecimal(0.25))
        assertEquals("-0.50", formatSignedDecimal(-0.5))
    }

    @Test
    fun `classifyAiError maps HTTP codes and network errors cleanly with compact hint`() {
        val invalidArg = NutritionViewModel.classifyAiError(
            GeminiHttpException(400, "Request contains an invalid argument.", "gemini-3.5-flash-lite")
        )
        assertEquals(NutritionAiErrorKind.INVALID_ARGUMENT, invalidArg.kind)
        assertEquals("gemini-3.5-flash-lite • HTTP 400", invalidArg.codeHint)

        val invalidKey = NutritionViewModel.classifyAiError(
            GeminiHttpException(400, "API_KEY_INVALID", "gemini-3.5-flash-lite")
        )
        assertEquals(NutritionAiErrorKind.API_KEY_INVALID, invalidKey.kind)

        val rateLimit = NutritionViewModel.classifyAiError(
            GeminiHttpException(429, "Quota exceeded", "gemini-3-flash")
        )
        assertEquals(NutritionAiErrorKind.RATE_LIMITED, rateLimit.kind)

        val timeout = NutritionViewModel.classifyAiError(SocketTimeoutException("Read timed out"))
        assertEquals(NutritionAiErrorKind.NETWORK_TIMEOUT, timeout.kind)

        val routerSummary = NutritionViewModel.classifyAiErrorMessage(
            "All 2 Gemini models failed for role FAST_TEXT: gemma-4-31b-it -> HTTP 400: Request contains an invalid argument. | gemini-3.5-flash-lite -> HTTP 400: Request contains an invalid argument."
        )
        assertEquals(NutritionAiErrorKind.INVALID_ARGUMENT, routerSummary.kind)
        assertEquals("gemini-3.5-flash-lite • HTTP 400", routerSummary.codeHint)
    }
}
