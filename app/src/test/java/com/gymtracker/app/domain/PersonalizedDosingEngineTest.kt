package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.HealthEventType
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.db.SupplementTrigger
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SupplementWithSchedules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class PersonalizedDosingEngineTest {

    private fun supp(
        id: Long,
        nameEn: String,
        cat: SupplementCategory,
        dose: Double,
        unit: SupplementUnit,
        scheduleCount: Int = 1
    ): SupplementWithSchedules {
        val item = SupplementItemEntity(
            id = id,
            nameEn = nameEn,
            nameUk = nameEn,
            category = cat,
            defaultDose = dose,
            unit = unit
        )
        val schedules = (1..scheduleCount).map { idx ->
            SupplementScheduleEntity(
                id = id * 100 + idx,
                supplementId = id,
                triggerType = SupplementTrigger.FIXED_TIME,
                timeOfDay = LocalTime.of(8 + idx * 4, 0)
            )
        }
        return SupplementWithSchedules(item = item, schedules = schedules)
    }

    @Test
    fun `100 kg user on 5g creatine and 1 scoop protein gets 2x5g creatine and 2 scoop protein advice`() {
        val advices = PersonalizedDosingEngine.evaluate(
            weightKg = 100.0,
            bodyFatPercent = 18.0,
            leanBodyMassKg = 82.0,
            stack = listOf(
                supp(1, "Creatine Monohydrate", SupplementCategory.CREATINE, 5.0, SupplementUnit.G, 1),
                supp(2, "Whey Protein", SupplementCategory.PROTEIN, 1.0, SupplementUnit.SCOOP, 1)
            ),
            vitals = emptyList(),
            readiness = null,
            latestLabs = emptyList(),
            healthEvents = emptyList(),
            activePainLogs = emptyList(),
            lastWorkoutAt = null
        )

        val creatine = advices.firstOrNull { it.id == "dose_creatine_weight" }
        assertNotNull(creatine)
        assertEquals(10.0, creatine!!.suggestedDailyDose!!, 0.01)
        assertEquals(2, creatine.suggestedSplitCount)

        val protein = advices.firstOrNull { it.id == "dose_protein_lbm" }
        assertNotNull(protein)
        assertEquals(2.0, protein!!.suggestedDailyDose!!, 0.01)
    }

    @Test
    fun `already taking 2x5g creatine suppresses creatine weight scaling warning`() {
        val advices = PersonalizedDosingEngine.evaluate(
            weightKg = 100.0,
            bodyFatPercent = 18.0,
            leanBodyMassKg = 82.0,
            stack = listOf(
                supp(1, "Creatine Monohydrate", SupplementCategory.CREATINE, 5.0, SupplementUnit.G, 2),
                supp(2, "Whey Protein", SupplementCategory.PROTEIN, 1.0, SupplementUnit.SCOOP, 2)
            ),
            vitals = emptyList(),
            readiness = null,
            latestLabs = emptyList(),
            healthEvents = emptyList(),
            activePainLogs = emptyList(),
            lastWorkoutAt = null
        )

        assertTrue(advices.none { it.id == "dose_creatine_weight" })
        assertTrue(advices.none { it.id == "dose_protein_lbm" })
    }

    @Test
    fun `labs detect Vitamin D deficiency, low testosterone audit, creatinine cystatin guard and AST workout guard`() {
        val today = LocalDate.of(2026, 11, 20)
        val report = LabReportWithMarkers(
            report = LabReportEntity(id = 10L, reportDate = today, labName = "Synevo"),
            markers = listOf(
                LabMarkerEntity(labReportId = 10L, markerCode = "VITAMIN_D", markerName = "25-OH D", value = 22.0, unit = "ng/mL"),
                LabMarkerEntity(labReportId = 10L, markerCode = "TESTOSTERONE_TOTAL", markerName = "Testosterone", value = 11.2, unit = "nmol/L"),
                LabMarkerEntity(labReportId = 10L, markerCode = "CREATININE", markerName = "Creatinine", value = 118.0, unit = "umol/L"),
                LabMarkerEntity(labReportId = 10L, markerCode = "AST", markerName = "AST", value = 58.0, unit = "U/L")
            )
        )
        val vitals = listOf(
            DailyVitalsEntity(date = today.minusDays(1), sleepMinutes = 350, activeKcal = 650.0)
        )
        val readiness = ReadinessEngine.computeReadiness(vitals)

        val advices = PersonalizedDosingEngine.evaluate(
            weightKg = 100.0,
            bodyFatPercent = 24.0,
            leanBodyMassKg = 76.0,
            stack = listOf(supp(1, "Creatine", SupplementCategory.CREATINE, 5.0, SupplementUnit.G, 2)),
            vitals = vitals,
            readiness = readiness,
            latestLabs = listOf(report),
            healthEvents = emptyList(),
            activePainLogs = emptyList(),
            lastWorkoutAt = Instant.now().minusSeconds(12 * 3600L)
        )

        val ids = advices.map { it.id }.toSet()
        assertTrue("lab_vit_d_low" in ids)
        assertTrue("lab_low_testosterone_audit" in ids)
        assertTrue("lab_creatinine_cystatin_guard" in ids)
        assertTrue("lab_ast_alt_workout_guard" in ids)
        assertTrue("act_electrolytes" in ids)
        assertTrue("vitals_recovery_sleep_guard" in ids)
    }

    @Test
    fun `active illness, antibiotic course and joint pain produce high-priority safety protocols`() {
        val today = LocalDate.now()
        val advices = PersonalizedDosingEngine.evaluate(
            weightKg = 92.0,
            bodyFatPercent = null,
            leanBodyMassKg = null,
            stack = emptyList(),
            vitals = emptyList(),
            readiness = null,
            latestLabs = emptyList(),
            healthEvents = listOf(
                HealthEventEntity(
                    id = 1L,
                    type = HealthEventType.ILLNESS,
                    title = "Flu",
                    startDate = today.minusDays(1),
                    severity = 4
                ),
                HealthEventEntity(
                    id = 2L,
                    type = HealthEventType.MEDICATION_COURSE,
                    title = "Amoxicillin course",
                    startDate = today.minusDays(1),
                    medications = "Amoxicillin 500mg"
                )
            ),
            activePainLogs = listOf(
                BodyPainLogEntity(
                    id = 5L,
                    loggedAt = Instant.now().minusSeconds(3600),
                    bodyZone = BodyZone.LEFT_KNEE,
                    painLevel1To10 = 6
                )
            ),
            lastWorkoutAt = null
        )

        val ids = advices.map { it.id }.toSet()
        assertTrue("event_illness_protocol" in ids)
        assertTrue("event_med_spacing" in ids)
        assertTrue("pain_joint_collagen" in ids)
        val medAdvice = advices.first { it.id == "event_med_spacing" }
        assertTrue(medAdvice.titleEn.contains("Antibiotic"))
    }
}
