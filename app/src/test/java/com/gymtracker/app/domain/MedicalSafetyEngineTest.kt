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

    @Test
    fun `detects anticoagulant omega3, SSRI rhodiola, ACEi potassium, and PPI absorption alerts`() {
        val omega = SupplementWithSchedules(
            item = SupplementItemEntity(
                id = 1L,
                nameEn = "Omega-3 EPA/DHA",
                nameUk = "Омега-3",
                category = SupplementCategory.OMEGA_3,
                defaultDose = 2000.0,
                unit = SupplementUnit.MG
            ),
            schedules = emptyList()
        )
        val rhodiola = SupplementWithSchedules(
            item = SupplementItemEntity(
                id = 2L,
                nameEn = "Rhodiola Rosea",
                nameUk = "Родіола рожева",
                category = SupplementCategory.OTHER,
                defaultDose = 300.0,
                unit = SupplementUnit.MG
            ),
            schedules = emptyList()
        )
        val electrolytes = SupplementWithSchedules(
            item = SupplementItemEntity(
                id = 3L,
                nameEn = "Potassium Electrolytes",
                nameUk = "Електроліти з калієм",
                category = SupplementCategory.MINERAL,
                defaultDose = 1.0,
                unit = SupplementUnit.SCOOP
            ),
            schedules = emptyList()
        )
        val b12 = SupplementWithSchedules(
            item = SupplementItemEntity(
                id = 4L,
                nameEn = "Vitamin B12",
                nameUk = "Вітамін B12",
                category = SupplementCategory.VITAMIN,
                defaultDose = 500.0,
                unit = SupplementUnit.MCG
            ),
            schedules = emptyList()
        )
        val fullStack = listOf(omega, rhodiola, electrolytes, b12)

        val coagAlerts = MedicalSafetyEngine.evaluatePrescription("Apixaban 5 mg", "апіксабан", emptyList(), fullStack)
        assertTrue(coagAlerts.any { it.id == "rx_anticoagulant_stack" })

        val ssriAlerts = MedicalSafetyEngine.evaluatePrescription("Escitalopram 10 mg", "есциталопрам", emptyList(), fullStack)
        assertTrue(ssriAlerts.any { it.id == "rx_ssri_rhodiola" })

        val aceAlerts = MedicalSafetyEngine.evaluatePrescription("Ramipril 5 mg", "раміприл", emptyList(), fullStack)
        assertTrue(aceAlerts.any { it.id == "rx_ace_potassium" })

        val ppiAlerts = MedicalSafetyEngine.evaluatePrescription("Omeprazole 20 mg", "омепразол", emptyList(), fullStack)
        assertTrue(ppiAlerts.any { it.id == "rx_ppi_absorption" })
    }
}
