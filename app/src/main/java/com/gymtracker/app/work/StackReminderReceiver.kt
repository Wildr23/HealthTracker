package com.gymtracker.app.work

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.gymtracker.app.data.db.SupplementDao
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.SupplementRepository
import com.gymtracker.app.domain.ActiveReminderStatus
import com.gymtracker.app.domain.ActiveStackReminderSession
import com.gymtracker.app.domain.StackDayClock
import com.gymtracker.app.domain.StackReminderPolicy
import com.gymtracker.app.domain.SupplementScheduleEngine
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.time.ZoneId
import javax.inject.Inject

@AndroidEntryPoint
class StackReminderReceiver : BroadcastReceiver() {

    @Inject
    lateinit var supplementDao: SupplementDao

    @Inject
    lateinit var supplementRepository: SupplementRepository

    @Inject
    lateinit var prefsRepo: UserPreferencesRepository

    @Inject
    lateinit var reminderScheduler: StackReminderScheduler

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeout(8_000L) {
                    when (intent.action) {
                        ACTION_FIRE_REMINDER -> {
                            try {
                                val minuteOfDay = intent.getIntExtra(EXTRA_MINUTE_OF_DAY, -1)
                                if (minuteOfDay >= 0) {
                                    handleReminder(context, minuteOfDay)
                                }
                            } finally {
                                runCatching {
                                    reminderScheduler.rescheduleAll(
                                        minLeadSeconds = 120L,
                                        restoreActiveSessions = false
                                    )
                                }
                            }
                        }
                        ACTION_FIRE_NAG -> {
                            val minuteOfDay = intent.getIntExtra(EXTRA_MINUTE_OF_DAY, -1)
                            if (minuteOfDay >= 0) {
                                handleNagReminder(context, minuteOfDay)
                            }
                        }
                        ACTION_FIRE_SNOOZE -> {
                            val minuteOfDay = intent.getIntExtra(EXTRA_MINUTE_OF_DAY, -1)
                            val itemIds = intent.getLongArrayExtra(EXTRA_ITEM_IDS) ?: LongArray(0)
                            val schedIds = intent.getLongArrayExtra(EXTRA_SCHEDULE_IDS) ?: LongArray(0)
                            if (minuteOfDay >= 0 && itemIds.isNotEmpty()) {
                                handleSnoozedReminder(context, minuteOfDay, itemIds, schedIds)
                            }
                        }
                        ACTION_MARK_TAKEN -> {
                            val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, -1)
                            val minuteOfDay = intent.getIntExtra(EXTRA_MINUTE_OF_DAY, -1)
                            if (notifId >= 0) {
                                context.getSystemService(NotificationManager::class.java)?.cancel(notifId)
                            }
                            if (minuteOfDay >= 0) {
                                reminderScheduler.cancelActiveSession(minuteOfDay)
                            }
                            val ids = intent.getLongArrayExtra(EXTRA_ITEM_IDS) ?: LongArray(0)
                            val schedIds = intent.getLongArrayExtra(EXTRA_SCHEDULE_IDS) ?: LongArray(0)
                            val zone = ZoneId.systemDefault()
                            val logicalToday = StackDayClock.logicalToday(zone)
                            val (dayStart, dayEnd) = StackDayClock.windowForLogicalDate(logicalToday, zone)
                            val todayLogs = supplementDao.observeLogsSince(dayStart).first()
                                .filter { it.deletedAt == null && it.takenAt.isBefore(dayEnd) }
                            val logScheduleMap = prefsRepo.getLogScheduleMapOnce()
                            val targets = ids.indices.mapNotNull { idx ->
                                val itemId = ids[idx]
                                val rawSched = schedIds.getOrNull(idx) ?: -1L
                                val schedId = rawSched.takeIf { it > 0L }
                                val alreadyLogged = todayLogs.any { log ->
                                    log.supplementId == itemId &&
                                        (schedId == null || logScheduleMap[log.id] == schedId)
                                }
                                if (alreadyLogged) null else (itemId to schedId)
                            }
                            if (targets.isNotEmpty()) {
                                runCatching { supplementRepository.logBatch(targets) }
                            }
                        }
                        ACTION_SNOOZE -> {
                            val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, -1)
                            if (notifId >= 0) {
                                context.getSystemService(NotificationManager::class.java)?.cancel(notifId)
                            }
                            val ids = intent.getLongArrayExtra(EXTRA_ITEM_IDS) ?: LongArray(0)
                            val schedIds = intent.getLongArrayExtra(EXTRA_SCHEDULE_IDS) ?: LongArray(0)
                            val minuteOfDay = intent.getIntExtra(EXTRA_MINUTE_OF_DAY, -1)
                            if (minuteOfDay >= 0 && ids.isNotEmpty()) {
                                reminderScheduler.snoozeActiveSession(
                                    minuteOfDay = minuteOfDay,
                                    itemIds = ids.toList(),
                                    scheduleIds = schedIds.toList()
                                )
                            }
                        }
                        ACTION_SKIP_SLOT -> {
                            val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, -1)
                            val minuteOfDay = intent.getIntExtra(EXTRA_MINUTE_OF_DAY, -1)
                            if (notifId >= 0) {
                                context.getSystemService(NotificationManager::class.java)?.cancel(notifId)
                            }
                            if (minuteOfDay >= 0) {
                                reminderScheduler.cancelActiveSession(minuteOfDay)
                            }
                        }
                        ACTION_TEST_REMINDER -> {
                            val prefs = prefsRepo.getOnce()
                            StackReminderNotifier.postTestNotification(
                                context = context,
                                snoozeMinutes = prefs.stackReminderSnoozeMin,
                                nagEnabled = prefs.stackReminderNagEnabled,
                                nagIntervalMin = prefs.stackReminderNagIntervalMin,
                                soundPreset = prefs.stackReminderSoundPreset,
                                useAlarmVolume = prefs.stackReminderUseAlarmVolume,
                                insistentRing = prefs.stackReminderInsistentRing
                            )
                        }
                        ACTION_TEST_ACTION -> {
                            val label = intent.getStringExtra(EXTRA_TEST_LABEL).orEmpty()
                            context.getSystemService(NotificationManager::class.java)
                                ?.cancel(StackReminderNotifier.TEST_NOTIF_ID)
                            Handler(Looper.getMainLooper()).post {
                                Toast.makeText(context.applicationContext, "OK: $label", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handleReminder(context: Context, minuteOfDay: Int) {
        val slot = StackReminderNotifier.normalizeSlot(minuteOfDay)
        val prefs = prefsRepo.getOnce()
        if (!prefs.stackRemindersEnabled || !StackReminderNotifier.hasNotificationPermission(context)) return

        reminderScheduler.cancelNagAlarm(slot)
        reminderScheduler.cancelSnoozeAlarm(slot)

        val zone = ZoneId.systemDefault()
        val today = StackDayClock.logicalToday(zone)
        val (todayStart, todayEnd) = StackDayClock.windowForLogicalDate(today, zone)
        val bedtimeMin = ((prefs.bedtimeMinutesOfDay % 1440) + 1440) % 1440

        val stack = supplementDao.getActiveWithSchedulesOnce()
            .filter { it.item.notes != SupplementRepository.QUICK_CAFFEINE_TAG }
        val todayLogs = supplementDao.observeLogsSince(todayStart).first()
            .filter { it.deletedAt == null && it.takenAt.isBefore(todayEnd) }
        val logScheduleMap = prefsRepo.getLogScheduleMapOnce()

        val duePairs = mutableListOf<Pair<SupplementItemEntity, SupplementScheduleEntity>>()
        for (sw in stack) {
            if (!SupplementScheduleEngine.isCycleActiveOnDate(sw.item, today)) continue
            val doses = SupplementScheduleEngine.matchTodayDoses(
                sw = sw,
                todayLogs = todayLogs,
                logScheduleMap = logScheduleMap,
                today = today,
                bedtimeMinutesOfDay = bedtimeMin,
                zoneId = zone
            )
            for (dose in doses) {
                if (dose.matchedLog != null) continue
                val sched = dose.schedule ?: continue
                if (SupplementScheduleEngine.targetMinuteOfDay(sched, bedtimeMin) == slot) {
                    duePairs += sw.item to sched
                }
            }
        }

        if (duePairs.isEmpty()) {
            reminderScheduler.cancelActiveSession(slot)
            return
        }

        val nowMs = System.currentTimeMillis()
        if (prefs.stackReminderNagEnabled) {
            val nextTriggerMs = StackReminderPolicy.nextNagTriggerEpochMs(nowMs, prefs.stackReminderNagIntervalMin)
            val session = ActiveStackReminderSession(
                minuteOfDay = slot,
                logicalDateIso = today.toString(),
                itemIds = duePairs.map { it.first.id },
                scheduleIds = duePairs.map { it.second.id },
                status = ActiveReminderStatus.NAGGING,
                nagCount = 1,
                firstFiredEpochMs = nowMs,
                nextTriggerEpochMs = nextTriggerMs
            )
            prefsRepo.upsertActiveStackReminder(session)
            reminderScheduler.scheduleNagAt(slot, nextTriggerMs)
        } else {
            prefsRepo.removeActiveStackReminder(slot)
        }

        StackReminderNotifier.postStackNotification(
            context = context,
            minuteOfDay = slot,
            duePairs = duePairs,
            nagCount = 1,
            elapsedMinutes = 0,
            isFinalPing = false,
            isOngoing = prefs.stackReminderNagEnabled,
            snoozeMinutes = prefs.stackReminderSnoozeMin,
            showSkipAction = prefs.stackReminderNagEnabled,
            soundPreset = prefs.stackReminderSoundPreset,
            useAlarmVolume = prefs.stackReminderUseAlarmVolume,
            insistentRing = prefs.stackReminderInsistentRing
        )
    }

    private suspend fun handleNagReminder(context: Context, minuteOfDay: Int) {
        val slot = StackReminderNotifier.normalizeSlot(minuteOfDay)
        val prefs = prefsRepo.getOnce()
        if (!prefs.stackRemindersEnabled || !prefs.stackReminderNagEnabled ||
            !StackReminderNotifier.hasNotificationPermission(context)
        ) {
            reminderScheduler.cancelActiveSession(slot)
            return
        }

        val zone = ZoneId.systemDefault()
        val today = StackDayClock.logicalToday(zone)
        val session = prefs.activeStackReminders[slot]
        if (session == null ||
            session.logicalDateIso != today.toString() ||
            session.status != ActiveReminderStatus.NAGGING
        ) {
            reminderScheduler.cancelNagAlarm(slot)
            return
        }

        val bedtimeMin = ((prefs.bedtimeMinutesOfDay % 1440) + 1440) % 1440
        val remaining = reminderScheduler.findRemainingUnloggedForSession(
            itemIds = session.itemIds,
            scheduleIds = session.scheduleIds,
            today = today,
            bedtimeMin = bedtimeMin,
            zone = zone
        )
        if (remaining.isEmpty()) {
            reminderScheduler.cancelActiveSession(slot)
            return
        }

        val nowMs = System.currentTimeMillis()
        val intervalMin = prefs.stackReminderNagIntervalMin
        val maxMin = prefs.stackReminderNagMaxMin
        val nextNagCount = session.nagCount + 1
        val isFinal = StackReminderPolicy.isFinalPing(nextNagCount, intervalMin, maxMin)
        val elapsedMin = StackReminderPolicy.elapsedMinutes(
            firstFiredEpochMs = session.firstFiredEpochMs,
            nowEpochMs = nowMs,
            nagCount = nextNagCount,
            intervalMinutes = intervalMin
        )

        if (!isFinal) {
            val nextTriggerMs = StackReminderPolicy.nextNagTriggerEpochMs(nowMs, intervalMin)
            val updated = session.copy(
                itemIds = remaining.map { it.first.id },
                scheduleIds = remaining.map { it.second.id },
                nagCount = nextNagCount,
                nextTriggerEpochMs = nextTriggerMs
            )
            prefsRepo.upsertActiveStackReminder(updated)
            reminderScheduler.scheduleNagAt(slot, nextTriggerMs)
        } else {
            reminderScheduler.cancelNagAlarm(slot)
            prefsRepo.removeActiveStackReminder(slot)
        }

        StackReminderNotifier.postStackNotification(
            context = context,
            minuteOfDay = slot,
            duePairs = remaining,
            nagCount = nextNagCount,
            elapsedMinutes = elapsedMin,
            isFinalPing = isFinal,
            isOngoing = !isFinal,
            snoozeMinutes = prefs.stackReminderSnoozeMin,
            showSkipAction = !isFinal,
            soundPreset = prefs.stackReminderSoundPreset,
            useAlarmVolume = prefs.stackReminderUseAlarmVolume,
            insistentRing = prefs.stackReminderInsistentRing
        )
    }

    private suspend fun handleSnoozedReminder(
        context: Context,
        minuteOfDay: Int,
        itemIds: LongArray,
        schedIds: LongArray
    ) {
        val slot = StackReminderNotifier.normalizeSlot(minuteOfDay)
        val prefs = prefsRepo.getOnce()
        if (!prefs.stackRemindersEnabled || !StackReminderNotifier.hasNotificationPermission(context)) return

        val zone = ZoneId.systemDefault()
        val today = StackDayClock.logicalToday(zone)
        val bedtimeMin = ((prefs.bedtimeMinutesOfDay % 1440) + 1440) % 1440

        val remaining = reminderScheduler.findRemainingUnloggedForSession(
            itemIds = itemIds.toList(),
            scheduleIds = schedIds.toList(),
            today = today,
            bedtimeMin = bedtimeMin,
            zone = zone
        )
        if (remaining.isEmpty()) {
            reminderScheduler.cancelActiveSession(slot)
            return
        }

        val nowMs = System.currentTimeMillis()
        if (prefs.stackReminderNagEnabled) {
            val nextTriggerMs = StackReminderPolicy.nextNagTriggerEpochMs(nowMs, prefs.stackReminderNagIntervalMin)
            val session = ActiveStackReminderSession(
                minuteOfDay = slot,
                logicalDateIso = today.toString(),
                itemIds = remaining.map { it.first.id },
                scheduleIds = remaining.map { it.second.id },
                status = ActiveReminderStatus.NAGGING,
                nagCount = 1,
                firstFiredEpochMs = nowMs,
                nextTriggerEpochMs = nextTriggerMs
            )
            prefsRepo.upsertActiveStackReminder(session)
            reminderScheduler.scheduleNagAt(slot, nextTriggerMs)
        } else {
            prefsRepo.removeActiveStackReminder(slot)
        }

        StackReminderNotifier.postStackNotification(
            context = context,
            minuteOfDay = slot,
            duePairs = remaining,
            nagCount = 1,
            elapsedMinutes = 0,
            isFinalPing = false,
            isOngoing = prefs.stackReminderNagEnabled,
            snoozeMinutes = prefs.stackReminderSnoozeMin,
            showSkipAction = prefs.stackReminderNagEnabled,
            soundPreset = prefs.stackReminderSoundPreset,
            useAlarmVolume = prefs.stackReminderUseAlarmVolume,
            insistentRing = prefs.stackReminderInsistentRing
        )
    }

    companion object {
        const val CHANNEL_ID = StackReminderNotifier.CHANNEL_ID
        const val ACTION_FIRE_REMINDER = "com.gymtracker.app.ACTION_STACK_REMINDER"
        const val ACTION_FIRE_NAG = "com.gymtracker.app.ACTION_STACK_NAG"
        const val ACTION_FIRE_SNOOZE = "com.gymtracker.app.ACTION_STACK_SNOOZE"
        const val ACTION_MARK_TAKEN = "com.gymtracker.app.ACTION_STACK_MARK_TAKEN"
        const val ACTION_SNOOZE = "com.gymtracker.app.ACTION_STACK_SNOOZE_ACTION"
        const val ACTION_SKIP_SLOT = "com.gymtracker.app.ACTION_STACK_SKIP_SLOT"
        const val ACTION_TEST_REMINDER = "com.gymtracker.app.ACTION_STACK_TEST_REMINDER"
        const val ACTION_TEST_ACTION = "com.gymtracker.app.ACTION_STACK_TEST_ACTION"
        const val EXTRA_MINUTE_OF_DAY = "minute_of_day"
        const val EXTRA_ITEM_IDS = "item_ids"
        const val EXTRA_SCHEDULE_IDS = "schedule_ids"
        const val EXTRA_NOTIF_ID = "notif_id"
        const val EXTRA_TEST_LABEL = "test_label"
    }
}
