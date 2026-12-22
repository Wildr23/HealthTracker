package com.gymtracker.app

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.data.db.WorkoutEntity
import com.gymtracker.app.data.health.FakeHealthDataSource
import com.gymtracker.app.data.health.HcBodyCompositionReading
import com.gymtracker.app.data.health.HealthConnectDataSource
import com.gymtracker.app.data.health.RawCalorieRecordInput
import com.gymtracker.app.data.health.RawScaleMetricInput
import com.gymtracker.app.data.health.RawScaleWeightInput
import com.gymtracker.app.data.prefs.OnboardingManager
import com.gymtracker.app.data.prefs.ScaleSourceMode
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import com.gymtracker.app.data.scale.XiaomiScaleBleController
import com.gymtracker.app.domain.DailyEnergyBalanceCalculator
import com.gymtracker.app.domain.DoctorBriefGenerator
import com.gymtracker.app.domain.LabReferenceCatalog
import com.gymtracker.app.domain.MarkerZone
import com.gymtracker.app.domain.ScaleBodyComposition
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class MultiUserDeviceSupportTest {

    private val utc = ZoneId.of("UTC")

    private fun utcInstant(date: LocalDate, hour: Int, minute: Int = 0): Instant =
        LocalDateTime.of(date.year, date.month, date.dayOfMonth, hour, minute).atZone(utc).toInstant()

    // -------------------------------------------------------------------------
    // 1. Multi-Vendor Watch Support (Garmin Connect / Health Sync / OHealth)
    // -------------------------------------------------------------------------

    @Test
    fun resolveWatchActiveCaloriesByDate_resolvesGarminConnectActiveKcalAndIgnoresPhoneAndJefit() {
        val day = LocalDate.of(2026, 12, 18)
        val garminPkg = HealthConnectDataSource.GARMIN_CONNECT_PACKAGE

        val activeRecords = listOf(
            RawCalorieRecordInput(utcInstant(day, 8, 0), utcInstant(day, 9, 0), 310.0, garminPkg),
            RawCalorieRecordInput(utcInstant(day, 17, 0), utcInstant(day, 18, 0), 240.0, garminPkg),
            // Phone HC noise and ignored origins must be excluded
            RawCalorieRecordInput(utcInstant(day, 10, 0), utcInstant(day, 11, 0), 190.0, HealthConnectDataSource.PHONE_HC_PACKAGE),
            RawCalorieRecordInput(utcInstant(day, 12, 0), utcInstant(day, 13, 0), 400.0, "je.fit"),
            RawCalorieRecordInput(utcInstant(day, 13, 0), utcInstant(day, 14, 0), 150.0, "com.gymtracker.app")
        )
        // Garmin also writes TotalCaloriesBurnedRecord (which includes BMR) — must prefer ActiveCaloriesBurnedRecord
        val totalRecords = listOf(
            RawCalorieRecordInput(utcInstant(day, 0, 0), utcInstant(day, 23, 59), 2150.0, garminPkg)
        )

        val resolved = HealthConnectDataSource.resolveWatchActiveCaloriesByDate(
            activeRecords = activeRecords,
            totalRecords = totalRecords,
            selectedOriginPackage = garminPkg,
            appPackageName = "com.gymtracker.app",
            zone = utc
        )
        assertEquals(550.0, resolved[day]!!, 0.001)
        assertEquals("Garmin Connect", HealthConnectDataSource.watchSourceDisplayName(garminPkg))
        assertTrue(HealthConnectDataSource.isKnownWatchSource(garminPkg))
        assertTrue(HealthConnectDataSource.isKnownWatchSource(HealthConnectDataSource.HEALTH_SYNC_PACKAGE))
        assertTrue(HealthConnectDataSource.isKnownWatchSource(HealthConnectDataSource.SAMSUNG_HEALTH_PACKAGE))
        assertTrue(HealthConnectDataSource.isIgnoredOrigin("com.gymtracker.app", "com.gymtracker.app"))
        assertTrue(HealthConnectDataSource.isIgnoredOrigin("je.fit", "com.gymtracker.app"))
    }

    @Test
    fun resolveWatchActiveCaloriesByDate_preservesOHealthTotalCaloriesBehavior() {
        val day = LocalDate.of(2026, 12, 18)
        val ohealthPkg = HealthConnectDataSource.OHEALTH_PACKAGE

        val totalRecords = listOf(
            RawCalorieRecordInput(utcInstant(day, 9, 0), utcInstant(day, 10, 0), 420.0, ohealthPkg),
            RawCalorieRecordInput(utcInstant(day, 18, 0), utcInstant(day, 19, 0), 280.0, ohealthPkg)
        )
        val resolved = HealthConnectDataSource.resolveWatchActiveCaloriesByDate(
            activeRecords = emptyList(),
            totalRecords = totalRecords,
            selectedOriginPackage = ohealthPkg,
            appPackageName = "com.gymtracker.app",
            zone = utc
        )
        assertEquals(700.0, resolved[day]!!, 0.001)
    }

    // -------------------------------------------------------------------------
    // 2. HEALTH_CONNECT Scale Import (Tefal Goodvibes / Any HC Scale)
    // -------------------------------------------------------------------------

    @Test
    fun buildBodyCompositionReadings_ignoresOwnPackageAndComputesWaterPercent() {
        val day = LocalDate.of(2026, 12, 19)
        val tefalPkg = "com.seb.goodvibes"
        val selfPkg = "com.gymtracker.app"

        val readings = HealthConnectDataSource.buildBodyCompositionReadings(
            weights = listOf(
                RawScaleWeightInput(utcInstant(day, 7, 30), 62.4, tefalPkg),
                // Own write on same day (newer timestamp) MUST be completely ignored
                RawScaleWeightInput(utcInstant(day, 8, 0), 99.9, selfPkg)
            ),
            fats = listOf(RawScaleMetricInput(utcInstant(day, 7, 30), 24.5, tefalPkg)),
            leanBodyMasses = listOf(RawScaleMetricInput(utcInstant(day, 7, 30), 47.1, tefalPkg)),
            boneMasses = listOf(RawScaleMetricInput(utcInstant(day, 7, 30), 2.4, tefalPkg)),
            waterMasses = listOf(RawScaleMetricInput(utcInstant(day, 7, 30), 34.32, tefalPkg)), // 55.0% of 62.4 kg
            bmrs = listOf(RawScaleMetricInput(utcInstant(day, 7, 30), 1385.0, tefalPkg)),
            appPackageName = selfPkg,
            zone = utc
        )

        assertEquals(1, readings.size)
        val r = readings.single()
        assertEquals(62.4, r.weightKg, 0.01)
        assertEquals(24.5, r.fatPercent!!, 0.01)
        assertEquals(47.1, r.leanBodyMassKg!!, 0.01)
        assertEquals(2.4, r.boneMassKg!!, 0.01)
        assertEquals(55.0, r.waterPercent!!, 0.1)
        assertEquals(1385, r.bmrKcal)
        assertEquals(tefalPkg, r.originPackage)
    }

    @Test
    fun scaleReadingsRepository_healthConnectMode_importsWithoutWriteBackAndPreservesTapeMeasurements() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymTrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefsRepo = UserPreferencesRepository(context)
            prefsRepo.setIsMale(false)
            prefsRepo.setHeightCm(168)
            prefsRepo.setBirthYear(1996)
            prefsRepo.setScaleSourceMode(ScaleSourceMode.HEALTH_CONNECT)

            val day1 = LocalDate.of(2026, 12, 18)
            val day2 = LocalDate.of(2026, 12, 19)

            // Existing manual tape measurement on day1 (APP) and existing HC row with waistCm
            db.bodyWeightDao().upsert(
                BodyWeightEntity(
                    date = day1,
                    kg = 62.0,
                    source = DataSource.APP,
                    waistCm = 68.5,
                    hipsCm = 96.0
                )
            )
            db.bodyWeightDao().upsert(
                BodyWeightEntity(
                    date = day1,
                    kg = 61.8,
                    source = DataSource.HEALTH_CONNECT,
                    waistCm = 68.0
                )
            )
            // Flagged outlier on day2 must be honored (not overwritten)
            db.bodyWeightDao().upsert(
                BodyWeightEntity(
                    date = day2,
                    kg = 110.0,
                    source = DataSource.HEALTH_CONNECT,
                    flaggedOutlier = true
                )
            )

            val fakeHc = FakeHealthDataSource().apply {
                scaleBodyCompositionHistory.addAll(
                    listOf(
                        HcBodyCompositionReading(
                            date = day1,
                            capturedAtEpochSec = utcInstant(day1, 7, 30).epochSecond,
                            weightKg = 62.2,
                            fatPercent = 24.0,
                            leanBodyMassKg = 47.3,
                            boneMassKg = 2.4,
                            waterPercent = 54.8,
                            bmrKcal = 1390,
                            originPackage = "com.seb.goodvibes"
                        ),
                        // Own package reading must be ignored
                        HcBodyCompositionReading(
                            date = day1.minusDays(1),
                            capturedAtEpochSec = utcInstant(day1.minusDays(1), 7, 30).epochSecond,
                            weightKg = 88.0,
                            originPackage = context.packageName
                        ),
                        // Day2 is flagged outlier -> must NOT overwrite
                        HcBodyCompositionReading(
                            date = day2,
                            capturedAtEpochSec = utcInstant(day2, 7, 30).epochSecond,
                            weightKg = 62.5,
                            originPackage = "com.seb.goodvibes"
                        )
                    )
                )
            }

            val repo = ScaleReadingsRepository(context, db.bodyWeightDao(), fakeHc, prefsRepo)
            val imported = repo.importFromHealthConnect(30)
            assertEquals(1, imported)

            // Manual APP row tape measurements completely untouched
            val appRow = db.bodyWeightDao().findByDateAndSource(day1, DataSource.APP)!!
            assertEquals(68.5, appRow.waistCm!!, 0.01)
            assertEquals(96.0, appRow.hipsCm!!, 0.01)

            // HC row updated weight/fat while preserving its own tape measurement
            val hcRow = db.bodyWeightDao().findByDateAndSource(day1, DataSource.HEALTH_CONNECT)!!
            assertEquals(62.2, hcRow.kg, 0.01)
            assertEquals(24.0, hcRow.fatPercent!!, 0.01)
            assertEquals(68.0, hcRow.waistCm!!, 0.01)

            // Outlier on day2 preserved
            val outlierRow = db.bodyWeightDao().findByDateAndSource(day2, DataSource.HEALTH_CONNECT)!!
            assertTrue(outlierRow.flaggedOutlier)
            assertEquals(110.0, outlierRow.kg, 0.01)

            // Snapshot merged with computed BMI (62.2 / 1.68^2 = 22.04)
            val snap = repo.readingsByDate.first()[day1]
            assertNotNull(snap)
            assertEquals(22.04, snap!!.bmi, 0.1)

            // No write-back to Health Connect in HEALTH_CONNECT mode
            assertEquals(0, fakeHc.writtenScalePayloads.size)
            val (expDays, expRecs) = repo.exportHistoryToHealthConnect(30)
            assertEquals(0, expDays)
            assertEquals(0, expRecs)
            assertEquals(0, fakeHc.writtenScalePayloads.size)

            // Even calling saveWeighIn must NOT write back to Health Connect in HEALTH_CONNECT mode
            repo.saveWeighIn(
                date = day1,
                composition = ScaleBodyComposition(
                    weightKg = 62.1,
                    impedanceOhm = null,
                    bmi = 22.0,
                    idealWeightKg = 62.0,
                    bmrKcal = 1390,
                    visceralFat = 4,
                    fatPercent = 24.0,
                    leanBodyMassKg = 47.2,
                    waterPercent = 55.0,
                    muscleMassKg = 44.8,
                    boneMassKg = 2.4,
                    proteinPercent = 18.0,
                    metabolicAge = 28,
                    bodyType = null
                ),
                deviceName = "Test",
                macAddress = null
            )
            assertEquals(0, fakeHc.writtenScalePayloads.size)
        } finally {
            db.close()
        }
    }

    // -------------------------------------------------------------------------
    // 3. Female Physiology (Mifflin-St Jeor BMR) & Female LabReferenceCatalog
    // -------------------------------------------------------------------------

    @Test
    fun mifflinStJeorBmr_respectsFemaleMinus161VsMalePlus5() {
        // 62 kg, 168 cm, 30yo:
        // Base = 10*62 + 6.25*168 - 5*30 = 620 + 1050 - 150 = 1520
        // Male = 1525, Female = 1359 (diff = 166 kcal)
        val maleBmr = DailyEnergyBalanceCalculator.estimateMifflinStJeorBmrKcal(
            weightKg = 62.0,
            heightCm = 168,
            ageYears = 30,
            isMale = true
        )
        val femaleBmr = DailyEnergyBalanceCalculator.estimateMifflinStJeorBmrKcal(
            weightKg = 62.0,
            heightCm = 168,
            ageYears = 30,
            isMale = false
        )
        assertEquals(1525, maleBmr)
        assertEquals(1359, femaleBmr)
        assertEquals(166, maleBmr - femaleBmr)

        val femalePrefs = UserPreferences(
            isMale = false,
            heightCm = 168,
            birthYear = 1996,
            defaultBodyWeightKg = 62.0
        )
        val resolved = DailyEnergyBalanceCalculator.resolveDailyBmrKcal(
            latestScaleReading = null,
            prefs = femalePrefs,
            referenceDate = LocalDate.of(2026, 12, 20)
        )
        assertEquals(1359, resolved)
    }

    @Test
    fun labReferenceCatalog_returnsDistinctFemaleRangesForSexDependentMarkers() {
        val hgbMale = LabReferenceCatalog.findByCode("HEMOGLOBIN", isMale = true)!!
        val hgbFemale = LabReferenceCatalog.findByCode("HEMOGLOBIN", isMale = false)!!
        assertEquals(130.0, hgbMale.labRefMin!!, 0.01)
        assertEquals(120.0, hgbFemale.labRefMin!!, 0.01)
        // 132 g/L is BELOW_OPT for male (opt 140-165), but OPTIMAL for female (opt 128-148)
        assertEquals(
            MarkerZone.BELOW_OPT,
            LabReferenceCatalog.evaluateZoneForSex("HEMOGLOBIN", 132.0, null, null, null, null, isMale = true)
        )
        assertEquals(
            MarkerZone.OPTIMAL,
            LabReferenceCatalog.evaluateZoneForSex("HEMOGLOBIN", 132.0, null, null, null, null, isMale = false)
        )

        val ferMale = LabReferenceCatalog.findByCode("FERRITIN", isMale = true)!!
        val ferFemale = LabReferenceCatalog.findByCode("FERRITIN", isMale = false)!!
        assertEquals(70.0, ferMale.athleteOptMin!!, 0.01)
        assertEquals(50.0, ferFemale.athleteOptMin!!, 0.01)

        val testMale = LabReferenceCatalog.findByCode("TESTOSTERONE_TOTAL", isMale = true)!!
        val testFemale = LabReferenceCatalog.findByCode("TESTOSTERONE_TOTAL", isMale = false)!!
        assertTrue(testMale.labRefMin!! > 8.0)
        assertTrue(testFemale.labRefMax!! < 2.0)
        // 1.1 nmol/L is OPTIMAL for female, BELOW_LAB for male
        assertEquals(
            MarkerZone.OPTIMAL,
            LabReferenceCatalog.evaluateZoneForSex("TESTOSTERONE_TOTAL", 1.1, null, null, null, null, isMale = false)
        )
        assertEquals(
            MarkerZone.BELOW_LAB,
            LabReferenceCatalog.evaluateZoneForSex("TESTOSTERONE_TOTAL", 1.1, null, null, null, null, isMale = true)
        )

        val creatMale = LabReferenceCatalog.findByCode("CREATININE", isMale = true)!!
        val creatFemale = LabReferenceCatalog.findByCode("CREATININE", isMale = false)!!
        assertEquals(106.0, creatMale.labRefMax!!, 0.01)
        assertEquals(80.0, creatFemale.labRefMax!!, 0.01)
        // 90 µmol/L is OPTIMAL for male, ABOVE_LAB for female
        assertEquals(
            MarkerZone.OPTIMAL,
            LabReferenceCatalog.evaluateZoneForSex("CREATININE", 90.0, null, null, null, null, isMale = true)
        )
        assertEquals(
            MarkerZone.ABOVE_LAB,
            LabReferenceCatalog.evaluateZoneForSex("CREATININE", 90.0, null, null, null, null, isMale = false)
        )

        // Verify newly added sex-dependent markers IRON and CK exist and differ by sex
        val ironF = LabReferenceCatalog.findByCode("IRON", isMale = false)!!
        val ironM = LabReferenceCatalog.findByCode("IRON", isMale = true)!!
        assertTrue(ironF.labRefMin!! < ironM.labRefMin!!)

        val ckF = LabReferenceCatalog.findByCode("CK", isMale = false)!!
        val ckM = LabReferenceCatalog.findByCode("CK", isMale = true)!!
        assertTrue(ckF.labRefMax!! < ckM.labRefMax!!)

        // DoctorBriefGenerator includes sex cleanly without PII
        val briefEn = DoctorBriefGenerator.generate(
            isUk = false,
            weightKg = 62.0,
            heightCm = 168,
            birthYear = 1996,
            fatPercent = 24.0,
            leanBodyMassKg = 47.1,
            readiness = null,
            allergies = emptyList(),
            activeCases = emptyList(),
            prescriptions = emptyList(),
            stack = emptyList(),
            latestLabs = emptyList(),
            today = LocalDate.of(2026, 12, 20),
            isMale = false
        )
        assertTrue(briefEn.contains("Female"))
    }

    // -------------------------------------------------------------------------
    // 4. Onboarding Auto-Bypass on Existing DB Data vs Fresh Install
    // -------------------------------------------------------------------------

    @Test
    fun onboardingManager_autoBypassesWhenExistingDbDataPresentAndShowsOnFreshInstall() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymTrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefsRepo = UserPreferencesRepository(context)
            prefsRepo.setHasCompletedOnboarding(false)
            val bleController = XiaomiScaleBleController(context, prefsRepo, db.bodyWeightDao())
            val manager = OnboardingManager(context, db, prefsRepo, bleController)

            // Brand-new empty DB -> must show onboarding
            assertTrue(manager.shouldShowOnboarding())
            assertFalse(prefsRepo.getOnce().hasCompletedOnboarding)

            // Existing user upgrading with a workout in DB -> must auto-bypass and persist flag
            db.workoutDao().insertWorkout(
                WorkoutEntity(
                    startedAt = Instant.parse("2026-12-10T10:00:00Z"),
                    endedAt = Instant.parse("2026-12-10T11:00:00Z"),
                    source = DataSource.APP,
                    isInProgress = false
                )
            )
            assertFalse(manager.shouldShowOnboarding())
            assertTrue(prefsRepo.getOnce().hasCompletedOnboarding)
        } finally {
            db.close()
        }
    }
}
