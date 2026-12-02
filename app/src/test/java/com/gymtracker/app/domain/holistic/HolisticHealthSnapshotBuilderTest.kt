package com.gymtracker.app.domain.holistic

import com.gymtracker.app.data.db.AllergyRecordEntity
import com.gymtracker.app.data.db.AllergyType
import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.HealthEventType
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.MedicalCaseEntity
import com.gymtracker.app.data.db.MedicalCaseStatus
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
import com.gymtracker.app.data.db.WorkoutMetricsEntity
import com.gymtracker.app.data.db.WorkoutSetEntity
import com.gymtracker.app.data.prefs.TrainingCycleConfig
import com.gymtracker.app.data.prefs.TrainingCycleFocus
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import com.gymtracker.app.domain.IngredientTag
import com.gymtracker.app.domain.ReadinessStatus
import com.gymtracker.app.domain.RecoveryMuscleGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

class HolisticHealthSnapshotBuilderTest {

    private val zone = ZoneOffset.UTC
    private val endDate = LocalDate.of(2026, 11, 30)
    private val now = LocalDateTime.of(endDate, LocalTime.of(12, 0)).toInstant(zone)

    private val bench = ExerciseEntity(
        id = 1L,
        slug = "barbell_bench_press",
        nameEn = "Barbell Bench Press",
        nameUk = "Жим лежачи",
        type = ExerciseType.WEIGHTED,
        primaryMuscle = Muscle.CHEST,
        secondaryMuscles = listOf(Muscle.TRICEPS, Muscle.FRONT_DELTS),
        calorieTier = CalorieTier.TIER_2_UPPER_COMPOUND
    )

    @Test
    fun `assembles all 5 pillars including Room v5 sleep nadir debt stack adherence and normalized labs`() {
        val workouts = listOf(
            makeWorkout(1L, endDate.minusDays(5), bench, 100.0, 8, 5),
            makeWorkout(2L, endDate.minusDays(2), bench, 105.0, 8, 5)
        )
        val vitals = (0..6).map { offset ->
            val d = endDate.minusDays(offset.toLong())
            DailyVitalsEntity(
                date = d,
                sleepMinutes = if (offset == 0) 360 else 440,
                restingHr = if (offset == 0) 62 else 56,
                spo2Avg = 97.8,
                spo2MinNight = 93.5,
                respiratoryRateAvg = 15.2,
                steps = 9500,
                sleepDeepMinutes = 85,
                sleepLightMinutes = 250,
                sleepRemMinutes = 90,
                sleepEfficiencyPct = if (offset == 0) 82.0 else 93.0,
                sleepFragmentCount = 2,
                spo2Odi3 = 1.2,
                sleepHrNadirPct = if (offset == 0) 0.78 else 0.42,
                sleepHrMinNight = 51.0,
                sleepDebt3dMinutes = if (offset == 0) 130 else 30
            )
        }
        val scales = mapOf(
            endDate.minusDays(25) to ScaleReadingSnapshot(
                dateIso = endDate.minusDays(25).toString(),
                capturedAtEpochSec = now.minusSeconds(25L * 86400L).epochSecond,
                weightKg = 102.0,
                bmi = 30.8,
                idealWeightKg = 76.0,
                bmrKcal = 2100,
                visceralFat = 10,
                fatPercent = 21.0,
                leanBodyMassKg = 80.6
            ),
            endDate to ScaleReadingSnapshot(
                dateIso = endDate.toString(),
                capturedAtEpochSec = now.epochSecond,
                weightKg = 100.5,
                bmi = 30.3,
                idealWeightKg = 76.0,
                bmrKcal = 2090,
                visceralFat = 9,
                fatPercent = 19.5,
                leanBodyMassKg = 80.9
            )
        )

        val creatineItem = SupplementItemEntity(
            id = 10L,
            nameEn = "Creatine Monohydrate",
            nameUk = "Креатин",
            category = SupplementCategory.CREATINE,
            defaultDose = 5.0,
            unit = SupplementUnit.G,
            servingsRemaining = 4.0,
            lowStockThreshold = 7.0
        )
        val preItem = SupplementItemEntity(
            id = 11L,
            nameEn = "Pre-Workout Stim",
            nameUk = "Передтрен",
            category = SupplementCategory.PRE_WORKOUT,
            defaultDose = 1.0,
            unit = SupplementUnit.SCOOP,
            caffeineMgPerServing = 250
        )
        val stack = listOf(
            SupplementWithSchedules(
                item = creatineItem,
                schedules = listOf(SupplementScheduleEntity(id = 1L, supplementId = 10L, triggerType = SupplementTrigger.FIXED_TIME, timeOfDay = LocalTime.of(9, 0)))
            ),
            SupplementWithSchedules(
                item = preItem,
                schedules = listOf(SupplementScheduleEntity(id = 2L, supplementId = 11L, triggerType = SupplementTrigger.BEFORE_WORKOUT))
            )
        )
        // Take creatine on 5 of 7 days, miss last 2 days -> adherence ~71%, missedStreak = 2
        val logs = (2..6).map { offset ->
            SupplementLogEntity(
                id = offset.toLong(),
                supplementId = 10L,
                takenAt = LocalDateTime.of(endDate.minusDays(offset.toLong()), LocalTime.of(9, 30)).toInstant(zone),
                dose = 5.0
            )
        } + listOf(
            // Late caffeine at 20:30 on endDate - 1 -> projected at midnight (00:00) is 250 * 0.5^(3.5/5) ≈ 154 mg (> 50 mg!)
            SupplementLogEntity(
                id = 99L,
                supplementId = 11L,
                takenAt = LocalDateTime.of(endDate.minusDays(1), LocalTime.of(20, 30)).toInstant(zone),
                dose = 1.0,
                caffeineMg = 250
            )
        )

        // Vitamin D entered in nmol/L (75 nmol/L = 30 ng/mL -> BELOW_OPT vs 50..75 ng/mL!)
        val labs = listOf(
            LabReportWithMarkers(
                report = LabReportEntity(id = 1L, reportDate = endDate.minusMonths(7), labName = "Synevo"),
                markers = listOf(
                    LabMarkerEntity(
                        id = 1L,
                        labReportId = 1L,
                        markerCode = "VITAMIN_D",
                        markerName = "Vitamin D",
                        value = 75.0,
                        unit = "nmol/L"
                    )
                )
            )
        )

        val snapshot = HolisticHealthSnapshotBuilder.build(
            completedWorkouts = workouts,
            vitals = vitals,
            scaleReadings = scales,
            supplementStack = stack,
            supplementLogs = logs,
            labReports = labs,
            healthEvents = listOf(
                HealthEventEntity(
                    id = 1L,
                    type = HealthEventType.INJURY,
                    title = "Mild shoulder tweak",
                    startDate = endDate.minusDays(20),
                    endDate = endDate.minusDays(10)
                )
            ),
            painLogs = listOf(
                BodyPainLogEntity(
                    id = 1L,
                    loggedAt = now.minusSeconds(3600L),
                    bodyZone = BodyZone.RIGHT_SHOULDER,
                    painLevel1To10 = 5,
                    note = "PRIVATE_PAIN_NOTE"
                )
            ),
            prescriptions = listOf(
                MedicalPrescriptionEntity(
                    id = 1L,
                    medicationName = "Vitamin Rx",
                    startDate = endDate.minusDays(10)
                )
            ),
            medicalCases = listOf(
                MedicalCaseEntity(
                    id = 1L,
                    title = "Chronic tendon",
                    status = MedicalCaseStatus.CHRONIC,
                    startDate = endDate.minusMonths(4)
                )
            ),
            allergies = listOf(
                AllergyRecordEntity(
                    id = 1L,
                    substanceName = "Penicillin",
                    type = AllergyType.DRUG_ALLERGY,
                    reaction = "Rash",
                    recordedDate = endDate.minusYears(1)
                )
            ),
            allExercises = listOf(bench),
            exerciseGoalsKg = mapOf(bench.id to 140.0),
            trainingCycleConfig = TrainingCycleConfig(
                enabled = true,
                focus = TrainingCycleFocus.STRENGTH_PEAK,
                priorityExerciseId = bench.id,
                cycleStartDateIso = endDate.minusDays(14).toString(),
                cycleWeeks = 6
            ),
            periodDays = HolisticPeriod.DAYS_7.days,
            now = now,
            zoneId = zone
        )

        // Pillar 1: Training & Goals
        assertEquals(2, snapshot.training.workoutCount)
        val chestVol = snapshot.training.muscleVolumes.first { it.group == RecoveryMuscleGroup.CHEST }
        assertEquals(10.0, chestVol.effectiveSets, 0.01)
        assertEquals(PlainVolumeStatus.OPTIMAL, chestVol.plainStatus)
        assertEquals(1, snapshot.training.exerciseGoals.size)
        assertTrue(snapshot.training.exerciseGoals.first().isPriorityLift)
        assertTrue((snapshot.training.exerciseGoals.first().progressPercent ?: 0) > 85)

        // Pillar 2: Sleep & Vitals v5
        assertEquals(7, snapshot.sleepVitals.syncedDaysCount)
        assertEquals(130, snapshot.sleepVitals.sleepDebt3dMinutes)
        assertEquals(0.78, snapshot.sleepVitals.latestSleepHrNadirPct!!, 0.001)
        assertNotNull(snapshot.sleepVitals.avgSleepHrNadirPct)
        assertNotNull(snapshot.sleepVitals.readinessScore)
        assertNotNull(snapshot.sleepVitals.gymDecision)

        // Pillar 3: Body Comp + Relative Strength
        assertEquals(100.5, snapshot.bodyComp.latestWeightKg!!, 0.01)
        assertEquals(80.9, snapshot.bodyComp.latestLbmKg!!, 0.01)
        assertEquals(-1.5, snapshot.bodyComp.weightDelta30dKg!!, 0.01)
        assertEquals(0.3, snapshot.bodyComp.lbmDelta30dKg!!, 0.01)
        assertTrue(snapshot.bodyComp.relativeStrengthEntries.isNotEmpty())
        assertNotNull(snapshot.bodyComp.avgRelativeStrengthPerLbm)

        // Pillar 4: Stack Adherence & Late Caffeine
        val cr = snapshot.stack.stapleByTag[IngredientTag.CREATINE]!!
        assertEquals(7, cr.scheduledDays)
        assertEquals(5, cr.takenDays)
        assertEquals(71, cr.adherencePercent)
        assertEquals(2, cr.missedDayStreak)
        assertTrue(cr.isLowStock)
        assertEquals(NormalizedDoseUnit.G, cr.normalizedUnit)
        assertEquals(1, snapshot.stack.lateCaffeineNightsCount)
        assertTrue(snapshot.stack.lateCaffeineIncidents.first().projectedBedtimeMg > 100.0)
        assertEquals(0.78, snapshot.stack.lateCaffeineIncidents.first().sleepHrNadirPctThatNight!!, 0.001)

        // Pillar 5: Labs & Medical
        assertTrue(snapshot.labsMedical.isStale6m)
        assertFalse(snapshot.labsMedical.isStale12m)
        val vitD = snapshot.labsMedical.markers.first { it.code == "VITAMIN_D" }
        assertEquals(30.0, vitD.value, 0.1)
        assertEquals("ng/mL", vitD.canonicalUnit)
        assertEquals(HolisticLabStatus.BELOW_OPT, vitD.status)
        assertEquals(1, snapshot.labsMedical.injuries90d.size)
        assertEquals(1, snapshot.labsMedical.activePainZones.size)
        assertEquals(1, snapshot.labsMedical.activeMedications.size)
        assertEquals(1, snapshot.labsMedical.chronicCases.size)
        assertEquals(1, snapshot.labsMedical.allergies.size)
    }

    @Test
    fun `handles completely empty inputs gracefully with zero crashes`() {
        val empty = HolisticHealthSnapshotBuilder.build(
            periodDays = HolisticPeriod.DAYS_30.days,
            now = now,
            zoneId = zone
        )
        assertEquals(30, empty.periodDays)
        assertEquals(0, empty.training.workoutCount)
        assertEquals(0, empty.sleepVitals.syncedDaysCount)
        assertEquals(ReadinessStatus.UNAVAILABLE, empty.sleepVitals.readinessStatus)
        assertNull(empty.sleepVitals.readinessScore)
        assertNull(empty.bodyComp.latestWeightKg)
        assertTrue(empty.stack.items.isEmpty())
        assertTrue(empty.labsMedical.markers.isEmpty())
    }

    @Test
    fun `clamps supplement adherence denominator to effective tracking window in 30d view`() {
        val recentItem = SupplementItemEntity(
            id = 20L,
            nameEn = "Vitamin D3",
            nameUk = "Вітамін D3",
            category = SupplementCategory.VITAMIN,
            defaultDose = 4000.0,
            unit = SupplementUnit.IU,
            updatedAt = LocalDateTime.of(endDate.minusDays(3), LocalTime.of(10, 0)).toInstant(zone)
        )
        val schedule = SupplementScheduleEntity(
            id = 20L,
            supplementId = 20L,
            triggerType = SupplementTrigger.FIXED_TIME,
            timeOfDay = LocalTime.of(9, 0)
        )
        // Logged on all 4 days since it was added (endDate-3 .. endDate)
        val logs = (0..3).map { offset ->
            SupplementLogEntity(
                id = 200L + offset,
                supplementId = 20L,
                takenAt = LocalDateTime.of(endDate.minusDays(offset.toLong()), LocalTime.of(9, 15)).toInstant(zone),
                dose = 4000.0
            )
        }

        val snap30 = HolisticHealthSnapshotBuilder.build(
            supplementStack = listOf(SupplementWithSchedules(recentItem, listOf(schedule))),
            supplementLogs = logs,
            periodDays = HolisticPeriod.DAYS_30.days,
            now = now,
            zoneId = zone
        )

        val d3 = snap30.stack.items.first()
        assertEquals(4, d3.scheduledDays)
        assertEquals(4, d3.takenDays)
        assertEquals(100, d3.adherencePercent)
        assertEquals(4000.0, d3.avgDailyDoseNormalized, 0.1)
    }

    private fun makeWorkout(
        id: Long,
        date: LocalDate,
        ex: ExerciseEntity,
        weightKg: Double,
        reps: Int,
        setsCount: Int
    ): WorkoutFull {
        val started = LocalDateTime.of(date, LocalTime.of(18, 0)).toInstant(zone)
        val w = WorkoutEntity(id = id, startedAt = started, endedAt = started.plusSeconds(3000), source = DataSource.APP)
        val we = WorkoutExerciseEntity(id = id * 10, workoutId = id, exerciseId = ex.id, orderIndex = 0)
        val sets = (0 until setsCount).map { idx ->
            WorkoutSetEntity(
                id = id * 100 + idx,
                workoutExerciseId = we.id,
                setIndex = idx,
                weightKg = weightKg,
                reps = reps,
                setType = SetType.WORK,
                completedAt = started.plusSeconds((idx + 1) * 180L)
            )
        }
        val metrics = WorkoutMetricsEntity(
            workoutId = id,
            volumeKg = weightKg * reps * setsCount,
            totalSets = setsCount,
            totalReps = reps * setsCount,
            durationSec = 3000
        )
        return WorkoutFull(w, listOf(WorkoutExerciseWithSets(we, ex, sets, null)), metrics)
    }
}
