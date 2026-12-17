package com.gymtracker.app.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.annotation.RawRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.gymtracker.app.MainActivity
import com.gymtracker.app.R
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.domain.StackReminderPolicy
import com.gymtracker.app.domain.StackReminderSoundPreset
import com.gymtracker.app.ui.navigation.Routes
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

object StackReminderNotifier {

    const val CHANNEL_PREFIX_V4 = "stack_reminders_v4"
    const val CHANNEL_ID = "stack_reminders_v4_warm_alarm"
    private val LEGACY_CHANNEL_IDS = listOf("stack_reminders_v3", "stack_reminders_v2")
    val VIBRATION_PATTERN = longArrayOf(0L, 260L, 140L, 260L, 140L, 420L)
    const val TEST_NOTIF_ID = 9999

    private const val NOTIF_ID_BASE = 8100
    private const val REQ_OPEN_BASE = 20_000
    private const val REQ_MARK_BASE = 22_000
    private const val REQ_SNOOZE_BASE = 24_000
    private const val REQ_SKIP_BASE = 26_000
    const val REQ_ALARM_SHOW_BASE = 28_000
    private const val REQ_TEST_BASE = 30_000

    fun normalizeSlot(minuteOfDay: Int): Int = ((minuteOfDay % 1440) + 1440) % 1440

    fun notifIdForSlot(minuteOfDay: Int): Int = NOTIF_ID_BASE + normalizeSlot(minuteOfDay)

    fun channelIdFor(
        preset: StackReminderSoundPreset = StackReminderPolicy.DEFAULT_SOUND_PRESET,
        useAlarmVolume: Boolean = StackReminderPolicy.DEFAULT_USE_ALARM_VOLUME
    ): String {
        val modeSuffix = if (useAlarmVolume) "alarm" else "notif"
        return "${CHANNEL_PREFIX_V4}_${preset.channelKey}_$modeSuffix"
    }

    fun allV4ChannelIds(): Set<String> = StackReminderSoundPreset.entries.flatMap { preset ->
        listOf(channelIdFor(preset, true), channelIdFor(preset, false))
    }.toSet()

    @RawRes
    fun rawResIdFor(preset: StackReminderSoundPreset): Int? = when (preset) {
        StackReminderSoundPreset.WARM_MARIMBA -> R.raw.stack_chime_warm
        StackReminderSoundPreset.BRIGHT_CHIME -> R.raw.stack_chime_bright
        StackReminderSoundPreset.URGENT_MELODY -> R.raw.stack_chime_urgent
        StackReminderSoundPreset.SYSTEM_ALARM -> null
    }

    fun soundUriFor(context: Context, preset: StackReminderSoundPreset): Uri? {
        val rawRes = rawResIdFor(preset)
        if (rawRes != null) {
            return Uri.parse("android.resource://${context.packageName}/$rawRes")
        }
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    }

    fun audioAttributesFor(useAlarmVolume: Boolean): AudioAttributes {
        return AudioAttributes.Builder()
            .setUsage(
                if (useAlarmVolume) AudioAttributes.USAGE_ALARM
                else AudioAttributes.USAGE_NOTIFICATION_EVENT
            )
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun ensureChannel(
        context: Context,
        preset: StackReminderSoundPreset = StackReminderPolicy.DEFAULT_SOUND_PRESET,
        useAlarmVolume: Boolean = StackReminderPolicy.DEFAULT_USE_ALARM_VOLUME
    ): String {
        val channelId = channelIdFor(preset, useAlarmVolume)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return channelId
        LEGACY_CHANNEL_IDS.forEach { legacyId ->
            runCatching { nm.deleteNotificationChannel(legacyId) }
        }
        if (nm.getNotificationChannel(channelId) == null) {
            val presetLabel = context.getString(
                when (preset) {
                    StackReminderSoundPreset.WARM_MARIMBA -> R.string.stack_sound_preset_warm
                    StackReminderSoundPreset.BRIGHT_CHIME -> R.string.stack_sound_preset_bright
                    StackReminderSoundPreset.URGENT_MELODY -> R.string.stack_sound_preset_urgent
                    StackReminderSoundPreset.SYSTEM_ALARM -> R.string.stack_sound_preset_system_alarm
                }
            )
            val modeLabel = context.getString(
                if (useAlarmVolume) R.string.stack_notif_channel_mode_alarm
                else R.string.stack_notif_channel_mode_notif
            )
            val channelName = context.getString(
                R.string.stack_notif_channel_name_with_preset,
                presetLabel,
                modeLabel
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    channelName,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.stack_notif_channel_desc)
                    setSound(soundUriFor(context, preset), audioAttributesFor(useAlarmVolume))
                    enableVibration(true)
                    vibrationPattern = VIBRATION_PATTERN
                    enableLights(true)
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                    setShowBadge(true)
                }
            )
        }
        return channelId
    }

    fun buildOpenStackPendingIntent(context: Context, requestCode: Int): PendingIntent {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_ROUTE, Routes.STACK)
            putExtra(MainActivity.EXTRA_STACK_SUBTAB, 1)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun cancelSlotNotification(context: Context, minuteOfDay: Int) {
        context.getSystemService(NotificationManager::class.java)?.cancel(notifIdForSlot(minuteOfDay))
    }

    fun postStackNotification(
        context: Context,
        minuteOfDay: Int,
        duePairs: List<Pair<SupplementItemEntity, SupplementScheduleEntity>>,
        nagCount: Int,
        elapsedMinutes: Int,
        isFinalPing: Boolean,
        isOngoing: Boolean,
        snoozeMinutes: Int,
        showSkipAction: Boolean,
        silentUpdate: Boolean = false,
        soundPreset: StackReminderSoundPreset = StackReminderPolicy.DEFAULT_SOUND_PRESET,
        useAlarmVolume: Boolean = StackReminderPolicy.DEFAULT_USE_ALARM_VOLUME,
        insistentRing: Boolean = StackReminderPolicy.DEFAULT_INSISTENT_RING
    ) {
        if (!hasNotificationPermission(context) || duePairs.isEmpty()) return
        val channelId = ensureChannel(context, soundPreset, useAlarmVolume)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val slot = normalizeSlot(minuteOfDay)
        val notifId = notifIdForSlot(slot)
        val appLang = AppCompatDelegate.getApplicationLocales()[0]?.language
        val isUk = (appLang ?: context.resources.configuration.locales[0]?.language) == "uk"
        val timeStr = LocalTime.of((slot / 60).coerceIn(0, 23), (slot % 60).coerceIn(0, 59))
            .format(DateTimeFormatter.ofPattern("HH:mm"))

        val names = duePairs.joinToString(", ") { (item, _) ->
            val nmStr = if (isUk) item.nameUk else item.nameEn
            val doseStr = if (item.defaultDose % 1.0 == 0.0) item.defaultDose.roundToInt().toString()
            else String.format(Locale.US, "%.1f", item.defaultDose)
            val unitStr = formatUnitLabel(item.unit, isUk)
            "$nmStr ($doseStr $unitStr)"
        }

        val title = when {
            isFinalPing -> context.getString(R.string.stack_notif_title_final, timeStr)
            nagCount > 1 -> context.getString(
                R.string.stack_notif_title_nag,
                timeStr,
                elapsedMinutes.coerceAtLeast(1)
            )
            else -> context.getString(R.string.stack_notif_title_timed, timeStr)
        }
        val body = context.getString(R.string.stack_notif_body, names)

        val openPi = buildOpenStackPendingIntent(context, REQ_OPEN_BASE + slot)
        val itemIdArr = duePairs.map { it.first.id }.toLongArray()
        val schedIdArr = duePairs.map { it.second.id }.toLongArray()

        val markIntent = Intent(context, StackReminderReceiver::class.java).apply {
            action = StackReminderReceiver.ACTION_MARK_TAKEN
            putExtra(StackReminderReceiver.EXTRA_MINUTE_OF_DAY, slot)
            putExtra(StackReminderReceiver.EXTRA_ITEM_IDS, itemIdArr)
            putExtra(StackReminderReceiver.EXTRA_SCHEDULE_IDS, schedIdArr)
            putExtra(StackReminderReceiver.EXTRA_NOTIF_ID, notifId)
        }
        val markPi = PendingIntent.getBroadcast(
            context,
            REQ_MARK_BASE + slot,
            markIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, StackReminderReceiver::class.java).apply {
            action = StackReminderReceiver.ACTION_SNOOZE
            putExtra(StackReminderReceiver.EXTRA_MINUTE_OF_DAY, slot)
            putExtra(StackReminderReceiver.EXTRA_ITEM_IDS, itemIdArr)
            putExtra(StackReminderReceiver.EXTRA_SCHEDULE_IDS, schedIdArr)
            putExtra(StackReminderReceiver.EXTRA_NOTIF_ID, notifId)
        }
        val snoozePi = PendingIntent.getBroadcast(
            context,
            REQ_SNOOZE_BASE + slot,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val takeAction = NotificationCompat.Action.Builder(
            R.drawable.ic_stat_health_tracker,
            context.getString(R.string.stack_notif_action_take),
            markPi
        ).setShowsUserInterface(false).build()

        val snoozeAction = NotificationCompat.Action.Builder(
            R.drawable.ic_stat_health_tracker,
            context.getString(R.string.stack_notif_action_snooze_min, snoozeMinutes),
            snoozePi
        ).setShowsUserInterface(false).build()

        val publicPlaceholder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_health_tracker)
            .setContentTitle(title)
            .setContentText(context.getString(R.string.stack_notif_private_body))
            .build()

        val category = if (useAlarmVolume) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_health_tracker)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(category)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicPlaceholder)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setOngoing(isOngoing)
            .setAutoCancel(!isOngoing)
            .setContentIntent(openPi)
            .addAction(takeAction)
            .addAction(snoozeAction)

        if (showSkipAction) {
            val skipIntent = Intent(context, StackReminderReceiver::class.java).apply {
                action = StackReminderReceiver.ACTION_SKIP_SLOT
                putExtra(StackReminderReceiver.EXTRA_MINUTE_OF_DAY, slot)
                putExtra(StackReminderReceiver.EXTRA_NOTIF_ID, notifId)
            }
            val skipPi = PendingIntent.getBroadcast(
                context,
                REQ_SKIP_BASE + slot,
                skipIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val skipAction = NotificationCompat.Action.Builder(
                R.drawable.ic_stat_health_tracker,
                context.getString(R.string.stack_notif_action_skip),
                skipPi
            ).setShowsUserInterface(false).build()
            builder.addAction(skipAction)
        }

        if (silentUpdate) {
            builder.setSilent(true)
            builder.setOnlyAlertOnce(true)
        } else {
            builder.setOnlyAlertOnce(false)
            builder.setDefaults(NotificationCompat.DEFAULT_LIGHTS)
            // Cancel before notify so One UI 7 / Android 15 + watches trigger a fresh heads-up banner, sound, and vibration
            nm.cancel(notifId)
        }

        val notification = builder.build().apply {
            if (!silentUpdate && insistentRing) {
                flags = flags or Notification.FLAG_INSISTENT
            }
        }
        nm.notify(notifId, notification)
    }

    fun postTestNotification(
        context: Context,
        snoozeMinutes: Int,
        nagEnabled: Boolean,
        nagIntervalMin: Int,
        soundPreset: StackReminderSoundPreset = StackReminderPolicy.DEFAULT_SOUND_PRESET,
        useAlarmVolume: Boolean = StackReminderPolicy.DEFAULT_USE_ALARM_VOLUME,
        insistentRing: Boolean = StackReminderPolicy.DEFAULT_INSISTENT_RING
    ) {
        if (!hasNotificationPermission(context)) return
        val channelId = ensureChannel(context, soundPreset, useAlarmVolume)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val openPi = buildOpenStackPendingIntent(context, REQ_TEST_BASE)
        val takeLabel = context.getString(R.string.stack_notif_action_take)
        val snoozeLabel = context.getString(R.string.stack_notif_action_snooze_min, snoozeMinutes)
        val skipLabel = context.getString(R.string.stack_notif_action_skip)

        fun testActionPi(reqOffset: Int, label: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            REQ_TEST_BASE + reqOffset,
            Intent(context, StackReminderReceiver::class.java).apply {
                action = StackReminderReceiver.ACTION_TEST_ACTION
                putExtra(StackReminderReceiver.EXTRA_TEST_LABEL, label)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val takeTestAction = NotificationCompat.Action.Builder(
            R.drawable.ic_stat_health_tracker,
            takeLabel,
            testActionPi(1, takeLabel)
        ).setShowsUserInterface(false).build()

        val snoozeTestAction = NotificationCompat.Action.Builder(
            R.drawable.ic_stat_health_tracker,
            snoozeLabel,
            testActionPi(2, snoozeLabel)
        ).setShowsUserInterface(false).build()

        val skipTestAction = NotificationCompat.Action.Builder(
            R.drawable.ic_stat_health_tracker,
            skipLabel,
            testActionPi(3, skipLabel)
        ).setShowsUserInterface(false).build()

        val body = if (nagEnabled) {
            context.getString(R.string.stack_notif_test_body_active, nagIntervalMin)
        } else {
            context.getString(R.string.stack_notif_test_body)
        }

        val category = if (useAlarmVolume) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_health_tracker)
            .setContentTitle(context.getString(R.string.stack_notif_test_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(category)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_LIGHTS)
            .setOnlyAlertOnce(false)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setContentIntent(openPi)
            .addAction(takeTestAction)
            .addAction(snoozeTestAction)
            .addAction(skipTestAction)
            .setAutoCancel(true)
            .build()
            .apply {
                if (insistentRing) {
                    flags = flags or Notification.FLAG_INSISTENT
                }
            }

        nm.cancel(TEST_NOTIF_ID)
        nm.notify(TEST_NOTIF_ID, notification)
    }

    private fun formatUnitLabel(unit: SupplementUnit, isUk: Boolean): String = when (unit) {
        SupplementUnit.MG -> if (isUk) "мг" else "mg"
        SupplementUnit.G -> if (isUk) "г" else "g"
        SupplementUnit.MCG -> if (isUk) "мкг" else "mcg"
        SupplementUnit.IU -> if (isUk) "МО" else "IU"
        SupplementUnit.ML -> if (isUk) "мл" else "mL"
        SupplementUnit.CAPSULE -> if (isUk) "капс" else "caps"
        SupplementUnit.SCOOP -> if (isUk) "скуп" else "scoop"
    }
}
