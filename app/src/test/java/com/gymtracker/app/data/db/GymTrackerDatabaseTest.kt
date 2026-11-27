package com.gymtracker.app.data.db

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.gymtracker.app.data.health.EmrAttachmentStorage
import com.gymtracker.app.data.health.FakeHealthDataSource
import com.gymtracker.app.data.health.HcDailyVitals
import com.gymtracker.app.data.health.HealthSyncRepository
import com.gymtracker.app.data.importer.JefitCsvParser
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.HealthJournalRepository
import com.gymtracker.app.data.repo.JefitImportRepository
import com.gymtracker.app.data.repo.LabsRepository
import com.gymtracker.app.data.repo.MedicalRecordsRepository
import com.gymtracker.app.data.repo.SupplementRepository
import com.gymtracker.app.data.repo.VitalsRepository
import com.gymtracker.app.data.repo.WorkoutMetricsRecomputer
import com.gymtracker.app.work.StackReminderScheduler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class GymTrackerDatabaseTest {

    private lateinit var context: Context
    private lateinit var db: GymTrackerDatabase
    private lateinit var seeder: ExerciseCatalogSeeder

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, GymTrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        seeder = ExerciseCatalogSeeder(context, db.exerciseDao())
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `catalog seeder is idempotent and seeds all 51 exercises`() = runTest {
        seeder.ensureSeeded()
        val firstCount = db.exerciseDao().getAllOnce().size
        assertEquals(51, firstCount)

        // Calling again doesn't duplicate
        ExerciseCatalogSeeder.seedFromJsonString(
            context.assets.open("exercises.json").bufferedReader().readText(),
            db.exerciseDao()
        )
        assertEquals(51, db.exerciseDao().getAllOnce().size)
    }

    @Test
    fun `jefit import transaction is idempotent and health sync preserves samples across reimport`() = runTest {
        seeder.ensureSeeded()
        val prefs = UserPreferencesRepository(context)
        val recomputer = WorkoutMetricsRecomputer(db.workoutDao(), db.metricsDao(), db.bodyWeightDao(), prefs)
        val importRepo = JefitImportRepository(context, db, seeder, recomputer)

        val csv = javaClass.classLoader!!.getResourceAsStream("jefit_fixture.csv")!!
            .bufferedReader(Charsets.UTF_8).readText()
        val bundle = JefitCsvParser(db.exerciseDao().getAllOnce(), ZoneId.of("Europe/Kyiv")).parse(csv)

        importRepo.commitImport(bundle, "jefit_fixture.csv")
        val workoutsAfterFirst = db.workoutDao().getAllWorkoutsOnce()
        assertEquals(3, workoutsAfterFirst.size)

        // Attach FakeHealthDataSource watch workout to session 3 (2026-07-14)
        val squatSession = workoutsAfterFirst.first { it.externalId == "jefit:session:3" }
        val fakeHc = FakeHealthDataSource()
        val (hcSession, hrList, calList) = FakeHealthDataSource.generateWatchWorkout(
            sessionId = "ohealth-1",
            start = squatSession.startedAt,
            end = squatSession.endedAt ?: squatSession.startedAt.plusSeconds(2500),
            baseHr = 112,
            kcalPerMin = 6.5
        )
        fakeHc.sessions += hcSession
        fakeHc.hrSamples += hrList
        fakeHc.calorieSlices += calList

        val healthSync = HealthSyncRepository(db, fakeHc, prefs, recomputer)
        val status = healthSync.syncWorkout(squatSession.id)
        assertEquals(HcStatus.MATCHED, status)
        assertTrue(db.metricsDao().getHrSamplesOnce(squatSession.id).isNotEmpty())
        val metrics = db.metricsDao().getWorkoutMetrics(squatSession.id)!!
        assertTrue(metrics.kcalSmartTotal > metrics.kcalWatch)

        // Re-import the same CSV: workout count stays 3 and cached HR samples are preserved!
        importRepo.commitImport(bundle, "jefit_fixture.csv")
        assertEquals(3, db.workoutDao().getAllWorkoutsOnce().size)
        assertTrue(db.metricsDao().getHrSamplesOnce(squatSession.id).isNotEmpty())
    }

    @Test
    fun `supplement save, log, restock and undo preserve multi-schedules and logs without cascade wipe`() = runTest {
        val prefs = UserPreferencesRepository(context)
        val scheduler = StackReminderScheduler(context, db.supplementDao(), prefs)
        val suppRepo = SupplementRepository(db, db.supplementDao(), db.workoutDao(), scheduler, prefs)

        // Create Omega-3 with 2 daily schedules (morning + evening)
        val itemId = suppRepo.saveSupplement(
            item = SupplementItemEntity(
                nameEn = "Omega-3",
                nameUk = "Омега-3",
                category = SupplementCategory.OMEGA_3,
                defaultDose = 2.0,
                unit = SupplementUnit.CAPSULE,
                servingsRemaining = 60.0
            ),
            schedules = listOf(
                SupplementScheduleEntity(
                    supplementId = 0L,
                    triggerType = SupplementTrigger.WITH_MEAL,
                    timeOfDay = LocalTime.of(9, 0)
                ),
                SupplementScheduleEntity(
                    supplementId = 0L,
                    triggerType = SupplementTrigger.WITH_MEAL,
                    timeOfDay = LocalTime.of(20, 0)
                )
            )
        )
        assertTrue(itemId > 0L)

        val initialScheds = db.supplementDao().getSchedulesForItem(itemId)
        assertEquals(2, initialScheds.size)

        // Log morning dose -> servings decrement, schedules & logs MUST remain intact (no ON DELETE CASCADE!)
        val logId1 = suppRepo.logIntake(itemId = itemId, scheduleId = initialScheds[0].id)
        assertTrue(logId1 > 0L)
        assertEquals(2, db.supplementDao().getSchedulesForItem(itemId).size)
        assertEquals(59.0, db.supplementDao().getItemById(itemId)!!.servingsRemaining!!, 0.01)

        // Log evening dose + restock + update item + undo dose #1
        val logId2 = suppRepo.logIntake(itemId = itemId, scheduleId = initialScheds[1].id)
        assertTrue(logId2 > 0L)
        suppRepo.restock(itemId, 10.0)
        assertEquals(68.0, db.supplementDao().getItemById(itemId)!!.servingsRemaining!!, 0.01)
        assertEquals(2, db.supplementDao().getSchedulesForItem(itemId).size)

        val updatedItem = db.supplementDao().getItemById(itemId)!!.copy(nameEn = "Omega-3 Ultra")
        suppRepo.saveSupplement(updatedItem, db.supplementDao().getSchedulesForItem(itemId))
        assertEquals(2, db.supplementDao().getSchedulesForItem(itemId).size)
        val activeLogsAfterSave = db.supplementDao().getAllLogsOnce().filter { it.deletedAt == null && it.supplementId == itemId }
        assertEquals(2, activeLogsAfterSave.size)

        suppRepo.undoLog(logId1)
        val activeLogsAfterUndo = db.supplementDao().getAllLogsOnce().filter { it.deletedAt == null && it.supplementId == itemId }
        assertEquals(1, activeLogsAfterUndo.size)
        assertEquals(logId2, activeLogsAfterUndo.first().id)
        assertEquals(69.0, db.supplementDao().getItemById(itemId)!!.servingsRemaining!!, 0.01)

        // Updating log time & caffeine mg preserves schedules and servings
        val customTime = Instant.parse("2026-05-01T07:30:00Z")
        suppRepo.updateLogTime(logId2, customTime, caffeineMgOverride = 120)
        val updatedLog = db.supplementDao().getLogById(logId2)!!
        assertEquals(customTime, updatedLog.takenAt)
        assertEquals(120, updatedLog.caffeineMg)
        assertEquals(2, db.supplementDao().getSchedulesForItem(itemId).size)
        assertEquals(69.0, db.supplementDao().getItemById(itemId)!!.servingsRemaining!!, 0.01)
    }

    @Test
    fun `health+ repositories support vitals sync, cascade-safe lab edits and pain journal`() = runTest {
        val prefs = UserPreferencesRepository(context)
        val fakeHc = FakeHealthDataSource()
        val today = LocalDate.of(2026, 11, 20)
        fakeHc.dailyVitalsHistory += listOf(
            HcDailyVitals(
                date = today.minusDays(1),
                sleepMinutes = 440,
                restingHr = 56,
                hrvMs = 54.0,
                spo2Avg = 98.0,
                wristTempDeltaC = 0.1,
                steps = 9200,
                activeKcal = 520.0
            ),
            HcDailyVitals(
                date = today,
                sleepMinutes = 360,
                restingHr = 62,
                hrvMs = 40.0,
                spo2Avg = 97.5,
                wristTempDeltaC = 0.5,
                steps = 6100,
                activeKcal = 410.0
            )
        )
        val vitalsRepo = VitalsRepository(db.dailyVitalsDao(), fakeHc, prefs)
        val synced = vitalsRepo.syncFromHealthConnect(days = 7)
        assertEquals(2, synced)
        assertEquals(2, vitalsRepo.getVitalsOnce().size)

        // LabsRepository save + edit preserves kept marker remoteId and soft-deletes removed markers (no ON DELETE CASCADE wipe!)
        val labsRepo = LabsRepository(db, db.labDao(), EmrAttachmentStorage(context))
        val reportId = labsRepo.saveReportWithMarkers(
            report = LabReportEntity(reportDate = today, labName = "Synevo"),
            markers = listOf(
                LabMarkerEntity(labReportId = 0L, markerCode = "VITAMIN_D", markerName = "25-OH D", value = 28.0, unit = "ng/mL"),
                LabMarkerEntity(labReportId = 0L, markerCode = "AST", markerName = "AST", value = 32.0, unit = "U/L")
            )
        )
        val initialReport = labsRepo.observeReportsWithMarkers().first().first { it.report.id == reportId }
        assertEquals(2, initialReport.markers.size)
        val keptVitD = initialReport.markers.first { it.markerCode == "VITAMIN_D" }
        val originalVitDRemoteId = keptVitD.remoteId

        labsRepo.saveReportWithMarkers(
            report = initialReport.report.copy(notes = "Follow-up"),
            markers = listOf(
                keptVitD.copy(value = 34.0),
                LabMarkerEntity(labReportId = reportId, markerCode = "ALT", markerName = "ALT", value = 29.0, unit = "U/L")
            )
        )
        val updatedReport = labsRepo.observeReportsWithMarkers().first().first { it.report.id == reportId }
        assertEquals(2, updatedReport.markers.size)
        val updatedVitD = updatedReport.markers.first { it.markerCode == "VITAMIN_D" }
        assertEquals(originalVitDRemoteId, updatedVitD.remoteId)
        assertEquals(34.0, updatedVitD.value, 0.01)

        // HealthJournalRepository pain & event CRUD
        val journalRepo = HealthJournalRepository(db.healthJournalDao())
        val evId = journalRepo.saveEvent(
            HealthEventEntity(type = HealthEventType.ILLNESS, title = "Cold", startDate = today, severity = 3)
        )
        val painId = journalRepo.logPain(zone = BodyZone.LEFT_SHOULDER, level1To10 = 6, note = "Overhead pinch")
        assertTrue(evId > 0L && painId > 0L)
        assertEquals(1, journalRepo.observeEvents().first().size)
        assertEquals(1, journalRepo.observeAllPainLogs().first().size)
    }

    @Test
    fun `emr visit, prescriptions, 1-tap stack import and lossless v1 to v2 migration`() = runTest {
        val prefs = UserPreferencesRepository(context)
        val scheduler = StackReminderScheduler(context, db.supplementDao(), prefs)
        val emrRepo = MedicalRecordsRepository(db, db.medicalRecordDao(), db.supplementDao(), scheduler, EmrAttachmentStorage(context))
        val today = LocalDate.of(2026, 11, 26)

        val visitId = emrRepo.saveVisitWithPrescriptions(
            visit = DoctorVisitEntity(
                visitDate = today,
                clinicName = "ОН Клінік Одеса",
                specialty = "ЛОР",
                diagnosis = "Риносинусит",
                followUpDate = today.plusDays(7)
            ),
            prescriptions = listOf(
                MedicalPrescriptionEntity(
                    medicationName = "Аугментин 875 мг",
                    activeIngredient = "Амоксицилін",
                    doseAmount = 1.0,
                    unit = SupplementUnit.CAPSULE,
                    timesPerDay = 2,
                    mealRelation = MealRelation.AFTER_MEAL,
                    durationDays = 7,
                    startDate = today
                )
            ),
            createCaseTitleIfMissing = "Риносинусит (листопад)"
        )
        assertTrue(visitId > 0L)
        val rx = db.medicalRecordDao().getAllPrescriptionsOnce().first()
        val suppId = emrRepo.importPrescriptionToStack(rx.id)!!
        assertTrue(suppId > 0L)

        val suppItem = db.supplementDao().getItemById(suppId)!!
        assertEquals(SupplementCategory.MEDICATION, suppItem.category)
        assertEquals(today.plusDays(6), suppItem.endDate)
        assertEquals(14.0, suppItem.servingsRemaining!!, 0.01)
        assertEquals(2, db.supplementDao().getSchedulesForItem(suppId).size)
        // Idempotent second call
        assertEquals(suppId, emrRepo.importPrescriptionToStack(rx.id))

        // Real SQLite v1 -> v2 schema & data preservation validation using exported 1.json
        val schemaFile = listOf(
            File("schemas/com.gymtracker.app.data.db.GymTrackerDatabase/1.json"),
            File("app/schemas/com.gymtracker.app.data.db.GymTrackerDatabase/1.json")
        ).first { it.exists() }
        val rootJson = Json.parseToJsonElement(schemaFile.readText()).jsonObject["database"]!!.jsonObject
        val v1Entities = rootJson["entities"]!!.jsonArray
        val dbName = "migration_1_2_test.db"
        context.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db1: SupportSQLiteDatabase) {
                        for (ent in v1Entities) {
                            val obj = ent.jsonObject
                            val tableName = obj["tableName"]!!.jsonPrimitive.content
                            val createSql = obj["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", tableName)
                            db1.execSQL(createSql)
                            obj["indices"]?.jsonArray?.forEach { idx ->
                                val idxSql = idx.jsonObject["createSql"]!!.jsonPrimitive.content
                                    .replace("\${TABLE_NAME}", tableName)
                                db1.execSQL(idxSql)
                            }
                        }
                        db1.execSQL(
                            "INSERT INTO `workouts` (`id`,`startedAt`,`endedAt`,`routineDayId`,`title`,`source`,`externalId`,`notes`,`tookPreWorkout`,`excludedFromStats`,`isInProgress`,`hcStatus`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (42, 1700000000000, 1700003600000, NULL, 'Chest Day', 'APP', NULL, NULL, 0, 0, 0, 'NOT_ATTEMPTED', 'w-42', 1700003600000, NULL, 'SYNCED')"
                        )
                    }

                    override fun onUpgrade(db1: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.close()
        helper.close()

        val migratedDb = Room.databaseBuilder(context, GymTrackerDatabase::class.java, dbName)
            .addMigrations(GymTrackerDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
        try {
            val workouts = migratedDb.workoutDao().getAllWorkoutsOnce()
            assertEquals(1, workouts.size)
            assertEquals("Chest Day", workouts.first().title)
            assertTrue(migratedDb.medicalRecordDao().getAllCasesOnce().isEmpty())
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
