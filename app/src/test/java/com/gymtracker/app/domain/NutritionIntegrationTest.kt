package com.gymtracker.app.domain

import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.FoodLogEntity
import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.data.db.ReportPeriodType
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementLogEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.db.SupplementTrigger
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SupplementWithSchedules
import com.gymtracker.app.data.prefs.NutritionGoalMode
import com.gymtracker.app.data.repo.NutritionRepository
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import com.gymtracker.app.domain.ai.AiClinicalPromptPolicy
import com.gymtracker.app.domain.ai.StructuredAiParser
import com.gymtracker.app.domain.holistic.HolisticHealthSnapshotBuilder
import com.gymtracker.app.domain.holistic.StackOptimizationActionType
import com.gymtracker.app.domain.holistic.SupplementLabGapEngine
import com.gymtracker.app.ui.insights.formatNutritionSummary
import com.gymtracker.app.ui.insights.formatStackLabsSummary
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class NutritionIntegrationTest {

    private val zone = ZoneId.of("Europe/Kyiv")
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `pre-workout fueling warns when fasted or low recent carbs and confirms when well-fueled`() {
        val today = LocalDate.of(2026, 12, 4)
        val now = LocalDateTime.of(2026, 12, 4, 17, 0).atZone(zone).toInstant()

        // 1. Fasted scenario: last meal was yesterday at 20:00 (21h ago), nothing today
        val yesterdayMeal = FoodLogEntity(
            id = 1L,
            logicalDate = today.minusDays(1),
            loggedAt = LocalDateTime.of(2026, 12, 3, 20, 0).atZone(zone).toInstant(),
            mealType = MealType.DINNER,
            name = "Salmon & Rice",
            grams = 350.0,
            kcal = 720.0,
            proteinG = 45.0,
            fatG = 22.0,
            carbsG = 80.0
        )
        val emptyToday = NutritionRepository.buildDailySummary(today, emptyList(), emptyList(), emptyList(), zone)
        val yesterdaySummary = NutritionRepository.buildDailySummary(today.minusDays(1), listOf(yesterdayMeal), emptyList(), emptyList(), zone)

        val fastedCtx = PreWorkoutFuelingEngine.buildContext(
            todaySummary = emptyToday,
            yesterdaySummary = yesterdaySummary,
            activeCaffeineMgNow = 140.0,
            caffeineSleepStatus = CaffeineSleepStatus.SAFE,
            targetKcal = 2500,
            targetCarbsG = 260,
            now = now
        )
        val fastedAssessment = PreWorkoutFuelingEngine.assess(fastedCtx, isHeavySession = true)
        assertEquals(PreWorkoutFuelingStatus.FASTED, fastedAssessment.status)
        assertTrue(fastedAssessment.isWarning)
        assertTrue(fastedAssessment.calloutEn.contains("fasted", ignoreCase = true))
        assertTrue(fastedAssessment.calloutUk.contains("натщесерце", ignoreCase = true))

        // Verify offline pre-workout briefing includes the fasted warning & JSON includes preWorkoutFueling
        val recovery = MuscleRecoveryEngine.computeRecoveryState(completedWorkouts = emptyList())
        val prePayload = AiPayloadBuilder.buildPreWorkoutPayloadJson(
            day = null,
            recovery = recovery,
            latestVitals = null,
            activePainLogs = emptyList(),
            exerciseBestE1rms = emptyMap(),
            fueling = fastedCtx
        )
        val preObj = json.parseToJsonElement(prePayload).jsonObject["preWorkoutFueling"]?.jsonObject
        assertNotNull(preObj)
        assertEquals("FASTED", preObj!!["status"]?.jsonPrimitive?.content)
        assertEquals(140.0, preObj["activeCaffeineMgNow"]?.jsonPrimitive?.doubleOrNull ?: 0.0, 0.1)

        val offlineBriefing = AiPayloadBuilder.buildOfflinePreWorkoutBriefing(
            day = null,
            recovery = recovery,
            latestVitals = null,
            activePainLogs = emptyList(),
            exerciseBestE1rms = emptyMap(),
            payloadJson = prePayload,
            isUk = true,
            fueling = fastedCtx
        )
        assertTrue(offlineBriefing.actionBullets.any { it.contains("натщесерце", ignoreCase = true) })

        // 2. Low recent carbs scenario: ate chicken breast 2h ago (high protein, 5g carbs)
        val lowCarbMeal = FoodLogEntity(
            id = 2L,
            logicalDate = today,
            loggedAt = LocalDateTime.of(2026, 12, 4, 15, 0).atZone(zone).toInstant(),
            mealType = MealType.LUNCH,
            name = "Chicken Salad",
            grams = 250.0,
            kcal = 280.0,
            proteinG = 50.0,
            fatG = 6.0,
            carbsG = 5.0
        )
        val lowCarbToday = NutritionRepository.buildDailySummary(today, listOf(lowCarbMeal), emptyList(), emptyList(), zone)
        val lowCarbCtx = PreWorkoutFuelingEngine.buildContext(
            todaySummary = lowCarbToday,
            yesterdaySummary = yesterdaySummary,
            now = now
        )
        val lowCarbAssessment = PreWorkoutFuelingEngine.assess(lowCarbCtx, isHeavySession = true)
        assertEquals(PreWorkoutFuelingStatus.LOW_CARBS_RECENT, lowCarbAssessment.status)
        assertTrue(lowCarbAssessment.isWarning)

        // 3. Well-fueled scenario: ate oats + banana 90 min ago (70g carbs, 520 kcal) + 160mg active caffeine
        val solidMeal = FoodLogEntity(
            id = 3L,
            logicalDate = today,
            loggedAt = LocalDateTime.of(2026, 12, 4, 15, 30).atZone(zone).toInstant(),
            mealType = MealType.SNACK,
            name = "Oats + Banana + Honey",
            grams = 300.0,
            kcal = 520.0,
            proteinG = 18.0,
            fatG = 10.0,
            carbsG = 78.0
        )
        val wellFueledYesterday = FoodLogEntity(
            id = 4L,
            logicalDate = today.minusDays(1),
            loggedAt = LocalDateTime.of(2026, 12, 3, 19, 0).atZone(zone).toInstant(),
            mealType = MealType.DINNER,
            name = "Full Day Meals",
            grams = 1200.0,
            kcal = 2500.0,
            proteinG = 180.0,
            fatG = 75.0,
            carbsG = 270.0
        )
        val wellToday = NutritionRepository.buildDailySummary(today, listOf(solidMeal), emptyList(), emptyList(), zone)
        val wellYest = NutritionRepository.buildDailySummary(today.minusDays(1), listOf(wellFueledYesterday), emptyList(), emptyList(), zone)
        val wellCtx = PreWorkoutFuelingEngine.buildContext(
            todaySummary = wellToday,
            yesterdaySummary = wellYest,
            activeCaffeineMgNow = 160.0,
            caffeineSleepStatus = CaffeineSleepStatus.SAFE,
            targetKcal = 2500,
            targetCarbsG = 260,
            now = now
        )
        val wellAssessment = PreWorkoutFuelingEngine.assess(wellCtx, isHeavySession = true)
        assertEquals(PreWorkoutFuelingStatus.WELL_FUELED, wellAssessment.status)
        assertFalse(wellAssessment.isWarning)
        assertTrue(wellAssessment.calloutEn.contains("160 mg"))
    }

    @Test
    fun `holistic snapshot computes total protein without double counting, detects late meals, and feeds habit correlations`() {
        val endDate = LocalDate.of(2026, 12, 14)
        val now = LocalDateTime.of(2026, 12, 14, 12, 0).atZone(zone).toInstant()

        val wheyItem = SupplementItemEntity(
            id = 10L,
            nameEn = "Whey Protein",
            nameUk = "Сироватковий протеїн",
            category = SupplementCategory.PROTEIN,
            defaultDose = 1.0,
            unit = SupplementUnit.SCOOP
        )
        val stack = listOf(SupplementWithSchedules(wheyItem, emptyList()))

        val foodLogs = mutableListOf<FoodLogEntity>()
        val suppLogs = mutableListOf<SupplementLogEntity>()
        val vitals = mutableListOf<DailyVitalsEntity>()
        val scaleReadings = mutableMapOf<LocalDate, ScaleReadingSnapshot>()

        // 14 days of nutrition + scale + sleep vitals:
        // Days 0..6 (prior week): weight ~82.0 kg, early dinner 19:00, good HR nadir (0.45)
        // Days 7..13 (recent week): weight ~81.5 kg, days 7..10 have late dinner 22:15 + late HR nadir (0.82)
        var logId = 1L
        var suppLogId = 1L
        for (offset in 0L..13L) {
            val day = endDate.minusDays(13L - offset)
            val isLateDay = offset in 7L..10L
            val dinnerHour = if (isLateDay) 22 else 19
            val dinnerMin = if (isLateDay) 15 else 0

            // Lunch: 1200 kcal, 80g P, 40g F, 120g C, 15g fiber
            foodLogs += FoodLogEntity(
                id = logId++,
                logicalDate = day,
                loggedAt = LocalDateTime.of(day.year, day.month, day.dayOfMonth, 13, 0).atZone(zone).toInstant(),
                mealType = MealType.LUNCH,
                name = "Lunch",
                grams = 500.0,
                kcal = 1200.0,
                proteinG = 80.0,
                fatG = 40.0,
                carbsG = 120.0,
                fiberG = 15.0
            )
            // Dinner: 800 kcal, 56g P, 25g F, 85g C, 10g fiber
            foodLogs += FoodLogEntity(
                id = logId++,
                logicalDate = day,
                loggedAt = LocalDateTime.of(day.year, day.month, day.dayOfMonth, dinnerHour, dinnerMin).atZone(zone).toInstant(),
                mealType = MealType.DINNER,
                name = "Dinner",
                grams = 400.0,
                kcal = 800.0,
                proteinG = 56.0,
                fatG = 25.0,
                carbsG = 85.0,
                fiberG = 10.0
            )
            // 1 scoop Whey from Stack (+24g P, +120 kcal) — also inject a duplicate in-memory entry with same id to verify no double counting
            val wheyLog = SupplementLogEntity(
                id = suppLogId++,
                supplementId = wheyItem.id,
                takenAt = LocalDateTime.of(day.year, day.month, day.dayOfMonth, 17, 0).atZone(zone).toInstant(),
                dose = 1.0
            )
            suppLogs += wheyLog
            suppLogs += wheyLog // duplicate in-memory log with same id must be deduplicated!

            val weightKg = if (offset < 7L) 82.0 else 81.5
            scaleReadings[day] = ScaleReadingSnapshot(
                dateIso = day.toString(),
                capturedAtEpochSec = day.atStartOfDay(zone).toEpochSecond(),
                weightKg = weightKg,
                bmi = 25.1,
                idealWeightKg = 74.0,
                bmrKcal = 1850,
                visceralFat = 8,
                fatPercent = 18.0,
                leanBodyMassKg = weightKg * 0.82
            )

            val nextMorning = day.plusDays(1)
            vitals += DailyVitalsEntity(
                date = nextMorning,
                sleepMinutes = if (isLateDay) 390 else 450,
                restingHr = if (isLateDay) 62 else 57,
                sleepHrNadirPct = if (isLateDay) 0.82 else 0.46,
                sleepHrMinNight = if (isLateDay) 56.0 else 50.0
            )
        }

        val holistic = HolisticHealthSnapshotBuilder.build(
            vitals = vitals,
            scaleReadings = scaleReadings,
            supplementStack = stack,
            supplementLogs = suppLogs,
            foodLogs = foodLogs,
            nutritionGoalMode = NutritionGoalMode.CUT,
            targetKcal = 2100,
            targetProteinG = 160,
            targetWeeklyWeightDeltaKg = -0.5,
            bedtimeMinutesOfDay = 23 * 60 + 30, // 23:30
            periodDays = 14,
            now = now,
            zoneId = zone
        )

        val nut = holistic.nutrition
        assertEquals(14, nut.loggedDaysCount)
        // Daily total = 2000 food kcal + 120 stack kcal = 2120 kcal
        assertEquals(2120.0, nut.avgDailyKcal ?: 0.0, 0.5)
        // Daily protein = 136g food + 24g stack = 160g total (NO double counting!)
        assertEquals(136.0, nut.avgDailyFoodProteinG ?: 0.0, 0.5)
        assertEquals(24.0, nut.avgDailyStackProteinG ?: 0.0, 0.5)
        assertEquals(160.0, nut.avgDailyTotalProteinG ?: 0.0, 0.5)
        // 160g / 81.5kg ≈ 1.96 g/kg BW
        assertEquals(1.96, nut.proteinGPerKgBodyWeight ?: 0.0, 0.02)
        assertNotNull(nut.proteinGPerKgLbm)
        assertEquals(25.0, nut.avgDailyFiberG ?: 0.0, 0.5)
        // 4 late meal nights (days 7..10 at 22:15)
        assertEquals(4, nut.lateMealNightsCount)
        assertNotNull(nut.avgLateMealNadirPct)
        assertNotNull(nut.avgEarlyMealNadirPct)
        assertTrue(nut.avgLateMealNadirPct!! > nut.avgEarlyMealNadirPct!!)
        // Adaptive TDEE evaluated: -0.5 kg/wk on 2120 kcal -> TDEE ≈ 2670 kcal
        assertNotNull(nut.adaptiveEnergy)
        assertEquals(AdaptiveEnergyStatus.ON_TRACK, nut.adaptiveEnergy!!.status)
        assertTrue((nut.adaptiveEnergy!!.estimatedTdeeKcal ?: 0) in 2600..2750)

        // Verify TrainingInsightsEngine produces nutrition-aware correlations & habit connections
        val insights = TrainingInsightsEngine.analyzeFromHolistic(
            holistic = holistic,
            vitals = vitals,
            scaleReadings = scaleReadings,
            supplementLogs = suppLogs,
            supplementStack = stack,
            now = now,
            zoneId = zone
        )
        assertTrue(insights.correlations.any { it.kind == CorrelationKind.LATE_MEAL_VS_SLEEP_HR })
        assertTrue(insights.correlations.any { it.kind == CorrelationKind.CALORIES_VS_WEIGHT_TREND })
        assertTrue(insights.habitConnections.any { it.kind == HabitConnectionKind.LATE_MEAL_VS_HR_NADIR && it.isUnlocked })
        assertTrue(insights.habitConnections.any { it.kind == HabitConnectionKind.CALORIES_VS_WEIGHT_TREND && it.isUnlocked })

        // Verify AI periodic metrics JSON includes nutritionSummary + adaptiveEnergy + late-meal timing
        val metricsJson = AiPayloadBuilder.buildPeriodicMetricsJson(
            snapshot = insights,
            periodType = ReportPeriodType.WEEKLY,
            vitals = vitals,
            recovery = MuscleRecoveryEngine.computeRecoveryState(completedWorkouts = emptyList()),
            labs = emptyList(),
            stack = stack,
            ageYears = 30,
            isMale = true,
            heightCm = 180,
            weightKg = 81.5,
            fatPercent = 18.0,
            lbmKg = 66.8,
            holisticSnapshot = holistic
        )
        val root = json.parseToJsonElement(metricsJson).jsonObject
        val nutJson = root["nutritionSummary"]?.jsonObject
        assertNotNull(nutJson)
        assertEquals(160.0, nutJson!!["avgDailyTotalProteinG"]?.jsonPrimitive?.doubleOrNull ?: 0.0, 0.5)
        assertEquals(136.0, nutJson["avgDailyFoodProteinG"]?.jsonPrimitive?.doubleOrNull ?: 0.0, 0.5)
        assertEquals(24.0, nutJson["avgDailyStackProteinG"]?.jsonPrimitive?.doubleOrNull ?: 0.0, 0.5)
        assertEquals(4, nutJson["lateMealNightsCount"]?.jsonPrimitive?.intOrNull)
        val adaptiveJson = nutJson["adaptiveEnergy"]?.jsonObject
        assertNotNull(adaptiveJson)
        assertEquals("ON_TRACK", adaptiveJson!!["status"]?.jsonPrimitive?.content)
        assertTrue((adaptiveJson["estimatedTdeeKcal"]?.jsonPrimitive?.intOrNull ?: 0) in 2600..2750)

        // Verify AI prompt enforces total protein evaluation, late-meal vs HR nadir, FOOD route, and Ukrainian purity
        val promptSpec = AiClinicalPromptPolicy.buildPeriodicReportPrompt(
            periodType = ReportPeriodType.WEEKLY,
            metricsJson = metricsJson,
            cycleNote = "",
            isUk = true
        )
        assertTrue(promptSpec.systemPrompt.contains("avgDailyTotalProteinG"))
        assertTrue(promptSpec.systemPrompt.contains("lateMealNightsCount"))
        assertTrue(promptSpec.systemPrompt.contains("FOOD"))
        assertTrue(promptSpec.systemPrompt.contains("UKRAINIAN LANGUAGE PURITY"))
        assertTrue(promptSpec.userPrompt.contains("nutritionSummary"))

        // Verify StructuredAiParser preserves FOOD targetRoute
        val sampleAiJson = """
            {
              "schemaVersion": 2,
              "periodLabel": "Dec 1 – Dec 14",
              "overallScoreLabel": "Сильний період",
              "executiveVerdict": "Загальний білок і калорійність у цілі.",
              "sections": [
                {"pillar":"TRAINING","status":"GOOD","headline":"Тренування","bullets":["Обсяг стабільний."]},
                {"pillar":"SLEEP_RECOVERY","status":"CAUTION","headline":"Сон","bullets":["Пізні вечері зміщують спад ЧСС."]},
                {"pillar":"STACK_ADHERENCE","status":"GOOD","headline":"Стек і харчування","bullets":["Загальний білок 160 г/д."]},
                {"pillar":"LABS_OPTIMIZATION","status":"GOOD","headline":"Аналізи","bullets":["Без відхилень."]}
              ],
              "actionPlan": [
                {"title":"Перенеси вечерю раніше","detail":"Завершуй прийом їжі за 2.5 год до сну.","targetRoute":"FOOD"}
              ]
            }
        """.trimIndent()
        val parsed = StructuredAiParser.parsePeriodicReport(
            rawSummary = sampleAiJson,
            periodType = ReportPeriodType.WEEKLY,
            isUk = true,
            usedAi = true
        )
        assertEquals("FOOD", parsed.actionPlan.firstOrNull()?.targetRoute)
    }

    @Test
    fun `nutrition-first protein SSOT suppresses stack protein warnings when food hits target and routes low food protein to FOOD`() {
        val endDate = LocalDate.of(2026, 12, 7)
        val now = LocalDateTime.of(endDate, LocalTime.of(12, 0)).atZone(zone).toInstant()

        val creatine = SupplementItemEntity(
            id = 1L,
            nameEn = "Creatine Monohydrate",
            nameUk = "Креатин",
            category = SupplementCategory.CREATINE,
            defaultDose = 5.0,
            unit = SupplementUnit.G
        )
        val wheyInStack = SupplementItemEntity(
            id = 2L,
            nameEn = "Whey Protein",
            nameUk = "Сироватковий протеїн",
            category = SupplementCategory.PROTEIN,
            defaultDose = 1.0,
            unit = SupplementUnit.SCOOP
        )
        val scale = mapOf(
            endDate to ScaleReadingSnapshot(
                dateIso = endDate.toString(),
                capturedAtEpochSec = now.epochSecond,
                weightKg = 98.0,
                bmi = 29.6,
                idealWeightKg = 76.0,
                bmrKcal = 2050,
                visceralFat = 9,
                fatPercent = 18.0,
                leanBodyMassKg = 80.4
            )
        )

        // Scenario 1: Protein completely removed from Stack, whole-food protein = 170 g/day (~2.1 g/kg LBM)
        val cleanStackNoProtein = listOf(
            SupplementWithSchedules(
                item = creatine,
                schedules = listOf(SupplementScheduleEntity(id = 1L, supplementId = 1L, triggerType = SupplementTrigger.FIXED_TIME, timeOfDay = LocalTime.of(9, 0)))
            )
        )
        val creatineLogs = (0L..6L).map { d ->
            SupplementLogEntity(
                id = 10L + d,
                supplementId = 1L,
                takenAt = LocalDateTime.of(endDate.minusDays(d), LocalTime.of(9, 0)).atZone(zone).toInstant(),
                dose = 5.0
            )
        }
        val highProteinFoodLogs = (0L..6L).map { d ->
            val day = endDate.minusDays(d)
            FoodLogEntity(
                id = 100L + d,
                logicalDate = day,
                loggedAt = LocalDateTime.of(day, LocalTime.of(18, 0)).atZone(zone).toInstant(),
                mealType = MealType.DINNER,
                name = "Chicken & Eggs",
                grams = 600.0,
                kcal = 2250.0,
                proteinG = 170.0,
                fatG = 70.0,
                carbsG = 220.0
            )
        }

        val adequateSnap = HolisticHealthSnapshotBuilder.build(
            scaleReadings = scale,
            supplementStack = cleanStackNoProtein,
            supplementLogs = creatineLogs,
            foodLogs = highProteinFoodLogs,
            targetKcal = 2300,
            targetProteinG = 170,
            periodDays = 7,
            now = now,
            zoneId = zone
        )
        val adequateGaps = SupplementLabGapEngine.evaluate(adequateSnap)
        assertFalse(
            "Removing protein from Stack must produce ZERO protein warnings when food hits target",
            adequateGaps.any { it.id.contains("protein", ignoreCase = true) || it.targetTag == IngredientTag.PROTEIN }
        )

        // Verify Stack & Labs summary excludes Protein %, while Nutrition pillar shows total protein g/day and g/kg LBM
        val stackSummaryUk = formatStackLabsSummary(adequateSnap, isUk = true)
        assertTrue(stackSummaryUk.contains("Креатин 100%"))
        assertFalse("Stack summary must exclude Protein %", stackSummaryUk.contains("Протеїн"))

        val nutritionSummaryUk = formatNutritionSummary(adequateSnap, isUk = true)
        assertTrue("Nutrition pillar must show g/day", nutritionSummaryUk.contains("170 г/д"))
        assertTrue("Nutrition pillar must show g/kg LBM", nutritionSummaryUk.contains("2.1 г/кг LBM"))
        assertTrue("Nutrition pillar must show kcal vs target", nutritionSummaryUk.contains("2250/2300 ккал"))

        // Scenario 2: Legacy whey item still in Stack with 29% adherence (2/7 days), while food hits target
        val stackWithLegacyWhey = cleanStackNoProtein + SupplementWithSchedules(
            item = wheyInStack,
            schedules = listOf(SupplementScheduleEntity(id = 2L, supplementId = 2L, triggerType = SupplementTrigger.FIXED_TIME, timeOfDay = LocalTime.of(17, 0)))
        )
        val legacyLogs = creatineLogs + (0L..1L).map { d ->
            SupplementLogEntity(
                id = 50L + d,
                supplementId = 2L,
                takenAt = LocalDateTime.of(endDate.minusDays(d), LocalTime.of(17, 0)).atZone(zone).toInstant(),
                dose = 1.0
            )
        }
        val legacySnap = HolisticHealthSnapshotBuilder.build(
            scaleReadings = scale,
            supplementStack = stackWithLegacyWhey,
            supplementLogs = legacyLogs,
            foodLogs = highProteinFoodLogs,
            targetKcal = 2300,
            targetProteinG = 170,
            periodDays = 7,
            now = now,
            zoneId = zone
        )
        // Overall stack adherence must stay 100% (Creatine 100%), unaffected by 29% whey checkbox!
        assertEquals(100, legacySnap.stack.overallAdherencePercent)
        assertFalse("Stack summary must never show Протеїн 29%", formatStackLabsSummary(legacySnap, isUk = true).contains("Протеїн"))
        assertFalse(
            "Must never emit Stack protein adherence warning",
            SupplementLabGapEngine.evaluate(legacySnap).any { it.id == "gap_adherence_protein" }
        )

        // Verify AI payload excludes PROTEIN from stackAdherence & supplementCategories
        val insights = TrainingInsightsEngine.analyzeFromHolistic(
            holistic = legacySnap,
            supplementLogs = legacyLogs,
            supplementStack = stackWithLegacyWhey,
            now = now,
            zoneId = zone
        )
        val payloadJson = AiPayloadBuilder.buildPeriodicMetricsJson(
            snapshot = insights,
            periodType = ReportPeriodType.WEEKLY,
            vitals = emptyList(),
            recovery = MuscleRecoveryEngine.computeRecoveryState(completedWorkouts = emptyList()),
            labs = emptyList(),
            stack = stackWithLegacyWhey,
            ageYears = 32,
            isMale = true,
            heightCm = 182,
            weightKg = 98.0,
            fatPercent = 18.0,
            lbmKg = 80.4,
            holisticSnapshot = legacySnap
        )
        val payloadRoot = json.parseToJsonElement(payloadJson).jsonObject
        val stackAdhArr = payloadRoot["stackAdherence"]?.jsonArray.orEmpty()
        assertFalse(
            "AI stackAdherence must exclude PROTEIN",
            stackAdhArr.any { it.jsonObject["tag"]?.jsonPrimitive?.content == "PROTEIN" }
        )
        val catsArr = payloadRoot["supplementCategories"]?.jsonArray.orEmpty()
        assertFalse(
            "AI supplementCategories must exclude PROTEIN",
            catsArr.any { it.jsonPrimitive.content == "PROTEIN" }
        )

        // Scenario 3: Low real food protein (100 g/day ~ 1.2 g/kg LBM) -> Nutrition-backed insight routing to OPEN_FOOD
        val lowProteinFoodLogs = (0L..6L).map { d ->
            val day = endDate.minusDays(d)
            FoodLogEntity(
                id = 200L + d,
                logicalDate = day,
                loggedAt = LocalDateTime.of(day, LocalTime.of(18, 0)).atZone(zone).toInstant(),
                mealType = MealType.DINNER,
                name = "Pasta",
                grams = 500.0,
                kcal = 1900.0,
                proteinG = 100.0,
                fatG = 50.0,
                carbsG = 260.0
            )
        }
        val lowSnap = HolisticHealthSnapshotBuilder.build(
            scaleReadings = scale,
            supplementStack = cleanStackNoProtein,
            supplementLogs = creatineLogs,
            foodLogs = lowProteinFoodLogs,
            targetKcal = 2300,
            targetProteinG = 170,
            periodDays = 7,
            now = now,
            zoneId = zone
        )
        val lowGaps = SupplementLabGapEngine.evaluate(lowSnap)
        val protGap = lowGaps.firstOrNull { it.id == "gap_nutrition_protein" }
        assertNotNull("Low real food protein must trigger Nutrition-backed protein gap", protGap)
        assertEquals(StackOptimizationActionType.OPEN_FOOD, protGap!!.actionType)
        assertTrue(protGap.reasonUk.contains("Їжа"))
        assertTrue(protGap.reasonEn.contains("Food tab"))

        val offlineReport = StructuredAiParser.buildOfflineStructuredPeriodicReport(
            snapshot = lowSnap,
            gapItems = lowGaps,
            periodType = ReportPeriodType.WEEKLY,
            isUk = true
        )
        assertTrue(
            "Offline periodic report action item for low protein must route to FOOD",
            offlineReport.actionPlan.any { it.targetRoute == "FOOD" && it.title.contains("білк", ignoreCase = true) }
        )
    }
}
