package com.gymtracker.app.domain

import com.gymtracker.app.data.db.SavedFoodEntity
import java.util.Locale

enum class FoodCatalogCategory {
    ALL,
    PROTEIN,
    DAIRY,
    CARBS_SNACKS,
    EATING_OUT;

    companion object {
        private val UK_LOCALE: Locale = Locale.forLanguageTag("uk")

        private val EATING_OUT_KEYWORDS = listOf(
            "kfc", "макмафін", "макдональд", "mcdonald", "mcchicken", "big mac", "біг мак",
            "бургер", "burger", "піца", "pizza", "суші", "sushi", "шаурм", "shawarma",
            "донер", "doner", "нагетс", "nugget", "стріпс", "strips", "картопля фрі", "fries",
            "хот-дог", "hot dog", "пиво", "beer", "kronenbourg", "вино", "wine", "коктейль",
            "cocktail", "лате", "latte", "капучино", "cappuccino", "кафе", "ресторан", "доставка"
        )

        private val PROTEIN_SUPPLEMENT_KEYWORDS = listOf(
            "протеїн", "protein", "whey", "альбумін", "albumin", "казеїн", "casein",
            "ізолят", "isolate"
        )

        private val DAIRY_KEYWORDS = listOf(
            "сир", "творог", "творож", "йогурт", "yogurt", "yoghurt", "кефір", "kefir",
            "ряжанк", "молоко", "milk", "сметан", "вершк", "cream", "philadelphia", "філадельф",
            "quark", "кварк", "моцарел", "mozzarella", "пармезан", "parmesan", "фета", "feta",
            "рікота", "ricotta", "cheese", "skyr", "скір", "айран", "запіканка"
        )

        private val PROTEIN_KEYWORDS = listOf(
            "курк", "куряч", "chicken", "індич", "turkey", "ялович", "beef", "стейк", "steak",
            "свинин", "pork", "телят", "veal", "котлет", "люля", "кебаб", "філе", "fillet",
            "тунець", "tuna", "лосось", "salmon", "риб", "fish", "тріск", "cod", "ікра", "caviar",
            "креветк", "shrimp", "кальмар", "squid", "яйц", "яєч", "egg", "омлет", "omelet",
            "тофу", "tofu", "м'яс", "meat", "печінк", "liver", "шинка", "ham", "бекон", "bacon"
        )

        fun classify(food: SavedFoodEntity): FoodCatalogCategory = classify(
            name = food.name,
            kcalPer100g = food.kcalPer100g,
            proteinPer100g = food.proteinPer100g,
            fatPer100g = food.fatPer100g,
            carbsPer100g = food.carbsPer100g
        )

        fun classify(
            name: String,
            kcalPer100g: Double,
            proteinPer100g: Double,
            fatPer100g: Double,
            carbsPer100g: Double
        ): FoodCatalogCategory {
            val lower = normalizeFoodName(name).lowercase(UK_LOCALE)

            if (EATING_OUT_KEYWORDS.any { lower.contains(it) }) {
                return EATING_OUT
            }

            if (PROTEIN_SUPPLEMENT_KEYWORDS.any { lower.contains(it) }) {
                return PROTEIN
            }

            if (DAIRY_KEYWORDS.any { lower.contains(it) } && !lower.contains("сироватков")) {
                return DAIRY
            }

            if (PROTEIN_KEYWORDS.any { lower.contains(it) }) {
                return PROTEIN
            }

            if (proteinPer100g >= 15.0 && proteinPer100g >= carbsPer100g && kcalPer100g >= 0.0 && fatPer100g >= 0.0) {
                return PROTEIN
            }

            return CARBS_SNACKS
        }
    }
}
