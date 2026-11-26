package com.gymtracker.app.domain

import com.gymtracker.app.data.db.AllergyRecordEntity
import com.gymtracker.app.data.db.AllergyType
import com.gymtracker.app.data.db.MedicalCaseEntity
import com.gymtracker.app.data.db.MedicalCaseStatus
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.db.SupplementTrigger
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SupplementWithSchedules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class MedicalSafetyEngineTest {

    @Test
    fun `detects penicillin cross-allergy and antibiotic mineral spacing against active stack`() {
        val allergies = listOf(
            AllergyRecordEntity(
                id = 1L,
                substanceName = "Пеніцилін",
                type = AllergyType.DRUG_ALLERGY,
                reaction = "Кропив'янка",
                severity1To5 = 5,
                recordedDate = LocalDate.of(2024, 5, 1)
            )
        )
        val stack = listOf(
            SupplementWithSchedules(
                item = SupplementItemEntity(
                    id = 10L,
                    nameEn = "Zinc Picolinate",
                    nameUk = "Цинк",
                    category = SupplementCategory.MINERAL,
                    defaultDose = 25.0,
                    unit = SupplementUnit.MG
                ),
                schedules = listOf(
                    SupplementScheduleEntity(
                        supplementId = 10L,
                        triggerType = SupplementTrigger.FIXED_TIME,
                        timeOfDay = LocalTime.of(14, 0)
                    )
                )
            )
        )

        val alerts = MedicalSafetyEngine.evaluatePrescription(
            medicationName = "Амоксиклав 875 мг",
            activeIngredient = "Амоксицилін",
            allergies = allergies,
            stack = stack
        )

        assertTrue(alerts.any { it.severity == MedicalSafetySeverity.CRITICAL && it.titleUk.contains("АЛЕРГІЯ") })
        assertTrue(alerts.any { it.id == "rx_abx_minerals" })
        assertTrue(alerts.any { it.id == "rx_abx_probiotic" })
    }

    @Test
    fun `doctor brief includes allergies, active case, active rx, stack, and profile`() {
        val brief = DoctorBriefGenerator.generate(
            isUk = true,
            weightKg = 102.5,
            heightCm = 182,
            birthYear = 1993,
            fatPercent = 18.0,
            leanBodyMassKg = 84.0,
            readiness = null,
            allergies = listOf(
                AllergyRecordEntity(
                    id = 1L,
                    substanceName = "Ібупрофен",
                    reaction = "Біль у шлунку",
                    recordedDate = LocalDate.of(2025, 1, 10)
                )
            ),
            activeCases = listOf(
                MedicalCaseEntity(
                    id = 2L,
                    title = "Біль у плечі",
                    status = MedicalCaseStatus.ACTIVE,
                    startDate = LocalDate.of(2026, 11, 20)
                )
            ),
            prescriptions = listOf(
                MedicalPrescriptionEntity(
                    id = 3L,
                    medicationName = "Моваліс",
                    startDate = LocalDate.of(2026, 11, 20),
                    endDate = LocalDate.of(2026, 11, 30)
                )
            ),
            stack = emptyList(),
            latestLabs = emptyList(),
            today = LocalDate.of(2026, 11, 26)
        )

        assertTrue(brief.contains("Ібупрофен"))
        assertTrue(brief.contains("Біль у плечі"))
        assertTrue(brief.contains("Моваліс"))
        assertEquals(true, brief.contains("102.5"))
    }
}
