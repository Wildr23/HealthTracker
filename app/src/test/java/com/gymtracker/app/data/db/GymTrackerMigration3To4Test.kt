package com.gymtracker.app.data.db

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GymTrackerMigration3To4Test {

    @Test
    fun `lossless v3 to v4 migration retains all v190 columns and upsertMerged preserves vitals`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val schemaFile = listOf(
            File("schemas/com.gymtracker.app.data.db.GymTrackerDatabase/3.json"),
            File("app/schemas/com.gymtracker.app.data.db.GymTrackerDatabase/3.json")
        ).first { it.exists() }

        val rootJson = Json.parseToJsonElement(schemaFile.readText()).jsonObject["database"]!!.jsonObject
        val v3Entities = rootJson["entities"]!!.jsonArray
        val dbName = "migration_3_4_test.db"
        context.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                    override fun onCreate(db3: SupportSQLiteDatabase) {
                        for (ent in v3Entities) {
                            val obj = ent.jsonObject
                            val tableName = obj["tableName"]!!.jsonPrimitive.content
                            val createSql = obj["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", tableName)
                            db3.execSQL(createSql)
                            obj["indices"]?.jsonArray?.forEach { idx ->
                                val idxSql = idx.jsonObject["createSql"]!!.jsonPrimitive.content
                                    .replace("\${TABLE_NAME}", tableName)
                                db3.execSQL(idxSql)
                            }
                        }
                        db3.execSQL(
                            "INSERT INTO `exercises` (`id`,`slug`,`nameEn`,`nameUk`,`type`,`primaryMuscle`,`secondaryMuscles`,`calorieTier`,`jefitEid`,`jefitNameMatch`,`isArchived`,`techniqueJsonUk`,`techniqueJsonEn`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (11, 'squat', 'Barbell Squat', 'Присідання зі штангою', 'WEIGHTED', 'QUADS', 'GLUTES', 'TIER_1_LOWER_COMPOUND', 2, 'Squat', 0, '{\"setup\":[\"a\"]}', '{\"setup\":[\"b\"]}', 'ex-11', 1700000000000, NULL, 'SYNCED')"
                        )
                        db3.execSQL(
                            "INSERT INTO `workouts` (`id`,`startedAt`,`endedAt`,`routineDayId`,`title`,`source`,`externalId`,`notes`,`tookPreWorkout`,`excludedFromStats`,`isInProgress`,`hcStatus`,`aiPlanJson`,`aiRecapJson`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (88, 1700000000000, 1700003600000, NULL, 'Leg Day', 'APP', NULL, NULL, 0, 0, 0, 'NOT_ATTEMPTED', '{\"p\":1}', '{\"r\":2}', 'w-88', 1700003600000, NULL, 'SYNCED')"
                        )
                        db3.execSQL(
                            "INSERT INTO `daily_vitals` (`id`,`date`,`sleepMinutes`,`restingHr`,`hrvMs`,`spo2Avg`,`spo2MinNight`,`respiratoryRateAvg`,`wristTempDeltaC`,`vascularAge`,`stressScore`,`steps`,`activeKcal`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (9, '2026-11-30', 435, 53, NULL, 97.4, 92.0, 15.8, NULL, NULL, NULL, 9820, 540.0, 'dv-9-remote', 1700003600000, NULL, 'SYNCED')"
                        )
                        db3.execSQL(
                            "INSERT INTO `medical_cases` (`id`,`title`,`status`,`diagnosisCode`,`startDate`,`endDate`,`followUpDate`,`summaryNotes`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (4, 'Shoulder Check', 'ACTIVE', NULL, '2026-11-10', NULL, NULL, NULL, 'mc-4', 1700003600000, NULL, 'SYNCED')"
                        )
                    }

                    override fun onUpgrade(db3: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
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
            val ex = migratedDb.exerciseDao().getById(11L)!!
            assertEquals("{\"setup\":[\"a\"]}", ex.techniqueJsonUk)
            assertEquals("{\"setup\":[\"b\"]}", ex.techniqueJsonEn)

            val w = migratedDb.workoutDao().getWorkoutById(88L)!!
            assertEquals("{\"p\":1}", w.aiPlanJson)
            assertEquals("{\"r\":2}", w.aiRecapJson)

            val vitalsDao = migratedDb.dailyVitalsDao()
            val dv = vitalsDao.findByDate(LocalDate.of(2026, 11, 30))!!
            assertEquals(435, dv.sleepMinutes)
            assertEquals(53, dv.restingHr)
            assertEquals(92.0, dv.spo2MinNight!!, 0.01)
            assertEquals(15.8, dv.respiratoryRateAvg!!, 0.01)
            assertEquals(9820, dv.steps)
            assertEquals(540.0, dv.activeKcal!!, 0.01)
            assertNull(dv.sleepStartEpochMs)
            assertNull(dv.sleepEndEpochMs)
            assertNull(dv.sleepAwakeMinutes)
            assertNull(dv.sleepLightMinutes)
            assertNull(dv.sleepDeepMinutes)
            assertNull(dv.sleepRemMinutes)
            assertNull(dv.sleepEfficiencyPct)
            assertNull(dv.sleepStagesSource)
            assertNull(dv.sleepStagesJson)
            assertNull(dv.sleepFragmentCount)
            assertNull(dv.spo2Odi3)
            assertNull(dv.spo2Odi4)
            assertNull(dv.spo2DesatRemCount)
            assertNull(dv.spo2MedianNight)

            // Verify upsertMerged updates sleep architecture without wiping steps, activeKcal, restingHr, or remoteId
            vitalsDao.upsertMerged(
                DailyVitalsEntity(
                    date = LocalDate.of(2026, 11, 30),
                    sleepDeepMinutes = 90,
                    sleepLightMinutes = 220,
                    sleepRemMinutes = 95,
                    sleepAwakeMinutes = 25,
                    sleepEfficiencyPct = 94.2,
                    sleepStagesSource = "ESTIMATED_HR_RR",
                    sleepStagesJson = """{"v":1}""",
                    spo2Odi3 = 1.2,
                    updatedAt = Instant.now()
                )
            )
            val merged = vitalsDao.findByDate(LocalDate.of(2026, 11, 30))!!
            assertEquals("dv-9-remote", merged.remoteId)
            assertEquals(9820, merged.steps)
            assertEquals(540.0, merged.activeKcal!!, 0.01)
            assertEquals(53, merged.restingHr)
            assertEquals(90, merged.sleepDeepMinutes)
            assertEquals("ESTIMATED_HR_RR", merged.sleepStagesSource)
            assertEquals(1.2, merged.spo2Odi3!!, 0.01)

            val cases = migratedDb.medicalRecordDao().getAllCasesOnce()
            assertEquals(1, cases.size)
            assertEquals("Shoulder Check", cases.first().title)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
