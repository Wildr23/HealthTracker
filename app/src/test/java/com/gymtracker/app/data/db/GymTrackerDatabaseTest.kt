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
import org.junit.Assert.assertNull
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
        val suppRepo = SupplementRepository(context, db, db.supplementDao(), db.workoutDao(), scheduler, prefs)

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
                spo2Avg = 98.0,
                wristTempDeltaC = 0.1,
                steps = 9200,
                activeKcal = 520.0
            ),
            HcDailyVitals(
                date = today,
                sleepMinutes = 360,
                restingHr = 62,
                spo2Avg = 97.5,
                wristTempDeltaC = 0.5,
                steps = 6100,
                activeKcal = 410.0
            )
        )
        val vitalsRepo = VitalsRepository(context, db.dailyVitalsDao(), fakeHc, prefs)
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
        val journalRepo = HealthJournalRepository(context, db.healthJournalDao())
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
        val emrRepo = MedicalRecordsRepository(context, db, db.medicalRecordDao(), db.supplementDao(), scheduler, EmrAttachmentStorage(context))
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
            .addMigrations(
                GymTrackerDatabase.MIGRATION_1_2,
                GymTrackerDatabase.MIGRATION_2_3,
                GymTrackerDatabase.MIGRATION_3_4,
                GymTrackerDatabase.MIGRATION_4_5,
                GymTrackerDatabase.MIGRATION_5_6,
                GymTrackerDatabase.MIGRATION_6_7,
                GymTrackerDatabase.MIGRATION_7_8
            )
            .allowMainThreadQueries()
            .build()
        try {
            val workouts = migratedDb.workoutDao().getAllWorkoutsOnce()
            assertEquals(1, workouts.size)
            assertEquals("Chest Day", workouts.first().title)
            migratedDb.workoutDao().updateAiRecapJson(42L, """{"verdict":"ok"}""")
            assertEquals("""{"verdict":"ok"}""", migratedDb.workoutDao().getWorkoutById(42L)?.aiRecapJson)
            assertTrue(migratedDb.medicalRecordDao().getAllCasesOnce().isEmpty())
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `lossless v2 to v3 migration preserves exercises workouts daily vitals and EMR`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val schemaFile = listOf(
            File("schemas/com.gymtracker.app.data.db.GymTrackerDatabase/2.json"),
            File("app/schemas/com.gymtracker.app.data.db.GymTrackerDatabase/2.json")
        ).first { it.exists() }
        val rootJson = Json.parseToJsonElement(schemaFile.readText()).jsonObject["database"]!!.jsonObject
        val v2Entities = rootJson["entities"]!!.jsonArray
        val dbName = "migration_2_3_test.db"
        context.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db2: SupportSQLiteDatabase) {
                        for (ent in v2Entities) {
                            val obj = ent.jsonObject
                            val tableName = obj["tableName"]!!.jsonPrimitive.content
                            val createSql = obj["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", tableName)
                            db2.execSQL(createSql)
                            obj["indices"]?.jsonArray?.forEach { idx ->
                                val idxSql = idx.jsonObject["createSql"]!!.jsonPrimitive.content
                                    .replace("\${TABLE_NAME}", tableName)
                                db2.execSQL(idxSql)
                            }
                        }
                        db2.execSQL(
                            "INSERT INTO `exercises` (`id`,`slug`,`nameEn`,`nameUk`,`type`,`primaryMuscle`,`secondaryMuscles`,`calorieTier`,`jefitEid`,`jefitNameMatch`,`isArchived`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (10, 'bench-press', 'Bench Press', 'Жим лежачи', 'WEIGHTED', 'CHEST', 'TRICEPS', 'TIER_2_UPPER_COMPOUND', 1, 'Bench Press', 0, 'ex-10', 1700000000000, NULL, 'SYNCED')"
                        )
                        db2.execSQL(
                            "INSERT INTO `workouts` (`id`,`startedAt`,`endedAt`,`routineDayId`,`title`,`source`,`externalId`,`notes`,`tookPreWorkout`,`excludedFromStats`,`isInProgress`,`hcStatus`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (77, 1700000000000, 1700003600000, NULL, 'Push Day', 'APP', NULL, 'Strong session', 0, 0, 0, 'NOT_ATTEMPTED', 'w-77', 1700003600000, NULL, 'SYNCED')"
                        )
                        db2.execSQL(
                            "INSERT INTO `daily_vitals` (`id`,`date`,`sleepMinutes`,`restingHr`,`hrvMs`,`spo2Avg`,`wristTempDeltaC`,`vascularAge`,`stressScore`,`steps`,`activeKcal`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (5, '2026-11-20', 445, 52, NULL, 97.5, NULL, NULL, NULL, 8500, 420.0, 'dv-5', 1700003600000, NULL, 'SYNCED')"
                        )
                        db2.execSQL(
                            "INSERT INTO `medical_cases` (`id`,`title`,`status`,`diagnosisCode`,`startDate`,`endDate`,`followUpDate`,`summaryNotes`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (3, 'Right Knee Check', 'ACTIVE', NULL, '2026-11-01', NULL, NULL, 'Checkup', 'mc-3', 1700003600000, NULL, 'SYNCED')"
                        )
                    }

                    override fun onUpgrade(db2: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.close()
        helper.close()

        val migratedDb = Room.databaseBuilder(context, GymTrackerDatabase::class.java, dbName)
            .addMigrations(
                GymTrackerDatabase.MIGRATION_1_2,
                GymTrackerDatabase.MIGRATION_2_3,
                GymTrackerDatabase.MIGRATION_3_4,
                GymTrackerDatabase.MIGRATION_4_5,
                GymTrackerDatabase.MIGRATION_5_6,
                GymTrackerDatabase.MIGRATION_6_7,
                GymTrackerDatabase.MIGRATION_7_8
            )
            .allowMainThreadQueries()
            .build()
        try {
            val ex = migratedDb.exerciseDao().getById(10L)!!
            assertEquals("bench-press", ex.slug)
            assertNull(ex.techniqueJsonUk)
            assertNull(ex.techniqueJsonEn)

            val w = migratedDb.workoutDao().getWorkoutById(77L)!!
            assertEquals("Push Day", w.title)
            assertNull(w.aiPlanJson)
            assertNull(w.aiRecapJson)

            val dv = migratedDb.dailyVitalsDao().findByDate(LocalDate.of(2026, 11, 20))!!
            assertEquals(445, dv.sleepMinutes)
            assertEquals(52, dv.restingHr)
            assertNull(dv.respiratoryRateAvg)
            assertNull(dv.spo2MinNight)

            val cases = migratedDb.medicalRecordDao().getAllCasesOnce()
            assertEquals(1, cases.size)
            assertEquals("Right Knee Check", cases.first().title)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `parent workout exercise and set upserts update in place without cascade deleting logged sets or metrics`() = runTest {
        seeder.ensureSeeded()
        val ex = db.exerciseDao().getAllOnce().first()
        val now = Instant.parse("2026-12-01T10:00:00Z")
        val workoutId = db.workoutDao().insertWorkout(
            WorkoutEntity(
                startedAt = now,
                endedAt = now.plusSeconds(3600),
                title = "Push",
                source = DataSource.APP
            )
        )
        val weId = db.workoutDao().insertWorkoutExercise(
            WorkoutExerciseEntity(
                workoutId = workoutId,
                exerciseId = ex.id,
                orderIndex = 0,
                note = "Initial note"
            )
        )
        val setId = db.workoutDao().insertWorkoutSet(
            WorkoutSetEntity(
                workoutExerciseId = weId,
                setIndex = 0,
                weightKg = 100.0,
                reps = 8,
                completedAt = now.plusSeconds(600)
            )
        )
        db.metricsDao().upsertExerciseBlockMetrics(
            listOf(ExerciseBlockMetricsEntity(workoutExerciseId = weId, avgHr = 128, maxHr = 152))
        )
        db.metricsDao().upsertSetMetrics(
            listOf(SetMetricsEntity(setId = setId, peakHr = 148, e1rmEpley = 126.7))
        )

        // Conflict on existing WorkoutExerciseEntity PK MUST update in place and preserve child WorkoutSetEntity & block metrics!
        val updatedWe = db.workoutDao().getAllWorkoutExercisesOnce().first { it.id == weId }
            .copy(note = "Updated note", supersetGroup = 1)
        val returnedWeId = db.workoutDao().insertWorkoutExercise(updatedWe)
        assertEquals(weId, returnedWeId)

        val fullAfterWeUpsert = db.workoutDao().getWorkoutFullOnce(workoutId)!!
        assertEquals(1, fullAfterWeUpsert.exercises.size)
        assertEquals("Updated note", fullAfterWeUpsert.exercises.first().workoutExercise.note)
        assertEquals(1, fullAfterWeUpsert.exercises.first().sets.size)
        assertEquals(setId, fullAfterWeUpsert.exercises.first().sets.first().id)
        assertEquals(128, fullAfterWeUpsert.exercises.first().blockMetrics?.avgHr)

        // Conflict on existing WorkoutSetEntity PK MUST update in place and preserve child SetMetricsEntity!
        val updatedSet = fullAfterWeUpsert.exercises.first().sets.first().copy(weightKg = 105.0)
        val returnedSetId = db.workoutDao().insertWorkoutSet(updatedSet)
        assertEquals(setId, returnedSetId)
        val setMetricsAfter = db.metricsDao().getSetMetricsForWorkoutOnce(workoutId)
        assertEquals(1, setMetricsAfter.size)
        assertEquals(148, setMetricsAfter.first().peakHr)
    }
}
