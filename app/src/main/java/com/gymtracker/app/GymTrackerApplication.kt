package com.gymtracker.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.gymtracker.app.data.prefs.ScaleSourceMode
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.scale.XiaomiScaleBleController
import com.gymtracker.app.ui.common.PrivateCameraCapture
import com.gymtracker.app.widget.WidgetRefresher
import com.gymtracker.app.work.CloudSyncWorker
import com.gymtracker.app.work.ScaleScanWatchdogWorker
import com.gymtracker.app.work.StackReminderScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class GymTrackerApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var xiaomiScaleBleController: XiaomiScaleBleController

    @Inject
    lateinit var prefsRepo: UserPreferencesRepository

    @Inject
    lateinit var stackReminderScheduler: StackReminderScheduler

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        CloudSyncWorker.schedulePeriodic(this)
        appScope.launch {
            runCatching { PrivateCameraCapture.sweepStaleCaptures(this@GymTrackerApplication) }
            val scaleMode = runCatching { prefsRepo.getOnce().scaleSourceMode }
                .getOrDefault(ScaleSourceMode.XIAOMI_BLE)
            if (scaleMode == ScaleSourceMode.XIAOMI_BLE) {
                ScaleScanWatchdogWorker.schedulePeriodic(this@GymTrackerApplication)
                xiaomiScaleBleController.syncBackgroundScan()
            } else {
                ScaleScanWatchdogWorker.cancelPeriodic(this@GymTrackerApplication)
                xiaomiScaleBleController.stopBackgroundScan()
            }
            stackReminderScheduler.rescheduleAll()
            WidgetRefresher.refreshAll(this@GymTrackerApplication)
        }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
