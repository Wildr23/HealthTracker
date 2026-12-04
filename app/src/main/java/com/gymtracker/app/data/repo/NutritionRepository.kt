package com.gymtracker.app.data.repo

import androidx.room.withTransaction
import com.gymtracker.app.data.ai.ParsedFoodItem
import com.gymtracker.app.data.db.BodyWeightDao
import com.gymtracker.app.data.db.FoodLogDao
import com.gymtracker.app.data.db.FoodLogEntity
import com.gymtracker.app.data.db.FoodLogSource
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.data.db.SavedFoodDao
import com.gymtracker.app.data.db.SavedFoodEntity
import com.gymtracker.app.data.db.SupplementDao
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import com.gymtracker.app.domain.AdaptiveEnergyEngine
import com.gymtracker.app.domain.AdaptiveEnergyRecommendation
import com.gymtracker.app.domain.DailyCaloriePoint
import com.gymtracker.app.domain.DailyWeightPoint
import com.gymtracker.app.domain.StackDayClock
import com.gymtracker.app.domain.StackProteinContribution
import com.gymtracker.app.domain.StackProteinEstimator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

data class DailyNutritionSummary(
    val logicalDate: LocalDate,
    val foodLogs: List<FoodLogEntity>,
    val foodKcal: Double,
    val foodProteinG: Double,
    val foodFatG: Double,
    val foodCarbsG: Double,
    val foodFiberG: Double,
    val stackProteinContribution: StackProteinContribution,
    val totalKcal: Double,
    val totalProteinG: Double,
    val totalFatG: Double,
    val totalCarbsG: Double,
    val totalFiberG: Double
)

@Singleton
class NutritionRepository @Inject constructor(
    private val database: GymTrackerDatabase,
    private val foodLogDao: FoodLogDao,
    private val savedFoodDao: SavedFoodDao,
    private val supplementDao: SupplementDao,
    private val bodyWeightDao: BodyWeightDao,
    private val scaleReadingsRepository: ScaleReadingsRepository,
    private val prefsRepo: UserPreferencesRepository
) {

    fun observeSavedFoods(): Flow<List<SavedFoodEntity>> = savedFoodDao.observeActive()

    fun observeFoodLogsRange(
        startDate: LocalDate,
        endDate: LocalDate
    ): Flow<List<FoodLogEntity>> = foodLogDao.observeRange(startDate, endDate)

    suspend fun getFoodLogsRangeOnce(
        startDate: LocalDate,
        endDate: LocalDate
    ): List<FoodLogEntity> = withContext(Dispatchers.IO) {
        foodLogDao.getRangeOnce(startDate, endDate)
    }

    suspend fun searchSavedFoods(query: String, limit: Int = 20): List<SavedFoodEntity> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) savedFoodDao.getActiveOnce().take(limit)
            else savedFoodDao.searchByName(query.trim(), limit)
        }

    fun observeDailySummary(
        logicalDate: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Flow<DailyNutritionSummary> {
        val (windowStart, _) = StackDayClock.windowForLogicalDate(logicalDate, zoneId)
        return combine(
            foodLogDao.observeByLogicalDate(logicalDate),
            supplementDao.observeActiveWithSchedules(),
            supplementDao.observeLogsSince(windowStart)
        ) { logs, activeStack, suppLogs ->
            buildDailySummary(
                logicalDate = logicalDate,
                foodLogs = logs,
                stackItems = activeStack.map { it.item },
                stackLogs = suppLogs,
                zoneId = zoneId
            )
        }
    }

    suspend fun getDailySummaryOnce(
        logicalDate: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): DailyNutritionSummary = withContext(Dispatchers.IO) {
        val foodLogs = foodLogDao.getByLogicalDateOnce(logicalDate)
        val stackItems = supplementDao.getAllItemsOnce()
        val stackLogs = supplementDao.getAllLogsOnce()
        buildDailySummary(
            logicalDate = logicalDate,
            foodLogs = foodLogs,
            stackItems = stackItems,
            stackLogs = stackLogs,
            zoneId = zoneId
        )
    }

    /**
     * Logs confirmed food items (from AI text, AI vision, catalog, or manual entry) for [logicalDate].
     * When [upsertToCatalog] is true, upserts each item into `saved_foods` for 1-tap offline reuse.
     */
    suspend fun logFoodItems(
        items: List<ParsedFoodItem>,
        logicalDate: LocalDate = StackDayClock.logicalToday(),
        defaultMealType: MealType = MealType.SNACK,
        loggedAt: Instant = Instant.now(),
        upsertToCatalog: Boolean = true
    ): List<Long> = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext emptyList()
        val now = Instant.now()
        database.withTransaction {
            val insertedIds = mutableListOf<Long>()
            for (item in items) {
                val grams = item.grams.coerceAtLeast(1.0)
                val resolvedSavedId = if (upsertToCatalog) {
                    upsertSavedFoodInTx(item, grams, now)
                } else {
                    item.matchedSavedFoodId
                }
                val id = foodLogDao.insert(
                    FoodLogEntity(
                        logicalDate = logicalDate,
                        loggedAt = loggedAt,
                        mealType = item.mealType ?: defaultMealType,
                        name = item.name.trim(),
                        grams = round1(grams),
                        kcal = round1(item.kcal.coerceAtLeast(0.0)),
                        proteinG = round1(item.proteinG.coerceAtLeast(0.0)),
                        fatG = round1(item.fatG.coerceAtLeast(0.0)),
                        carbsG = round1(item.carbsG.coerceAtLeast(0.0)),
                        fiberG = round1(item.fiberG.coerceAtLeast(0.0)),
                        source = item.source,
                        savedFoodId = resolvedSavedId,
                        updatedAt = now,
                        syncState = SyncState.PENDING_UPLOAD
                    )
                )
                insertedIds += id
            }
            insertedIds
        }
    }

    suspend fun logFromSavedFood(
        savedFoodId: Long,
        grams: Double? = null,
        logicalDate: LocalDate = StackDayClock.logicalToday(),
        mealType: MealType = MealType.SNACK,
        loggedAt: Instant = Instant.now()
    ): Long? = withContext(Dispatchers.IO) {
        val saved = savedFoodDao.getById(savedFoodId) ?: return@withContext null
        if (saved.deletedAt != null) return@withContext null
        val targetGrams = (grams ?: saved.defaultGrams).coerceAtLeast(1.0)
        val factor = targetGrams / 100.0
        val now = Instant.now()
        database.withTransaction {
            savedFoodDao.incrementUsage(saved.id, now)
            foodLogDao.insert(
                FoodLogEntity(
                    logicalDate = logicalDate,
                    loggedAt = loggedAt,
                    mealType = mealType,
                    name = saved.name,
                    grams = round1(targetGrams),
                    kcal = round1(saved.kcalPer100g * factor),
                    proteinG = round1(saved.proteinPer100g * factor),
                    fatG = round1(saved.fatPer100g * factor),
                    carbsG = round1(saved.carbsPer100g * factor),
                    fiberG = round1(saved.fiberPer100g * factor),
                    source = FoodLogSource.CATALOG,
                    savedFoodId = saved.id,
                    updatedAt = now,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )
        }
    }

    suspend fun updateFoodLog(entity: FoodLogEntity) = withContext(Dispatchers.IO) {
        foodLogDao.update(
            entity.copy(
                updatedAt = Instant.now(),
                syncState = SyncState.PENDING_UPLOAD
            )
        )
    }

    suspend fun deleteFoodLog(id: Long) = withContext(Dispatchers.IO) {
        foodLogDao.softDelete(id, Instant.now())
    }

    suspend fun deleteSavedFood(id: Long) = withContext(Dispatchers.IO) {
        savedFoodDao.softDelete(id, Instant.now())
    }

    /**
     * Evaluates the 14-day Adaptive TDEE engine using `food_logs` + linked Stack protein calories,
     * `body_weights` + Xiaomi scale snapshots, and the user's configured nutrition targets.
     */
    suspend fun computeAdaptiveEnergy(
        referenceDate: LocalDate = StackDayClock.logicalToday(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): AdaptiveEnergyRecommendation = withContext(Dispatchers.IO) {
        val windowStart = referenceDate.minusDays(13)
        val prefs = prefsRepo.getOnce()

        val foodLogs = foodLogDao.getRangeOnce(windowStart, referenceDate)
        val stackItems = supplementDao.getAllItemsOnce()
        val stackLogs = supplementDao.getAllLogsOnce()

        val foodKcalByDate = foodLogs.groupBy { it.logicalDate }
            .mapValues { (_, list) -> list.sumOf { it.kcal } }

        val dailyCalories = (0L..13L).map { offset ->
            val d = windowStart.plusDays(offset)
            val foodKcal = foodKcalByDate[d] ?: 0.0
            val stackContrib = StackProteinEstimator.computeForLogicalDate(
                logicalDate = d,
                items = stackItems,
                logs = stackLogs,
                zoneId = zoneId
            )
            DailyCaloriePoint(date = d, totalKcal = foodKcal + stackContrib.estimatedKcal)
        }

        val bwWeights = bodyWeightDao.getAllAsc()
            .filter { it.deletedAt == null && !it.flaggedOutlier }
            .filter { !it.date.isBefore(windowStart) && !it.date.isAfter(referenceDate) }
            .associate { it.date to it.kg }

        val scaleWeights = scaleReadingsRepository.readingsByDate.first()
            .filterKeys { d -> !d.isBefore(windowStart) && !d.isAfter(referenceDate) }
            .mapValues { (_, snap) -> snap.weightKg }

        val mergedDates = (bwWeights.keys + scaleWeights.keys).distinct().sorted()
        val weightPoints = mergedDates.mapNotNull { d ->
            val kg = scaleWeights[d] ?: bwWeights[d] ?: return@mapNotNull null
            DailyWeightPoint(date = d, weightKg = kg)
        }

        AdaptiveEnergyEngine.evaluate(
            weights = weightPoints,
            dailyCalories = dailyCalories,
            goalMode = prefs.nutritionGoalMode,
            currentTargetKcal = prefs.targetKcal,
            targetWeeklyWeightDeltaKg = prefs.targetWeeklyWeightDeltaKg,
            referenceDate = referenceDate
        )
    }

    private suspend fun upsertSavedFoodInTx(
        item: ParsedFoodItem,
        grams: Double,
        now: Instant
    ): Long {
        val existing = item.matchedSavedFoodId?.let { savedFoodDao.getById(it) }
            ?.takeIf { it.deletedAt == null }
            ?: savedFoodDao.findByNormalizedName(item.name)

        if (existing != null) {
            savedFoodDao.incrementUsage(existing.id, now)
            return existing.id
        }

        val scale = 100.0 / grams
        return savedFoodDao.insert(
            SavedFoodEntity(
                name = item.name.trim(),
                defaultGrams = round1(grams),
                kcalPer100g = round1(item.kcal.coerceAtLeast(0.0) * scale),
                proteinPer100g = round1(item.proteinG.coerceAtLeast(0.0) * scale),
                fatPer100g = round1(item.fatG.coerceAtLeast(0.0) * scale),
                carbsPer100g = round1(item.carbsG.coerceAtLeast(0.0) * scale),
                fiberPer100g = round1(item.fiberG.coerceAtLeast(0.0) * scale),
                useCount = 1,
                lastUsedAt = now,
                updatedAt = now,
                syncState = SyncState.PENDING_UPLOAD
            )
        )
    }

    companion object {
        fun buildDailySummary(
            logicalDate: LocalDate,
            foodLogs: List<FoodLogEntity>,
            stackItems: List<com.gymtracker.app.data.db.SupplementItemEntity>,
            stackLogs: List<com.gymtracker.app.data.db.SupplementLogEntity>,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): DailyNutritionSummary {
            val activeFoodLogs = foodLogs.filter { it.deletedAt == null }
            val foodKcal = round1(activeFoodLogs.sumOf { it.kcal })
            val foodProtein = round1(activeFoodLogs.sumOf { it.proteinG })
            val foodFat = round1(activeFoodLogs.sumOf { it.fatG })
            val foodCarbs = round1(activeFoodLogs.sumOf { it.carbsG })
            val foodFiber = round1(activeFoodLogs.sumOf { it.fiberG })

            val stackContribution = StackProteinEstimator.computeForLogicalDate(
                logicalDate = logicalDate,
                items = stackItems,
                logs = stackLogs,
                zoneId = zoneId
            )

            return DailyNutritionSummary(
                logicalDate = logicalDate,
                foodLogs = activeFoodLogs,
                foodKcal = foodKcal,
                foodProteinG = foodProtein,
                foodFatG = foodFat,
                foodCarbsG = foodCarbs,
                foodFiberG = foodFiber,
                stackProteinContribution = stackContribution,
                totalKcal = round1(foodKcal + stackContribution.estimatedKcal),
                totalProteinG = round1(foodProtein + stackContribution.proteinG),
                totalFatG = foodFat,
                totalCarbsG = foodCarbs,
                totalFiberG = foodFiber
            )
        }

        private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
    }
}
