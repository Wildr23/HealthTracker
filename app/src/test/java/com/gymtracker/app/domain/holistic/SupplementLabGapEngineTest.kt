package com.gymtracker.app.domain.holistic

import com.gymtracker.app.data.db.AllergyRecordEntity
import com.gymtracker.app.data.db.AllergyType
import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementLogEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.db.SupplementTrigger
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SupplementWithSchedules
import com.gymtracker.app.data.db.WorkoutEntity
import com.gymtracker.app.data.db.WorkoutExerciseEntity
import com.gymtracker.app.data.db.WorkoutExerciseWithSets
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.db.WorkoutSetEntity
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import com.gymtracker.app.domain.IngredientTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

class SupplementLabGapEngineTest {

    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 11, 30)
    private val now = LocalDateTime.of(today, LocalTime.of(12, 0)).toInstant(zone)

    @Test
    fun `emits ADHERENCE_GAP instead of raising dose when Vitamin D is low and adherence is under 70 pct`() {
        val d3 = SupplementItemEntity(
            id = 1L,
            nameEn = "Vitamin D3",
            nameUk = "Вітамін D3",
            category = SupplementCategory.VITAMIN,
            defaultDose = 2000.0,
            unit = SupplementUnit.IU
        )
        val stack = listOf(
            SupplementWithSchedules(
                item = d3,
                schedules = listOf(SupplementScheduleEntity(id = 1L, supplementId = 1L, triggerType = SupplementTrigger.WITH_MEAL, timeOfDay = LocalTime.of(9, 0)))
            )
        )
        // Taken only 3 out of 7 days (43% < 70%)
        val logs = (0..2).map { d ->
            SupplementLogEntity(
                id = d.toLong() + 1,
                supplementId = 1L,
                takenAt = LocalDateTime.of(today.minusDays(d.toLong()), LocalTime.of(9, 0)).toInstant(zone),
                dose = 2000.0
            )
        }
        val labs = listOf(
            LabReportWithMarkers(
                report = LabReportEntity(id = 1L, reportDate = today.minusDays(10)),
                markers = listOf(
                    LabMarkerEntity(id = 1L, labReportId = 1L, markerCode = "VITAMIN_D", markerName = "Vitamin D", value = 28.0, unit = "ng/mL")
                )
            )
        )

        val snap = HolisticHealthSnapshotBuilder.build(
            supplementStack = stack,
            supplementLogs = logs,
            labReports = labs,
            periodDays = 7,
            now = now,
            zoneId = zone
        )
        val items = SupplementLabGapEngine.evaluate(snap)

        val d3Gap = items.firstOrNull { it.targetTag == IngredientTag.VITAMIN_D3 }
        assertTrue("Expected Vitamin D3 optimization item", d3Gap != null)
        assertEquals(StackOptimizationType.ADHERENCE_GAP, d3Gap!!.type)
        assertEquals(StackOptimizationActionType.OPEN_STACK, d3Gap.actionType)
        assertFalse(items.any { it.targetTag == IngredientTag.VITAMIN_D3 && it.type == StackOptimizationType.DOSE_ADJUST })
    }

    @Test
    fun `allergy completely blocks Omega-3 candidate and Warfarin blocks K2 and Omega-3 additions`() {
        val labs = listOf(
            LabReportWithMarkers(
                report = LabReportEntity(id = 1L, reportDate = today.minusDays(5)),
                markers = listOf(
                    LabMarkerEntity(id = 1L, labReportId = 1L, markerCode = "TRIGLYCERIDES", markerName = "Triglycerides", value = 2.4, unit = "mmol/L"),
                    LabMarkerEntity(id = 2L, labReportId = 1L, markerCode = "VITAMIN_D", markerName = "Vitamin D", value = 22.0, unit = "ng/mL")
                )
            )
        )

        // 1. Fish allergy must completely suppress Omega-3
        val allergySnap = HolisticHealthSnapshotBuilder.build(
            labReports = labs,
            allergies = listOf(
                AllergyRecordEntity(
                    id = 1L,
                    substanceName = "Fish",
                    type = AllergyType.DRUG_ALLERGY,
                    reaction = "Hives",
                    recordedDate = today.minusYears(1)
                )
            ),
            periodDays = 7,
            now = now,
            zoneId = zone
        )
        val allergyItems = SupplementLabGapEngine.evaluate(allergySnap)
        assertFalse("Fish allergy must suppress Omega-3 completely", allergyItems.any { it.targetTag == IngredientTag.OMEGA_3 })

        // 2. Active Warfarin prescription must block ADD_TO_STACK for Omega-3 and Vitamin K2
        val warfarinSnap = HolisticHealthSnapshotBuilder.build(
            labReports = labs,
            prescriptions = listOf(
                MedicalPrescriptionEntity(
                    id = 1L,
                    medicationName = "Warfarin",
                    activeIngredient = "warfarin",
                    startDate = today.minusDays(30)
                )
            ),
            periodDays = 7,
            now = now,
            zoneId = zone
        )
        val warfarinItems = SupplementLabGapEngine.evaluate(warfarinSnap)
        assertFalse(
            "Warfarin must block ADD_TO_STACK for Omega-3",
            warfarinItems.any { it.targetTag == IngredientTag.OMEGA_3 && it.actionType == StackOptimizationActionType.ADD_TO_STACK }
        )
        assertFalse(
            "Warfarin must block ADD_TO_STACK for Vitamin K2",
            warfarinItems.any { it.targetTag == IngredientTag.VITAMIN_K2 && it.actionType == StackOptimizationActionType.ADD_TO_STACK }
        )
        assertTrue(
            "Expected DOCTOR_REVIEW_REQUIRED SAFETY_CAUTION for blocked anticoagulant interaction",
            warfarinItems.any { it.type == StackOptimizationType.SAFETY_CAUTION && it.safetyBadge == StackSafetyBadge.DOCTOR_REVIEW_REQUIRED }
        )
    }

    @Test
    fun `scales Creatine and Protein by weight and LBM and suppresses already optimal Creatine`() {
        val squat = ExerciseEntity(
            id = 1L,
            slug = "squat",
            nameEn = "Back Squat",
            nameUk = "Присідання",
            type = ExerciseType.WEIGHTED,
            primaryMuscle = Muscle.QUADS,
            calorieTier = CalorieTier.TIER_1_LOWER_COMPOUND
        )
        val workouts = (1..5).map { idx ->
            val st = LocalDateTime.of(today.minusDays(idx.toLong()), LocalTime.of(17, 0)).toInstant(zone)
            val sets = (0 until 10).map { s ->
                WorkoutSetEntity(
                    id = idx * 100L + s,
                    workoutExerciseId = idx * 10L,
                    setIndex = s,
                    weightKg = 120.0,
                    reps = 5,
                    setType = SetType.WORK,
                    completedAt = st.plusSeconds((s + 1) * 120L)
                )
            }
            WorkoutFull(
                WorkoutEntity(id = idx.toLong(), startedAt = st, endedAt = st.plusSeconds(3600), source = DataSource.APP),
                listOf(WorkoutExerciseWithSets(WorkoutExerciseEntity(id = idx * 10L, workoutId = idx.toLong(), exerciseId = squat.id, orderIndex = 0), squat, sets, null)),
                null
            )
        }
        val scales = mapOf(
            today.minusDays(20) to ScaleReadingSnapshot(
                dateIso = today.minusDays(20).toString(),
                capturedAtEpochSec = now.minusSeconds(20L * 86400L).epochSecond,
                weightKg = 104.0,
                bmi = 31.4,
                idealWeightKg = 76.0,
                bmrKcal = 2150,
                visceralFat = 10,
                fatPercent = 18.0,
                leanBodyMassKg = 85.3
            ),
            today to ScaleReadingSnapshot(
                dateIso = today.toString(),
                capturedAtEpochSec = now.epochSecond,
                weightKg = 103.0,
                bmi = 31.1,
                idealWeightKg = 76.0,
                bmrKcal = 2140,
                visceralFat = 10,
                fatPercent = 18.5,
                leanBodyMassKg = 84.0
            )
        )
        val creatine = SupplementItemEntity(
            id = 5L,
            nameEn = "Creatine",
            nameUk = "Креатин",
            category = SupplementCategory.CREATINE,
            defaultDose = 5.0,
            unit = SupplementUnit.G
        )
        val stack = listOf(
            SupplementWithSchedules(
                item = creatine,
                schedules = listOf(SupplementScheduleEntity(id = 1L, supplementId = 5L, triggerType = SupplementTrigger.AFTER_WORKOUT))
            )
        )
        // Taking 5g/day every day (100% adherence) at 103 kg -> under 0.08 g/kg (8.24g) -> DOSE_ADJUST
        val underDosedLogs = (0..6).map { d ->
            SupplementLogEntity(
                id = d.toLong() + 1,
                supplementId = 5L,
                takenAt = LocalDateTime.of(today.minusDays(d.toLong()), LocalTime.of(18, 0)).toInstant(zone),
                dose = 5.0
            )
        }
        val underSnap = HolisticHealthSnapshotBuilder.build(
            completedWorkouts = workouts,
            scaleReadings = scales,
            supplementStack = stack,
            supplementLogs = underDosedLogs,
            periodDays = 7,
            now = now,
            zoneId = zone
        )
        val underItems = SupplementLabGapEngine.evaluate(underSnap)
        val crAdjust = underItems.firstOrNull { it.targetTag == IngredientTag.CREATINE }
        assertEquals(StackOptimizationType.DOSE_ADJUST, crAdjust?.type)
        assertTrue((crAdjust?.suggestedDose ?: 0.0) in 8.5..10.0)
        // LBM dropped by 1.3 kg and no nutrition logged -> Nutrition-first protein tracking card routing to OPEN_FOOD
        val protGap = underItems.firstOrNull { it.id == "gap_nutrition_protein_untracked" }
        assertTrue("Expected Nutrition-first untracked protein card", protGap != null)
        assertEquals(StackOptimizationType.ADHERENCE_GAP, protGap!!.type)
        assertEquals(StackOptimizationActionType.OPEN_FOOD, protGap.actionType)
        assertTrue(protGap.reasonEn.contains("84.0 kg LBM"))

        // Now taking 9.5 g/day every day (100% adherence) -> optimal Creatine must be SUPPRESSED!
        val optimalLogs = (0..6).map { d ->
            SupplementLogEntity(
                id = d.toLong() + 20,
                supplementId = 5L,
                takenAt = LocalDateTime.of(today.minusDays(d.toLong()), LocalTime.of(18, 0)).toInstant(zone),
                dose = 9.5
            )
        }
        val optSnap = HolisticHealthSnapshotBuilder.build(
            completedWorkouts = workouts,
            scaleReadings = scales,
            supplementStack = stack,
            supplementLogs = optimalLogs,
            periodDays = 7,
            now = now,
            zoneId = zone
        )
        val optItems = SupplementLabGapEngine.evaluate(optSnap)
        assertFalse("Already optimal Creatine must be suppressed", optItems.any { it.targetTag == IngredientTag.CREATINE })
    }

    @Test
    fun `emits timing separation badge for Zinc-Magnesium clash plus Copper and Cystatin C guards`() {
        val zinc = SupplementItemEntity(
            id = 20L,
            nameEn = "Zinc Picolinate",
            nameUk = "Цинк",
            category = SupplementCategory.MINERAL,
            defaultDose = 30.0,
            unit = SupplementUnit.MG
        )
        val creatine = SupplementItemEntity(
            id = 21L,
            nameEn = "Creatine",
            nameUk = "Креатин",
            category = SupplementCategory.CREATINE,
            defaultDose = 5.0,
            unit = SupplementUnit.G
        )
        val stack = listOf(
            SupplementWithSchedules(
                item = zinc,
                schedules = listOf(
                    // Scheduled at bedtime so adding bedtime Magnesium triggers SupplementInteractionEngine conflict!
                    SupplementScheduleEntity(id = 1L, supplementId = 20L, triggerType = SupplementTrigger.BEDTIME, timeOfDay = LocalTime.of(22, 30))
                )
            ),
            SupplementWithSchedules(
                item = creatine,
                schedules = listOf(
                    SupplementScheduleEntity(id = 2L, supplementId = 21L, triggerType = SupplementTrigger.AFTER_WORKOUT)
                )
            )
        )
        val vitals = listOf(
            DailyVitalsEntity(
                date = today,
                sleepMinutes = 370,
                sleepEfficiencyPct = 81.0,
                sleepHrNadirPct = 0.80,
                sleepDebt3dMinutes = 140
            )
        )
        val labs = listOf(
            LabReportWithMarkers(
                report = LabReportEntity(id = 1L, reportDate = today.minusDays(3)),
                markers = listOf(
                    LabMarkerEntity(id = 1L, labReportId = 1L, markerCode = "CREATININE", markerName = "Creatinine", value = 122.0, unit = "µmol/L")
                )
            )
        )
        val snap = HolisticHealthSnapshotBuilder.build(
            vitals = vitals,
            supplementStack = stack,
            labReports = labs,
            completedWorkouts = emptyList(),
            periodDays = 7,
            now = now,
            zoneId = zone
        )
        val items = SupplementLabGapEngine.evaluate(snap)

        val mg = items.firstOrNull { it.targetTag == IngredientTag.MAGNESIUM }
        assertTrue("Expected Magnesium candidate for delayed HR nadir", mg != null)
        assertEquals(StackSafetyBadge.SEPARATE_TIMING, mg!!.safetyBadge)
        assertTrue("Expected Zinc -> Copper guard", items.any { it.id == "guard_zinc_copper" })
        assertTrue("Expected Creatinine -> Cystatin C guard", items.any { it.id == "guard_creatinine_cystatin_c" })
    }
}
