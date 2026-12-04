package com.gymtracker.app.data.ai

import com.gymtracker.app.data.db.FoodLogSource
import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.data.db.SavedFoodEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class FoodAiParserTest {

    @Test
    fun `parseAiJson parses markdown-fenced UK and EN JSON with snake_case and camelCase keys`() {
        val raw = """
            ```json
            {
              "items": [
                {
                  "name": "Куряче філе гриль",
                  "grams": 200,
                  "kcal": 330,
                  "protein_g": 62.0,
                  "fat_g": 7.2,
                  "carbs_g": 0.0,
                  "fiber_g": 0.0,
                  "meal_type": "LUNCH",
                  "confidence": 0.92
                },
                {
                  "name": "Buckwheat cooked",
                  "grams": 150,
                  "proteinG": 5.1,
                  "fatG": 0.9,
                  "carbsG": 30.0,
                  "fiberG": 4.0
                }
              ]
            }
            ```
        """.trimIndent()

        val items = FoodAiParser.parseAiJson(
            rawText = raw,
            source = FoodLogSource.AI_TEXT,
            defaultMealType = MealType.DINNER
        )

        assertEquals(2, items.size)
        assertEquals("Куряче філе гриль", items[0].name)
        assertEquals(200.0, items[0].grams, 0.01)
        assertEquals(330.0, items[0].kcal, 0.01)
        assertEquals(62.0, items[0].proteinG, 0.01)
        assertEquals(MealType.LUNCH, items[0].mealType)
        assertEquals(FoodLogSource.AI_TEXT, items[0].source)

        // Second item omitted kcal & meal_type -> kcal inferred from 4P + 4C + 9F, mealType falls back to default
        assertEquals("Buckwheat cooked", items[1].name)
        assertEquals(148.5, items[1].kcal, 0.2) // 5.1*4 + 30*4 + 0.9*9 = 20.4 + 120 + 8.1 = 148.5
        assertEquals(4.0, items[1].fiberG, 0.01)
        assertEquals(MealType.DINNER, items[1].mealType)
    }

    @Test
    fun `offlineFuzzySearch matches multi-item UK and EN queries and scales macros from saved_foods`() {
        val catalog = listOf(
            SavedFoodEntity(
                id = 10L,
                name = "Гречка варена",
                defaultGrams = 150.0,
                kcalPer100g = 110.0,
                proteinPer100g = 3.6,
                fatPer100g = 0.6,
                carbsPer100g = 21.3,
                fiberPer100g = 2.7,
                useCount = 12,
                lastUsedAt = Instant.now()
            ),
            SavedFoodEntity(
                id = 20L,
                name = "Chicken Breast Grilled",
                defaultGrams = 200.0,
                kcalPer100g = 165.0,
                proteinPer100g = 31.0,
                fatPer100g = 3.6,
                carbsPer100g = 0.0,
                fiberPer100g = 0.0,
                useCount = 8,
                lastUsedAt = Instant.now()
            ),
            SavedFoodEntity(
                id = 30L,
                name = "Вівсянка",
                defaultGrams = 80.0,
                kcalPer100g = 360.0,
                proteinPer100g = 12.0,
                fatPer100g = 6.5,
                carbsPer100g = 62.0,
                fiberPer100g = 10.0,
                useCount = 5,
                lastUsedAt = Instant.now()
            )
        )

        val matched = FoodAiParser.offlineFuzzySearch(
            query = "200г гречка і 150g chicken breast",
            savedFoods = catalog,
            defaultMealType = MealType.LUNCH
        )

        assertEquals(2, matched.size)
        val buckwheat = matched[0]
        assertEquals(10L, buckwheat.matchedSavedFoodId)
        assertEquals(200.0, buckwheat.grams, 0.01)
        assertEquals(220.0, buckwheat.kcal, 0.1)
        assertEquals(7.2, buckwheat.proteinG, 0.1)
        assertEquals(FoodLogSource.CATALOG, buckwheat.source)
        assertEquals(MealType.LUNCH, buckwheat.mealType)

        val chicken = matched[1]
        assertEquals(20L, chicken.matchedSavedFoodId)
        assertEquals(150.0, chicken.grams, 0.01)
        assertEquals(247.5, chicken.kcal, 0.1)
        assertEquals(46.5, chicken.proteinG, 0.1)

        // Multiplier without explicit grams uses savedFood.defaultGrams * multiplier
        val oats = FoodAiParser.offlineFuzzySearch(
            query = "2x вівсянка",
            savedFoods = catalog,
            defaultMealType = MealType.BREAKFAST
        )
        assertEquals(1, oats.size)
        assertEquals(30L, oats.first().matchedSavedFoodId)
        assertEquals(160.0, oats.first().grams, 0.01)
        assertTrue(oats.first().kcal > 570.0)
    }
}
