package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.OneRmFormula
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SupplementWithSchedules
import com.gymtracker.app.ui.components.resolveBodyZoneAtVirtualPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class Sprint3LocalizationAndUxTest {

    @Test
    fun `EnumDisplayLabels formats all enums cleanly without raw uppercase enum names`() {
        BodyZone.entries.forEach { z ->
            val en = EnumDisplayLabels.bodyZone(z, isUk = false)
            val uk = EnumDisplayLabels.bodyZone(z, isUk = true)
            assertTrue(en.isNotBlank())
            assertTrue(uk.isNotBlank())
            assertFalse("EN leaked raw enum $z", en.contains("_"))
            assertFalse("UK leaked raw enum $z", uk.contains("_"))
        }
        SupplementUnit.entries.forEach { u ->
            val en = EnumDisplayLabels.supplementUnit(u, isUk = false)
            val uk = EnumDisplayLabels.supplementUnit(u, isUk = true)
            assertTrue(en.isNotBlank())
            assertTrue(uk.isNotBlank())
            assertFalse("EN leaked raw CAPSULE", en == "CAPSULE")
            assertFalse("UK leaked raw CAPSULE", uk == "CAPSULE")
        }
        MarkerZone.entries.forEach { mz ->
            val en = EnumDisplayLabels.markerZone(mz, isUk = false)
            val uk = EnumDisplayLabels.markerZone(mz, isUk = true)
            assertFalse("EN leaked raw enum $mz", en.contains("_"))
            assertFalse("UK leaked raw enum $mz", uk.contains("_"))
        }
        OneRmFormula.entries.forEach { f ->
            val en = EnumDisplayLabels.oneRmFormula(f, isUk = false)
            val uk = EnumDisplayLabels.oneRmFormula(f, isUk = true)
            assertFalse("EN leaked raw $f", en == f.name)
            assertFalse("UK leaked raw $f", uk == f.name)
        }
    }

    @Test
    fun `ComprehensiveReportBuilder anonymizes labName and avoids raw enum names`() {
        val canaryClinic = "PRIVATE_ODESSA_CLINIC_XYZ"
        val doc = ComprehensiveReportBuilder.build(
            periodDays = 30,
            isUk = false,
            prefs = com.gymtracker.app.data.prefs.UserPreferences(birthYear = 1993, isMale = true, heightCm = 182),
            completedWorkouts = emptyList(),
            vitals = emptyList(),
            scaleReadings = emptyMap(),
            bodyWeights = emptyList(),
            labs = listOf(
                LabReportWithMarkers(
                    report = LabReportEntity(
                        id = 1L,
                        reportDate = LocalDate.of(2026, 12, 1),
                        labName = canaryClinic
                    ),
                    markers = listOf(
                        LabMarkerEntity(
                            labReportId = 1L,
                            markerCode = "VITAMIN_D",
                            markerName = "Vitamin D",
                            value = 22.0,
                            unit = "ng/mL",
                            labRefMin = 30.0,
                            labRefMax = 100.0,
                            athleteOptMin = 50.0,
                            athleteOptMax = 80.0
                        )
                    )
                )
            ),
            stack = listOf(
                SupplementWithSchedules(
                    item = SupplementItemEntity(
                        id = 1L,
                        nameEn = "Magnesium",
                        nameUk = "Магній",
                        category = SupplementCategory.MINERAL,
                        defaultDose = 2.0,
                        unit = SupplementUnit.CAPSULE
                    ),
                    schedules = emptyList()
                )
            ),
            allergies = emptyList(),
            cases = emptyList(),
            prescriptions = emptyList(),
            activePainLogs = listOf(
                BodyPainLogEntity(
                    id = 1L,
                    loggedAt = Instant.now(),
                    bodyZone = BodyZone.LEFT_KNEE,
                    painLevel1To10 = 6
                )
            )
        )

        val md = doc.sections.flatMap { it.bullets }.joinToString("\n")
        assertFalse("labName must be anonymized from comprehensive report", md.contains(canaryClinic))
        assertFalse("Raw CAPSULE enum leaked", md.contains("CAPSULE"))
        assertFalse("Raw LEFT_KNEE enum leaked", md.contains("LEFT_KNEE"))
        assertFalse("Raw BELOW_LAB enum leaked", md.contains("BELOW_LAB"))
        assertTrue("Expected formatted unit", md.contains("caps"))
        assertTrue("Expected formatted zone", md.contains("Left knee"))
    }

    @Test
    fun `BodyMapCanvas virtual coordinate tap resolver maps front and back zones`() {
        assertEquals(BodyZone.CHEST, resolveBodyZoneAtVirtualPoint(50f, 44f, showBack = true))
        assertEquals(BodyZone.ABS, resolveBodyZoneAtVirtualPoint(50f, 66f, showBack = true))
        assertEquals(BodyZone.RIGHT_KNEE, resolveBodyZoneAtVirtualPoint(38f, 130f, showBack = true))
        assertEquals(BodyZone.LEFT_KNEE, resolveBodyZoneAtVirtualPoint(62f, 130f, showBack = true))
        assertEquals(BodyZone.UPPER_BACK, resolveBodyZoneAtVirtualPoint(165f, 44f, showBack = true))
        assertEquals(BodyZone.LOWER_BACK, resolveBodyZoneAtVirtualPoint(165f, 70f, showBack = true))
        assertNotNull(resolveBodyZoneAtVirtualPoint(50f, 24f, showBack = true))
        assertEquals(BodyZone.NECK, resolveBodyZoneAtVirtualPoint(50f, 24f, showBack = true))
    }
}
