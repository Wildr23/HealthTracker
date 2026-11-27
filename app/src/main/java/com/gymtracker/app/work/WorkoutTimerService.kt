package com.gymtracker.app.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.gymtracker.app.MainActivity
import com.gymtracker.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class WorkoutTimerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var restExpireJob: Job? = null

    private var workoutStartMillis: Long = 0L
    private var restEndMillis: Long = 0L
    private var workoutTitle: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val rawStart = intent.getLongExtra(EXTRA_START_MILLIS, 0L)
                workoutStartMillis = if (rawStart > 0L) rawStart else System.currentTimeMillis()
                workoutTitle = intent.getStringExtra(EXTRA_TITLE) ?: getString(R.string.active_workout_title)
                ensureChannels()
                val notif = buildNotification()
                val promoted = runCatching {
                    if (Build.VERSION.SDK_INT >= 34) {
                        startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                    } else {
                        startForeground(NOTIF_ID, notif)
                    }
                    true
                }.getOrDefault(false)
                if (!promoted) {
                    stopSelf()
                }
            }
            ACTION_UPDATE_REST -> {
                if (workoutStartMillis <= 0L) {
                    workoutStartMillis = System.currentTimeMillis()
                }
                restEndMillis = intent.getLongExtra(EXTRA_REST_END_MILLIS, 0L)
                updateNotification()
                scheduleRestCompletionAlert()
            }
            ACTION_STOP -> {
                restExpireJob?.cancel()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun scheduleRestCompletionAlert() {
        restExpireJob?.cancel()
        val remainingMs = restEndMillis - System.currentTimeMillis()
        if (remainingMs <= 0L) return
        restExpireJob = scope.launch {
            delay(remainingMs)
            restEndMillis = 0L
            updateNotification()
            postRestDoneAlert()
        }
    }

    private fun updateNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannels()
        getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, buildNotification())
    }

    private fun postRestDoneAlert() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannels()
        val pi = PendingIntent.getActivity(
            this,
            REST_DONE_NOTIF_ID,
            Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alert = NotificationCompat.Builder(this, REST_DONE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_health_tracker)
            .setContentTitle(getString(R.string.workout_rest_done_title))
            .setContentText(getString(R.string.workout_rest_done_body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        getSystemService(NotificationManager::class.java)?.notify(REST_DONE_NOTIF_ID, alert)
    }

    private fun buildNotification(): Notification {
        val now = System.currentTimeMillis()
        val safeStart = if (workoutStartMillis > 0L) workoutStartMillis else now
        val hasRestCountdown = restEndMillis > now

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_health_tracker)
            .setContentTitle(workoutTitle.ifBlank { getString(R.string.active_workout_title) })
            .setContentText(
                if (hasRestCountdown) getString(R.string.workout_notif_rest_running)
                else getString(R.string.workout_notif_elapsed_running)
            )
            .setUsesChronometer(true)
            .setChronometerCountDown(hasRestCountdown)
            .setWhen(if (hasRestCountdown) restEndMillis else safeStart)
            .setShowWhen(true)
            .setContentIntent(pi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun ensureChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.channel_workout_name),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
        if (nm.getNotificationChannel(REST_DONE_CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    REST_DONE_CHANNEL_ID,
                    getString(R.string.workout_rest_done_title),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    enableVibration(true)
                    enableLights(true)
                }
            )
        }
    }

    override fun onDestroy() {
        restExpireJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.gymtracker.app.action.WORKOUT_START"
        const val ACTION_UPDATE_REST = "com.gymtracker.app.action.WORKOUT_REST"
        const val ACTION_STOP = "com.gymtracker.app.action.WORKOUT_STOP"
        const val EXTRA_START_MILLIS = "start_millis"
        const val EXTRA_REST_END_MILLIS = "rest_end_millis"
        const val EXTRA_TITLE = "title"
        private const val CHANNEL_ID = "active_workout_channel"
        private const val REST_DONE_CHANNEL_ID = "workout_rest_done_channel"
        private const val NOTIF_ID = 4101
        private const val REST_DONE_NOTIF_ID = 4102

        fun start(context: Context, startMillis: Long, title: String) {
            val safeStart = if (startMillis > 0L) startMillis else System.currentTimeMillis()
            val intent = Intent(context, WorkoutTimerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_START_MILLIS, safeStart)
                putExtra(EXTRA_TITLE, title)
            }
            runCatching { context.startForegroundService(intent) }
        }

        fun updateRest(context: Context, restEndMillis: Long) {
            val intent = Intent(context, WorkoutTimerService::class.java).apply {
                action = ACTION_UPDATE_REST
                putExtra(EXTRA_REST_END_MILLIS, restEndMillis)
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, WorkoutTimerService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
