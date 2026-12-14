package com.gymtracker.app.domain

import com.gymtracker.app.data.ai.FoodAiParser
import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.DoctorVisitEntity
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.FoodLogEntity
import com.gymtracker.app.data.db.FoodLogSource
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.HealthEventType
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.MedicalCaseEntity
import com.gymtracker.app.data.db.MedicalCaseStatus
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.SavedFoodEntity
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementLogEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.db.SupplementTrigger
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SupplementWithSchedules
import com.gymtracker.app.data.prefs.NutritionGoalMode
import com.gymtracker.app.data.repo.MedicalRecordsRepository
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import com.gymtracker.app.ui.nutrition.NutritionDraftItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class Sprint2DomainTest {

    private val utc = ZoneId.of("UTC")

    @Test
    fun `unified food and supplement caffeine decay has zero double count and propagates edits and deletes`() {
        val t0 = Instant.parse("2026-12-10T08:00:00Z")
        val now = Instant.parse("2026-12-10T13:00:00Z") // 5h later -> 50% decay with 5h half-life

        val preItem = SupplementItemEntity(
            id = 1L, nameEn = "Pre-Workout", nameUk = "Передтрен",
            category = SupplementCategory.PRE_WORKOUT, defaultDose = 1.0,
            unit = SupplementUnit.SCOOP, caffeineMgPerServing = 200
        )
        val suppLog = SupplementLogEntity(id = 10L, supplementId = 1L, takenAt = t0, dose = 1.0, caffeineMg = 200)
        val coffeeFood = FoodLogEntity(
            id = 20L, logicalDate = LocalDate.of(2026, 12, 10), loggedAt = t0,
            name = "Еспресо", nameUk = "Еспресо", nameEn = "Espresso",
            grams = 30.0, kcal = 3.0, proteinG = 0.0, fatG = 0.0, carbsG = 0.5, caffeineMg = 100
        )

        // Include duplicate log object to verify zero double counting
        val unified = CaffeineHalfLifeEngine.buildUnifiedDoses(
            supplementLogs = listOf(suppLog, suppLog),
            supplementItems = listOf(preItem),
            foodLogs = listOf(coffeeFood, coffeeFood),
            isUk = false
        )
        assertEquals(2, unified.size)
        val analysis = CaffeineHalfLifeEngine.analyze(unified, now = now, halfLifeHours = 5.0, zoneId = utc)
        assertEquals(300, analysis.totalTodayMg)
        assertEquals(150.0, analysis.activeMgNow, 0.5)

        // Deleting the food log immediately drops active mg from 150 -> 100
        val afterDelete = CaffeineHalfLifeEngine.buildUnifiedDoses(
            supplementLogs = listOf(suppLog),
            supplementItems = listOf(preItem),
            foodLogs = listOf(coffeeFood.copy(deletedAt = now)),
            isUk = false
        )
        val analysisAfterDelete = CaffeineHalfLifeEngine.analyze(afterDelete, now = now, halfLifeHours = 5.0, zoneId = utc)
        assertEquals(200, analysisAfterDelete.totalTodayMg)
        assertEquals(100.0, analysisAfterDelete.activeMgNow, 0.5)

        // Iron + Coffee live interaction warning works from food caffeine without any caffeine supplement
        val ironItem = SupplementWithSchedules(
            item = SupplementItemEntity(
                id = 2L, nameEn = "Iron", nameUk = "Залізо",
                category = SupplementCategory.MINERAL, defaultDose = 1.0, unit = SupplementUnit.CAPSULE
            ),
            schedules = emptyList()
        )
        val interactions = SupplementInteractionEngine.analyzeStack(
            items = listOf(ironItem),
            todayLogs = emptyList(),
            now = t0.plusSeconds(30 * 60L),
            zoneId = utc,
            foodCaffeineLogs = listOf(coffeeFood)
        )
        assertTrue(interactions.any { it.id == "sep_iron_food_caffeine" && it.kind == InteractionKind.CONFLICT })
    }

    @Test
    fun `bilingual food search matches both nameUk and nameEn and macro rescaling has zero drift`() {
        val espresso = SavedFoodEntity(
            id = 1L, name = "Еспресо", nameUk = "Еспресо", nameEn = "Espresso",
            defaultGrams = 30.0, kcalPer100g = 9.0, proteinPer100g = 0.1,
            fatPer100g = 0.2, carbsPer100g = 1.7, caffeineMg = 212
        )
        assertTrue(espresso.matchesQuery("espresso"))
        assertTrue(espresso.matchesQuery("еспресо"))
        assertEquals("Espresso", espresso.localizedName(isUk = false))
        assertEquals("Еспресо", espresso.localizedName(isUk = true))

        val (matchedEn, unmatchedEn) = FoodAiParser.matchLocalCatalogSegments(
            query = "60ml espresso",
            savedFoods = listOf(espresso)
        )
        assertTrue(unmatchedEn.isEmpty())
        assertEquals(1, matchedEn.size)
        assertEquals(127, matchedEn.first().caffeineMg)

        // Multi-keystroke scaling (100g -> 1g -> 15g -> 150g) must not suffer cumulative rounding drift
        val draft = NutritionDraftItem(
            name = "Chicken", grams = 100.0, kcal = 155.0,
            proteinG = 30.0, fatG = 3.5, carbsG = 0.0, fiberG = 0.0, caffeineMg = 40
        )
        val afterTyping = draft.scaledToGrams(1.0).scaledToGrams(15.0).scaledToGrams(150.0)
        assertEquals(150.0, afterTyping.grams, 0.01)
        assertEquals(232.5, afterTyping.kcal, 0.01)
        assertEquals(45.0, afterTyping.proteinG, 0.01)
        assertEquals(60, afterTyping.caffeineMg)
    }

    @Test
    fun `protein deduplication excludes collagen, avoids whey double counting, and preserves deleted tub history`() {
        val day = LocalDate.of(2026, 12, 10)
        val takenAt = Instant.parse("2026-12-10T10:00:00Z")
        val whey = SupplementItemEntity(
            id = 1L, nameEn = "Whey Protein", nameUk = "Сироватковий протеїн",
            category = SupplementCategory.PROTEIN, defaultDose = 1.0, unit = SupplementUnit.SCOOP,
            deletedAt = Instant.parse("2026-12-11T00:00:00Z") // deleted later!
        )
        val collagen = SupplementItemEntity(
            id = 2L, nameEn = "Hydrolyzed Collagen", nameUk = "Колаген",
            category = SupplementCategory.PROTEIN, defaultDose = 10.0, unit = SupplementUnit.G
        )
        val wheyLog = SupplementLogEntity(id = 10L, supplementId = 1L, takenAt = takenAt, dose = 1.0)
        val collagenLog = SupplementLogEntity(id = 11L, supplementId = 2L, takenAt = takenAt, dose = 10.0)

        // Without food whey: deleted whey tub STILL contributes historical 24g, collagen excluded
        val noFood = StackProteinEstimator.computeForLogicalDate(
            logicalDate = day,
            items = listOf(whey, collagen),
            logs = listOf(wheyLog, collagenLog),
            zoneId = utc
        )
        assertEquals(24.0, noFood.proteinG, 0.1)
        assertEquals(120.0, noFood.estimatedKcal, 0.1)

        // With whey logged in Food as well: Stack does NOT double count
        val foodWhey = FoodLogEntity(
            id = 99L, logicalDate = day, loggedAt = takenAt,
            name = "Сироватковий протеїн", grams = 30.0, kcal = 120.0,
            proteinG = 24.0, fatG = 1.0, carbsG = 3.0
        )
        val withFood = StackProteinEstimator.computeForLogicalDate(
            logicalDate = day,
            items = listOf(whey, collagen),
            logs = listOf(wheyLog, collagenLog),
            zoneId = utc,
            foodLogs = listOf(foodWhey)
        )
        assertEquals(0.0, withFood.proteinG, 0.01)

        // AdaptiveEnergyEngine excludes incomplete current day when excludeDate is set
        val eval = AdaptiveEnergyEngine.evaluate(
            weights = (0L..13L).map { DailyWeightPoint(day.minusDays(it), 90.0) },
            dailyCalories = (1L..13L).map { DailyCaloriePoint(day.minusDays(it), 2400.0) } +
                DailyCaloriePoint(day, 900.0), // incomplete today
            goalMode = NutritionGoalMode.MAINTAIN,
            currentTargetKcal = 2400,
            targetWeeklyWeightDeltaKg = 0.0,
            referenceDate = day,
            excludeDate = day
        )
        assertEquals(2400.0, eval.avgDailyKcal!!, 0.1)
    }

    @Test
    fun `canonical body weight resolver and BodyMetricSeries honor flaggedOutlier and soft deletes`() {
        val d1 = LocalDate.of(2026, 12, 1)
        val d2 = LocalDate.of(2026, 12, 2)
        val d3 = LocalDate.of(2026, 12, 3)

        val bws = listOf(
            BodyWeightEntity(id = 1, date = d1, kg = 95.0, source = DataSource.APP),
            BodyWeightEntity(id = 2, date = d2, kg = 140.0, source = DataSource.APP, flaggedOutlier = true),
            BodyWeightEntity(id = 3, date = d3, kg = 94.0, source = DataSource.APP, deletedAt = Instant.now())
        )
        val scales = mapOf(
            d1 to ScaleReadingSnapshot(d1.toString(), 1000L, 95.0, null, 28.0, 75.0, 1900, 10, 20.0, 76.0, 55.0, 60.0, 3.2, 18.0, 30, null, null, null),
            d2 to ScaleReadingSnapshot(d2.toString(), 2000L, 140.0, null, 41.0, 75.0, 2200, 15, 35.0, 91.0, 45.0, 65.0, 3.5, 15.0, 40, null, null, null),
            d3 to ScaleReadingSnapshot(d3.toString(), 3000L, 94.0, null, 27.8, 75.0, 1890, 10, 19.5, 75.6, 55.2, 59.8, 3.2, 18.1, 30, null, null, null)
        )

        val latest = CanonicalBodyWeightResolver.resolveLatest(bws, scales, fallbackKg = 80.0)
        assertEquals(95.0, latest.weightKg, 0.01)
        assertEquals(d1, latest.date)

        val series = BodyMetricSeries.buildSeries(
            metric = BodyCompositionMetric.WEIGHT_KG,
            bodyWeights = bws,
            scaleReadingsByDate = scales,
            range = BodyMetricRange.M1,
            heightCm = 182,
            today = d3
        )
        assertEquals(1, series.points.size)
        assertEquals(95.0, series.points.first().value, 0.01)
    }

    @Test
    fun `workout-day-only supplement streaks do not break on rest days and respect createdAt without 14-day cap`() {
        val today = LocalDate.of(2026, 12, 20)
        val created20dAgo = today.minusDays(25).atStartOfDay(utc).toInstant()

        val dailyVitD = SupplementWithSchedules(
            item = SupplementItemEntity(
                id = 1L, nameEn = "Vitamin D3", nameUk = "Вітамін D3",
                category = SupplementCategory.VITAMIN, defaultDose = 2000.0,
                unit = SupplementUnit.IU, createdAt = created20dAgo
            ),
            schedules = listOf(
                SupplementScheduleEntity(
                    id = 101L, supplementId = 1L, triggerType = SupplementTrigger.WITH_MEAL,
                    timeOfDay = LocalTime.of(9, 0), onlyOnWorkoutDays = false
                )
            )
        )
        val preWorkout = SupplementWithSchedules(
            item = SupplementItemEntity(
                id = 2L, nameEn = "Pre-Workout", nameUk = "Передтрен",
                category = SupplementCategory.PRE_WORKOUT, defaultDose = 1.0,
                unit = SupplementUnit.SCOOP, createdAt = created20dAgo
            ),
            schedules = listOf(
                SupplementScheduleEntity(
                    id = 102L, supplementId = 2L, triggerType = SupplementTrigger.BEFORE_WORKOUT,
                    onlyOnWorkoutDays = true
                )
            )
        )
        // Newly added supplement created TODAY must not crash the 20-day streak!
        val brandNewZinc = SupplementWithSchedules(
            item = SupplementItemEntity(
                id = 3L, nameEn = "Zinc", nameUk = "Цинк",
                category = SupplementCategory.MINERAL, defaultDose = 25.0,
                unit = SupplementUnit.MG, createdAt = today.atTime(10, 0).atZone(utc).toInstant()
            ),
            schedules = listOf(
                SupplementScheduleEntity(
                    id = 103L, supplementId = 3L, triggerType = SupplementTrigger.WITH_MEAL,
                    timeOfDay = LocalTime.of(14, 0)
                )
            )
        )

        // 20 consecutive days: even offsets are workout days, odd offsets are rest days
        val workoutDates = (0L..19L).filter { it % 2L == 0L }.map { today.minusDays(it) }.toSet()
        val logs = mutableListOf<SupplementLogEntity>()
        var logId = 1L
        for (offset in 0L..19L) {
            val d = today.minusDays(offset)
            logs += SupplementLogEntity(
                id = logId++, supplementId = 1L,
                takenAt = d.atTime(9, 30).atZone(utc).toInstant(), dose = 2000.0
            )
            if (d in workoutDates) {
                logs += SupplementLogEntity(
                    id = logId++, supplementId = 2L,
                    takenAt = d.atTime(17, 0).atZone(utc).toInstant(), dose = 1.0
                )
            }
        }

        // At 11:00 AM today, brandNewZinc (due at 14:00) is in the future so today is still 100%!
        val nowToday11am = today.atTime(11, 0).atZone(utc).toInstant()
        val (streak, adherence) = SupplementScheduleEngine.computeStreakAndAdherence(
            items = listOf(dailyVitD, preWorkout, brandNewZinc),
            logs = logs,
            today = today,
            zoneId = utc,
            days = 14,
            workoutDates = workoutDates,
            now = nowToday11am
        )
        assertEquals(20, streak) // Exceeds old 14-day cap!
        assertEquals(100, adherence)
    }

    @Test
    fun `emr parser never produces generic Osnovnyi diagnosis and unified illness propagates to safety and readiness`() {
        val rawDoc = """
            ОН Клінік Одеса
            Консультація отоларинголога
            Діагноз:
            Основний
        """.trimIndent()
        val draft = PrescriptionTextParser.parse(rawDoc)
        assertNull(draft.diagnosis)
        assertTrue(MedicalRecordsRepository.isGenericPlaceholderCaseTitle("Основний"))
        assertTrue(MedicalRecordsRepository.isGenericPlaceholderCaseTitle("Консультація"))
        assertFalse(MedicalRecordsRepository.isGenericPlaceholderCaseTitle("Гострий риносинусит"))

        val today = LocalDate.of(2026, 12, 10)
        val activeCase = MedicalCaseEntity(
            id = 5L, title = "Гострий бронхіт", status = MedicalCaseStatus.ACTIVE, startDate = today.minusDays(2)
        )
        val linkedEvent = HealthEventEntity(
            id = 9L, type = HealthEventType.ILLNESS, title = "Бронхіт",
            startDate = today.minusDays(2), medicalCaseId = 5L
        )
        // Linked HealthEvent + MedicalCase merge into 1 single Active Illness (zero duplication)
        val unified = UnifiedHealthStatusProvider.evaluate(listOf(linkedEvent), listOf(activeCase), today)
        assertEquals(1, unified.activeEpisodes.size)
        assertTrue(unified.hasActiveIllness)

        // Even with ONLY a MedicalCaseEntity (no HealthEvent), safety engine flags ACTIVE_ILLNESS
        val bench = ExerciseEntity(
            id = 1L, slug = "bench", nameEn = "Bench Press", nameUk = "Жим лежачи",
            type = ExerciseType.WEIGHTED, primaryMuscle = Muscle.CHEST, calorieTier = CalorieTier.TIER_2_UPPER_COMPOUND
        )
        val assessment = WorkoutHealthSafetyEngine.assessExercise(
            exercise = bench,
            allExercises = listOf(bench),
            ctx = WorkoutHealthContext(today = today, now = Instant.now(), medicalCases = listOf(activeCase))
        )
        assertEquals(SafetyLevel.AVOID, assessment.level)
        assertTrue(HealthFlagKind.ACTIVE_ILLNESS in assessment.flags)

        // ReadinessEngine also picks up active MedicalCaseEntity illness
        assertTrue(UnifiedHealthStatusProvider.hasActiveIllness(emptyList(), listOf(activeCase), today))
    }

    @Test
    fun `SmartCheckupEngine requires 60 pct coverage and ignores resolved case follow-ups, MuscleRecovery caps injured muscles`() {
        val today = LocalDate.of(2026, 12, 10)
        // 1 single glucose marker must NOT mark the 18-marker annual panel UP_TO_DATE!
        val singleGlucoseReport = LabReportWithMarkers(
            report = LabReportEntity(id = 1L, reportDate = today.minusDays(5)),
            markers = listOf(
                LabMarkerEntity(id = 1L, labReportId = 1L, markerCode = "GLUCOSE", markerName = "Glucose", value = 4.9, unit = "mmol/L")
            )
        )
        val resolvedCase = MedicalCaseEntity(
            id = 2L, title = "Old Sinusitis", status = MedicalCaseStatus.RESOLVED,
            startDate = today.minusDays(20), endDate = today.minusDays(10), followUpDate = today.minusDays(2)
        )
        val visitOnResolvedCase = DoctorVisitEntity(
            id = 3L, caseId = 2L, visitDate = today.minusDays(20), specialty = "ENT", followUpDate = today.minusDays(2)
        )

        val plan = SmartCheckupEngine.buildPlan(
            reports = listOf(singleGlucoseReport),
            stack = emptyList(),
            weightKg = 85.0,
            readiness = null,
            lastWorkoutAt = null,
            today = today,
            followUpVisits = listOf(visitOnResolvedCase),
            cases = listOf(resolvedCase)
        )
        val annual = plan.items.first { it.id == "checkup_annual_base" }
        assertEquals(CheckupUrgency.DUE_NOW, annual.urgency)
        assertTrue(plan.items.none { it.id == "followup_visit_3" })
        assertTrue(plan.items.none { it.id == "followup_case_2" })

        // MuscleRecoveryEngine caps injured muscles strictly below 100%
        val recSnap = MuscleRecoveryEngine.computeRecoveryState(
            completedWorkouts = emptyList(),
            injuredMuscles = mapOf(RecoveryMuscleGroup.SHOULDERS to today)
        )
        val shoulderItem = recSnap.items.first { it.group == RecoveryMuscleGroup.SHOULDERS }
        assertTrue(shoulderItem.isInjured)
        assertTrue(shoulderItem.recoveryPercent <= MuscleRecoveryEngine.INJURED_READINESS_CAP_PCT)
        assertTrue(shoulderItem.recoveryPercent < 100)
    }
}
