package com.gymtracker.app.work

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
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
import com.gymtracker.app.widget.WidgetRefresher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

data class NextReminderInfo(
    val triggerAt: ZonedDateTime,
    val itemNamesUk: List<String>,
    val itemNamesEn: List<String>,
    val exactAlarmGranted: Boolean
)

@Singleton
class StackReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val supplementDao: SupplementDao,
    private val prefsRepo: UserPreferencesRepository
) {

    fun canScheduleExactAlarms(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return alarmManager.canScheduleExactAlarms()
    }

    suspend fun rescheduleAll(
        minLeadSeconds: Long = 15L,
        restoreActiveSessions: Boolean = true
    ) = withContext(Dispatchers.IO) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return@withContext
        val prefs = prefsRepo.getOnce()

        for (slotIdx in 0 until MAX_SLOTS) {
            val cancelIntent = Intent(context, StackReminderReceiver::class.java).apply {
                action = StackReminderReceiver.ACTION_FIRE_REMINDER
            }
            val pi = PendingIntent.getBroadcast(
                context,
                BASE_REQ_CODE + slotIdx,
                cancelIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }

        if (!prefs.stackRemindersEnabled) {
            if (restoreActiveSessions && prefs.activeStackReminders.isNotEmpty()) {
                prefs.activeStackReminders.keys.forEach { slot ->
                    cancelNagAlarm(slot)
                    cancelSnoozeAlarm(slot)
                    StackReminderNotifier.cancelSlotNotification(context, slot)
                }
                prefsRepo.clearActiveStackReminders()
            }
            return@withContext
        }

        val stack = supplementDao.getActiveWithSchedulesOnce()
            .filter { it.item.notes != SupplementRepository.QUICK_CAFFEINE_TAG }
        val bedtimeMin = ((prefs.bedtimeMinutesOfDay % 1440) + 1440) % 1440

        val today = ZonedDateTime.now().toLocalDate()
        val targetsByMin = linkedMapOf<Int, Int>()
        for (sw in stack) {
            if (sw.item.endDate != null && today.isAfter(sw.item.endDate)) continue
            val activeSchedules = sw.schedules.filter { it.enabled && it.deletedAt == null }
            for (s in activeSchedules) {
                val minOfDay = SupplementScheduleEngine.targetMinuteOfDay(s, bedtimeMin) ?: continue
                targetsByMin[minOfDay] = (targetsByMin[minOfDay] ?: 0) or s.daysOfWeekMask
            }
        }

        val now = ZonedDateTime.now()
        val exact = canScheduleExactAlarms()
        targetsByMin.entries
            .sortedBy { it.key }
            .take(MAX_SLOTS)
            .forEachIndexed { idx, (minOfDay, mask) ->
                val triggerAt = nextTriggerAfter(now, minOfDay, mask, minLeadSeconds) ?: return@forEachIndexed
                val intent = Intent(context, StackReminderReceiver::class.java).apply {
                    action = StackReminderReceiver.ACTION_FIRE_REMINDER
                    putExtra(StackReminderReceiver.EXTRA_MINUTE_OF_DAY, minOfDay)
                }
                val pi = PendingIntent.getBroadcast(
                    context,
                    BASE_REQ_CODE + idx,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val triggerMs = triggerAt.toInstant().toEpochMilli()
                runCatching {
                    if (exact) {
                        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
                    } else {
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
                    }
                }
            }

        if (restoreActiveSessions) {
            restoreSurvivingSessionsAfterReschedule()
        }
    }

    private suspend fun restoreSurvivingSessionsAfterReschedule() {
        reconcileActiveReminders()
        val prefs = prefsRepo.getOnce()
        if (!prefs.stackRemindersEnabled || prefs.activeStackReminders.isEmpty()) return

        val nowMs = System.currentTimeMillis()
        val updated = prefs.activeStackReminders.toMutableMap()
        var mapChanged = false

        for ((slot, session) in prefs.activeStackReminders) {
            val safeTriggerMs = maxOf(session.nextTriggerEpochMs, nowMs + 15_000L)
            when (session.status) {
                ActiveReminderStatus.NAGGING -> {
                    if (prefs.stackReminderNagEnabled) {
                        scheduleNagAt(slot, safeTriggerMs)
                    } else {
                        cancelNagAlarm(slot)
                        StackReminderNotifier.cancelSlotNotification(context, slot)
                        updated.remove(slot)
                        mapChanged = true
                    }
                }
                ActiveReminderStatus.SNOOZED -> {
                    scheduleSnoozeAt(
                        minuteOfDay = slot,
                        itemIds = session.itemIds.toLongArray(),
                        scheduleIds = session.scheduleIds.toLongArray(),
                        triggerMs = safeTriggerMs
                    )
                }
            }
        }

        if (mapChanged) {
            prefsRepo.replaceActiveStackReminders(updated)
        }
    }

    suspend fun getNextScheduledReminder(): NextReminderInfo? = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.getOnce()
        if (!prefs.stackRemindersEnabled) return@withContext null
        val stack = supplementDao.getActiveWithSchedulesOnce()
            .filter { it.item.notes != SupplementRepository.QUICK_CAFFEINE_TAG }
        val bedtimeMin = ((prefs.bedtimeMinutesOfDay % 1440) + 1440) % 1440
        val now = ZonedDateTime.now()

        val slotNamesUk = linkedMapOf<Int, MutableList<String>>()
        val slotNamesEn = linkedMapOf<Int, MutableList<String>>()
        val slotMasks = linkedMapOf<Int, Int>()

        val today = ZonedDateTime.now().toLocalDate()
        for (sw in stack) {
            if (sw.item.endDate != null && today.isAfter(sw.item.endDate)) continue
            val activeSchedules = sw.schedules.filter { it.enabled && it.deletedAt == null }
            for (s in activeSchedules) {
                val minOfDay = SupplementScheduleEngine.targetMinuteOfDay(s, bedtimeMin) ?: continue
                slotMasks[minOfDay] = (slotMasks[minOfDay] ?: 0) or s.daysOfWeekMask
                val ukList = slotNamesUk.getOrPut(minOfDay) { mutableListOf() }
                if (sw.item.nameUk !in ukList) ukList += sw.item.nameUk
                val enList = slotNamesEn.getOrPut(minOfDay) { mutableListOf() }
                if (sw.item.nameEn !in enList) enList += sw.item.nameEn
            }
        }

        val candidates = slotMasks.entries.mapNotNull { (minOfDay, mask) ->
            val triggerAt = nextTriggerAfter(now, minOfDay, mask, 15L) ?: return@mapNotNull null
            NextReminderInfo(
                triggerAt = triggerAt,
                itemNamesUk = slotNamesUk[minOfDay].orEmpty(),
                itemNamesEn = slotNamesEn[minOfDay].orEmpty(),
                exactAlarmGranted = canScheduleExactAlarms()
            )
        }
        candidates.minByOrNull { it.triggerAt }
    }

    fun scheduleNagAt(minuteOfDay: Int, triggerMs: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val slot = StackReminderNotifier.normalizeSlot(minuteOfDay)
        val intent = Intent(context, StackReminderReceiver::class.java).apply {
            action = StackReminderReceiver.ACTION_FIRE_NAG
            putExtra(StackReminderReceiver.EXTRA_MINUTE_OF_DAY, slot)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            NAG_REQ_CODE_BASE + slot,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            if (canScheduleExactAlarms()) {
                val showPi = StackReminderNotifier.buildOpenStackPendingIntent(
                    context,
                    StackReminderNotifier.REQ_ALARM_SHOW_BASE + slot
                )
                alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerMs, showPi), pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            }
        }
    }

    fun cancelNagAlarm(minuteOfDay: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val slot = StackReminderNotifier.normalizeSlot(minuteOfDay)
        val intent = Intent(context, StackReminderReceiver::class.java).apply {
            action = StackReminderReceiver.ACTION_FIRE_NAG
        }
        val pi = PendingIntent.getBroadcast(
            context,
            NAG_REQ_CODE_BASE + slot,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    fun scheduleSnooze(
        minuteOfDay: Int,
        itemIds: LongArray,
        scheduleIds: LongArray,
        delayMinutes: Int = 30
    ) {
        val triggerMs = ZonedDateTime.now().plusMinutes(delayMinutes.toLong()).toInstant().toEpochMilli()
        scheduleSnoozeAt(minuteOfDay, itemIds, scheduleIds, triggerMs)
    }

    fun scheduleSnoozeAt(
        minuteOfDay: Int,
        itemIds: LongArray,
        scheduleIds: LongArray,
        triggerMs: Long
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val slot = StackReminderNotifier.normalizeSlot(minuteOfDay)
        cancelNagAlarm(slot)
        val intent = Intent(context, StackReminderReceiver::class.java).apply {
            action = StackReminderReceiver.ACTION_FIRE_SNOOZE
            putExtra(StackReminderReceiver.EXTRA_MINUTE_OF_DAY, slot)
            putExtra(StackReminderReceiver.EXTRA_ITEM_IDS, itemIds)
            putExtra(StackReminderReceiver.EXTRA_SCHEDULE_IDS, scheduleIds)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            SNOOZE_REQ_CODE_BASE + slot,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            if (canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            }
        }
    }

    fun cancelSnoozeAlarm(minuteOfDay: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val slot = StackReminderNotifier.normalizeSlot(minuteOfDay)
        val intent = Intent(context, StackReminderReceiver::class.java).apply {
            action = StackReminderReceiver.ACTION_FIRE_SNOOZE
        }
        val pi = PendingIntent.getBroadcast(
            context,
            SNOOZE_REQ_CODE_BASE + slot,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    suspend fun cancelActiveSession(minuteOfDay: Int) = withContext(Dispatchers.IO) {
        val slot = StackReminderNotifier.normalizeSlot(minuteOfDay)
        cancelNagAlarm(slot)
        cancelSnoozeAlarm(slot)
        StackReminderNotifier.cancelSlotNotification(context, slot)
        prefsRepo.removeActiveStackReminder(slot)
    }

    suspend fun snoozeActiveSession(
        minuteOfDay: Int,
        itemIds: List<Long>? = null,
        scheduleIds: List<Long>? = null
    ) = withContext(Dispatchers.IO) {
        val slot = StackReminderNotifier.normalizeSlot(minuteOfDay)
        val prefs = prefsRepo.getOnce()
        val existing = prefs.activeStackReminders[slot]
        val resolvedItemIds = itemIds?.takeIf { it.isNotEmpty() } ?: existing?.itemIds.orEmpty()
        val resolvedSchedIds = scheduleIds?.takeIf { it.isNotEmpty() } ?: existing?.scheduleIds.orEmpty()

        StackReminderNotifier.cancelSlotNotification(context, slot)
        cancelNagAlarm(slot)

        if (resolvedItemIds.isEmpty()) {
            prefsRepo.removeActiveStackReminder(slot)
            return@withContext
        }

        val nowMs = System.currentTimeMillis()
        val snoozeMin = prefs.stackReminderSnoozeMin
        val nextTriggerMs = StackReminderPolicy.nextSnoozeTriggerEpochMs(nowMs, snoozeMin)
        val zone = ZoneId.systemDefault()
        val todayIso = StackDayClock.logicalToday(zone).toString()

        val snoozedSession = ActiveStackReminderSession(
            minuteOfDay = slot,
            logicalDateIso = existing?.logicalDateIso ?: todayIso,
            itemIds = resolvedItemIds,
            scheduleIds = resolvedSchedIds,
            status = ActiveReminderStatus.SNOOZED,
            nagCount = existing?.nagCount ?: 1,
            firstFiredEpochMs = existing?.firstFiredEpochMs ?: nowMs,
            nextTriggerEpochMs = nextTriggerMs
        )
        prefsRepo.upsertActiveStackReminder(snoozedSession)
        scheduleSnoozeAt(slot, resolvedItemIds.toLongArray(), resolvedSchedIds.toLongArray(), nextTriggerMs)
    }

    suspend fun findRemainingUnloggedForSession(
        itemIds: List<Long>,
        scheduleIds: List<Long>,
        today: LocalDate,
        bedtimeMin: Int,
        zone: ZoneId
    ): List<Pair<SupplementItemEntity, SupplementScheduleEntity>> = withContext(Dispatchers.IO) {
        if (itemIds.isEmpty()) return@withContext emptyList()
        val (todayStart, todayEnd) = StackDayClock.windowForLogicalDate(today, zone)
        val stackById = supplementDao.getActiveWithSchedulesOnce()
            .filter { it.item.notes != SupplementRepository.QUICK_CAFFEINE_TAG }
            .associateBy { it.item.id }
        val todayLogs = supplementDao.observeLogsSince(todayStart).first()
            .filter { it.deletedAt == null && it.takenAt.isBefore(todayEnd) }
        val logScheduleMap = prefsRepo.getLogScheduleMapOnce()

        val remaining = mutableListOf<Pair<SupplementItemEntity, SupplementScheduleEntity>>()
        for (idx in itemIds.indices) {
            val sw = stackById[itemIds[idx]] ?: continue
            if (!SupplementScheduleEngine.isCycleActiveOnDate(sw.item, today)) continue
            val targetSchedId = scheduleIds.getOrNull(idx) ?: continue
            val doses = SupplementScheduleEngine.matchTodayDoses(
                sw = sw,
                todayLogs = todayLogs,
                logScheduleMap = logScheduleMap,
                today = today,
                bedtimeMinutesOfDay = bedtimeMin,
                zoneId = zone
            )
            val match = doses.firstOrNull { it.schedule?.id == targetSchedId && it.matchedLog == null }
            val sched = match?.schedule ?: continue
            remaining += sw.item to sched
        }
        remaining
    }

    suspend fun reconcileActiveReminders() = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.getOnce()
        if (prefs.activeStackReminders.isEmpty()) return@withContext

        val zone = ZoneId.systemDefault()
        val logicalToday = StackDayClock.logicalToday(zone)
        val todayIso = logicalToday.toString()
        val bedtimeMin = ((prefs.bedtimeMinutesOfDay % 1440) + 1440) % 1440
        val nowMs = System.currentTimeMillis()

        val updated = linkedMapOf<Int, ActiveStackReminderSession>()
        var changed = false

        for ((slot, session) in prefs.activeStackReminders) {
            if (!prefs.stackRemindersEnabled || session.logicalDateIso != todayIso) {
                cancelNagAlarm(slot)
                cancelSnoozeAlarm(slot)
                StackReminderNotifier.cancelSlotNotification(context, slot)
                changed = true
                continue
            }

            val remaining = findRemainingUnloggedForSession(
                itemIds = session.itemIds,
                scheduleIds = session.scheduleIds,
                today = logicalToday,
                bedtimeMin = bedtimeMin,
                zone = zone
            )
            if (remaining.isEmpty()) {
                cancelNagAlarm(slot)
                cancelSnoozeAlarm(slot)
                StackReminderNotifier.cancelSlotNotification(context, slot)
                changed = true
                continue
            }

            val newItemIds = remaining.map { it.first.id }
            val newSchedIds = remaining.map { it.second.id }
            if (newItemIds != session.itemIds || newSchedIds != session.scheduleIds) {
                val shrunk = session.copy(itemIds = newItemIds, scheduleIds = newSchedIds)
                updated[slot] = shrunk
                changed = true
                if (shrunk.status == ActiveReminderStatus.NAGGING) {
                    val elapsedMin = StackReminderPolicy.elapsedMinutes(
                        firstFiredEpochMs = shrunk.firstFiredEpochMs,
                        nowEpochMs = nowMs,
                        nagCount = shrunk.nagCount,
                        intervalMinutes = prefs.stackReminderNagIntervalMin
                    )
                    StackReminderNotifier.postStackNotification(
                        context = context,
                        minuteOfDay = slot,
                        duePairs = remaining,
                        nagCount = shrunk.nagCount,
                        elapsedMinutes = elapsedMin,
                        isFinalPing = false,
                        isOngoing = prefs.stackReminderNagEnabled,
                        snoozeMinutes = prefs.stackReminderSnoozeMin,
                        showSkipAction = prefs.stackReminderNagEnabled,
                        silentUpdate = true,
                        soundPreset = prefs.stackReminderSoundPreset,
                        useAlarmVolume = prefs.stackReminderUseAlarmVolume,
                        insistentRing = false
                    )
                }
            } else {
                updated[slot] = session
            }
        }

        if (changed) {
            prefsRepo.replaceActiveStackReminders(updated)
        }
    }

    fun scheduleTestReminderIn5Sec(): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        val triggerMs = System.currentTimeMillis() + 5_000L
        val intent = Intent(context, StackReminderReceiver::class.java).apply {
            action = StackReminderReceiver.ACTION_TEST_REMINDER
        }
        val pi = PendingIntent.getBroadcast(
            context,
            TEST_REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return runCatching {
            if (canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            }
            true
        }.getOrDefault(false)
    }

    private fun nextTriggerAfter(
        now: ZonedDateTime,
        minuteOfDay: Int,
        daysMask: Int,
        minLeadSeconds: Long
    ): ZonedDateTime? {
        val time = LocalTime.of((minuteOfDay / 60).coerceIn(0, 23), (minuteOfDay % 60).coerceIn(0, 59))
        for (dayOffset in 0L..7L) {
            val candidateDate = now.toLocalDate().plusDays(dayOffset)
            val dayBit = 1 shl (candidateDate.dayOfWeek.value - DayOfWeek.MONDAY.value)
            if (daysMask != 0 && (daysMask and dayBit) == 0) continue
            val candidate = ZonedDateTime.of(candidateDate, time, now.zone)
            if (candidate.isAfter(now.plusSeconds(minLeadSeconds))) {
                return candidate
            }
        }
        return null
    }

    fun notifyStackChanged() {
        WidgetRefresher.refreshAll(context)
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    companion object {
        private const val BASE_REQ_CODE = 7100
        private const val MAX_SLOTS = 16
        private const val NAG_REQ_CODE_BASE = 10_000
        private const val SNOOZE_REQ_CODE_BASE = 12_000
        private const val TEST_REQ_CODE = 7999
    }
}
