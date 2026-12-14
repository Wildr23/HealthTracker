package com.gymtracker.app.data.db

import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.domain.normalizeFoodName
import com.gymtracker.app.domain.normalizedFoodKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

data class SeedStapleFood(
    val name: String,
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val fatPer100g: Double,
    val carbsPer100g: Double,
    val fiberPer100g: Double,
    val defaultGrams: Double,
    val nameEn: String = name,
    val caffeineMgPer100g: Int = 0
)

/**
 * Idempotent personal food catalog seeder & one-time name normalization pass for `saved_foods`.
 * Guarded by DataStore boolean flags AND case-insensitive normalized name deduplication so
 * existing user foods are never duplicated or overwritten.
 */
@Singleton
class NutritionCatalogSeeder @Inject constructor(
    private val savedFoodDao: SavedFoodDao,
    private val prefsRepo: UserPreferencesRepository
) {
    private val mutex = Mutex()

    @Volatile
    private var completedInProcess = false

    suspend fun seedIfNeeded() {
        if (completedInProcess) return
        mutex.withLock {
            if (completedInProcess) return
            withContext(Dispatchers.IO) {
                val prefs = prefsRepo.getOnce()
                val now = Instant.now()

                if (!prefs.savedFoodsNormalizedV1) {
                    normalizeExistingSavedFoods(
                        getActive = { savedFoodDao.getActiveOnce() },
                        update = { savedFoodDao.update(it) },
                        now = now
                    )
                    prefsRepo.setSavedFoodsNormalizedV1(true)
                }

                if (!prefs.nutritionCatalogSeededV1) {
                    seedStaplesIfMissing(
                        getActive = { savedFoodDao.getActiveOnce() },
                        insert = { savedFoodDao.insert(it) },
                        now = now
                    )
                    prefsRepo.setNutritionCatalogSeededV1(true)
                } else {
                    // Idempotently seed any newly added Sprint 2 caffeinated/bilingual staples
                    // and backfill missing English names on previously seeded staples.
                    seedStaplesIfMissing(
                        getActive = { savedFoodDao.getActiveOnce() },
                        insert = { savedFoodDao.insert(it) },
                        now = now
                    )
                    backfillBilingualAndCaffeineMetadata(
                        getActive = { savedFoodDao.getActiveOnce() },
                        update = { savedFoodDao.update(it) },
                        now = now
                    )
                }

                completedInProcess = true
            }
        }
    }

    companion object {
        val STAPLE_FOODS: List<SeedStapleFood> = listOf(
            SeedStapleFood("Куряче філе (гриль / духовка)", 155.0, 30.0, 3.5, 0.0, 0.0, 200.0, "Chicken Breast (Grilled / Baked)"),
            SeedStapleFood("Котлета куряча парова", 130.0, 20.0, 3.5, 4.0, 0.5, 150.0, "Steamed Chicken Patty"),
            SeedStapleFood("Люля-кебаб з курки (кулінарія)", 200.0, 16.0, 13.5, 3.5, 0.5, 140.0, "Chicken Lula Kebab"),
            SeedStapleFood("Стейк яловичий (стріплойн, гриль)", 185.0, 26.0, 8.5, 0.0, 0.0, 200.0, "Beef Striploin Steak (Grilled)"),
            SeedStapleFood("Стейк Рібай (гриль)", 270.0, 23.0, 19.5, 0.0, 0.0, 250.0, "Ribeye Steak (Grilled)"),
            SeedStapleFood("Тунець у власному соку", 100.0, 23.0, 0.8, 0.0, 0.0, 130.0, "Canned Tuna in Water"),
            SeedStapleFood("Ікра тріски підкопчена", 107.0, 20.0, 3.0, 0.0, 0.0, 30.0, "Smoked Cod Roe"),
            SeedStapleFood("Сир кисломолочний 0.2%", 78.0, 17.5, 0.2, 1.8, 0.0, 200.0, "Low-Fat Cottage Cheese 0.2%"),
            SeedStapleFood("Сирна запіканка (легка домашня)", 140.0, 15.0, 4.0, 11.0, 0.5, 200.0, "Light Cottage Cheese Casserole"),
            SeedStapleFood("Крем-сир Philadelphia з лососем", 139.0, 7.2, 9.6, 5.2, 0.0, 30.0, "Philadelphia Cream Cheese with Salmon"),
            SeedStapleFood("Сироватковий протеїн (ON / Prostar)", 395.0, 80.0, 3.5, 10.0, 0.0, 30.0, "Whey Protein (ON / Prostar)"),
            SeedStapleFood("Яєчний альбумін (сухий)", 355.0, 82.0, 0.5, 4.0, 0.0, 30.0, "Egg White Albumin Powder"),
            SeedStapleFood("Рис варений", 130.0, 2.7, 0.3, 28.0, 0.4, 200.0, "Cooked White Rice"),
            SeedStapleFood("Кускус варений", 112.0, 3.8, 0.2, 23.2, 1.4, 200.0, "Cooked Couscous"),
            SeedStapleFood("Макарони варені", 155.0, 5.5, 0.9, 31.0, 1.8, 200.0, "Cooked Pasta"),
            SeedStapleFood("Тортилья пшенична", 305.0, 8.0, 6.5, 52.0, 2.5, 60.0, "Wheat Tortilla"),
            SeedStapleFood("Хлібці рисові", 365.0, 7.5, 2.5, 78.0, 2.5, 20.0, "Rice Cakes"),
            SeedStapleFood("Салат зі свіжих овочів (без олії)", 20.0, 0.9, 0.2, 3.6, 1.5, 150.0, "Fresh Vegetable Salad (No Oil)"),
            SeedStapleFood("Желе «Веселка»", 80.0, 1.8, 0.0, 18.0, 0.0, 150.0, "Rainbow Fruit Jelly"),
            SeedStapleFood("Зефір", 315.0, 0.8, 0.0, 78.0, 0.5, 40.0, "Zefir Marshmallow"),
            SeedStapleFood("Печиво «Марія»", 410.0, 7.5, 9.5, 73.0, 2.0, 30.0, "Maria Biscuits"),
            SeedStapleFood("МакМафін з яйцем та беконом", 230.0, 11.5, 9.2, 23.0, 1.5, 130.0, "Egg & Bacon McMuffin"),
            SeedStapleFood("МакМафін з яйцем та сиром", 225.0, 10.8, 9.2, 23.0, 1.5, 130.0, "Egg & Cheese McMuffin"),
            SeedStapleFood("Стріпси курячі (KFC)", 245.0, 22.0, 10.0, 16.0, 1.0, 175.0, "Chicken Strips (KFC)"),
            SeedStapleFood("Пиво Kronenbourg Blanc 1664", 45.0, 0.4, 0.0, 4.0, 0.0, 330.0, "Kronenbourg 1664 Blanc Beer"),
            // Caffeinated drinks & snacks (caffeineMgPer100g is per 100 ml / 100 g)
            SeedStapleFood("Еспресо", 9.0, 0.1, 0.2, 1.7, 0.0, 30.0, "Espresso", caffeineMgPer100g = 212),
            SeedStapleFood("Американо", 2.0, 0.1, 0.0, 0.3, 0.0, 200.0, "Americano", caffeineMgPer100g = 48),
            SeedStapleFood("Капучино", 45.0, 2.5, 2.2, 3.8, 0.0, 250.0, "Cappuccino", caffeineMgPer100g = 30),
            SeedStapleFood("Лате", 52.0, 2.8, 2.5, 4.5, 0.0, 300.0, "Latte", caffeineMgPer100g = 25),
            SeedStapleFood("Кока-Кола", 42.0, 0.0, 0.0, 10.6, 0.0, 330.0, "Coca-Cola", caffeineMgPer100g = 10),
            SeedStapleFood("Кока-Кола Зеро", 0.2, 0.0, 0.0, 0.0, 0.0, 330.0, "Coke Zero", caffeineMgPer100g = 10),
            SeedStapleFood("Чорний чай", 1.0, 0.0, 0.0, 0.3, 0.0, 250.0, "Black Tea", caffeineMgPer100g = 20),
            SeedStapleFood("Зелений чай", 1.0, 0.0, 0.0, 0.2, 0.0, 250.0, "Green Tea", caffeineMgPer100g = 12),
            SeedStapleFood("Енергетик", 45.0, 0.0, 0.0, 11.0, 0.0, 250.0, "Energy Drink", caffeineMgPer100g = 32),
            SeedStapleFood("Енергетик без цукру", 3.0, 0.0, 0.0, 0.5, 0.0, 250.0, "Sugar-Free Energy Drink", caffeineMgPer100g = 32),
            SeedStapleFood("Чорний шоколад 70%+", 598.0, 7.8, 42.6, 45.9, 10.9, 25.0, "Dark Chocolate 70%+", caffeineMgPer100g = 80)
        )

        /**
         * One-time idempotent normalization pass over existing active `saved_foods` rows.
         * Returns the number of rows whose names were updated.
         */
        suspend fun normalizeExistingSavedFoods(
            getActive: suspend () -> List<SavedFoodEntity>,
            update: suspend (SavedFoodEntity) -> Unit,
            now: Instant = Instant.now()
        ): Int {
            var updatedCount = 0
            for (food in getActive()) {
                val normalized = normalizeFoodName(food.name)
                if (normalized.isNotBlank() && normalized != food.name) {
                    update(
                        food.copy(
                            name = normalized,
                            updatedAt = now,
                            syncState = SyncState.PENDING_UPLOAD
                        )
                    )
                    updatedCount++
                }
            }
            return updatedCount
        }

        /**
         * Inserts missing staple foods using case-insensitive normalized name comparison.
         * Existing rows are never duplicated or overwritten.
         * Returns the number of newly inserted rows.
         */
        suspend fun seedStaplesIfMissing(
            getActive: suspend () -> List<SavedFoodEntity>,
            insert: suspend (SavedFoodEntity) -> Long,
            staples: List<SeedStapleFood> = STAPLE_FOODS,
            now: Instant = Instant.now()
        ): Int {
            val existingKeys = getActive()
                .flatMap { listOf(it.name, it.nameUk, it.nameEn) }
                .map { normalizedFoodKey(it) }
                .filter { it.isNotBlank() }
                .toMutableSet()

            var insertedCount = 0
            for (staple in staples) {
                val cleanName = normalizeFoodName(staple.name)
                val cleanEn = normalizeFoodName(staple.nameEn).ifBlank { cleanName }
                val key = normalizedFoodKey(cleanName)
                val keyEn = normalizedFoodKey(cleanEn)
                if (key.isBlank() || key in existingKeys || (keyEn.isNotBlank() && keyEn in existingKeys)) continue

                insert(
                    SavedFoodEntity(
                        name = cleanName,
                        nameUk = cleanName,
                        nameEn = cleanEn,
                        defaultGrams = staple.defaultGrams,
                        kcalPer100g = staple.kcalPer100g,
                        proteinPer100g = staple.proteinPer100g,
                        fatPer100g = staple.fatPer100g,
                        carbsPer100g = staple.carbsPer100g,
                        fiberPer100g = staple.fiberPer100g,
                        caffeineMg = staple.caffeineMgPer100g,
                        useCount = 0,
                        lastUsedAt = now,
                        updatedAt = now,
                        syncState = SyncState.PENDING_UPLOAD
                    )
                )
                existingKeys += key
                if (keyEn.isNotBlank()) existingKeys += keyEn
                insertedCount++
            }
            return insertedCount
        }

        suspend fun backfillBilingualAndCaffeineMetadata(
            getActive: suspend () -> List<SavedFoodEntity>,
            update: suspend (SavedFoodEntity) -> Unit,
            staples: List<SeedStapleFood> = STAPLE_FOODS,
            now: Instant = Instant.now()
        ): Int {
            val stapleByKey = staples.associateBy { normalizedFoodKey(normalizeFoodName(it.name)) }
            var updated = 0
            for (food in getActive()) {
                val match = stapleByKey[normalizedFoodKey(food.name)] ?: continue
                val cleanUk = normalizeFoodName(match.name)
                val cleanEn = normalizeFoodName(match.nameEn).ifBlank { cleanUk }
                val needsEn = food.nameEn.isBlank() || food.nameEn == food.name
                val needsUk = food.nameUk.isBlank()
                val needsCaf = food.caffeineMg == 0 && match.caffeineMgPer100g > 0
                if (needsEn || needsUk || needsCaf) {
                    update(
                        food.copy(
                            nameUk = if (needsUk) cleanUk else food.nameUk,
                            nameEn = if (needsEn) cleanEn else food.nameEn,
                            caffeineMg = if (needsCaf) match.caffeineMgPer100g else food.caffeineMg,
                            updatedAt = now,
                            syncState = SyncState.PENDING_UPLOAD
                        )
                    )
                    updated++
                }
            }
            return updated
        }

        /**
         * Pure-Kotlin orchestrator matching [NutritionCatalogSeeder.seedIfNeeded] for unit testing.
         */
        suspend fun seedIfNeeded(
            alreadyNormalized: Boolean,
            markNormalized: suspend () -> Unit,
            alreadySeeded: Boolean,
            markSeeded: suspend () -> Unit,
            getActive: suspend () -> List<SavedFoodEntity>,
            update: suspend (SavedFoodEntity) -> Unit,
            insert: suspend (SavedFoodEntity) -> Long,
            now: Instant = Instant.now()
        ): Pair<Int, Int> {
            var normalizedCount = 0
            if (!alreadyNormalized) {
                normalizedCount = normalizeExistingSavedFoods(getActive, update, now)
                markNormalized()
            }
            var insertedCount = 0
            if (!alreadySeeded) {
                insertedCount = seedStaplesIfMissing(getActive, insert, STAPLE_FOODS, now)
                markSeeded()
            }
            return normalizedCount to insertedCount
        }
    }
}
