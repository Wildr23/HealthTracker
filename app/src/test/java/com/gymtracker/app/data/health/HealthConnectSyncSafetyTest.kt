package com.gymtracker.app.data.health

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gymtracker.app.data.db.CalorieBucketEntity
import com.gymtracker.app.data.db.CalorieKind
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.HcStatus
import com.gymtracker.app.data.db.HrSampleEntity
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.data.db.WorkoutEntity
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.WorkoutMetricsRecomputer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class HealthConnectSyncSafetyTest {

    @Test
    fun `isSelfEstimatedSleepRecord filters own package and ht_est_sleep clientRecordId`() {
        val appPkg = "com.gymtracker.app"
        assertTrue(HealthConnectDataSource.isSelfEstimatedSleepRecord(appPkg, "any", appPkg))
        assertTrue(HealthConnectDataSource.isSelfEstimatedSleepRecord("com.other.app", "ht_est_sleep_2026-12-12", appPkg))
        assertFalse(HealthConnectDataSource.isSelfEstimatedSleepRecord("com.heytap.health.international", "native-123", appPkg))
    }

    @Test
    fun `mergeSleepIntervalsMinutes merges overlapping 7h sessions into 7h instead of 14h`() {
        val s1 = Instant.parse("2026-12-11T23:00:00Z")
        val e1 = Instant.parse("2026-12-12T06:00:00Z") // 420 min
        val s2 = Instant.parse("2026-12-11T23:05:00Z")
        val e2 = Instant.parse("2026-12-12T06:00:00Z") // overlapping duplicate
        val napStart = Instant.parse("2026-12-12T14:00:00Z")
        val napEnd = Instant.parse("2026-12-12T14:30:00Z") // 30 min separate nap

        assertEquals(420, HealthConnectDataSource.mergeSleepIntervalsMinutes(listOf(s1 to e1, s2 to e2)))
        assertEquals(450, HealthConnectDataSource.mergeSleepIntervalsMinutes(listOf(s1 to e1, s2 to e2, napStart to napEnd)))
    }

    @Test
    fun `DailyVitalsDao upsertMerged does not bump updatedAt or PENDING_UPLOAD when data is unchanged`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymTrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val t0 = Instant.parse("2026-12-12T08:00:00Z")
            val t1 = Instant.parse("2026-12-12T09:00:00Z")
            val day = LocalDate.of(2026, 12, 12)
            db.dailyVitalsDao().insert(
                DailyVitalsEntity(
                    date = day,
                    sleepMinutes = 430,
                    restingHr = 54,
                    steps = 8500,
                    updatedAt = t0,
                    syncState = SyncState.SYNCED
                )
            )

            // Re-upsert identical values with a newer timestamp -> must stay SYNCED with original updatedAt
            db.dailyVitalsDao().upsertMerged(
                DailyVitalsEntity(
                    date = day,
                    sleepMinutes = 430,
                    restingHr = 54,
                    steps = 8500,
                    updatedAt = t1,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )
            val afterSame = db.dailyVitalsDao().findByDate(day)!!
            assertEquals(SyncState.SYNCED, afterSame.syncState)
            assertEquals(t0, afterSame.updatedAt)

            // Upsert with changed steps -> must update and flip to PENDING_UPLOAD
            db.dailyVitalsDao().upsertMerged(
                DailyVitalsEntity(
                    date = day,
                    steps = 9200,
                    updatedAt = t1,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )
            val afterChange = db.dailyVitalsDao().findByDate(day)!!
            assertEquals(9200, afterChange.steps)
            assertEquals(SyncState.PENDING_UPLOAD, afterChange.syncState)
            assertEquals(t1, afterChange.updatedAt)
        } finally {
            db.close()
        }
    }

    @Test
    fun `HealthSyncRepository syncWorkout preserves existing hr_samples and calorie_buckets when HC returns NO_DATA`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymTrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val tStart = Instant.parse("2026-12-12T10:00:00Z")
            val tEnd = Instant.parse("2026-12-12T11:00:00Z")
            val wId = db.workoutDao().insertWorkout(
                WorkoutEntity(
                    startedAt = tStart,
                    endedAt = tEnd,
                    source = DataSource.APP,
                    isInProgress = false,
                    hcStatus = HcStatus.MATCHED,
                    hcSessionId = "existing-hc-id"
                )
            )
            db.metricsDao().insertHrSamples(
                listOf(
                    HrSampleEntity(wId, tStart.plusSeconds(60), 132),
                    HrSampleEntity(wId, tStart.plusSeconds(120), 145)
                )
            )
            db.metricsDao().insertCalorieBuckets(
                listOf(
                    CalorieBucketEntity(workoutId = wId, startTime = tStart, endTime = tEnd, kcal = 420.0, kind = CalorieKind.ACTIVE)
                )
            )

            val emptyHc = FakeHealthDataSource()
            val prefsRepo = UserPreferencesRepository(context)
            val recomputer = WorkoutMetricsRecomputer(
                workoutDao = db.workoutDao(),
                metricsDao = db.metricsDao(),
                bodyWeightDao = db.bodyWeightDao(),
                prefsRepo = prefsRepo
            )
            val repo = HealthSyncRepository(db, emptyHc, prefsRepo, recomputer)

            val status = repo.syncWorkout(wId)
            assertEquals(HcStatus.MATCHED, status)
            assertEquals(2, db.metricsDao().getHrSamplesOnce(wId).size)
            assertEquals(1, db.metricsDao().getCalorieBucketsOnce(wId).size)
            assertEquals("existing-hc-id", db.workoutDao().getWorkoutById(wId)!!.hcSessionId)
        } finally {
            db.close()
        }
    }
}
