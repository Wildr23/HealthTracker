package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.ReportPeriodType
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementLogEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.db.SupplementTrigger
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SupplementWithSchedules
import com.gymtracker.app.domain.holistic.HolisticHealthSnapshotBuilder
import com.gymtracker.app.domain.holistic.SupplementLabGapEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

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
                spo2MinNight = 94.0,
                respiratoryRateAvg = 15.6,
                steps = 9200,
                sleepDeepMinutes = 90,
                sleepLightMinutes = 270,
                sleepRemMinutes = 90,
                sleepAwakeMinutes = 25,
                sleepEfficiencyPct = 94.7,
                sleepStagesSource = "ESTIMATED_HR_RR",
                sleepFragmentCount = 1,
                spo2Odi3 = 1.4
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
        assertTrue(json.contains("\"avgRespRate\":15.6"))
        assertTrue(json.contains("\"spo2MinNight\":94.0"))
        assertTrue(json.contains("\"deepPct\":20.0"))
        assertTrue(json.contains("\"remPct\":20.0"))
        assertTrue(json.contains("\"efficiencyPct\":94.7"))
        assertTrue(json.contains("\"odi3\":1.4"))
        assertTrue(json.contains("\"sleepStagesSource\":\"ESTIMATED_HR_RR\""))
        assertTrue(json.contains("\"fragmentCount\":1.0"))
        assertTrue(json.contains("\"bodyZone\":\"RIGHT_KNEE\""))

        val preJson = AiPayloadBuilder.buildPreWorkoutPayloadJson(
            day = null,
            recovery = recovery,
            latestVitals = vitals.first(),
            activePainLogs = emptyList(),
            exerciseBestE1rms = emptyMap()
        )
        assertFalse(preJson.contains(canaryPainNote))
        assertFalse(preJson.contains("hrv", ignoreCase = true))
        assertTrue(preJson.contains("\"deepPct\":20.0"))
        assertTrue(preJson.contains("\"odi3\":1.4"))
        assertTrue(preJson.contains("\"sleepStagesSource\":\"ESTIMATED_HR_RR\""))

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

    @Test
    fun `holistic periodic and pre-workout payloads include actual adherence labs sleep nadir debt with zero PII`() {
        val zone = ZoneOffset.UTC
        val today = LocalDate.of(2026, 11, 30)
        val now = LocalDateTime.of(today, LocalTime.of(12, 0)).toInstant(zone)
        val canaryLabName = "CANARY_SYNEVO_CLINIC_DR_SMITH"
        val canaryLabNotes = "CANARY_PATIENT_ROMAN_SECRET_NOTE"
        val canaryAttachment = "/storage/emulated/0/private_lab_report.pdf"
        val canarySuppNote = "CANARY_SUPP_PERSONAL_NOTE"

        val d3 = SupplementItemEntity(
            id = 1L,
            nameEn = "Vitamin D3",
            nameUk = "Вітамін D3",
            category = SupplementCategory.VITAMIN,
            defaultDose = 4000.0,
            unit = SupplementUnit.IU,
            notes = canarySuppNote
        )
        val pre = SupplementItemEntity(
            id = 2L,
            nameEn = "Pre-Workout",
            nameUk = "Передтрен",
            category = SupplementCategory.PRE_WORKOUT,
            defaultDose = 1.0,
            unit = SupplementUnit.SCOOP,
            caffeineMgPerServing = 250
        )
        val stack = listOf(
            SupplementWithSchedules(d3, listOf(SupplementScheduleEntity(id = 1L, supplementId = 1L, triggerType = SupplementTrigger.WITH_MEAL, timeOfDay = LocalTime.of(9, 0)))),
            SupplementWithSchedules(pre, listOf(SupplementScheduleEntity(id = 2L, supplementId = 2L, triggerType = SupplementTrigger.BEFORE_WORKOUT)))
        )
        val logs = listOf(
            SupplementLogEntity(id = 1L, supplementId = 1L, takenAt = LocalDateTime.of(today, LocalTime.of(9, 0)).toInstant(zone), dose = 4000.0),
            SupplementLogEntity(id = 2L, supplementId = 2L, takenAt = LocalDateTime.of(today.minusDays(1), LocalTime.of(20, 30)).toInstant(zone), dose = 1.0, caffeineMg = 250)
        )
        val vitals = listOf(
            DailyVitalsEntity(
                date = today,
                sleepMinutes = 390,
                restingHr = 60,
                spo2Avg = 97.5,
                spo2MinNight = 93.0,
                respiratoryRateAvg = 15.8,
                sleepEfficiencyPct = 86.0,
                sleepHrNadirPct = 0.76,
                sleepHrMinNight = 53.0,
                sleepDebt3dMinutes = 135
            )
        )
        val labs = listOf(
            LabReportWithMarkers(
                report = LabReportEntity(
                    id = 1L,
                    reportDate = today.minusDays(10),
                    labName = canaryLabName,
                    notes = canaryLabNotes,
                    attachmentPath = canaryAttachment
                ),
                markers = listOf(
                    LabMarkerEntity(id = 1L, labReportId = 1L, markerCode = "VITAMIN_D", markerName = "Vitamin D", value = 29.0, unit = "ng/mL")
                )
            )
        )

        val holistic = HolisticHealthSnapshotBuilder.build(
            vitals = vitals,
            supplementStack = stack,
            supplementLogs = logs,
            labReports = labs,
            periodDays = 7,
            now = now,
            zoneId = zone
        )
        val gaps = SupplementLabGapEngine.evaluate(holistic)
        val insights = TrainingInsightsEngine.analyzeFromHolistic(
            holistic = holistic,
            vitals = vitals,
            supplementLogs = logs,
            supplementStack = stack,
            now = now,
            zoneId = zone
        )
        val recovery = MuscleRecoverySnapshot(
            items = emptyList(),
            muscleFreshnessMap = mapOf(Muscle.CHEST to 0.9f),
            muscleFatigueMap = mapOf(Muscle.CHEST to 0.1f),
            injuredMuscleSet = emptySet(),
            overallReadinessPercent = 82,
            sleepImpact = RecoverySleepImpact.GOOD_SLEEP
        )

        val periodicJson = AiPayloadBuilder.buildPeriodicMetricsJson(
            snapshot = insights,
            periodType = ReportPeriodType.WEEKLY,
            vitals = vitals,
            recovery = recovery,
            labs = labs,
            stack = stack,
            ageYears = 33,
            isMale = true,
            heightCm = 182,
            weightKg = 101.0,
            fatPercent = 19.5,
            lbmKg = 81.3,
            holisticSnapshot = holistic,
            stackOptimizations = gaps
        )

        assertTrue(periodicJson.contains("\"stackAdherence\""))
        assertTrue(periodicJson.contains("\"adherencePercent\""))
        assertTrue(periodicJson.contains("\"lateCaffeineNightsCount\":1"))
        assertTrue(periodicJson.contains("\"sleepDebt3dMinutes\":135"))
        assertTrue(periodicJson.contains("\"sleepHrNadirPct\":0.76"))
        assertTrue(periodicJson.contains("\"VITAMIN_D\""))
        assertTrue(periodicJson.contains("\"stackOptimizations\""))
        assertTrue(periodicJson.contains("\"leanBodyMassKg\":81.3"))

        assertFalse("Clinic/lab name PII leaked", periodicJson.contains(canaryLabName))
        assertFalse("Lab notes PII leaked", periodicJson.contains(canaryLabNotes))
        assertFalse("Attachment path PII leaked", periodicJson.contains(canaryAttachment))
        assertFalse("Supplement notes PII leaked", periodicJson.contains(canarySuppNote))
        assertFalse("HRV must never appear", periodicJson.contains("hrv", ignoreCase = true))

        val preJson = AiPayloadBuilder.buildPreWorkoutPayloadJson(
            day = null,
            recovery = recovery,
            latestVitals = vitals.first(),
            activePainLogs = emptyList(),
            exerciseBestE1rms = emptyMap(),
            holisticSnapshot = holistic
        )
        assertTrue(preJson.contains("\"sleepDebt3dMinutes\":135"))
        assertTrue(preJson.contains("\"sleepHrNadirPct\":0.76"))
        assertTrue(preJson.contains("\"lateCaffeineNightsCount\":1"))
        assertTrue(preJson.contains("VITAMIN_D:BELOW_OPT"))
        assertFalse(preJson.contains(canaryLabName))
        assertFalse(preJson.contains("hrv", ignoreCase = true))
    }

    @Test
    fun `payload caps unbounded arrays and deduplicates redundant fields`() {
        val manyPainLogs = (1..12).map { idx ->
            BodyPainLogEntity(
                id = idx.toLong(),
                loggedAt = Instant.now(),
                bodyZone = BodyZone.entries[idx % BodyZone.entries.size],
                painLevel1To10 = (idx % 10).coerceAtLeast(1)
            )
        }
        val snapshot = TrainingInsightsSnapshot(
            periodDays = 7,
            startDate = LocalDate.of(2026, 11, 20),
            endDate = LocalDate.of(2026, 11, 27),
            workoutCount = 3,
            totalTonnageKg = 12000.0,
            totalWorkSets = 45,
            avgDurationMin = 50,
            muscleVolumes = listOf(
                MuscleVolumeInsight(
                    group = RecoveryMuscleGroup.CHEST,
                    effectiveSets = 12.0,
                    mev = 6,
                    mavLow = 10,
                    mavHigh = 18,
                    mrv = 22,
                    status = VolumeZoneStatus.OPTIMAL_MAV,
                    tonnageKg = 4200.0
                )
            ),
            progressing = emptyList(),
            plateaus = emptyList(),
            regressing = emptyList(),
            correlations = emptyList(),
            activePainZones = manyPainLogs
        )
        val recovery = MuscleRecoverySnapshot(
            items = emptyList(),
            muscleFreshnessMap = emptyMap(),
            muscleFatigueMap = emptyMap(),
            injuredMuscleSet = emptySet(),
            overallReadinessPercent = 80,
            sleepImpact = RecoverySleepImpact.GOOD_SLEEP
        )
        val holistic = HolisticHealthSnapshotBuilder.build(
            periodDays = 7,
            painLogs = manyPainLogs,
            now = Instant.now(),
            zoneId = ZoneOffset.UTC
        )

        val json = AiPayloadBuilder.buildPeriodicMetricsJson(
            snapshot = snapshot,
            periodType = ReportPeriodType.WEEKLY,
            vitals = emptyList(),
            recovery = recovery,
            labs = emptyList(),
            stack = emptyList(),
            ageYears = 33,
            isMale = true,
            heightCm = 182,
            weightKg = 100.0,
            fatPercent = null,
            lbmKg = null,
            holisticSnapshot = holistic
        )

        assertFalse("plainStatus should not duplicate status", json.contains("\"plainStatus\""))
        assertFalse("supplementCategories should be omitted when holistic stackAdherence is present", json.contains("\"supplementCategories\""))
        assertFalse("currentTargetKcal should not duplicate targetKcal", json.contains("\"currentTargetKcal\""))
        val painOccurrences = Regex("\"bodyZone\"").findAll(json).count()
        assertTrue("activePainZones should be capped at ${AiPayloadBuilder.MAX_PAIN_ZONES}, was $painOccurrences", painOccurrences <= AiPayloadBuilder.MAX_PAIN_ZONES)
    }
}
