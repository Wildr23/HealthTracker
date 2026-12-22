package com.gymtracker.app.domain

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gymtracker.app.data.ai.ParsedFoodItem
import com.gymtracker.app.data.db.FoodLogSource
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementLogEntity
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.health.FakeHealthDataSource
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.NutritionRepository
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class StackProteinDeduplicationTest {

    private lateinit var context: Context
    private lateinit var db: GymTrackerDatabase
    private lateinit var nutritionRepo: NutritionRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, GymTrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val prefs = UserPreferencesRepository(context)
        val scaleRepo = ScaleReadingsRepository(context, db.bodyWeightDao(), FakeHealthDataSource(), prefs)
        nutritionRepo = NutritionRepository(
            context = context,
            database = db,
            foodLogDao = db.foodLogDao(),
            savedFoodDao = db.savedFoodDao(),
            supplementDao = db.supplementDao(),
            bodyWeightDao = db.bodyWeightDao(),
            scaleReadingsRepository = scaleRepo,
            prefsRepo = prefs,
            dayClockFlow = DayClockFlow()
        )
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `stack protein supplements contribute to daily totals without duplicating rows into food_logs and respect 4am cutoff`() = runTest {
        val zone = ZoneId.of("Europe/Kyiv")
        val logicalDay = LocalDate.of(2026, 12, 4)

        // Seed Whey Protein (scoop), Egg Albumin (grams), and Creatine (non-protein)
        val wheyId = db.supplementDao().insertItem(
            SupplementItemEntity(
                nameEn = "Whey Protein",
                nameUk = "Сироватковий протеїн",
                category = SupplementCategory.PROTEIN,
                defaultDose = 1.0,
                unit = SupplementUnit.SCOOP
            )
        )
        val albuminId = db.supplementDao().insertItem(
            SupplementItemEntity(
                nameEn = "Egg Albumin",
                nameUk = "Яєчний альбумін",
                category = SupplementCategory.OTHER,
                defaultDose = 30.0,
                unit = SupplementUnit.G
            )
        )
        val creatineId = db.supplementDao().insertItem(
            SupplementItemEntity(
                nameEn = "Creatine Monohydrate",
                nameUk = "Креатин",
                category = SupplementCategory.CREATINE,
                defaultDose = 5.0,
                unit = SupplementUnit.G
            )
        )

        // Log 1 scoop whey at 18:00 on 2026-12-04 -> 24g P, 120 kcal
        val wheyTakenAt = LocalDateTime.of(2026, 12, 4, 18, 0).atZone(zone).toInstant()
        db.supplementDao().insertLog(
            SupplementLogEntity(supplementId = wheyId, takenAt = wheyTakenAt, dose = 1.0)
        )
        // Log 30g egg albumin at 00:30 on 2026-12-05 (before 04:00 cutoff -> belongs to 2026-12-04!) -> 24g P, 120 kcal
        val lateNightAlbumin = LocalDateTime.of(2026, 12, 5, 0, 30).atZone(zone).toInstant()
        db.supplementDao().insertLog(
            SupplementLogEntity(supplementId = albuminId, takenAt = lateNightAlbumin, dose = 30.0)
        )
        // Log Creatine at 18:00 (must NOT be counted as protein)
        db.supplementDao().insertLog(
            SupplementLogEntity(supplementId = creatineId, takenAt = wheyTakenAt, dose = 5.0)
        )
        // Log soft-deleted whey (must NOT be counted)
        db.supplementDao().insertLog(
            SupplementLogEntity(
                supplementId = wheyId,
                takenAt = wheyTakenAt.plusSeconds(60),
                dose = 2.0,
                deletedAt = Instant.now()
            )
        )

        // Log 1 real meal into food_logs via NutritionRepository (should also upsert into saved_foods)
        nutritionRepo.logFoodItems(
            items = listOf(
                ParsedFoodItem(
                    name = "Chicken breast",
                    grams = 200.0,
                    kcal = 330.0,
                    proteinG = 62.0,
                    fatG = 7.2,
                    carbsG = 0.0,
                    fiberG = 0.0,
                    mealType = MealType.LUNCH,
                    source = FoodLogSource.AI_TEXT
                )
            ),
            logicalDate = logicalDay,
            defaultMealType = MealType.LUNCH,
            loggedAt = LocalDateTime.of(2026, 12, 4, 13, 0).atZone(zone).toInstant()
        )

        val summary = nutritionRepo.getDailySummaryOnce(logicalDay, zone)
        // food_logs MUST contain only the 1 real meal (NO duplicated rows from Stack!)
        assertEquals(1, db.foodLogDao().getAllOnce().size)
        assertEquals(1, summary.foodLogs.size)
        assertEquals(330.0, summary.foodKcal, 0.1)
        assertEquals(62.0, summary.foodProteinG, 0.1)

        // Stack protein contribution = 1 scoop whey (24g, 120kcal) + 30g egg albumin (24g, 120kcal)
        assertEquals(2, summary.stackProteinContribution.entries.size)
        assertEquals(48.0, summary.stackProteinContribution.proteinG, 0.1)
        assertEquals(240.0, summary.stackProteinContribution.estimatedKcal, 0.1)

        // Combined daily totals
        assertEquals(570.0, summary.totalKcal, 0.1)
        assertEquals(110.0, summary.totalProteinG, 0.1)

        // Next logical day (2026-12-05) must NOT double-count the 00:30 AM egg albumin shake
        val nextDaySummary = nutritionRepo.getDailySummaryOnce(logicalDay.plusDays(1), zone)
        assertEquals(0, nextDaySummary.stackProteinContribution.entries.size)
        assertEquals(0.0, nextDaySummary.totalProteinG, 0.01)

        // Calling getDailySummaryOnce again still leaves food_logs at 1 row, and saved_foods has 1 upserted item
        nutritionRepo.getDailySummaryOnce(logicalDay, zone)
        assertEquals(1, db.foodLogDao().getAllOnce().size)
        assertEquals(1, db.savedFoodDao().getActiveOnce().size)
    }
}
