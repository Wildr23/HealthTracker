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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class GymTrackerMigration6To7Test {

    @Test
    fun `lossless v6 to v7 migration retains all v6 data and creates remoteId indices`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val schemaFile = listOf(
            File("schemas/com.gymtracker.app.data.db.GymTrackerDatabase/6.json"),
            File("app/schemas/com.gymtracker.app.data.db.GymTrackerDatabase/6.json")
        ).first { it.exists() }

        val rootJson = Json.parseToJsonElement(schemaFile.readText()).jsonObject["database"]!!.jsonObject
        val v6Entities = rootJson["entities"]!!.jsonArray
        val dbName = "migration_6_7_test.db"
        context.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(6) {
                    override fun onCreate(db6: SupportSQLiteDatabase) {
                        for (ent in v6Entities) {
                            val obj = ent.jsonObject
                            val tableName = obj["tableName"]!!.jsonPrimitive.content
                            val createSql = obj["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", tableName)
                            db6.execSQL(createSql)
                            obj["indices"]?.jsonArray?.forEach { idx ->
                                val idxSql = idx.jsonObject["createSql"]!!.jsonPrimitive.content
                                    .replace("\${TABLE_NAME}", tableName)
                                db6.execSQL(idxSql)
                            }
                        }
                        db6.execSQL(
                            "INSERT INTO `saved_foods` (`id`,`name`,`defaultGrams`,`kcalPer100g`,`proteinPer100g`,`fatPer100g`,`carbsPer100g`,`fiberPer100g`,`useCount`,`lastUsedAt`,`remoteId`,`updatedAt`,`deletedAt`,`syncState`) VALUES (7, 'Гречка', 150.0, 110.0, 4.2, 1.1, 21.3, 2.7, 3, 1764710000000, 'sf-7-remote', 1764710000000, NULL, 'SYNCED')"
                        )
                    }

                    override fun onUpgrade(db6: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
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
            val saved = migratedDb.savedFoodDao().findByRemoteId("sf-7-remote")
            assertNotNull(saved)
            assertEquals("Гречка", saved!!.name)

            val sqliteDb = migratedDb.openHelper.readableDatabase
            val indexNames = mutableSetOf<String>()
            sqliteDb.query("SELECT name FROM sqlite_master WHERE type='index'").use { cursor ->
                while (cursor.moveToNext()) {
                    indexNames += cursor.getString(0)
                }
            }
            assertTrue("Missing index_workouts_remoteId", "index_workouts_remoteId" in indexNames)
            assertTrue("Missing index_workout_sets_remoteId", "index_workout_sets_remoteId" in indexNames)
            assertTrue("Missing index_daily_vitals_remoteId", "index_daily_vitals_remoteId" in indexNames)
            assertTrue("Missing index_food_logs_remoteId", "index_food_logs_remoteId" in indexNames)
            assertTrue("Missing index_saved_foods_remoteId", "index_saved_foods_remoteId" in indexNames)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
