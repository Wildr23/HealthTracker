package com.gymtracker.app.data.db

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): GymTrackerDatabase {
        return Room.databaseBuilder(
            context,
            GymTrackerDatabase::class.java,
            "gym_tracker.db"
        )
            .addMigrations(
                GymTrackerDatabase.MIGRATION_1_2,
                GymTrackerDatabase.MIGRATION_2_3,
                GymTrackerDatabase.MIGRATION_3_4,
                GymTrackerDatabase.MIGRATION_4_5,
                GymTrackerDatabase.MIGRATION_5_6,
                GymTrackerDatabase.MIGRATION_6_7,
                GymTrackerDatabase.MIGRATION_7_8
            )
            .build()
    }

    @Provides fun provideExerciseDao(db: GymTrackerDatabase): ExerciseDao = db.exerciseDao()
    @Provides fun provideRoutineDao(db: GymTrackerDatabase): RoutineDao = db.routineDao()
    @Provides fun provideWorkoutDao(db: GymTrackerDatabase): WorkoutDao = db.workoutDao()
    @Provides fun provideMetricsDao(db: GymTrackerDatabase): MetricsDao = db.metricsDao()
    @Provides fun provideBodyWeightDao(db: GymTrackerDatabase): BodyWeightDao = db.bodyWeightDao()
    @Provides fun provideImportRunDao(db: GymTrackerDatabase): ImportRunDao = db.importRunDao()
    @Provides fun provideSupplementDao(db: GymTrackerDatabase): SupplementDao = db.supplementDao()
    @Provides fun provideDailyVitalsDao(db: GymTrackerDatabase): DailyVitalsDao = db.dailyVitalsDao()
    @Provides fun provideLabDao(db: GymTrackerDatabase): LabDao = db.labDao()
    @Provides fun provideHealthJournalDao(db: GymTrackerDatabase): HealthJournalDao = db.healthJournalDao()
    @Provides fun provideMedicalRecordDao(db: GymTrackerDatabase): MedicalRecordDao = db.medicalRecordDao()
    @Provides fun providePeriodicReportDao(db: GymTrackerDatabase): PeriodicReportDao = db.periodicReportDao()
    @Provides fun provideSavedFoodDao(db: GymTrackerDatabase): SavedFoodDao = db.savedFoodDao()
    @Provides fun provideFoodLogDao(db: GymTrackerDatabase): FoodLogDao = db.foodLogDao()
    @Provides fun provideSyncStateDao(db: GymTrackerDatabase): SyncStateDao = db.syncStateDao()
}
