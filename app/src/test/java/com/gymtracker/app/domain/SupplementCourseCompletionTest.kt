package com.gymtracker.app.domain

import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SupplementCourseCompletionTest {

    @Test
    fun `finite medication course shows Day X of Y while active and stops after endDate`() {
        val med = SupplementItemEntity(
            id = 1L,
            nameEn = "Augmentin",
            nameUk = "Аугментин",
            category = SupplementCategory.MEDICATION,
            defaultDose = 1.0,
            unit = SupplementUnit.CAPSULE,
            cycleStartDate = LocalDate.of(2026, 11, 20),
            endDate = LocalDate.of(2026, 11, 26)
        )

        val during = SupplementScheduleEngine.computeCycleStatus(med, LocalDate.of(2026, 11, 22))
        assertEquals(CyclePhase.On(dayIndex = 3, totalDays = 7), during)
        assertTrue(SupplementScheduleEngine.isCycleActiveOnDate(med, LocalDate.of(2026, 11, 26)))

        val after = SupplementScheduleEngine.computeCycleStatus(med, LocalDate.of(2026, 11, 27))
        assertEquals(CyclePhase.Completed(LocalDate.of(2026, 11, 26)), after)
        assertFalse(SupplementScheduleEngine.isCycleActiveOnDate(med, LocalDate.of(2026, 11, 27)))
    }
}
