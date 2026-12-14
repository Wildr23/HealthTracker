package com.gymtracker.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ExerciseEntity::class,
        RoutineEntity::class,
        RoutineDayEntity::class,
        RoutineDayExerciseEntity::class,
        WorkoutEntity::class,
        WorkoutExerciseEntity::class,
        WorkoutSetEntity::class,
        HrSampleEntity::class,
        CalorieBucketEntity::class,
        WorkoutMetricsEntity::class,
        SetMetricsEntity::class,
        ExerciseBlockMetricsEntity::class,
        BodyWeightEntity::class,
        ImportRunEntity::class,
        SupplementItemEntity::class,
        SupplementScheduleEntity::class,
        SupplementLogEntity::class,
        LabReportEntity::class,
        LabMarkerEntity::class,
        DailyVitalsEntity::class,
        HealthEventEntity::class,
        BodyPainLogEntity::class,
        PeriodicReportEntity::class,
        MedicalCaseEntity::class,
        DoctorVisitEntity::class,
        MedicalPrescriptionEntity::class,
        AllergyRecordEntity::class,
        SavedFoodEntity::class,
        FoodLogEntity::class
    ],
    version = 8,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class GymTrackerDatabase : RoomDatabase() {
    abstract fun exerciseDao(): ExerciseDao
    abstract fun routineDao(): RoutineDao
    abstract fun workoutDao(): WorkoutDao
    abstract fun metricsDao(): MetricsDao
    abstract fun bodyWeightDao(): BodyWeightDao
    abstract fun importRunDao(): ImportRunDao
    abstract fun supplementDao(): SupplementDao
    abstract fun dailyVitalsDao(): DailyVitalsDao
    abstract fun labDao(): LabDao
    abstract fun healthJournalDao(): HealthJournalDao
    abstract fun medicalRecordDao(): MedicalRecordDao
    abstract fun periodicReportDao(): PeriodicReportDao
    abstract fun savedFoodDao(): SavedFoodDao
    abstract fun foodLogDao(): FoodLogDao
    abstract fun syncStateDao(): SyncStateDao

    companion object {
        /** Lossless additive migration from v1 to v2 adding EMR tables & finite course endDate. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `supplement_items` ADD COLUMN `endDate` TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `medical_cases` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `diagnosisCode` TEXT,
                        `startDate` TEXT NOT NULL,
                        `endDate` TEXT,
                        `followUpDate` TEXT,
                        `summaryNotes` TEXT,
                        `remoteId` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `deletedAt` INTEGER,
                        `syncState` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `doctor_visits` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `caseId` INTEGER,
                        `visitDate` TEXT NOT NULL,
                        `clinicName` TEXT,
                        `doctorName` TEXT,
                        `specialty` TEXT NOT NULL,
                        `complaints` TEXT,
                        `diagnosis` TEXT,
                        `conclusionNotes` TEXT,
                        `attachmentPathsJson` TEXT NOT NULL,
                        `linkedLabReportId` INTEGER,
                        `followUpDate` TEXT,
                        `remoteId` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `deletedAt` INTEGER,
                        `syncState` TEXT NOT NULL,
                        FOREIGN KEY(`caseId`) REFERENCES `medical_cases`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_doctor_visits_caseId` ON `doctor_visits` (`caseId`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `medical_prescriptions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `visitId` INTEGER,
                        `caseId` INTEGER,
                        `medicationName` TEXT NOT NULL,
                        `activeIngredient` TEXT,
                        `doseAmount` REAL NOT NULL,
                        `unit` TEXT NOT NULL,
                        `timesPerDay` INTEGER NOT NULL,
                        `mealRelation` TEXT NOT NULL,
                        `durationDays` INTEGER,
                        `startDate` TEXT NOT NULL,
                        `endDate` TEXT,
                        `instructions` TEXT,
                        `linkedSupplementId` INTEGER,
                        `remoteId` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `deletedAt` INTEGER,
                        `syncState` TEXT NOT NULL,
                        FOREIGN KEY(`visitId`) REFERENCES `doctor_visits`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(`caseId`) REFERENCES `medical_cases`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_medical_prescriptions_visitId` ON `medical_prescriptions` (`visitId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_medical_prescriptions_caseId` ON `medical_prescriptions` (`caseId`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `allergy_records` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `substanceName` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `reaction` TEXT NOT NULL,
                        `severity1To5` INTEGER NOT NULL,
                        `recordedDate` TEXT NOT NULL,
                        `notes` TEXT,
                        `remoteId` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `deletedAt` INTEGER,
                        `syncState` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        /** Lossless additive migration from v2 to v3 adding AI cache columns & OHealth telemetry columns. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `exercises` ADD COLUMN `techniqueJsonUk` TEXT")
                db.execSQL("ALTER TABLE `exercises` ADD COLUMN `techniqueJsonEn` TEXT")
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `aiPlanJson` TEXT")
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `aiRecapJson` TEXT")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `respiratoryRateAvg` REAL")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `spo2MinNight` REAL")
            }
        }

        /** Lossless additive migration from v3 to v4 adding local sleep staging & nocturnal SpO2/ODI columns. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `sleepStartEpochMs` INTEGER")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `sleepEndEpochMs` INTEGER")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `sleepAwakeMinutes` INTEGER")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `sleepLightMinutes` INTEGER")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `sleepDeepMinutes` INTEGER")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `sleepRemMinutes` INTEGER")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `sleepEfficiencyPct` REAL")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `sleepStagesSource` TEXT")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `sleepStagesJson` TEXT")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `sleepFragmentCount` INTEGER")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `spo2Odi3` REAL")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `spo2Odi4` REAL")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `spo2DesatRemCount` INTEGER")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `spo2MedianNight` REAL")
            }
        }

        /** Lossless additive migration from v4 to v5 adding nocturnal HR nadir curve & 3-day sleep debt columns. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `sleepHrNadirPct` REAL")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `sleepHrMinNight` REAL")
                db.execSQL("ALTER TABLE `daily_vitals` ADD COLUMN `sleepDebt3dMinutes` INTEGER")
            }
        }

        /** Lossless additive migration from v5 to v6 adding nutrition tables (saved_foods, food_logs). */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_foods` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `defaultGrams` REAL NOT NULL,
                        `kcalPer100g` REAL NOT NULL,
                        `proteinPer100g` REAL NOT NULL,
                        `fatPer100g` REAL NOT NULL,
                        `carbsPer100g` REAL NOT NULL,
                        `fiberPer100g` REAL NOT NULL,
                        `useCount` INTEGER NOT NULL,
                        `lastUsedAt` INTEGER NOT NULL,
                        `remoteId` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `deletedAt` INTEGER,
                        `syncState` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_saved_foods_name` ON `saved_foods` (`name`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `food_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `logicalDate` TEXT NOT NULL,
                        `loggedAt` INTEGER NOT NULL,
                        `mealType` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `grams` REAL NOT NULL,
                        `kcal` REAL NOT NULL,
                        `proteinG` REAL NOT NULL,
                        `fatG` REAL NOT NULL,
                        `carbsG` REAL NOT NULL,
                        `fiberG` REAL NOT NULL,
                        `source` TEXT NOT NULL,
                        `savedFoodId` INTEGER,
                        `remoteId` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `deletedAt` INTEGER,
                        `syncState` TEXT NOT NULL,
                        FOREIGN KEY(`savedFoodId`) REFERENCES `saved_foods`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_food_logs_logicalDate` ON `food_logs` (`logicalDate`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_food_logs_savedFoodId` ON `food_logs` (`savedFoodId`)")
            }
        }

        /** Lossless additive migration from v6 to v7 adding remoteId indices across all 23 synced tables. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val tablesWithRemoteId = listOf(
                    "exercises",
                    "routines",
                    "routine_days",
                    "routine_day_exercises",
                    "workouts",
                    "workout_exercises",
                    "workout_sets",
                    "body_weights",
                    "supplement_items",
                    "supplement_schedules",
                    "supplement_logs",
                    "lab_reports",
                    "lab_markers",
                    "daily_vitals",
                    "health_events",
                    "body_pain_logs",
                    "periodic_reports",
                    "medical_cases",
                    "doctor_visits",
                    "medical_prescriptions",
                    "allergy_records",
                    "saved_foods",
                    "food_logs"
                )
                for (table in tablesWithRemoteId) {
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_${table}_remoteId` ON `$table` (`remoteId`)")
                }
            }
        }

        /**
         * Lossless additive migration from v7 to v8 (Sprint 2):
         * - Unified food caffeine (`caffeineMg`) and bilingual food names (`nameUk`, `nameEn`)
         * - Workout-day-only supplement schedules (`onlyOnWorkoutDays`) & item `createdAt`
         * - Unified EMR illness linking (`health_events.medicalCaseId`)
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Saved foods: bilingual names + caffeine per 100g/ml
                db.execSQL("ALTER TABLE `saved_foods` ADD COLUMN `nameUk` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `saved_foods` ADD COLUMN `nameEn` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `saved_foods` ADD COLUMN `caffeineMg` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `saved_foods` SET `nameUk` = `name`, `nameEn` = `name` WHERE `nameUk` = '' AND `nameEn` = ''")

                // 2. Food logs: bilingual names + logged caffeine mg
                db.execSQL("ALTER TABLE `food_logs` ADD COLUMN `nameUk` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `food_logs` ADD COLUMN `nameEn` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `food_logs` ADD COLUMN `caffeineMg` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `food_logs` SET `nameUk` = `name`, `nameEn` = `name` WHERE `nameUk` = '' AND `nameEn` = ''")

                // 3. Supplements: workout-day-only flag on schedules + createdAt on items
                db.execSQL("ALTER TABLE `supplement_schedules` ADD COLUMN `onlyOnWorkoutDays` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `supplement_items` ADD COLUMN `createdAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    UPDATE `supplement_items`
                    SET `createdAt` = COALESCE(
                        (SELECT MIN(`takenAt`) FROM `supplement_logs` WHERE `supplement_logs`.`supplementId` = `supplement_items`.`id` AND `supplement_logs`.`deletedAt` IS NULL),
                        `updatedAt`
                    )
                    WHERE `createdAt` = 0
                    """.trimIndent()
                )

                // 4. Unified EMR: nullable medicalCaseId on health_events
                db.execSQL("ALTER TABLE `health_events` ADD COLUMN `medicalCaseId` INTEGER")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_health_events_medicalCaseId` ON `health_events` (`medicalCaseId`)")
            }
        }
    }
}
