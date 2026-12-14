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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class GymTrackerMigration7To8Test {

    @Test
    fun `lossless v7 to v8 migration preserves data, backfills bilingual food names and supplement createdAt, and creates index`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val schemaFile = listOf(
            File("schemas/com.gymtracker.app.data.db.GymTrackerDatabase/7.json"),
            File("app/schemas/com.gymtracker.app.data.db.GymTrackerDatabase/7.json")
        ).first { it.exists() }

        val rootJson = Json.parseToJsonElement(schemaFile.readText()).jsonObject["database"]!!.jsonObject
        val v7Entities = rootJson["entities"]!!.jsonArray
        val dbName = "migration_7_8_test.db"
        context.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(7) {
                    override fun onCreate(db7: SupportSQLiteDatabase) {
                        for (ent in v7Entities) {
                            val obj = ent.jsonObject
                            val tableName = obj["tableName"]!!.jsonPrimitive.content
                            val createSql = obj["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", tableName)
                            db7.execSQL(createSql)
                            obj["indices"]?.jsonArray?.forEach { idx ->
                                val idxSql = idx.jsonObject["createSql"]!!.jsonPrimitive.content
                                    .replace("\${TABLE_NAME}", tableName)
                                db7.execSQL(idxSql)
                            }
                        }
                        db7.execSQL(
                            "INSERT INTO `saved_foods` (`id`,`name`,`defaultGrams`,`kcalPer100g`,`proteinPer100g`,`fatPer100g`,`carbsPer100g`,`fiberPer100g`,`useCount`,`lastUsedAt`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (11, 'Еспресо', 30.0, 9.0, 0.1, 0.2, 1.7, 0.0, 2, 1764710000000, 'sf-11', 1764710000000, NULL, 'SYNCED')"
                        )
                        db7.execSQL(
                            "INSERT INTO `food_logs` (`id`,`logicalDate`,`loggedAt`,`mealType`,`name`,`grams`,`kcal`,`proteinG`,`fatG`,`carbsG`,`fiberG`,`source`,`savedFoodId`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (21, '2026-12-01', 1764710000000, 'BREAKFAST', 'Еспресо', 30.0, 3.0, 0.0, 0.0, 0.5, 0.0, 'CATALOG', 11, 'fl-21', 1764710000000, NULL, 'SYNCED')"
                        )
                        db7.execSQL(
                            "INSERT INTO `supplement_items` (`id`,`nameEn`,`nameUk`,`category`,`defaultDose`,`unit`,`caffeineMgPerServing`,`servingsRemaining`,`lowStockThreshold`,`cycleDaysOn`,`cycleDaysOff`,`cycleStartDate`,`endDate`,`notes`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (31, 'Creatine', 'Креатин', 'CREATINE', 5.0, 'G', 0, 60.0, 10.0, NULL, NULL, NULL, NULL, NULL, 'si-31', 1764710000000, NULL, 'SYNCED')"
                        )
                        db7.execSQL(
                            "INSERT INTO `supplement_schedules` (`id`,`supplementId`,`triggerType`,`timeOfDay`,`offsetMinutes`,`daysOfWeekMask`,`enabled`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (41, 31, 'AFTER_WORKOUT', NULL, NULL, 127, 1, 'ss-41', 1764710000000, NULL, 'SYNCED')"
                        )
                        db7.execSQL(
                            "INSERT INTO `supplement_logs` (`id`,`supplementId`,`takenAt`,`dose`,`caffeineMg`,`linkedWorkoutId`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (51, 31, 1764000000000, 5.0, 0, NULL, 'sl-51', 1764000000000, NULL, 'SYNCED')"
                        )
                        db7.execSQL(
                            "INSERT INTO `health_events` (`id`,`type`,`title`,`startDate`,`endDate`,`severity`,`symptoms`,`medications`,`notes`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (61, 'ILLNESS', 'Flu', '2026-12-01', NULL, 3, NULL, NULL, NULL, 'he-61', 1764710000000, NULL, 'SYNCED')"
                        )
                    }

                    override fun onUpgrade(db7: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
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
            val sf = migratedDb.savedFoodDao().findByRemoteId("sf-11")
            assertNotNull(sf)
            assertEquals("Еспресо", sf!!.nameUk)
            assertEquals("Еспресо", sf.nameEn)
            assertEquals(0, sf.caffeineMg)

            val fl = migratedDb.foodLogDao().findByRemoteId("fl-21")
            assertNotNull(fl)
            assertEquals("Еспресо", fl!!.nameUk)
            assertEquals("Еспресо", fl.nameEn)
            assertEquals(0, fl.caffeineMg)

            val si = migratedDb.supplementDao().getItemById(31L)
            assertNotNull(si)
            // Backfilled from earliest supplement_log takenAt (1764000000000) rather than updatedAt!
            assertEquals(Instant.ofEpochMilli(1764000000000L), si!!.createdAt)

            val sc = migratedDb.supplementDao().getSchedulesForItem(31L).first()
            assertFalse(sc.onlyOnWorkoutDays)

            val he = migratedDb.healthJournalDao().getEventById(61L)
            assertNotNull(he)
            assertNull(he!!.medicalCaseId)

            val sqliteDb = migratedDb.openHelper.readableDatabase
            val indexNames = mutableSetOf<String>()
            sqliteDb.query("SELECT name FROM sqlite_master WHERE type='index'").use { cursor ->
                while (cursor.moveToNext()) indexNames += cursor.getString(0)
            }
            assertTrue("Missing index_health_events_medicalCaseId", "index_health_events_medicalCaseId" in indexNames)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
