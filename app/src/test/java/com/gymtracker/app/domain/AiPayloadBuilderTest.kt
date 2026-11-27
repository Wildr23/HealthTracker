package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.ReportPeriodType
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SupplementWithSchedules
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class AiPayloadBuilderTest {

    @Test
    fun `payload omits all sensitive PII notes names emails and includes anonymized metrics`() {
        val canaryPainNote = "CANARY_SECRET_PAIN_NOTE_JOHN_DOE"
        val canarySuppNote = "CANARY_DR_HOUSE_ON_CLINIC_EMAIL_test@example.com"
        val snapshot = TrainingInsightsSnapshot(
            periodDays = 7,
            startDate = LocalDate.of(2026, 11, 20),
            endDate = LocalDate.of(2026, 11, 27),
            workoutCount = 4,
            totalTonnageKg = 18500.0,
            totalWorkSets = 64,
            avgDurationMin = 55,
            muscleVolumes = listOf(
                MuscleVolumeInsight(
                    group = RecoveryMuscleGroup.CHEST,
                    effectiveSets = 12.0,
                    mev = 6,
                    mavLow = 10,
                    mavHigh = 18,
                    mrv = 22,
                    status = VolumeZoneStatus.OPTIMAL_MAV,
                    tonnageKg = 5400.0
                )
            ),
            progressing = listOf(
                ExerciseTrendInsight(
                    exerciseId = 1L,
                    nameEn = "Bench Press",
                    nameUk = "Жим лежачи",
                    latestE1rmKg = 115.0,
                    previousAvgE1rmKg = 110.0,
                    deltaPercent = 4.5,
                    sessionsCount = 5,
                    status = ProgressionStatus.PROGRESSING
                )
            ),
            plateaus = emptyList(),
            regressing = emptyList(),
            correlations = emptyList(),
            activePainZones = listOf(
                BodyPainLogEntity(
                    loggedAt = Instant.now(),
                    bodyZone = BodyZone.RIGHT_KNEE,
                    painLevel1To10 = 5,
                    note = canaryPainNote
                )
            )
        )

        val recovery = MuscleRecoverySnapshot(
            items = emptyList(),
            muscleFreshnessMap = mapOf(Muscle.CHEST to 0.9f),
            muscleFatigueMap = mapOf(Muscle.CHEST to 0.1f),
            injuredMuscleSet = emptySet(),
            overallReadinessPercent = 88,
            sleepImpact = RecoverySleepImpact.GOOD_SLEEP
        )
        val vitals = listOf(
            DailyVitalsEntity(
                date = LocalDate.of(2026, 11, 26),
                sleepMinutes = 450,
                restingHr = 57,
                spo2Avg = 98.0,
                steps = 9200
            )
        )
        val stack = listOf(
            SupplementWithSchedules(
                item = SupplementItemEntity(
                    nameEn = "Creatine",
                    nameUk = "Креатин",
                    category = SupplementCategory.CREATINE,
                    defaultDose = 5.0,
                    unit = SupplementUnit.G,
                    notes = canarySuppNote
                ),
                schedules = emptyList()
            )
        )

        val json = AiPayloadBuilder.buildPeriodicMetricsJson(
            snapshot = snapshot,
            periodType = ReportPeriodType.WEEKLY,
            vitals = vitals,
            recovery = recovery,
            labs = emptyList(),
            stack = stack,
            ageYears = 33,
            isMale = true,
            heightCm = 182,
            weightKg = 104.5,
            fatPercent = 21.0,
            lbmKg = 82.5
        )

        assertFalse("Personal pain note must never enter AI payload", json.contains(canaryPainNote))
        assertFalse("Personal supplement note/email/doctor must never enter AI payload", json.contains(canarySuppNote))
        assertFalse("HRV must never appear in AI payload", json.contains("hrv", ignoreCase = true))
        assertTrue(json.contains("\"periodType\":\"WEEKLY\""))
        assertTrue(json.contains("\"totalTonnageKg\":18500.0"))
        assertTrue(json.contains("\"avgRestingHrBpm\":57"))
        assertTrue(json.contains("\"bodyZone\":\"RIGHT_KNEE\""))

        val offlineReport = AiPayloadBuilder.buildOfflineFallbackReport(
            snapshot = snapshot,
            periodType = ReportPeriodType.WEEKLY,
            metricsJson = json,
            recovery = recovery,
            vitals = vitals,
            isUk = true
        )
        assertTrue(offlineReport.actionItems.isNotEmpty())
        assertFalse(offlineReport.summaryMarkdown.contains(canaryPainNote))
    }
}
