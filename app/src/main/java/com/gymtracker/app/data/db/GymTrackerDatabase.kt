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
        AllergyRecordEntity::class
    ],
    version = 2,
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
    }
}
