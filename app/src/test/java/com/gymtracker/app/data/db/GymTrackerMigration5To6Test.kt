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
import org.junit.Assert.assertNotNull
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
class GymTrackerMigration5To6Test {

    @Test
    fun `lossless v5 to v6 migration retains all v5 data and creates saved_foods and food_logs tables`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val schemaFile = listOf(
            File("schemas/com.gymtracker.app.data.db.GymTrackerDatabase/5.json"),
            File("app/schemas/com.gymtracker.app.data.db.GymTrackerDatabase/5.json")
        ).first { it.exists() }

        val rootJson = Json.parseToJsonElement(schemaFile.readText()).jsonObject["database"]!!.jsonObject
        val v5Entities = rootJson["entities"]!!.jsonArray
        val dbName = "migration_5_6_test.db"
        context.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                    override fun onCreate(db5: SupportSQLiteDatabase) {
                        for (ent in v5Entities) {
                            val obj = ent.jsonObject
                            val tableName = obj["tableName"]!!.jsonPrimitive.content
                            val createSql = obj["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", tableName)
                            db5.execSQL(createSql)
                            obj["indices"]?.jsonArray?.forEach { idx ->
                                val idxSql = idx.jsonObject["createSql"]!!.jsonPrimitive.content
                                    .replace("\${TABLE_NAME}", tableName)
                                db5.execSQL(idxSql)
                            }
                        }
                        db5.execSQL(
                            "INSERT INTO `exercises` (`id`,`slug`,`nameEn`,`nameUk`,`type`,`primaryMuscle`,`secondaryMuscles`,`calorieTier`,`jefitEid`,`jefitNameMatch`,`isArchived`,`techniqueJsonUk`,`techniqueJsonEn`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (21, 'ohp', 'Overhead Press', 'Жим стоячи', 'WEIGHTED', 'FRONT_DELTS', 'TRICEPS', 'TIER_2_UPPER_COMPOUND', 4, 'OHP', 0, NULL, NULL, 'ex-21', 1700000000000, NULL, 'SYNCED')"
                        )
                        db5.execSQL(
                            "INSERT INTO `daily_vitals` (`id`,`date`,`sleepMinutes`,`restingHr`,`hrvMs`,`spo2Avg`,`spo2MinNight`,`respiratoryRateAvg`,`wristTempDeltaC`,`vascularAge`,`stressScore`,`steps`,`activeKcal`,`sleepStartEpochMs`,`sleepEndEpochMs`,`sleepAwakeMinutes`,`sleepLightMinutes`,`sleepDeepMinutes`,`sleepRemMinutes`,`sleepEfficiencyPct`,`sleepStagesSource`,`sleepStagesJson`,`sleepFragmentCount`,`spo2Odi3`,`spo2Odi4`,`spo2DesatRemCount`,`spo2MedianNight`,`sleepHrNadirPct`,`sleepHrMinNight`,`sleepDebt3dMinutes`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (25, '2026-12-03', 450, 52, NULL, 98.0, 94.0, 15.0, NULL, NULL, NULL, 11200, 640.0, 1764710000000, 1764737000000, 20, 240, 100, 110, 95.5, 'ESTIMATED_HR_RR', '{\"v\":1}', 1, 0.5, 0.1, 0, 98.0, 0.34, 48.0, 45, 'dv-25-remote', 1700003600000, NULL, 'SYNCED')"
                        )
                    }

                    override fun onUpgrade(db5: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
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
            // Existing v5 rows intact
            val ex = migratedDb.exerciseDao().getById(21L)
            assertNotNull(ex)
            assertEquals("ohp", ex!!.slug)

            val dv = migratedDb.dailyVitalsDao().findByDate(LocalDate.of(2026, 12, 3))
            assertNotNull(dv)
            assertEquals("dv-25-remote", dv!!.remoteId)
            assertEquals(0.34, dv.sleepHrNadirPct!!, 0.001)
            assertEquals(45, dv.sleepDebt3dMinutes)

            // New v6 tables operational
            val savedId = migratedDb.savedFoodDao().insert(
                SavedFoodEntity(
                    name = "Куряче філе",
                    defaultGrams = 200.0,
                    kcalPer100g = 165.0,
                    proteinPer100g = 31.0,
                    fatPer100g = 3.6,
                    carbsPer100g = 0.0,
                    fiberPer100g = 0.0,
                    useCount = 1,
                    lastUsedAt = Instant.parse("2026-12-04T10:00:00Z")
                )
            )
            val logDate = LocalDate.of(2026, 12, 4)
            val logId = migratedDb.foodLogDao().insert(
                FoodLogEntity(
                    logicalDate = logDate,
                    loggedAt = Instant.parse("2026-12-04T11:30:00Z"),
                    mealType = MealType.LUNCH,
                    name = "Куряче філе",
                    grams = 200.0,
                    kcal = 330.0,
                    proteinG = 62.0,
                    fatG = 7.2,
                    carbsG = 0.0,
                    fiberG = 0.0,
                    source = FoodLogSource.AI_TEXT,
                    savedFoodId = savedId
                )
            )

            val saved = migratedDb.savedFoodDao().findByNormalizedName("  куряче філе ")
            assertNotNull(saved)
            assertEquals(savedId, saved!!.id)

            val dayLogs = migratedDb.foodLogDao().getByLogicalDateOnce(logDate)
            assertEquals(1, dayLogs.size)
            assertEquals(logId, dayLogs.first().id)
            assertEquals(savedId, dayLogs.first().savedFoodId)
            assertEquals(MealType.LUNCH, dayLogs.first().mealType)
            assertEquals(FoodLogSource.AI_TEXT, dayLogs.first().source)

            // Verify soft-delete excludes from active queries
            migratedDb.foodLogDao().softDelete(logId, Instant.now())
            assertEquals(0, migratedDb.foodLogDao().getByLogicalDateOnce(logDate).size)
            assertNotNull(migratedDb.foodLogDao().getById(logId)!!.deletedAt)

            // Verify SyncStateDao includes new tables
            migratedDb.syncStateDao().markAllSyncedUpTo(Instant.now().plusSeconds(60))
            assertEquals(SyncState.SYNCED, migratedDb.savedFoodDao().getById(savedId)!!.syncState)
            assertEquals(SyncState.SYNCED, migratedDb.foodLogDao().getById(logId)!!.syncState)
            assertNull(migratedDb.savedFoodDao().getById(savedId)!!.deletedAt)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
