package com.gymtracker.app.domain

import com.gymtracker.app.data.db.FoodLogEntity
import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.data.repo.DailyNutritionSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

class DayClockAndRolloverTest {

    @Test
    fun `DayClockFlow stays on previous logical day at 03_59 and rolls over at 04_00`() {
        val zone = ZoneOffset.UTC
        val clock = DayClockFlow()

        val beforeCutoff = LocalDateTime.of(2026, 12, 13, 3, 59).toInstant(zone)
        assertEquals(LocalDate.of(2026, 12, 12), clock.refresh(now = beforeCutoff, zoneId = zone))
        assertEquals(LocalDate.of(2026, 12, 12), clock.logicalToday.value)

        val atCutoff = LocalDateTime.of(2026, 12, 13, 4, 0).toInstant(zone)
        assertEquals(LocalDate.of(2026, 12, 13), clock.refresh(now = atCutoff, zoneId = zone))
        assertEquals(LocalDate.of(2026, 12, 13), clock.logicalToday.value)
    }

    @Test
    fun `resolvePickerInstant subtracts -1h directly from Instant now at 00_30 instead of jumping +23h`() {
        val zone = ZoneOffset.UTC
        val now = LocalDateTime.of(2026, 12, 13, 0, 30).toInstant(zone)
        val logicalToday = LocalDate.of(2026, 12, 12)

        val minus1h = StackDayClock.resolvePickerInstant(
            selectedLogicalDate = logicalToday,
            selectedTime = LocalTime.of(23, 30),
            relativeOffsetMinutes = 60L,
            now = now,
            zoneId = zone
        )
        assertEquals(LocalDateTime.of(2026, 12, 12, 23, 30).toInstant(zone), minus1h)
        assertEquals(60L, Duration.between(minus1h, now).toMinutes())

        // Manual 00:30 pick on logical Dec 12 maps to calendar Dec 13 00:30 (still logical Dec 12)
        val manualLate = StackDayClock.resolvePickerInstant(
            selectedLogicalDate = logicalToday,
            selectedTime = LocalTime.of(0, 30),
            relativeOffsetMinutes = null,
            now = now,
            zoneId = zone
        )
        assertEquals(LocalDateTime.of(2026, 12, 13, 0, 30).toInstant(zone), manualLate)
        assertEquals(logicalToday, StackDayClock.logicalDateFor(manualLate, zone))
    }

    @Test
    fun `CaffeineHalfLifeEngine keeps bedtime at 00_00 without +24h cliff at 00_05 and sums 04_00 logical day`() {
        val zone = ZoneOffset.UTC
        val now = LocalDateTime.of(2026, 12, 13, 0, 5).toInstant(zone)
        val doses = listOf(
            CaffeineDose(LocalDateTime.of(2026, 12, 12, 19, 0).toInstant(zone), 200, "Pre-workout"),
            CaffeineDose(LocalDateTime.of(2026, 12, 13, 0, 1).toInstant(zone), 75, "Espresso")
        )

        val analysis = CaffeineHalfLifeEngine.analyze(
            doses = doses,
            now = now,
            bedtimeMinutesOfDay = 0, // 24:00 / 00:00
            halfLifeHours = 5.0,
            sleepThresholdMg = 50,
            zoneId = zone
        )

        assertEquals(275, analysis.totalTodayMg)
        assertTrue("Expected high projected bedtime mg at 00:05, got ${analysis.projectedMgAtBedtime}", analysis.projectedMgAtBedtime > 150.0)
        assertEquals(CaffeineSleepStatus.HIGH, analysis.status)
    }

    @Test
    fun `PreWorkoutFuelingEngine scans 4h cross-day window across 04_00 cutoff`() {
        val zone = ZoneOffset.UTC
        val mealAt0230 = LocalDateTime.of(2026, 12, 13, 2, 30).toInstant(zone)
        val workoutAt0530 = LocalDateTime.of(2026, 12, 13, 5, 30).toInstant(zone)

        val yesterdaySummary = DailyNutritionSummary(
            logicalDate = LocalDate.of(2026, 12, 12),
            foodLogs = listOf(
                FoodLogEntity(
                    logicalDate = LocalDate.of(2026, 12, 12),
                    loggedAt = mealAt0230,
                    mealType = MealType.SNACK,
                    name = "Banana & Oats",
                    grams = 150.0,
                    kcal = 310.0,
                    proteinG = 10.0,
                    fatG = 4.0,
                    carbsG = 58.0
                )
            ),
            foodKcal = 310.0,
            foodProteinG = 10.0,
            foodFatG = 4.0,
            foodCarbsG = 58.0,
            foodFiberG = 5.0,
            stackProteinContribution = StackProteinContribution(),
            totalKcal = 310.0,
            totalProteinG = 10.0,
            totalFatG = 4.0,
            totalCarbsG = 58.0,
            totalFiberG = 5.0
        )
        val todaySummary = DailyNutritionSummary(
            logicalDate = LocalDate.of(2026, 12, 13),
            foodLogs = emptyList(),
            foodKcal = 0.0,
            foodProteinG = 0.0,
            foodFatG = 0.0,
            foodCarbsG = 0.0,
            foodFiberG = 0.0,
            stackProteinContribution = StackProteinContribution(),
            totalKcal = 0.0,
            totalProteinG = 0.0,
            totalFatG = 0.0,
            totalCarbsG = 0.0,
            totalFiberG = 0.0
        )

        val ctx = PreWorkoutFuelingEngine.buildContext(
            todaySummary = todaySummary,
            yesterdaySummary = yesterdaySummary,
            now = workoutAt0530
        )
        assertEquals(58.0, ctx.recent4hCarbsG, 0.1)
        assertEquals(310.0, ctx.recent4hKcal, 0.1)
    }
}
