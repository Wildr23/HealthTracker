package com.gymtracker.app.domain

import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.WorkoutEntity
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.db.WorkoutMetricsEntity
import com.gymtracker.app.data.health.HealthConnectDataSource
import com.gymtracker.app.data.health.RawCalorieRecordInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class DailyEnergyBalanceTest {

    private val utc = ZoneId.of("UTC")

    private fun instant(date: LocalDate, hour: Int, minute: Int = 0) =
        LocalDateTime.of(date.year, date.month, date.dayOfMonth, hour, minute).atZone(utc).toInstant()

    @Test
    fun sumOHealthActiveCaloriesByDate_filtersStrictlyToOHealthAndIgnoresPhoneRecords() {
        val day1 = LocalDate.of(2026, 12, 6)
        val day2 = LocalDate.of(2026, 12, 7)

        val records = listOf(
            // OHealth active records on day1: 420 + 510 = 930 kcal
            RawCalorieRecordInput(
                startTime = instant(day1, 9, 0),
                endTime = instant(day1, 10, 0),
                kcal = 420.0,
                originPackage = HealthConnectDataSource.OHEALTH_PACKAGE
            ),
            RawCalorieRecordInput(
                startTime = instant(day1, 17, 0),
                endTime = instant(day1, 18, 30),
                kcal = 510.0,
                originPackage = HealthConnectDataSource.OHEALTH_PACKAGE
            ),
            // Noisy phone records that MUST be completely ignored
            RawCalorieRecordInput(
                startTime = instant(day1, 11, 0),
                endTime = instant(day1, 12, 0),
                kcal = 350.0,
                originPackage = "com.android.healthconnect.phone"
            ),
            RawCalorieRecordInput(
                startTime = instant(day1, 12, 0),
                endTime = instant(day1, 13, 0),
                kcal = 180.0,
                originPackage = "com.android.healthconnect.phone.sensor"
            ),
            // Other app records that MUST be ignored
            RawCalorieRecordInput(
                startTime = instant(day1, 14, 0),
                endTime = instant(day1, 15, 0),
                kcal = 200.0,
                originPackage = "com.google.android.apps.fitness"
            ),
            // OHealth active record on day2: 650 kcal
            RawCalorieRecordInput(
                startTime = instant(day2, 10, 0),
                endTime = instant(day2, 11, 0),
                kcal = 650.0,
                originPackage = HealthConnectDataSource.OHEALTH_PACKAGE
            ),
            // Non-positive / NaN defensive entries
            RawCalorieRecordInput(
                startTime = instant(day2, 12, 0),
                endTime = instant(day2, 12, 30),
                kcal = -10.0,
                originPackage = HealthConnectDataSource.OHEALTH_PACKAGE
            ),
            RawCalorieRecordInput(
                startTime = instant(day2, 13, 0),
                endTime = instant(day2, 13, 30),
                kcal = Double.NaN,
                originPackage = HealthConnectDataSource.OHEALTH_PACKAGE
            )
        )

        val byDate = HealthConnectDataSource.sumOHealthActiveCaloriesByDate(records, utc)
        assertEquals(2, byDate.size)
        assertEquals(930.0, byDate[day1]!!, 0.001)
        assertEquals(650.0, byDate[day2]!!, 0.001)
    }

    @Test
    fun smartGymDeltaForWorkout_addsOnlyAnaerobicAndEpocBonusWithoutDoubleCountingWatchKcal() {
        // Hybrid workout: watchWorkoutKcal = 287, anaerobic = 187, epoc = 35 -> smartTotal = 509
        // Delta must be 509 - 287 = 222 (zero double-counting of the 287 already in OHealth active sum)
        val linkedMetrics = WorkoutMetricsEntity(
            workoutId = 1L,
            kcalWatch = 287.0,
            kcalAnaerobicDelta = 187.0,
            kcalEpoc = 35.0,
            kcalSmartTotal = 509.0,
            hasWatchCalories = true
        )
        assertEquals(222.0, DailyEnergyBalanceCalculator.smartGymDeltaForWorkout(linkedMetrics), 0.001)

        // Workout without linked watch calories: kcalWatch = 0 -> full kcalSmartTotal (410) is used
        val unlinkedMetrics = WorkoutMetricsEntity(
            workoutId = 2L,
            kcalWatch = 0.0,
            kcalAnaerobicDelta = 320.0,
            kcalEpoc = 30.0,
            kcalSmartTotal = 410.0,
            hasWatchCalories = false
        )
        assertEquals(410.0, DailyEnergyBalanceCalculator.smartGymDeltaForWorkout(unlinkedMetrics), 0.001)

        // Defensive clamp when watch >= smart
        val clampedMetrics = WorkoutMetricsEntity(
            workoutId = 3L,
            kcalWatch = 300.0,
            kcalSmartTotal = 280.0,
            hasWatchCalories = true
        )
        assertEquals(0.0, DailyEnergyBalanceCalculator.smartGymDeltaForWorkout(clampedMetrics), 0.001)
        assertEquals(0.0, DailyEnergyBalanceCalculator.smartGymDeltaForWorkout(null), 0.001)
    }

    @Test
    fun dailyEnergyBalance_computesTotalBurnAndDeficitAccurately() {
        val date = LocalDate.of(2026, 12, 7)
        // BMR 1978 + OHealth 930 + Gym Delta 222 = 3130; Intake 2633 -> Balance -497 (deficit)
        val balance = DailyEnergyBalanceCalculator.calculate(
            date = date,
            bmrKcal = 1978,
            watchActiveKcal = 930.0,
            smartGymDeltaKcal = 222.0,
            intakeKcal = 2633.0
        )

        assertEquals(1978, balance.bmrKcal)
        assertEquals(930, balance.watchActiveKcal)
        assertEquals(222, balance.smartGymDeltaKcal)
        assertEquals(1152, balance.totalActiveKcal)
        assertEquals(3130, balance.estimatedTotalBurnKcal)
        assertEquals(2633, balance.intakeKcal)
        assertEquals(-497, balance.netBalanceKcal)
        assertTrue(balance.hasWatchActiveData)
        assertTrue(balance.hasValidFoodLog)
        assertEquals("\u2212497", DailyEnergyBalanceCalculator.formatSignedBalance(balance.netBalanceKcal))
    }

    @Test
    fun smartGymDeltaByDate_ignoresExcludedAndInProgressWorkouts() {
        val date = LocalDate.of(2026, 12, 7)
        val completed = WorkoutFull(
            workout = WorkoutEntity(
                id = 1L,
                startedAt = instant(date, 18, 0),
                endedAt = instant(date, 19, 15),
                source = DataSource.APP,
                isInProgress = false,
                excludedFromStats = false
            ),
            exercises = emptyList(),
            metrics = WorkoutMetricsEntity(
                workoutId = 1L,
                kcalWatch = 287.0,
                kcalSmartTotal = 509.0,
                hasWatchCalories = true
            )
        )
        val excluded = WorkoutFull(
            workout = WorkoutEntity(
                id = 2L,
                startedAt = instant(date, 10, 0),
                endedAt = instant(date, 11, 0),
                source = DataSource.APP,
                isInProgress = false,
                excludedFromStats = true
            ),
            exercises = emptyList(),
            metrics = WorkoutMetricsEntity(workoutId = 2L, kcalWatch = 100.0, kcalSmartTotal = 300.0)
        )
        val inProgress = WorkoutFull(
            workout = WorkoutEntity(
                id = 3L,
                startedAt = instant(date, 20, 0),
                source = DataSource.APP,
                isInProgress = true
            ),
            exercises = emptyList(),
            metrics = WorkoutMetricsEntity(workoutId = 3L, kcalWatch = 50.0, kcalSmartTotal = 200.0)
        )

        val deltas = DailyEnergyBalanceCalculator.smartGymDeltaByDate(listOf(completed, excluded, inProgress), utc)
        assertEquals(1, deltas.size)
        assertEquals(222.0, deltas[date]!!, 0.001)
    }

    @Test
    fun summarizePeriod_computesAvgBalanceStrictlyOverValidFoodDays() {
        val d1 = DailyEnergyBalanceCalculator.calculate(
            date = LocalDate.of(2026, 12, 5),
            bmrKcal = 1978,
            watchActiveKcal = 930.0,
            smartGymDeltaKcal = 222.0,
            intakeKcal = 2633.0 // valid (>= 800), balance = -497
        )
        val d2 = DailyEnergyBalanceCalculator.calculate(
            date = LocalDate.of(2026, 12, 6),
            bmrKcal = 1978,
            watchActiveKcal = 622.0,
            smartGymDeltaKcal = 0.0,
            intakeKcal = 2700.0 // valid (>= 800), burn = 2600, balance = +100
        )
        val d3Unlogged = DailyEnergyBalanceCalculator.calculate(
            date = LocalDate.of(2026, 12, 7),
            bmrKcal = 1978,
            watchActiveKcal = 500.0,
            smartGymDeltaKcal = 0.0,
            intakeKcal = 200.0 // partial / invalid (< 800) -> excluded from avg balance
        )

        assertFalse(d3Unlogged.hasValidFoodLog)
        val summary = DailyEnergyBalanceCalculator.summarizePeriod(listOf(d1, d2, d3Unlogged))
        assertEquals(2, summary.validFoodDaysCount)
        // avg burn = (3130 + 2600 + 2478) / 3 = 2736
        assertEquals(2736, summary.avgTotalBurnKcal)
        // avg active = (1152 + 622 + 500) / 3 = 758
        assertEquals(758, summary.avgActiveKcal)
        // avg balance over d1 & d2 = (-497 + 100) / 2 = -198.5 -> -198
        assertEquals(-198, summary.avgNetBalanceKcal)

        val noFoodSummary = DailyEnergyBalanceCalculator.summarizePeriod(listOf(d3Unlogged))
        assertNull(noFoodSummary.avgNetBalanceKcal)
    }
}
