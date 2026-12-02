package com.gymtracker.app.domain.ai

import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

class StructuredAiParserTest {

    @Test
    fun `parses strict v2 StructuredWorkoutRecap JSON including fences goalImpact cards and nextTargets`() {
        val raw = """
            ```json
            {
              "schemaVersion": 2,
              "verdict": "Strong upper push session with a new Bench Press e1RM milestone.",
              "moodUsed": "BRO_FRIEND",
              "goalImpact": {
                "exerciseName": "Barbell Bench Press",
                "summary": "Hit 135 kg e1RM — 5 kg away from 140 kg goal.",
                "currentE1rmKg": 135.0,
                "targetWeightKg": 140.0,
                "progressPercent": 96
              },
              "cards": [
                {
                  "category": "PERFORMANCE",
                  "title": "Top Wins",
                  "bullets": ["Bench 115 kg x 5 (+2.5 kg)", "Total volume 9.4 t", "Bullet 3", "Bullet 4 should be capped"]
                },
                {
                  "category": "CARDIO_SAFETY",
                  "title": "Heart & Recovery",
                  "bullets": ["Avg HR 132 bpm, TRIMP 74", "Allow 48h before heavy chest."]
                },
                {
                  "category": "NEXT_SESSION",
                  "title": "Next Time Plan",
                  "bullets": ["Bench Press: 117.5 kg x 5x5 (1 RIR)"]
                }
              ],
              "nextTargets": [
                { "exerciseSlug": "barbell_bench_press", "targetWeightKg": 117.5, "targetReps": "5x5", "note": "Keep 1 RIR" }
              ]
            }
            ```
        """.trimIndent()

        val parsed = StructuredAiParser.parseWorkoutRecap(raw, workoutId = 42L, isUk = false, usedAi = true, modelUsed = "gemini-2.5-flash")
        assertNotNull(parsed)
        assertEquals(2, parsed!!.schemaVersion)
        assertEquals("BRO_FRIEND", parsed.moodUsed)
        assertEquals("Barbell Bench Press", parsed.goalImpact?.exerciseName)
        assertEquals(96, parsed.goalImpact?.progressPercent)
        assertEquals(3, parsed.cards.size)
        // Max 3 bullets enforced per card
        assertEquals(3, parsed.cards.first().bullets.size)
        assertEquals(1, parsed.nextTargets.size)
        assertEquals(117.5, parsed.nextTargets.first().targetWeightKg!!, 0.01)
    }

    @Test
    fun `falls back gracefully for legacy v1 workout recap JSON and malformed text`() {
        val legacyV1 = """
            {"workoutId":7,"effectiveMood":"METICULOUS","verdict":"Solid volume session.","cnsAndHealth":"Avg HR 128 bpm.","nextSessionBullets":["Add +2.5 kg to bench","Sleep 8h"],"usedAi":true,"modelUsed":"gemini-2.5-flash"}
        """.trimIndent()

        val parsedV1 = StructuredAiParser.parseWorkoutRecap(legacyV1, workoutId = 7L, isUk = false)
        assertNotNull(parsedV1)
        assertEquals(1, parsedV1!!.schemaVersion)
        assertEquals("METICULOUS", parsedV1.moodUsed)
        assertEquals("Solid volume session.", parsedV1.verdict)
        assertTrue(parsedV1.cards.any { it.category == WorkoutRecapCardCategory.CARDIO_SAFETY })
        assertTrue(parsedV1.cards.any { it.category == WorkoutRecapCardCategory.NEXT_SESSION && it.bullets.size == 2 })

        val malformed = "Great job today!\n- Bench felt strong\n- Rest well tonight"
        val parsedMalformed = StructuredAiParser.parseWorkoutRecap(malformed, workoutId = 8L, isUk = false)
        assertNotNull(parsedMalformed)
        assertEquals("Great job today!", parsedMalformed!!.verdict)
        assertEquals(2, parsedMalformed.cards.first().bullets.size)
    }

    @Test
    fun `parses v2 StructuredPeriodicReport and backfills missing pillars from deterministic offline report`() {
        val zone = ZoneOffset.UTC
        val today = LocalDate.of(2026, 11, 30)
        val now = LocalDateTime.of(today, LocalTime.of(12, 0)).toInstant(zone)

        val creatine = SupplementItemEntity(id = 1L, nameEn = "Creatine", nameUk = "Креатин", category = SupplementCategory.CREATINE, defaultDose = 5.0, unit = SupplementUnit.G)
        val snap = HolisticHealthSnapshotBuilder.build(
            vitals = listOf(
                DailyVitalsEntity(date = today, sleepMinutes = 435, restingHr = 56, sleepHrNadirPct = 0.44, sleepDebt3dMinutes = 30)
            ),
            supplementStack = listOf(
                SupplementWithSchedules(creatine, listOf(SupplementScheduleEntity(id = 1L, supplementId = 1L, triggerType = SupplementTrigger.AFTER_WORKOUT)))
            ),
            supplementLogs = listOf(
                SupplementLogEntity(id = 1L, supplementId = 1L, takenAt = now, dose = 5.0)
            ),
            labReports = listOf(
                LabReportWithMarkers(
                    report = LabReportEntity(id = 1L, reportDate = today.minusDays(14)),
                    markers = listOf(
                        LabMarkerEntity(id = 1L, labReportId = 1L, markerCode = "VITAMIN_D", markerName = "Vitamin D", value = 32.0, unit = "ng/mL")
                    )
                )
            ),
            periodDays = 7,
            now = now,
            zoneId = zone
        )
        val gapItems = SupplementLabGapEngine.evaluate(snap)

        // 1. Offline deterministic report MUST always contain all 4 mandatory pillars
        val offline = StructuredAiParser.buildOfflineStructuredPeriodicReport(
            snapshot = snap,
            gapItems = gapItems,
            periodType = ReportPeriodType.WEEKLY,
            isUk = false
        )
        assertEquals(2, offline.schemaVersion)
        assertEquals(
            listOf(
                ReportPillar.TRAINING,
                ReportPillar.SLEEP_RECOVERY,
                ReportPillar.STACK_ADHERENCE,
                ReportPillar.LABS_OPTIMIZATION
            ),
            offline.sections.map { it.pillar }
        )
        assertTrue(offline.sections.all { it.bullets.isNotEmpty() })
        assertTrue(offline.actionPlan.isNotEmpty())
        assertTrue(!offline.disclaimer.isNullOrBlank())

        // 2. Partial Gemini JSON missing STACK_ADHERENCE and LABS_OPTIMIZATION must backfill them cleanly
        val partialGemini = """
            {
              "schemaVersion": 2,
              "periodLabel": "Nov 24 - Nov 30",
              "overallScoreLabel": "Strong Week",
              "executiveVerdict": "Good training consistency and solid sleep recovery.",
              "sections": [
                { "pillar": "TRAINING", "status": "GOOD", "headline": "Training On Track", "bullets": ["4 sessions logged"] }
              ],
              "actionPlan": [
                { "title": "Add Vitamin D3", "detail": "25-OH D is 32 ng/mL", "targetRoute": "STACK" }
              ]
            }
        """.trimIndent()

        val merged = StructuredAiParser.parsePeriodicReport(
            rawSummary = partialGemini,
            periodType = ReportPeriodType.WEEKLY,
            isUk = false,
            usedAi = true,
            modelUsed = "gemini-2.5-flash",
            offlineFallback = offline
        )
        assertEquals(2, merged.schemaVersion)
        assertEquals(4, merged.sections.size)
        assertTrue(merged.sections.any { it.pillar == ReportPillar.STACK_ADHERENCE })
        assertTrue(merged.sections.any { it.pillar == ReportPillar.LABS_OPTIMIZATION })
        assertEquals("STACK", merged.actionPlan.first().targetRoute)

        // 3. Legacy v1 Markdown + actionItemsJson fallback
        val legacyMd = "### Weekly Report\n- Workouts: 4\n- Sleep: 7.4h"
        val legacyActions = """["Add 2 sets for back","Keep 7.5h sleep"]"""
        val parsedLegacy = StructuredAiParser.parsePeriodicReport(
            rawSummary = legacyMd,
            actionItemsJson = legacyActions,
            startDate = today.minusDays(6),
            endDate = today,
            periodType = ReportPeriodType.WEEKLY,
            isUk = false
        )
        assertEquals(1, parsedLegacy.schemaVersion)
        assertEquals(2, parsedLegacy.actionPlan.size)
        assertTrue(parsedLegacy.sections.isNotEmpty())
    }

    @Test
    fun `offline Ukrainian periodic report localizes units muscles plurals and respects DELOAD phase`() {
        val zone = ZoneOffset.UTC
        val today = LocalDate.of(2026, 11, 30)
        val now = LocalDateTime.of(today, LocalTime.of(12, 0)).toInstant(zone)

        val vitD = SupplementItemEntity(
            id = 2L,
            nameEn = "Vitamin D3",
            nameUk = "Вітамін D3",
            category = SupplementCategory.VITAMIN,
            defaultDose = 4000.0,
            unit = SupplementUnit.IU,
            updatedAt = now.minusSeconds(6L * 86400L)
        )
        val creatine = SupplementItemEntity(
            id = 3L,
            nameEn = "Creatine",
            nameUk = "Креатин",
            category = SupplementCategory.CREATINE,
            defaultDose = 5.0,
            unit = SupplementUnit.G,
            updatedAt = now.minusSeconds(6L * 86400L)
        )
        val snap = HolisticHealthSnapshotBuilder.build(
            vitals = listOf(
                DailyVitalsEntity(
                    date = today,
                    sleepMinutes = 435,
                    restingHr = 56,
                    respiratoryRateAvg = 15.2,
                    sleepHrNadirPct = 0.44,
                    sleepHrMinNight = 50.0,
                    sleepDebt3dMinutes = 30
                )
            ),
            supplementStack = listOf(
                SupplementWithSchedules(vitD, listOf(SupplementScheduleEntity(id = 2L, supplementId = 2L, triggerType = SupplementTrigger.FIXED_TIME, timeOfDay = LocalTime.of(9, 0)))),
                SupplementWithSchedules(creatine, listOf(SupplementScheduleEntity(id = 3L, supplementId = 3L, triggerType = SupplementTrigger.FIXED_TIME, timeOfDay = LocalTime.of(9, 0))))
            ),
            supplementLogs = (0..6).flatMap { d ->
                val ts = LocalDateTime.of(today.minusDays(d.toLong()), LocalTime.of(9, 0)).toInstant(zone)
                listOf(
                    SupplementLogEntity(id = 100L + d, supplementId = 2L, takenAt = ts, dose = 4000.0),
                    SupplementLogEntity(id = 200L + d, supplementId = 3L, takenAt = ts, dose = 5.0)
                )
            },
            labReports = listOf(
                LabReportWithMarkers(
                    report = LabReportEntity(id = 1L, reportDate = today.minusDays(14)),
                    markers = listOf(
                        LabMarkerEntity(id = 1L, labReportId = 1L, markerCode = "VITAMIN_D", markerName = "Vitamin D", value = 32.0, unit = "ng/mL")
                    )
                )
            ),
            trainingCycleConfig = com.gymtracker.app.data.prefs.TrainingCycleConfig(
                enabled = true,
                cycleStartDateIso = today.minusDays(35).toString(),
                cycleWeeks = 6 // week 6 of 6 = DELOAD
            ),
            periodDays = 7,
            now = now,
            zoneId = zone
        )
        val gapItems = SupplementLabGapEngine.evaluate(snap)
        val ukReport = StructuredAiParser.buildOfflineStructuredPeriodicReport(
            snapshot = snap,
            gapItems = gapItems,
            periodType = ReportPeriodType.WEEKLY,
            isUk = true
        )

        val trainingSec = ukReport.sections.first { it.pillar == ReportPillar.TRAINING }
        assertEquals(ReportSectionStatus.GOOD, trainingSec.status)

        val allUkText = (listOf(ukReport.executiveVerdict) +
            ukReport.sections.flatMap { it.bullets } +
            ukReport.actionPlan.map { it.title }).joinToString("\n")

        assertTrue("Expected localized МО/д without .0", allUkText.contains("4000 МО/д"))
        assertTrue("Expected localized г/д without .0", allUkText.contains("5 г/д"))
        assertTrue("Expected localized уд/хв", allUkText.contains("уд/хв"))
        assertTrue("Expected localized /хв", allUkText.contains("/хв"))
        assertTrue("Expected proper plural '1 маркер'", ukReport.executiveVerdict.contains("1 маркер крові"))
        assertTrue("Must not leak raw English units", !allUkText.contains("iu/d") && !allUkText.contains("g/d") && !allUkText.contains("bpm"))
        assertTrue("Must not leak raw muscle enum", !allUkText.contains("SHOULDERS") && !allUkText.contains("CHEST"))
    }
}
