package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.HealthEventType
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.Muscle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class WorkoutHealthSafetyEngineTest {

    private val bench = ExerciseEntity(
        id = 1L,
        slug = "bench",
        nameEn = "Barbell Bench Press",
        nameUk = "Жим лежачи",
        type = ExerciseType.WEIGHTED,
        primaryMuscle = Muscle.CHEST,
        secondaryMuscles = listOf(Muscle.FRONT_DELTS, Muscle.TRICEPS),
        calorieTier = CalorieTier.TIER_2_UPPER_COMPOUND
    )

    private val cableFly = ExerciseEntity(
        id = 2L,
        slug = "cable-fly",
        nameEn = "Cable Chest Fly",
        nameUk = "Зведення в кросовері",
        type = ExerciseType.WEIGHTED,
        primaryMuscle = Muscle.CHEST,
        secondaryMuscles = emptyList(),
        calorieTier = CalorieTier.TIER_3_ISOLATION
    )

    @Test
    fun `flags active shoulder pain and past exercise note discomfort with safe swap`() {
        val now = Instant.parse("2026-11-28T10:00:00Z")
        val today = LocalDate.of(2026, 11, 28)
        val ctx = WorkoutHealthContext(
            today = today,
            now = now,
            allPainLogs = listOf(
                BodyPainLogEntity(
                    loggedAt = now.minusSeconds(12 * 3600L),
                    bodyZone = BodyZone.RIGHT_SHOULDER,
                    painLevel1To10 = 7
                )
            ),
            recentExerciseNotes = mapOf(bench.id to listOf("Тягне праве плече на 3 підході"))
        )

        val assessment = WorkoutHealthSafetyEngine.assessExercise(bench, listOf(bench, cableFly), ctx)
        assertEquals(SafetyLevel.AVOID, assessment.level)
        assertTrue(HealthFlagKind.ACTIVE_PAIN_72H in assessment.flags)
        assertTrue(HealthFlagKind.PAST_NOTE_DISCOMFORT in assessment.flags)
        assertTrue(assessment.loadMultiplier <= 0.75)
        assertEquals(cableFly.id, assessment.safeAlternatives.firstOrNull()?.id)
    }

    @Test
    fun `flags post-illness 7-day bridge, NSAID pain masking, low ferritin and elevated respiratory rate`() {
        val now = Instant.parse("2026-11-28T10:00:00Z")
        val today = LocalDate.of(2026, 11, 28)
        val ctx = WorkoutHealthContext(
            today = today,
            now = now,
            healthEvents = listOf(
                HealthEventEntity(
                    type = HealthEventType.ILLNESS,
                    title = "ГРВІ",
                    startDate = today.minusDays(9),
                    endDate = today.minusDays(3)
                )
            ),
            prescriptions = listOf(
                MedicalPrescriptionEntity(
                    medicationName = "Ібупрофен 400 мг",
                    activeIngredient = "Ibuprofen",
                    startDate = today.minusDays(1),
                    endDate = today.plusDays(3)
                )
            ),
            labReports = listOf(
                LabReportWithMarkers(
                    report = LabReportEntity(id = 1L, reportDate = today.minusDays(14)),
                    markers = listOf(
                        LabMarkerEntity(
                            labReportId = 1L,
                            markerCode = "FERRITIN",
                            markerName = "Ferritin",
                            value = 28.0,
                            unit = "ng/mL",
                            athleteOptMin = 50.0
                        )
                    )
                )
            ),
            latestRespiratoryRate = 16.5,
            baselineRespiratoryRate = 14.0
        )

        val assessment = WorkoutHealthSafetyEngine.assessExercise(bench, listOf(bench, cableFly), ctx)
        assertEquals(SafetyLevel.CAUTION, assessment.level)
        assertTrue(HealthFlagKind.POST_ILLNESS_BRIDGE in assessment.flags)
        assertTrue(HealthFlagKind.NSAID_PAIN_MASKING in assessment.flags)
        assertTrue(HealthFlagKind.LOW_FERRITIN_ENDURANCE in assessment.flags)
        assertTrue(HealthFlagKind.HIGH_RESPIRATORY_RATE in assessment.flags)
        assertEquals(30, assessment.extraRestSec)
        assertEquals(2, assessment.forceMinRir)
    }

    @Test
    fun `RED_RECOVERY readiness triggers caution while GREEN_PUSH ignores noisy low restorative stage share`() {
        val now = Instant.parse("2026-12-01T10:00:00Z")
        val today = LocalDate.of(2026, 12, 1)

        val redSnap = DailyReadinessSnapshot(
            score0To100 = 45,
            status = ReadinessStatus.LOW,
            latestSleepMinutes = 350,
            avgSleep7dMinutes = 390,
            latestRhr = 61,
            baselineRhr14d = 54.0,
            latestSpo2 = 97.0,
            latestTempDeltaC = null,
            signals = emptyList(),
            latestSleepHrNadirPct = 0.86,
            latestSleepDebt3dMinutes = 210,
            gymDecision = GymReadinessDecision.RED_RECOVERY,
            gymDecisionRationaleEn = "Late HR nadir + 3h 30m 3d sleep debt — swap heavy compounds for light technique.",
            gymDecisionRationaleUk = "Пізній мінімум ЧСС + 3 год 30 хв боргу сну за 3д — заміни важку базу на легку техніку."
        )
        val redAssessment = WorkoutHealthSafetyEngine.assessExercise(
            bench,
            listOf(bench, cableFly),
            WorkoutHealthContext(today = today, now = now, readiness = redSnap)
        )
        assertEquals(SafetyLevel.CAUTION, redAssessment.level)
        assertTrue(HealthFlagKind.LOW_READINESS_VITALS in redAssessment.flags)
        assertTrue(redAssessment.loadMultiplier <= 0.85)
        assertEquals(30, redAssessment.extraRestSec)

        val greenNoisyStagesSnap = redSnap.copy(
            score0To100 = 90,
            status = ReadinessStatus.PEAK,
            latestSleepHrNadirPct = 0.35,
            latestSleepDebt3dMinutes = 0,
            latestSleepRestorativePct = 22.0,
            latestSleepEfficiencyPct = 92.0,
            gymDecision = GymReadinessDecision.GREEN_PUSH
        )
        val greenAssessment = WorkoutHealthSafetyEngine.assessExercise(
            bench,
            listOf(bench, cableFly),
            WorkoutHealthContext(today = today, now = now, readiness = greenNoisyStagesSnap)
        )
        assertEquals(SafetyLevel.OK, greenAssessment.level)
        assertTrue(HealthFlagKind.POOR_RESTORATIVE_SLEEP !in greenAssessment.flags)
    }
}
