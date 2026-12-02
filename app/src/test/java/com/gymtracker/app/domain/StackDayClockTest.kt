package com.gymtracker.app.domain

import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementLogEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.db.SupplementTrigger
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SupplementWithSchedules
import com.gymtracker.app.domain.holistic.HolisticHealthSnapshotBuilder
import com.gymtracker.app.domain.holistic.HolisticPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class StackDayClockTest {

    private val zone = ZoneId.of("Europe/Kyiv")

    @Test
    fun logicalDateFor_0030_mapsToYesterday() {
        val afterMidnight = LocalDateTime.of(2026, 12, 2, 0, 30)
        assertEquals(
            LocalDate.of(2026, 12, 1),
            StackDayClock.logicalDateFor(afterMidnight)
        )
        val justBeforeCutoff = LocalDateTime.of(2026, 12, 2, 3, 59)
        assertEquals(
            LocalDate.of(2026, 12, 1),
            StackDayClock.logicalDateFor(justBeforeCutoff)
        )
    }

    @Test
    fun logicalDateFor_0400_mapsToToday() {
        val atCutoff = LocalDateTime.of(2026, 12, 2, 4, 0)
        assertEquals(
            LocalDate.of(2026, 12, 2),
            StackDayClock.logicalDateFor(atCutoff)
        )
        val lateEvening = LocalDateTime.of(2026, 12, 2, 23, 59)
        assertEquals(
            LocalDate.of(2026, 12, 2),
            StackDayClock.logicalDateFor(lateEvening)
        )
    }

    @Test
    fun loggingAt0030_countsTowardYesterdaysAdherenceInHolisticHealthSnapshot() {
        val endDate = LocalDate.of(2026, 12, 1) // 7-day window: Nov 25 .. Dec 1
        val now = LocalDateTime.of(endDate, LocalTime.of(23, 0)).atZone(zone).toInstant()

        val magnesiumItem = SupplementItemEntity(
            id = 10L,
            nameEn = "Magnesium",
            nameUk = "Магній",
            category = SupplementCategory.MINERAL,
            defaultDose = 400.0,
            unit = SupplementUnit.MG,
            updatedAt = LocalDateTime.of(2026, 11, 1, 10, 0).atZone(zone).toInstant()
        )
        val bedtimeSchedule = SupplementScheduleEntity(
            id = 100L,
            supplementId = 10L,
            triggerType = SupplementTrigger.BEDTIME,
            timeOfDay = LocalTime.of(23, 15),
            enabled = true
        )
        val stack = listOf(SupplementWithSchedules(magnesiumItem, listOf(bedtimeSchedule)))

        // Taken at 00:30 on Dec 2 (calendar next day) -> logical date Dec 1 (yesterday's waking day)
        // Plus logs on Nov 25..Nov 30 -> all 7 days of the Nov 25..Dec 1 window should be covered (100%).
        val logs = (0L..5L).map { offset ->
            val d = endDate.minusDays(6L - offset)
            SupplementLogEntity(
                id = offset + 1L,
                supplementId = 10L,
                takenAt = LocalDateTime.of(d, LocalTime.of(23, 15)).atZone(zone).toInstant(),
                dose = 400.0
            )
        } + SupplementLogEntity(
            id = 99L,
            supplementId = 10L,
            takenAt = LocalDateTime.of(endDate.plusDays(1), LocalTime.of(0, 30)).atZone(zone).toInstant(),
            dose = 400.0
        )

        val snapshot = HolisticHealthSnapshotBuilder.build(
            supplementStack = stack,
            supplementLogs = logs,
            periodDays = HolisticPeriod.DAYS_7.days,
            now = now,
            zoneId = zone
        )

        val magAdherence = snapshot.stack.items.first { it.itemId == 10L }
        assertEquals(7, magAdherence.scheduledDays)
        assertEquals(7, magAdherence.takenDays)
        assertEquals(100, magAdherence.adherencePercent)
        assertEquals(0, magAdherence.missedDayStreak)
    }

    @Test
    fun caffeineGuardRealTimeDecay_betweenMidnightAnd0400_isUnaffectedByLogicalDayCutoff() {
        // Coffee taken at 20:00 on Dec 1; checked at 01:00 on Dec 2 (5 hours elapsed -> exact 1 half-life).
        val coffeeTakenAt = LocalDateTime.of(2026, 12, 1, 20, 0).atZone(zone).toInstant()
        val nowAfterMidnight = LocalDateTime.of(2026, 12, 2, 1, 0).atZone(zone).toInstant()

        // Logical Stack day at 01:00 is Dec 1, NOT Dec 2.
        assertEquals(LocalDate.of(2026, 12, 1), StackDayClock.logicalDateFor(nowAfterMidnight, zone))

        val analysis = CaffeineHalfLifeEngine.analyze(
            doses = listOf(CaffeineDose(takenAt = coffeeTakenAt, mg = 200, label = "Coffee")),
            now = nowAfterMidnight,
            bedtimeMinutesOfDay = 120, // 02:00 AM
            halfLifeHours = 5.0,
            sleepThresholdMg = 50,
            zoneId = zone
        )

        // Exactly 5h elapsed (20:00 -> 01:00): 200 * 0.5^1 = 100 mg (NOT shifted by 24h!)
        assertEquals(100.0, analysis.activeMgNow, 0.5)
        // Projected at 02:00 AM (6h elapsed): 200 * 0.5^(6/5) ≈ 87.05 mg
        assertTrue(analysis.projectedMgAtBedtime in 85.0..89.0)
    }
}
