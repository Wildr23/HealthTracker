package com.gymtracker.app.data.prefs

import android.content.Context
import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.data.scale.XiaomiScaleBleController
import com.gymtracker.app.work.ScaleScanWatchdogWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OnboardingManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: GymTrackerDatabase,
    private val prefsRepo: UserPreferencesRepository,
    private val scaleBleController: XiaomiScaleBleController
) {
    /**
     * Returns `true` only on a brand-new install where onboarding has not been completed
     * and the database has no existing user data.
     *
     * Upgrade safety: if the database already contains workouts, body weights, food logs,
     * or supplements, automatically sets `hasCompletedOnboarding = true` so existing users
     * upgrading are never interrupted.
     */
    suspend fun shouldShowOnboarding(): Boolean = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.getOnce()
        if (prefs.hasCompletedOnboarding) return@withContext false

        if (hasExistingUserData(database)) {
            prefsRepo.setHasCompletedOnboarding(true)
            return@withContext false
        }
        true
    }

    suspend fun completeOnboarding(
        isMale: Boolean,
        birthYear: Int,
        heightCm: Int,
        weightKg: Double?,
        watchSourcePackage: String?,
        scaleSourceMode: ScaleSourceMode
    ) = withContext(Dispatchers.IO) {
        prefsRepo.setIsMale(isMale)
        prefsRepo.setBirthYear(birthYear)
        prefsRepo.setHeightCm(heightCm)
        if (weightKg != null && weightKg.isFinite() && weightKg in 25.0..300.0) {
            prefsRepo.setDefaultBodyWeightKg(weightKg)
            val today = LocalDate.now()
            val existing = database.bodyWeightDao().findByDateAndSource(today, DataSource.APP)
            if (existing == null) {
                database.bodyWeightDao().upsert(
                    BodyWeightEntity(
                        date = today,
                        kg = weightKg,
                        source = DataSource.APP,
                        remoteId = UUID.randomUUID().toString(),
                        updatedAt = Instant.now(),
                        syncState = SyncState.PENDING_UPLOAD
                    )
                )
            }
        }
        prefsRepo.setWatchSourcePackage(watchSourcePackage)
        prefsRepo.setScaleSourceMode(scaleSourceMode)
        if (scaleSourceMode == ScaleSourceMode.HEALTH_CONNECT) {
            scaleBleController.stopBackgroundScan()
            ScaleScanWatchdogWorker.cancelPeriodic(context)
        } else {
            ScaleScanWatchdogWorker.schedulePeriodic(context)
            scaleBleController.syncBackgroundScan(force = true)
        }
        prefsRepo.setHasCompletedOnboarding(true)
    }

    suspend fun skipOnboarding() = withContext(Dispatchers.IO) {
        prefsRepo.setHasCompletedOnboarding(true)
    }

    companion object {
        suspend fun hasExistingUserData(database: GymTrackerDatabase): Boolean {
            if (database.workoutDao().getAllWorkoutsOnce().any { it.deletedAt == null }) return true
            if (database.bodyWeightDao().getAllAsc().isNotEmpty()) return true
            if (database.foodLogDao().getAllOnce().any { it.deletedAt == null }) return true
            if (database.supplementDao().getAllItemsOnce().any { it.deletedAt == null }) return true
            return false
        }
    }
}
