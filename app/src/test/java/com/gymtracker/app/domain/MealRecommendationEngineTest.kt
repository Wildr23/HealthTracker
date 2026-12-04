package com.gymtracker.app.domain

import com.gymtracker.app.data.ai.FoodAiParser
import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.data.db.SavedFoodEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class MealRecommendationEngineTest {

    @Test
    fun `protein deficit prioritizes lean high-protein options with exact gram portions`() {
        val plan = MealRecommendationEngine.recommend(
            MealRecommendationInput(
                remainingKcal = 420.0,
                remainingProteinG = 65.0,
                remainingFatG = 10.0,
                remainingCarbsG = 20.0,
                remainingFiberG = 5.0,
                targetKcal = 2400,
                targetProteinG = 180,
                currentTime = LocalTime.of(18, 0),
                isTrainingDay = false,
                savedFoods = emptyList()
            )
        )

        assertEquals(MealType.DINNER, plan.nextMealSlot)
        assertFalse(plan.isLateNight)
        assertEquals(MealHeadlineKind.PROTEIN_PRIORITY, plan.headlineKind)
        assertTrue(plan.suggestions.size in 2..3)
        val top = plan.suggestions.first()
        assertTrue("Top suggestion should deliver >=25g protein, got ${top.proteinG}", top.proteinG >= 25.0)
        assertTrue("Top suggestion should carry HIGH_PROTEIN tag", MealSuggestionTag.HIGH_PROTEIN in top.tags)
        assertTrue("Grams should be positive and 5g-aligned", top.grams >= 40.0 && top.grams.toInt() % 5 == 0)
    }

    @Test
    fun `late night slot selects snack with slow protein or light calories`() {
        val plan = MealRecommendationEngine.recommend(
            MealRecommendationInput(
                remainingKcal = 600.0,
                remainingProteinG = 40.0,
                remainingFatG = 25.0,
                remainingCarbsG = 60.0,
                remainingFiberG = 8.0,
                targetKcal = 2400,
                targetProteinG = 180,
                currentTime = LocalTime.of(22, 30),
                isTrainingDay = true,
                savedFoods = emptyList()
            )
        )

        assertEquals(MealType.SNACK, plan.nextMealSlot)
        assertTrue(plan.isLateNight)
        assertEquals(MealHeadlineKind.LATE_NIGHT_LIGHT, plan.headlineKind)
        assertTrue(plan.suggestions.size in 2..3)
        assertTrue(
            "Late-night suggestions should include slow protein or light snack",
            plan.suggestions.any {
                MealSuggestionTag.SLOW_PROTEIN in it.tags || MealSuggestionTag.LIGHT_SNACK in it.tags
            }
        )
        assertTrue(
            "Late-night suggestions should stay moderate in calories (<=360 kcal)",
            plan.suggestions.all { it.kcal <= 360.0 }
        )
    }

    @Test
    fun `training day with remaining carbs recommends carb-rich training fuel`() {
        val plan = MealRecommendationEngine.recommend(
            MealRecommendationInput(
                remainingKcal = 950.0,
                remainingProteinG = 30.0,
                remainingFatG = 25.0,
                remainingCarbsG = 120.0,
                remainingFiberG = 10.0,
                targetKcal = 2600,
                targetProteinG = 180,
                currentTime = LocalTime.of(13, 0),
                isTrainingDay = true,
                savedFoods = emptyList()
            )
        )

        assertEquals(MealType.LUNCH, plan.nextMealSlot)
        assertEquals(MealHeadlineKind.TRAINING_FUEL, plan.headlineKind)
        assertTrue(plan.suggestions.size in 2..3)
        assertTrue(
            "Training day plan should include TRAINING_CARBS tag",
            plan.suggestions.any { MealSuggestionTag.TRAINING_CARBS in it.tags }
        )
        assertTrue(
            "Top training suggestion should provide meaningful carbs (>=25g)",
            plan.suggestions.first().carbsG >= 25.0
        )
    }

    @Test
    fun `saved_foods catalog items matching macro need are prioritized over generic defaults`() {
        val catalog = listOf(
            SavedFoodEntity(
                id = 101L,
                name = "Філе індички домашнє",
                defaultGrams = 180.0,
                kcalPer100g = 115.0,
                proteinPer100g = 24.5,
                fatPer100g = 1.5,
                carbsPer100g = 0.0,
                fiberPer100g = 0.0,
                useCount = 8
            ),
            SavedFoodEntity(
                id = 102L,
                name = "Домашній сир 2%",
                defaultGrams = 200.0,
                kcalPer100g = 95.0,
                proteinPer100g = 18.0,
                fatPer100g = 2.0,
                carbsPer100g = 2.0,
                fiberPer100g = 0.0,
                useCount = 5
            )
        )

        val plan = MealRecommendationEngine.recommend(
            MealRecommendationInput(
                remainingKcal = 500.0,
                remainingProteinG = 60.0,
                remainingFatG = 15.0,
                remainingCarbsG = 30.0,
                remainingFiberG = 6.0,
                targetKcal = 2400,
                targetProteinG = 180,
                currentTime = LocalTime.of(18, 30),
                isTrainingDay = false,
                savedFoods = catalog
            )
        )

        assertTrue(plan.suggestions.size in 2..3)
        assertTrue("First suggestion should come from user's saved_foods catalog", plan.suggestions.first().fromCatalog)
        assertEquals(101L, plan.suggestions.first().savedFoodId)
        assertTrue(MealSuggestionTag.FROM_CATALOG in plan.suggestions.first().tags)
    }

    @Test
    fun `parseAiMealIdeasJson parses localized ideas cleanly`() {
        val raw = """
            ```json
            {
              "ideas": [
                {
                  "name": "Омлет із сиром та шпинатом",
                  "reason": "Швидко добирає 28 г білка без перебору калорій.",
                  "grams": 220,
                  "kcal": 290,
                  "protein_g": 28,
                  "fat_g": 14,
                  "carbs_g": 6,
                  "fiber_g": 3
                }
              ]
            }
            ```
        """.trimIndent()

        val parsed = FoodAiParser.parseAiMealIdeasJson(
            rawText = raw,
            defaultMealType = MealType.DINNER,
            isUk = true
        )
        assertEquals(1, parsed.size)
        val item = parsed.first()
        assertEquals("Омлет із сиром та шпинатом", item.nameUk)
        assertEquals(220.0, item.grams, 0.1)
        assertEquals(28.0, item.proteinG, 0.1)
        assertTrue(item.isAiIdea)
        assertEquals(MealType.DINNER, item.mealType)
    }
}
