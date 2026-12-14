package com.gymtracker.app.domain

import com.gymtracker.app.data.ai.FoodAiParser
import com.gymtracker.app.data.db.FoodLogSource
import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.data.db.NutritionCatalogSeeder
import com.gymtracker.app.data.db.SavedFoodEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class FoodCatalogAndNormalizationTest {

    @Test
    fun `normalizeFoodName trims newlines collapses whitespace and strips stray trailing punctuation`() {
        assertEquals(
            "Куряче філе гриль",
            normalizeFoodName("  \n куряче   філе \t\n гриль...  ")
        )
        assertEquals(
            "Рис варений",
            normalizeFoodName("рис варений,; - ")
        )
        assertEquals(
            "Сир кисломолочний 0.2%",
            normalizeFoodName("  сир кисломолочний 0.2%  ")
        )
        assertEquals(
            "Желе «Веселка»",
            normalizeFoodName("желе «Веселка».")
        )
        assertEquals("", normalizeFoodName("  \n\t  "))
    }

    @Test
    fun `normalizeFoodName capitalizes Ukrainian first letter while preserving acronyms and brands`() {
        assertEquals("Ікра тріски підкопчена", normalizeFoodName("ікра тріски підкопчена"))
        assertEquals("Європейський салат", normalizeFoodName("європейський салат"))
        assertEquals("Їстівний каштан", normalizeFoodName("їстівний каштан"))
        assertEquals("Стріпси курячі (KFC)", normalizeFoodName("стріпси курячі (KFC)"))
        assertEquals(
            "Сироватковий протеїн (ON / Prostar)",
            normalizeFoodName("сироватковий протеїн (ON / Prostar)")
        )
        assertEquals(
            "Крем-сир Philadelphia з лососем",
            normalizeFoodName("крем-сир Philadelphia з лососем")
        )
        assertEquals(
            "Пиво Kronenbourg Blanc 1664",
            normalizeFoodName("пиво Kronenbourg Blanc 1664")
        )
        assertEquals("Quark 0.2%", normalizeFoodName("Quark 0.2%"))
        assertEquals("МакМафін з яйцем та сиром", normalizeFoodName("МакМафін з яйцем та сиром"))
    }

    @Test
    fun `FoodAiParser parseAiJson normalizes parsed food names`() {
        val raw = """
            {
              "items": [
                {
                  "name": "  стріпси  курячі\n(KFC). ",
                  "grams": 175,
                  "kcal": 428.8,
                  "protein_g": 38.5,
                  "fat_g": 17.5,
                  "carbs_g": 28.0
                }
              ]
            }
        """.trimIndent()

        val items = FoodAiParser.parseAiJson(raw, FoodLogSource.AI_TEXT, MealType.DINNER)
        assertEquals(1, items.size)
        assertEquals("Стріпси курячі (KFC)", items.first().name)
    }

    @Test
    fun `FoodCatalogCategory classifies all 25 seeded staples accurately`() {
        assertEquals(36, NutritionCatalogSeeder.STAPLE_FOODS.size)

        val expectedByName = mapOf(
            "Куряче філе (гриль / духовка)" to FoodCatalogCategory.PROTEIN,
            "Котлета куряча парова" to FoodCatalogCategory.PROTEIN,
            "Люля-кебаб з курки (кулінарія)" to FoodCatalogCategory.PROTEIN,
            "Стейк яловичий (стріплойн, гриль)" to FoodCatalogCategory.PROTEIN,
            "Стейк Рібай (гриль)" to FoodCatalogCategory.PROTEIN,
            "Тунець у власному соку" to FoodCatalogCategory.PROTEIN,
            "Ікра тріски підкопчена" to FoodCatalogCategory.PROTEIN,
            "Сир кисломолочний 0.2%" to FoodCatalogCategory.DAIRY,
            "Сирна запіканка (легка домашня)" to FoodCatalogCategory.DAIRY,
            "Крем-сир Philadelphia з лососем" to FoodCatalogCategory.DAIRY,
            "Сироватковий протеїн (ON / Prostar)" to FoodCatalogCategory.PROTEIN,
            "Яєчний альбумін (сухий)" to FoodCatalogCategory.PROTEIN,
            "Рис варений" to FoodCatalogCategory.CARBS_SNACKS,
            "Кускус варений" to FoodCatalogCategory.CARBS_SNACKS,
            "Макарони варені" to FoodCatalogCategory.CARBS_SNACKS,
            "Тортилья пшенична" to FoodCatalogCategory.CARBS_SNACKS,
            "Хлібці рисові" to FoodCatalogCategory.CARBS_SNACKS,
            "Салат зі свіжих овочів (без олії)" to FoodCatalogCategory.CARBS_SNACKS,
            "Желе «Веселка»" to FoodCatalogCategory.CARBS_SNACKS,
            "Зефір" to FoodCatalogCategory.CARBS_SNACKS,
            "Печиво «Марія»" to FoodCatalogCategory.CARBS_SNACKS,
            "МакМафін з яйцем та беконом" to FoodCatalogCategory.EATING_OUT,
            "МакМафін з яйцем та сиром" to FoodCatalogCategory.EATING_OUT,
            "Стріпси курячі (KFC)" to FoodCatalogCategory.EATING_OUT,
            "Пиво Kronenbourg Blanc 1664" to FoodCatalogCategory.EATING_OUT
        )

        for (staple in NutritionCatalogSeeder.STAPLE_FOODS) {
            val expected = expectedByName[staple.name] ?: continue
            val actual = FoodCatalogCategory.classify(
                name = staple.name,
                kcalPer100g = staple.kcalPer100g,
                proteinPer100g = staple.proteinPer100g,
                fatPer100g = staple.fatPer100g,
                carbsPer100g = staple.carbsPer100g
            )
            assertEquals("Misclassified: ${staple.name}", expected, actual)
        }
    }

    @Test
    fun `FoodCatalogCategory macro fallback classifies unlisted high-protein food as PROTEIN`() {
        val seitan = SavedFoodEntity(
            id = 1L,
            name = "Сейтан домашній",
            defaultGrams = 150.0,
            kcalPer100g = 140.0,
            proteinPer100g = 24.0,
            fatPer100g = 2.0,
            carbsPer100g = 6.0,
            fiberPer100g = 1.0
        )
        assertEquals(FoodCatalogCategory.PROTEIN, FoodCatalogCategory.classify(seitan))
    }

    @Test
    fun `NutritionCatalogSeeder is idempotent and preserves existing user items without duplication`() = runBlocking {
        val now = Instant.parse("2026-12-04T12:00:00Z")
        var nextId = 100L
        val store = mutableListOf(
            // Pre-existing lowercase & messy user item matching one of the 25 staples
            SavedFoodEntity(
                id = 1L,
                name = "  рис   варений. ",
                defaultGrams = 180.0,
                kcalPer100g = 135.0,
                proteinPer100g = 3.0,
                fatPer100g = 0.4,
                carbsPer100g = 29.0,
                fiberPer100g = 0.5,
                useCount = 7,
                lastUsedAt = now
            ),
            // Pre-existing non-staple user item with lowercase name
            SavedFoodEntity(
                id = 2L,
                name = "вівсянка з ягодами,",
                defaultGrams = 90.0,
                kcalPer100g = 350.0,
                proteinPer100g = 11.0,
                fatPer100g = 6.0,
                carbsPer100g = 60.0,
                fiberPer100g = 8.0,
                useCount = 4,
                lastUsedAt = now
            )
        )

        var normalizedFlag = false
        var seededFlag = false

        val (normCount1, seedCount1) = NutritionCatalogSeeder.seedIfNeeded(
            alreadyNormalized = normalizedFlag,
            markNormalized = { normalizedFlag = true },
            alreadySeeded = seededFlag,
            markSeeded = { seededFlag = true },
            getActive = { store.toList() },
            update = { updated ->
                val idx = store.indexOfFirst { it.id == updated.id }
                if (idx >= 0) store[idx] = updated
            },
            insert = { entity ->
                val assignedId = nextId++
                store += entity.copy(id = assignedId)
                assignedId
            },
            now = now
        )

        assertTrue(normalizedFlag)
        assertTrue(seededFlag)
        assertEquals(2, normCount1)
        assertEquals(NutritionCatalogSeeder.STAPLE_FOODS.size - 1, seedCount1) // staples minus 1 pre-existing "Рис варений"
        assertEquals(NutritionCatalogSeeder.STAPLE_FOODS.size + 1, store.size) // staples + 1 custom user item ("Вівсянка з ягодами")

        // Verify pre-existing user rice was normalized, NOT overwritten with seed values
        val userRice = store.first { it.id == 1L }
        assertEquals("Рис варений", userRice.name)
        assertEquals(180.0, userRice.defaultGrams, 0.01)
        assertEquals(135.0, userRice.kcalPer100g, 0.01)
        assertEquals(7, userRice.useCount)

        val userOats = store.first { it.id == 2L }
        assertEquals("Вівсянка з ягодами", userOats.name)

        // Second run with flags true -> 0 updates, 0 inserts
        val (normCount2, seedCount2) = NutritionCatalogSeeder.seedIfNeeded(
            alreadyNormalized = normalizedFlag,
            markNormalized = { normalizedFlag = true },
            alreadySeeded = seededFlag,
            markSeeded = { seededFlag = true },
            getActive = { store.toList() },
            update = { updated ->
                val idx = store.indexOfFirst { it.id == updated.id }
                if (idx >= 0) store[idx] = updated
            },
            insert = { entity ->
                val assignedId = nextId++
                store += entity.copy(id = assignedId)
                assignedId
            },
            now = now
        )
        assertEquals(0, normCount2)
        assertEquals(0, seedCount2)
        assertEquals(NutritionCatalogSeeder.STAPLE_FOODS.size + 1, store.size)

        // Even if flags were reset to false, normalized name dedupe guarantees 0 duplicates & 0 updates
        val (normCount3, seedCount3) = NutritionCatalogSeeder.seedIfNeeded(
            alreadyNormalized = false,
            markNormalized = {},
            alreadySeeded = false,
            markSeeded = {},
            getActive = { store.toList() },
            update = { updated ->
                val idx = store.indexOfFirst { it.id == updated.id }
                if (idx >= 0) store[idx] = updated
            },
            insert = { entity ->
                val assignedId = nextId++
                store += entity.copy(id = assignedId)
                assignedId
            },
            now = now
        )
        assertEquals(0, normCount3)
        assertEquals(0, seedCount3)
        assertEquals(NutritionCatalogSeeder.STAPLE_FOODS.size + 1, store.size)
    }
}
