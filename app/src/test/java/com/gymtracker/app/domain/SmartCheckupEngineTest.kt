package com.gymtracker.app.domain

import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SupplementWithSchedules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class SmartCheckupEngineTest {

    @Test
    fun `no prior labs flags annual and hormone panels DUE_NOW and swaps Cystatin C for heavy creatine lifters`() {
        val stack = listOf(
            SupplementWithSchedules(
                item = SupplementItemEntity(
                    id = 1L,
                    nameEn = "Creatine",
                    nameUk = "Креатин",
                    category = SupplementCategory.CREATINE,
                    defaultDose = 5.0,
                    unit = SupplementUnit.G
                ),
                schedules = emptyList()
            ),
            SupplementWithSchedules(
                item = SupplementItemEntity(
                    id = 2L,
                    nameEn = "Zinc Picolinate",
                    nameUk = "Цинк",
                    category = SupplementCategory.MINERAL,
                    defaultDose = 50.0,
                    unit = SupplementUnit.MG
                ),
                schedules = emptyList()
            )
        )

        val plan = SmartCheckupEngine.buildPlan(
            reports = emptyList(),
            stack = stack,
            weightKg = 100.0,
            readiness = null,
            lastWorkoutAt = Instant.now().minusSeconds(12 * 3600L),
            today = LocalDate.of(2026, 11, 20)
        )

        val annual = plan.items.first { it.id == "checkup_annual_base" }
        assertEquals(CheckupUrgency.DUE_NOW, annual.urgency)
        assertTrue("CYSTATIN_C" in annual.markerCodes)

        val zincCheck = plan.items.firstOrNull { it.id == "checkup_zinc_copper" }
        assertTrue(zincCheck != null && zincCheck.urgency == CheckupUrgency.DUE_NOW)

        // Workout <48h ago triggers AST/ALT warning in 48h prep checklist
        assertTrue(plan.prepChecklist48hEn.any { it.contains("48h") && it.contains("AST/ALT") })
        assertTrue(plan.exportTextUk.contains("Цистатин") || plan.exportTextEn.contains("Cystatin C"))
    }

    @Test
    fun `90d old out-of-range marker triggers DUE_NOW targeted retest while recent normal panels stay UP_TO_DATE`() {
        val today = LocalDate.of(2026, 11, 20)
        val oldDeficitDate = today.minusDays(92)
        val recentHormoneDate = today.minusDays(20)

        val reports = listOf(
            LabReportWithMarkers(
                report = LabReportEntity(id = 1L, reportDate = oldDeficitDate),
                markers = listOf(
                    LabMarkerEntity(
                        labReportId = 1L,
                        markerCode = "VITAMIN_D",
                        markerName = "Vitamin D",
                        value = 24.0,
                        unit = "ng/mL",
                        labRefMin = 30.0,
                        labRefMax = 100.0,
                        athleteOptMin = 50.0,
                        athleteOptMax = 75.0
                    )
                )
            ),
            LabReportWithMarkers(
                report = LabReportEntity(id = 2L, reportDate = recentHormoneDate),
                markers = listOf(
                    LabMarkerEntity(
                        labReportId = 2L,
                        markerCode = "TESTOSTERONE_TOTAL",
                        markerName = "Testosterone",
                        value = 21.0,
                        unit = "nmol/L",
                        labRefMin = 8.6,
                        labRefMax = 29.0,
                        athleteOptMin = 18.0,
                        athleteOptMax = 28.0
                    ),
                    LabMarkerEntity(
                        labReportId = 2L,
                        markerCode = "ALT",
                        markerName = "ALT",
                        value = 25.0,
                        unit = "U/L",
                        labRefMin = 0.0,
                        labRefMax = 41.0,
                        athleteOptMin = 10.0,
                        athleteOptMax = 30.0
                    )
                )
            )
        )

        val plan = SmartCheckupEngine.buildPlan(
            reports = reports,
            stack = emptyList(),
            weightKg = 82.0,
            readiness = null,
            lastWorkoutAt = null,
            today = today
        )

        val retest = plan.items.firstOrNull { it.id == "checkup_retest_deficits" }
        assertTrue(retest != null)
        assertEquals(CheckupUrgency.DUE_NOW, retest!!.urgency)
        assertTrue("VITAMIN_D" in retest.markerCodes)

        val hormones = plan.items.first { it.id == "checkup_hormones" }
        assertEquals(CheckupUrgency.UP_TO_DATE, hormones.urgency)
    }
}
