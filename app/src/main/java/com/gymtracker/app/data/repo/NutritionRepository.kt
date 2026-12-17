package com.gymtracker.app.data.repo

import android.content.Context
import androidx.room.withTransaction
import com.gymtracker.app.data.ai.ParsedFoodItem
import com.gymtracker.app.widget.WidgetRefresher
import com.gymtracker.app.work.CloudSyncWorker
import dagger.hilt.android.qualifiers.ApplicationContext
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
import com.gymtracker.app.domain.DayClockFlow
import com.gymtracker.app.domain.StackDayClock
import com.gymtracker.app.domain.StackProteinContribution
import com.gymtracker.app.domain.StackProteinEstimator
import com.gymtracker.app.domain.normalizeFoodName
import com.gymtracker.app.domain.normalizedFoodKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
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
    val foodCaffeineMg: Int = 0,
    val stackProteinContribution: StackProteinContribution,
    val totalKcal: Double,
    val totalProteinG: Double,
    val totalFatG: Double,
    val totalCarbsG: Double,
    val totalFiberG: Double
)

@Singleton
class NutritionRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: GymTrackerDatabase,
    private val foodLogDao: FoodLogDao,
    private val savedFoodDao: SavedFoodDao,
    private val supplementDao: SupplementDao,
    private val bodyWeightDao: BodyWeightDao,
    private val scaleReadingsRepository: ScaleReadingsRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val dayClockFlow: DayClockFlow
) {

    fun observeSavedFoods(): Flow<List<SavedFoodEntity>> = savedFoodDao.observeActive()

    fun observeFoodLogsRange(
        startDate: LocalDate,
        endDate: LocalDate
    ): Flow<List<FoodLogEntity>> = foodLogDao.observeRange(startDate, endDate)

    fun observeCaffeinatedFoodLogsSince(since: Instant): Flow<List<FoodLogEntity>> =
        foodLogDao.observeCaffeinatedSince(since)

    suspend fun getCaffeinatedFoodLogsSinceOnce(since: Instant): List<FoodLogEntity> =
        withContext(Dispatchers.IO) { foodLogDao.getCaffeinatedSinceOnce(since) }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeDailyIntakeByDate(
        days: Int = 30,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Flow<Map<LocalDate, Double>> {
        val safeDays = days.coerceIn(1, 90)
        return dayClockFlow.logicalToday.flatMapLatest { today ->
            val startDate = today.minusDays((safeDays - 1).toLong())
            val (windowStart, _) = StackDayClock.windowForLogicalDate(startDate, zoneId)
            combine(
                foodLogDao.observeRange(startDate, today),
                supplementDao.observeAllItems(),
                supplementDao.observeLogsSince(windowStart)
            ) { foodLogs, stackItems, stackLogs ->
                val activeFood = foodLogs.filter { it.deletedAt == null }
                val foodLogsByDate = activeFood.groupBy { it.logicalDate }
                (0 until safeDays).associate { offset ->
                    val d = startDate.plusDays(offset.toLong())
                    val dayFood = foodLogsByDate[d].orEmpty()
                    val foodKcal = dayFood.sumOf { it.kcal }
                    val stackKcal = StackProteinEstimator.computeForLogicalDate(
                        logicalDate = d,
                        items = stackItems,
                        logs = stackLogs,
                        zoneId = zoneId,
                        foodLogs = dayFood
                    ).estimatedKcal
                    d to round1(foodKcal + stackKcal)
                }
            }
        }
    }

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
            supplementDao.observeAllItems(),
            supplementDao.observeLogsSince(windowStart)
        ) { logs, stackItems, suppLogs ->
            buildDailySummary(
                logicalDate = logicalDate,
                foodLogs = logs,
                stackItems = stackItems,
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
                val normalizedName = normalizeFoodName(item.name).ifBlank { item.name.trim() }
                val cleanUk = normalizeFoodName(item.nameUk).ifBlank { normalizedName }
                val cleanEn = normalizeFoodName(item.nameEn).ifBlank { normalizedName }
                val normalizedItem = item.copy(
                    name = normalizedName,
                    nameUk = cleanUk,
                    nameEn = cleanEn,
                    caffeineMg = item.caffeineMg.coerceAtLeast(0)
                )
                val resolvedSavedId = if (upsertToCatalog) {
                    upsertSavedFoodInTx(normalizedItem, grams, now)
                } else {
                    normalizedItem.matchedSavedFoodId
                }
                val id = foodLogDao.insert(
                    FoodLogEntity(
                        logicalDate = logicalDate,
                        loggedAt = loggedAt,
                        mealType = normalizedItem.mealType ?: defaultMealType,
                        name = normalizedName,
                        nameUk = cleanUk,
                        nameEn = cleanEn,
                        grams = round1(grams),
                        kcal = round1(normalizedItem.kcal.coerceAtLeast(0.0)),
                        proteinG = round1(normalizedItem.proteinG.coerceAtLeast(0.0)),
                        fatG = round1(normalizedItem.fatG.coerceAtLeast(0.0)),
                        carbsG = round1(normalizedItem.carbsG.coerceAtLeast(0.0)),
                        fiberG = round1(normalizedItem.fiberG.coerceAtLeast(0.0)),
                        caffeineMg = normalizedItem.caffeineMg,
                        source = normalizedItem.source,
                        savedFoodId = resolvedSavedId,
                        updatedAt = now,
                        syncState = SyncState.PENDING_UPLOAD
                    )
                )
                insertedIds += id
            }
            insertedIds
        }.also {
            if (it.isNotEmpty()) {
                CloudSyncWorker.enqueueDebouncedIncremental(context)
                WidgetRefresher.refreshAll(context)
            }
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
        val cleanName = normalizeFoodName(saved.name).ifBlank { saved.name.trim() }
        database.withTransaction {
            savedFoodDao.incrementUsage(saved.id, now)
            foodLogDao.insert(
                FoodLogEntity(
                    logicalDate = logicalDate,
                    loggedAt = loggedAt,
                    mealType = mealType,
                    name = cleanName,
                    nameUk = saved.nameUk.ifBlank { cleanName },
                    nameEn = saved.nameEn.ifBlank { cleanName },
                    grams = round1(targetGrams),
                    kcal = round1(saved.kcalPer100g * factor),
                    proteinG = round1(saved.proteinPer100g * factor),
                    fatG = round1(saved.fatPer100g * factor),
                    carbsG = round1(saved.carbsPer100g * factor),
                    fiberG = round1(saved.fiberPer100g * factor),
                    caffeineMg = (saved.caffeineMg * factor).roundToInt().coerceAtLeast(0),
                    source = FoodLogSource.CATALOG,
                    savedFoodId = saved.id,
                    updatedAt = now,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )
        }.also {
            CloudSyncWorker.enqueueDebouncedIncremental(context)
            WidgetRefresher.refreshAll(context)
        }
    }

    suspend fun updateFoodLog(entity: FoodLogEntity) = withContext(Dispatchers.IO) {
        val cleanName = normalizeFoodName(entity.name).ifBlank { entity.name.trim() }
        foodLogDao.update(
            entity.copy(
                name = cleanName,
                nameUk = entity.nameUk.ifBlank { cleanName },
                nameEn = entity.nameEn.ifBlank { cleanName },
                caffeineMg = entity.caffeineMg.coerceAtLeast(0),
                updatedAt = Instant.now(),
                syncState = SyncState.PENDING_UPLOAD
            )
        )
        CloudSyncWorker.enqueueDebouncedIncremental(context)
        WidgetRefresher.refreshAll(context)
    }

    suspend fun deleteFoodLog(id: Long) = withContext(Dispatchers.IO) {
        foodLogDao.softDelete(id, Instant.now())
        CloudSyncWorker.enqueueDebouncedIncremental(context)
        WidgetRefresher.refreshAll(context)
    }

    suspend fun restoreFoodLog(id: Long) = withContext(Dispatchers.IO) {
        foodLogDao.restore(id, Instant.now())
        CloudSyncWorker.enqueueDebouncedIncremental(context)
        WidgetRefresher.refreshAll(context)
    }

    suspend fun updateSavedFood(entity: SavedFoodEntity) = withContext(Dispatchers.IO) {
        val cleanName = normalizeFoodName(entity.name).ifBlank { entity.name.trim() }
        savedFoodDao.update(
            entity.copy(
                name = cleanName,
                nameUk = entity.nameUk.ifBlank { cleanName },
                nameEn = entity.nameEn.ifBlank { cleanName },
                defaultGrams = round1(entity.defaultGrams.coerceAtLeast(1.0)),
                kcalPer100g = round1(entity.kcalPer100g.coerceAtLeast(0.0)),
                proteinPer100g = round1(entity.proteinPer100g.coerceAtLeast(0.0)),
                fatPer100g = round1(entity.fatPer100g.coerceAtLeast(0.0)),
                carbsPer100g = round1(entity.carbsPer100g.coerceAtLeast(0.0)),
                fiberPer100g = round1(entity.fiberPer100g.coerceAtLeast(0.0)),
                caffeineMg = entity.caffeineMg.coerceAtLeast(0),
                updatedAt = Instant.now(),
                syncState = SyncState.PENDING_UPLOAD
            )
        )
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun deleteSavedFood(id: Long) = withContext(Dispatchers.IO) {
        savedFoodDao.softDelete(id, Instant.now())
        CloudSyncWorker.enqueueDebouncedIncremental(context)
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

        val foodLogsByDate = foodLogs.filter { it.deletedAt == null }.groupBy { it.logicalDate }

        val dailyCalories = (0L..13L).map { offset ->
            val d = windowStart.plusDays(offset)
            val dayFood = foodLogsByDate[d].orEmpty()
            val foodKcal = dayFood.sumOf { it.kcal }
            val stackContrib = StackProteinEstimator.computeForLogicalDate(
                logicalDate = d,
                items = stackItems,
                logs = stackLogs,
                zoneId = zoneId,
                foodLogs = dayFood
            )
            DailyCaloriePoint(date = d, totalKcal = foodKcal + stackContrib.estimatedKcal)
        }

        val weightWindowStart = referenceDate.minusDays((AdaptiveEnergyEngine.EXTENDED_WEIGHT_LOOKBACK_DAYS - 1).toLong())
        val allBwInWindow = bodyWeightDao.getAllAsc()
            .filter { it.deletedAt == null }
            .filter { !it.date.isBefore(weightWindowStart) && !it.date.isAfter(referenceDate) }
        val outlierDates = allBwInWindow.filter { it.flaggedOutlier }.map { it.date }.toSet()
        val bwWeights = allBwInWindow
            .filter { !it.flaggedOutlier }
            .associate { it.date to it.kg }

        val scaleWeights = scaleReadingsRepository.readingsByDate.first()
            .filterKeys { d -> !d.isBefore(weightWindowStart) && !d.isAfter(referenceDate) && d !in outlierDates }
            .mapValues { (_, snap) -> snap.weightKg }

        val mergedDates = (bwWeights.keys + scaleWeights.keys).distinct().sorted()
        val weightPoints = mergedDates.mapNotNull { d ->
            val kg = scaleWeights[d] ?: bwWeights[d] ?: return@mapNotNull null
            DailyWeightPoint(date = d, weightKg = kg)
        }

        val logicalToday = StackDayClock.logicalToday(zoneId)
        AdaptiveEnergyEngine.evaluate(
            weights = weightPoints,
            dailyCalories = dailyCalories,
            goalMode = prefs.nutritionGoalMode,
            currentTargetKcal = prefs.targetKcal,
            targetWeeklyWeightDeltaKg = prefs.targetWeeklyWeightDeltaKg,
            referenceDate = referenceDate,
            excludeDate = if (referenceDate == logicalToday) logicalToday else null
        )
    }

    private suspend fun upsertSavedFoodInTx(
        item: ParsedFoodItem,
        grams: Double,
        now: Instant
    ): Long {
        val normalizedName = normalizeFoodName(item.name).ifBlank { item.name.trim() }
        val cleanUk = normalizeFoodName(item.nameUk).ifBlank { normalizedName }
        val cleanEn = normalizeFoodName(item.nameEn).ifBlank { normalizedName }
        val targetKey = normalizedFoodKey(normalizedName)
        val ukKey = normalizedFoodKey(cleanUk)
        val enKey = normalizedFoodKey(cleanEn)
        val existing = item.matchedSavedFoodId?.let { savedFoodDao.getById(it) }
            ?.takeIf { it.deletedAt == null }
            ?: savedFoodDao.getActiveOnce().firstOrNull { sf ->
                val keys = setOf(normalizedFoodKey(sf.name), normalizedFoodKey(sf.nameUk), normalizedFoodKey(sf.nameEn))
                targetKey in keys || (ukKey.isNotBlank() && ukKey in keys) || (enKey.isNotBlank() && enKey in keys)
            }

        val scale = 100.0 / grams
        val newKcal100 = round1(item.kcal.coerceAtLeast(0.0) * scale)
        val newProt100 = round1(item.proteinG.coerceAtLeast(0.0) * scale)
        val newFat100 = round1(item.fatG.coerceAtLeast(0.0) * scale)
        val newCarbs100 = round1(item.carbsG.coerceAtLeast(0.0) * scale)
        val newFiber100 = round1(item.fiberG.coerceAtLeast(0.0) * scale)
        val newCaf100 = (item.caffeineMg.coerceAtLeast(0) * scale).roundToInt().coerceAtLeast(0)

        if (existing != null) {
            val updatedUk = if (existing.nameUk.isBlank() || existing.nameUk == existing.name) cleanUk else existing.nameUk
            val updatedEn = if (existing.nameEn.isBlank() || existing.nameEn == existing.name) cleanEn else existing.nameEn
            val shouldUpdateMacros = item.source == FoodLogSource.MANUAL || item.source == FoodLogSource.AI_VISION ||
                (existing.caffeineMg == 0 && newCaf100 > 0)
            if (shouldUpdateMacros || updatedUk != existing.nameUk || updatedEn != existing.nameEn) {
                savedFoodDao.update(
                    existing.copy(
                        name = normalizedName.ifBlank { existing.name },
                        nameUk = updatedUk,
                        nameEn = updatedEn,
                        kcalPer100g = if (shouldUpdateMacros && newKcal100 > 0.0) newKcal100 else existing.kcalPer100g,
                        proteinPer100g = if (shouldUpdateMacros) newProt100 else existing.proteinPer100g,
                        fatPer100g = if (shouldUpdateMacros) newFat100 else existing.fatPer100g,
                        carbsPer100g = if (shouldUpdateMacros) newCarbs100 else existing.carbsPer100g,
                        fiberPer100g = if (shouldUpdateMacros) newFiber100 else existing.fiberPer100g,
                        caffeineMg = if (shouldUpdateMacros || (existing.caffeineMg == 0 && newCaf100 > 0)) newCaf100 else existing.caffeineMg,
                        useCount = existing.useCount + 1,
                        lastUsedAt = now,
                        updatedAt = now,
                        syncState = SyncState.PENDING_UPLOAD
                    )
                )
            } else {
                savedFoodDao.incrementUsage(existing.id, now)
            }
            return existing.id
        }

        return savedFoodDao.insert(
            SavedFoodEntity(
                name = normalizedName,
                nameUk = cleanUk,
                nameEn = cleanEn,
                defaultGrams = round1(grams),
                kcalPer100g = newKcal100,
                proteinPer100g = newProt100,
                fatPer100g = newFat100,
                carbsPer100g = newCarbs100,
                fiberPer100g = newFiber100,
                caffeineMg = newCaf100,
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
            val foodCaffeineMg = activeFoodLogs.sumOf { it.caffeineMg.coerceAtLeast(0) }

            val stackContribution = StackProteinEstimator.computeForLogicalDate(
                logicalDate = logicalDate,
                items = stackItems,
                logs = stackLogs,
                zoneId = zoneId,
                foodLogs = activeFoodLogs
            )

            return DailyNutritionSummary(
                logicalDate = logicalDate,
                foodLogs = activeFoodLogs,
                foodKcal = foodKcal,
                foodProteinG = foodProtein,
                foodFatG = foodFat,
                foodCarbsG = foodCarbs,
                foodFiberG = foodFiber,
                foodCaffeineMg = foodCaffeineMg,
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
