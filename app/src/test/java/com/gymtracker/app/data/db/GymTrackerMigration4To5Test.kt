package com.gymtracker.app.data.db

import android.app.Application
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
@Config(application = Application::class, sdk = [34])
class GymTrackerMigration4To5Test {

    @Test
    fun `lossless v4 to v5 migration retains all v1100 sleep columns and adds nadir and 3d debt columns`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val schemaFile = listOf(
            File("schemas/com.gymtracker.app.data.db.GymTrackerDatabase/4.json"),
            File("app/schemas/com.gymtracker.app.data.db.GymTrackerDatabase/4.json")
        ).first { it.exists() }

        val rootJson = Json.parseToJsonElement(schemaFile.readText()).jsonObject["database"]!!.jsonObject
        val v4Entities = rootJson["entities"]!!.jsonArray
        val dbName = "migration_4_5_test.db"
        context.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                    override fun onCreate(db4: SupportSQLiteDatabase) {
                        for (ent in v4Entities) {
                            val obj = ent.jsonObject
                            val tableName = obj["tableName"]!!.jsonPrimitive.content
                            val createSql = obj["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", tableName)
                            db4.execSQL(createSql)
                            obj["indices"]?.jsonArray?.forEach { idx ->
                                val idxSql = idx.jsonObject["createSql"]!!.jsonPrimitive.content
                                    .replace("\${TABLE_NAME}", tableName)
                                db4.execSQL(idxSql)
                            }
                        }
                        db4.execSQL(
                            "INSERT INTO `exercises` (`id`,`slug`,`nameEn`,`nameUk`,`type`,`primaryMuscle`,`secondaryMuscles`,`calorieTier`,`jefitEid`,`jefitNameMatch`,`isArchived`,`techniqueJsonUk`,`techniqueJsonEn`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (12, 'deadlift', 'Barbell Deadlift', 'Станова тяга', 'WEIGHTED', 'HAMSTRINGS', 'GLUTES', 'TIER_1_LOWER_COMPOUND', 3, 'Deadlift', 0, '{\"uk\":1}', '{\"en\":1}', 'ex-12', 1700000000000, NULL, 'SYNCED')"
                        )
                        db4.execSQL(
                            "INSERT INTO `daily_vitals` (`id`,`date`,`sleepMinutes`,`restingHr`,`hrvMs`,`spo2Avg`,`spo2MinNight`,`respiratoryRateAvg`,`wristTempDeltaC`,`vascularAge`,`stressScore`,`steps`,`activeKcal`,`sleepStartEpochMs`,`sleepEndEpochMs`,`sleepAwakeMinutes`,`sleepLightMinutes`,`sleepDeepMinutes`,`sleepRemMinutes`,`sleepEfficiencyPct`,`sleepStagesSource`,`sleepStagesJson`,`sleepFragmentCount`,`spo2Odi3`,`spo2Odi4`,`spo2DesatRemCount`,`spo2MedianNight`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (15, '2026-12-01', 442, 54, NULL, 97.6, 93.0, 15.4, NULL, NULL, NULL, 10420, 610.0, 1764540000000, 1764568000000, 24, 232, 98, 112, 94.8, 'ESTIMATED_HR_RR', '{\"v\":1}', 2, 0.8, 0.2, 1, 97.5, 'dv-15-remote', 1700003600000, NULL, 'SYNCED')"
                        )
                    }

                    override fun onUpgrade(db4: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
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
            val ex = migratedDb.exerciseDao().getById(12L)!!
            assertEquals("deadlift", ex.slug)
            assertEquals("{\"uk\":1}", ex.techniqueJsonUk)
            assertEquals("{\"en\":1}", ex.techniqueJsonEn)

            val vitalsDao = migratedDb.dailyVitalsDao()
            val dv = vitalsDao.findByDate(LocalDate.of(2026, 12, 1))!!
            assertEquals("dv-15-remote", dv.remoteId)
            assertEquals(442, dv.sleepMinutes)
            assertEquals(54, dv.restingHr)
            assertEquals(98, dv.sleepDeepMinutes)
            assertEquals(112, dv.sleepRemMinutes)
            assertEquals(94.8, dv.sleepEfficiencyPct!!, 0.01)
            assertEquals(0.8, dv.spo2Odi3!!, 0.01)
            assertNull(dv.sleepHrNadirPct)
            assertNull(dv.sleepHrMinNight)
            assertNull(dv.sleepDebt3dMinutes)

            // Verify upsertMerged populates v5 columns while preserving all existing v4 columns & remoteId
            vitalsDao.upsertMerged(
                DailyVitalsEntity(
                    date = LocalDate.of(2026, 12, 1),
                    sleepHrNadirPct = 0.36,
                    sleepHrMinNight = 49.5,
                    sleepDebt3dMinutes = 95,
                    updatedAt = Instant.now()
                )
            )
            val merged = vitalsDao.findByDate(LocalDate.of(2026, 12, 1))!!
            assertEquals("dv-15-remote", merged.remoteId)
            assertEquals(10420, merged.steps)
            assertEquals(98, merged.sleepDeepMinutes)
            assertEquals(0.36, merged.sleepHrNadirPct!!, 0.001)
            assertEquals(49.5, merged.sleepHrMinNight!!, 0.01)
            assertEquals(95, merged.sleepDebt3dMinutes)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
