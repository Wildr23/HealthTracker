package com.gymtracker.app.domain

import com.gymtracker.app.data.db.AllergyRecordEntity
import com.gymtracker.app.data.db.AllergyType
import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.WorkoutEntity
import com.gymtracker.app.data.db.WorkoutExerciseEntity
import com.gymtracker.app.data.db.WorkoutExerciseWithSets
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.db.WorkoutSetEntity
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

class ComprehensiveReportBuilderTest {

    @Test
    fun `builds 30d and 90d holistic report in UK and EN without HRV`() {
        val now = Instant.now()
        val zone = ZoneOffset.UTC
        val today = LocalDate.now(zone)

        val bench = ExerciseEntity(
            id = 1L,
            slug = "bench",
            nameEn = "Bench Press",
            nameUk = "Жим лежачи",
            type = ExerciseType.WEIGHTED,
            primaryMuscle = Muscle.CHEST,
            calorieTier = CalorieTier.TIER_2_UPPER_COMPOUND
        )
        val workouts = listOf(20L, 12L, 4L).mapIndexed { idx, daysAgo ->
            val st = now.minus(daysAgo, ChronoUnit.DAYS)
            WorkoutFull(
                workout = WorkoutEntity(id = idx + 1L, startedAt = st, endedAt = st.plus(50, ChronoUnit.MINUTES), source = DataSource.APP),
                exercises = listOf(
                    WorkoutExerciseWithSets(
                        workoutExercise = WorkoutExerciseEntity(id = idx + 10L, workoutId = idx + 1L, exerciseId = 1L, orderIndex = 0),
                        exercise = bench,
                        sets = (0..2).map { s ->
                            WorkoutSetEntity(
                                id = idx * 10L + s,
                                workoutExerciseId = idx + 10L,
                                setIndex = s,
                                weightKg = 90.0 + idx * 5.0,
                                reps = 8,
                                setType = SetType.WORK,
                                completedAt = st.plus(s.toLong() + 1L, ChronoUnit.MINUTES)
                            )
                        },
                        blockMetrics = null
                    )
                ),
                metrics = null
            )
        }

        val scaleMap = mapOf(
            today.minusDays(25) to ScaleReadingSnapshot(
                dateIso = today.minusDays(25).toString(),
                capturedAtEpochSec = now.minus(25, ChronoUnit.DAYS).epochSecond,
                weightKg = 106.0,
                bmi = 32.0,
                idealWeightKg = 80.0,
                bmrKcal = 2100,
                visceralFat = 12,
                fatPercent = 23.0,
                leanBodyMassKg = 81.6
            ),
            today to ScaleReadingSnapshot(
                dateIso = today.toString(),
                capturedAtEpochSec = now.epochSecond,
                weightKg = 104.0,
                bmi = 31.4,
                idealWeightKg = 80.0,
                bmrKcal = 2080,
                visceralFat = 11,
                fatPercent = 21.2,
                leanBodyMassKg = 82.0
            )
        )

        val vitals = listOf(
            DailyVitalsEntity(date = today.minusDays(1), sleepMinutes = 450, restingHr = 56, spo2Avg = 98.0, steps = 9500)
        )
        val labs = listOf(
            LabReportWithMarkers(
                report = LabReportEntity(id = 1L, reportDate = today.minusDays(5), labName = "SMARTLAB"),
                markers = listOf(
                    LabMarkerEntity(labReportId = 1L, markerCode = "VIT_D", markerName = "Вітамін D", value = 24.0, unit = "ng/mL", labRefMin = 30.0, labRefMax = 100.0, athleteOptMin = 45.0, athleteOptMax = 75.0)
                )
            )
        )
        val allergies = listOf(
            AllergyRecordEntity(substanceName = "Penicillin", type = AllergyType.DRUG_ALLERGY, reaction = "Rash", severity1To5 = 4, recordedDate = today.minusDays(100))
        )

        val docUk = ComprehensiveReportBuilder.build(
            periodDays = 30,
            isUk = true,
            prefs = UserPreferences(),
            completedWorkouts = workouts,
            vitals = vitals,
            scaleReadings = scaleMap,
            bodyWeights = listOf(BodyWeightEntity(date = today, kg = 104.0, source = DataSource.APP)),
            labs = labs,
            stack = emptyList(),
            allergies = allergies,
            cases = emptyList(),
            prescriptions = emptyList(),
            activePainLogs = emptyList(),
            now = now,
            zoneId = zone
        )

        assertEquals(5, docUk.sections.size)
        assertTrue(docUk.markdown.contains("104.0 кг"))
        assertTrue(docUk.markdown.contains("-2.0 кг"))
        assertTrue(docUk.markdown.contains("Penicillin"))
        assertFalse("Anonymized report must not leak labName", docUk.markdown.contains("SMARTLAB"))
        assertFalse("Report must never include HRV", docUk.markdown.contains("HRV", ignoreCase = true))

        val docEn = ComprehensiveReportBuilder.build(
            periodDays = 90,
            isUk = false,
            prefs = UserPreferences(),
            completedWorkouts = workouts,
            vitals = vitals,
            scaleReadings = scaleMap,
            bodyWeights = emptyList(),
            labs = labs,
            stack = emptyList(),
            allergies = allergies,
            cases = emptyList(),
            prescriptions = emptyList(),
            activePainLogs = emptyList(),
            now = now,
            zoneId = zone
        )
        assertTrue(docEn.markdown.contains("90 Days"))
        assertTrue(docEn.markdown.contains("Age:"))
    }
}
