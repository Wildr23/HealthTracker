package com.gymtracker.app.domain

import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementLogEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.db.SupplementTrigger
import com.gymtracker.app.data.db.SupplementWithSchedules
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

enum class StackTimeSlot {
    MORNING,
    AFTERNOON,
    WORKOUT,
    EVENING,
    BEDTIME,
    ANYTIME
}

sealed interface CyclePhase {
    data object None : CyclePhase
    data class On(val dayIndex: Int, val totalDays: Int) : CyclePhase
    data class Off(val dayIndex: Int, val totalDays: Int) : CyclePhase
    data class Completed(val endDate: LocalDate) : CyclePhase
}

data class DoseMatchResult(
    val schedule: SupplementScheduleEntity?,
    val slot: StackTimeSlot,
    val matchedLog: SupplementLogEntity?
)

data class DailyDoseMatchSplit(
    val required: List<DoseMatchResult>,
    val optionalWorkout: List<DoseMatchResult>
)

object SupplementScheduleEngine {

    fun computeCycleStatus(item: SupplementItemEntity, today: LocalDate): CyclePhase {
        val end = item.endDate
        if (end != null && today.isAfter(end)) {
            return CyclePhase.Completed(end)
        }
        val onDays = item.cycleDaysOn
        val offDays = item.cycleDaysOff
        if (onDays != null && offDays != null && onDays > 0 && offDays > 0) {
            val start = item.cycleStartDate ?: today
            val period = onDays + offDays
            val daysSince = ChronoUnit.DAYS.between(start, today)
            val mod = ((daysSince % period) + period) % period
            return if (mod < onDays) {
                CyclePhase.On(dayIndex = (mod + 1).toInt(), totalDays = onDays)
            } else {
                CyclePhase.Off(dayIndex = (mod - onDays + 1).toInt(), totalDays = offDays)
            }
        }
        if (end != null) {
            val start = item.cycleStartDate ?: today
            val totalDays = (ChronoUnit.DAYS.between(start, end).toInt() + 1).coerceAtLeast(1)
            val dayIdx = (ChronoUnit.DAYS.between(start, today).toInt() + 1).coerceIn(1, totalDays)
            return CyclePhase.On(dayIndex = dayIdx, totalDays = totalDays)
        }
        return CyclePhase.None
    }

    fun isCycleActiveOnDate(item: SupplementItemEntity, date: LocalDate): Boolean {
        val st = computeCycleStatus(item, date)
        return st !is CyclePhase.Off && st !is CyclePhase.Completed
    }

    fun isWorkoutDayOnly(schedule: SupplementScheduleEntity): Boolean =
        schedule.onlyOnWorkoutDays ||
            schedule.triggerType == SupplementTrigger.BEFORE_WORKOUT ||
            schedule.triggerType == SupplementTrigger.AFTER_WORKOUT

    fun isScheduleDueOnDate(
        schedule: SupplementScheduleEntity,
        date: LocalDate,
        isWorkoutDay: Boolean = true
    ): Boolean {
        if (!schedule.enabled || schedule.deletedAt != null) return false
        if (isWorkoutDayOnly(schedule) && !isWorkoutDay) return false
        val dayBit = 1 shl (date.dayOfWeek.value - 1)
        return schedule.daysOfWeekMask == 0 || (schedule.daysOfWeekMask and dayBit) != 0
    }

    fun isScheduledForDate(
        schedules: List<SupplementScheduleEntity>,
        date: LocalDate,
        isWorkoutDay: Boolean = true
    ): Boolean {
        val active = schedules.filter { it.enabled && it.deletedAt == null }
        if (active.isEmpty()) return false
        return active.any { isScheduleDueOnDate(it, date, isWorkoutDay) }
    }

    fun activeSchedulesForDate(
        schedules: List<SupplementScheduleEntity>,
        date: LocalDate,
        isWorkoutDay: Boolean = true
    ): List<SupplementScheduleEntity> {
        return schedules
            .filter { isScheduleDueOnDate(it, date, isWorkoutDay) }
            .sortedBy { scheduleSortKey(it) }
    }

    fun optionalWorkoutSchedulesForDate(
        schedules: List<SupplementScheduleEntity>,
        date: LocalDate,
        isWorkoutDay: Boolean
    ): List<SupplementScheduleEntity> {
        if (isWorkoutDay) return emptyList()
        val dayBit = 1 shl (date.dayOfWeek.value - 1)
        return schedules
            .filter { s ->
                s.enabled &&
                    s.deletedAt == null &&
                    isWorkoutDayOnly(s) &&
                    (s.daysOfWeekMask == 0 || (s.daysOfWeekMask and dayBit) != 0)
            }
            .sortedBy { scheduleSortKey(it) }
    }

    private fun scheduleSortKey(schedule: SupplementScheduleEntity): Int {
        val slotOrder = when (slotForSchedule(schedule)) {
            StackTimeSlot.MORNING -> 0
            StackTimeSlot.AFTERNOON -> 1
            StackTimeSlot.WORKOUT -> 2
            StackTimeSlot.EVENING -> 3
            StackTimeSlot.BEDTIME -> 4
            StackTimeSlot.ANYTIME -> 5
        }
        val min = when (schedule.triggerType) {
            SupplementTrigger.BEFORE_WORKOUT -> 1500
            SupplementTrigger.AFTER_WORKOUT -> 1560
            SupplementTrigger.BEDTIME -> schedule.timeOfDay?.let { it.hour * 60 + it.minute } ?: 1400
            SupplementTrigger.WITH_MEAL -> schedule.timeOfDay?.let { it.hour * 60 + it.minute } ?: (9 * 60)
            SupplementTrigger.FIXED_TIME -> schedule.timeOfDay?.let { it.hour * 60 + it.minute } ?: (14 * 60)
        }
        return slotOrder * 2000 + min
    }

    fun slotForSchedule(schedule: SupplementScheduleEntity): StackTimeSlot {
        return when (schedule.triggerType) {
            SupplementTrigger.BEDTIME -> StackTimeSlot.BEDTIME
            SupplementTrigger.BEFORE_WORKOUT,
            SupplementTrigger.AFTER_WORKOUT -> StackTimeSlot.WORKOUT
            SupplementTrigger.WITH_MEAL -> {
                val t = schedule.timeOfDay
                when {
                    t == null || t.isBefore(LocalTime.NOON) -> StackTimeSlot.MORNING
                    t.isBefore(LocalTime.of(17, 0)) -> StackTimeSlot.AFTERNOON
                    t.isBefore(LocalTime.of(22, 0)) -> StackTimeSlot.EVENING
                    else -> StackTimeSlot.BEDTIME
                }
            }
            SupplementTrigger.FIXED_TIME -> {
                val t = schedule.timeOfDay
                when {
                    t == null -> StackTimeSlot.AFTERNOON
                    t.isBefore(LocalTime.NOON) -> StackTimeSlot.MORNING
                    t.isBefore(LocalTime.of(17, 0)) -> StackTimeSlot.AFTERNOON
                    t.isBefore(LocalTime.of(22, 0)) -> StackTimeSlot.EVENING
                    else -> StackTimeSlot.BEDTIME
                }
            }
        }
    }

    fun slotFor(schedules: List<SupplementScheduleEntity>, item: SupplementItemEntity): StackTimeSlot {
        val active = schedules.filter { it.enabled && it.deletedAt == null }
        val primary = active.firstOrNull() ?: return StackTimeSlot.ANYTIME
        return slotForSchedule(primary)
    }

    fun targetMinuteOfDay(schedule: SupplementScheduleEntity, bedtimeMinutesOfDay: Int): Int? {
        schedule.timeOfDay?.let { return it.hour * 60 + it.minute }
        return when (schedule.triggerType) {
            SupplementTrigger.BEDTIME -> ((bedtimeMinutesOfDay - 45) + 1440) % 1440
            SupplementTrigger.WITH_MEAL -> 9 * 60
            SupplementTrigger.FIXED_TIME -> 14 * 60
            SupplementTrigger.BEFORE_WORKOUT,
            SupplementTrigger.AFTER_WORKOUT -> null
        }
    }

    fun matchAllDosesForDate(
        sw: SupplementWithSchedules,
        todayLogs: List<SupplementLogEntity>,
        logScheduleMap: Map<Long, Long>,
        today: LocalDate,
        bedtimeMinutesOfDay: Int,
        zoneId: ZoneId,
        isWorkoutDay: Boolean = true
    ): DailyDoseMatchSplit {
        val activeAll = sw.schedules.filter { it.enabled && it.deletedAt == null }
        val itemLogs = todayLogs
            .filter { it.deletedAt == null && it.supplementId == sw.item.id }
            .sortedBy { it.takenAt }

        if (activeAll.isEmpty()) {
            // Unscheduled / PRN item: still displayable in Anytime slot, never counted against streak/adherence
            return DailyDoseMatchSplit(
                required = listOf(
                    DoseMatchResult(
                        schedule = null,
                        slot = StackTimeSlot.ANYTIME,
                        matchedLog = itemLogs.lastOrNull()
                    )
                ),
                optionalWorkout = emptyList()
            )
        }

        val dueSchedules = activeSchedulesForDate(sw.schedules, today, isWorkoutDay)
        val optionalSchedules = optionalWorkoutSchedulesForDate(sw.schedules, today, isWorkoutDay)
        if (dueSchedules.isEmpty() && optionalSchedules.isEmpty()) {
            return DailyDoseMatchSplit(emptyList(), emptyList())
        }

        return matchUnifiedSchedulesToLogs(
            sw = sw,
            dueSchedules = dueSchedules,
            optionalSchedules = optionalSchedules,
            itemLogs = itemLogs,
            logScheduleMap = logScheduleMap,
            bedtimeMinutesOfDay = bedtimeMinutesOfDay,
            zoneId = zoneId
        )
    }

    fun matchTodayDoses(
        sw: SupplementWithSchedules,
        todayLogs: List<SupplementLogEntity>,
        logScheduleMap: Map<Long, Long>,
        today: LocalDate,
        bedtimeMinutesOfDay: Int,
        zoneId: ZoneId,
        isWorkoutDay: Boolean = true
    ): List<DoseMatchResult> = matchAllDosesForDate(
        sw = sw,
        todayLogs = todayLogs,
        logScheduleMap = logScheduleMap,
        today = today,
        bedtimeMinutesOfDay = bedtimeMinutesOfDay,
        zoneId = zoneId,
        isWorkoutDay = isWorkoutDay
    ).required

    fun matchOptionalWorkoutDoses(
        sw: SupplementWithSchedules,
        todayLogs: List<SupplementLogEntity>,
        logScheduleMap: Map<Long, Long>,
        today: LocalDate,
        bedtimeMinutesOfDay: Int,
        zoneId: ZoneId,
        isWorkoutDay: Boolean
    ): List<DoseMatchResult> = matchAllDosesForDate(
        sw = sw,
        todayLogs = todayLogs,
        logScheduleMap = logScheduleMap,
        today = today,
        bedtimeMinutesOfDay = bedtimeMinutesOfDay,
        zoneId = zoneId,
        isWorkoutDay = isWorkoutDay
    ).optionalWorkout

    private fun matchUnifiedSchedulesToLogs(
        sw: SupplementWithSchedules,
        dueSchedules: List<SupplementScheduleEntity>,
        optionalSchedules: List<SupplementScheduleEntity>,
        itemLogs: List<SupplementLogEntity>,
        logScheduleMap: Map<Long, Long>,
        bedtimeMinutesOfDay: Int,
        zoneId: ZoneId
    ): DailyDoseMatchSplit {
        val allSchedules = dueSchedules + optionalSchedules
        val allScheduleIds = allSchedules.mapTo(HashSet()) { it.id }
        val matchedByScheduleId = mutableMapOf<Long, SupplementLogEntity>()
        val usedLogIds = mutableSetOf<Long>()

        // Pass 1: explicit 1-to-1 logId -> scheduleId mapping across both required and optional schedules
        for (log in itemLogs) {
            val mappedSchedId = logScheduleMap[log.id] ?: continue
            if (mappedSchedId in allScheduleIds && mappedSchedId !in matchedByScheduleId) {
                matchedByScheduleId[mappedSchedId] = log
                usedLogIds += log.id
            }
        }

        // Pass 2: workout-linked logs -> BEFORE_WORKOUT / AFTER_WORKOUT (preferring required over optional)
        for (log in itemLogs) {
            if (log.id in usedLogIds || log.linkedWorkoutId == null) continue
            val preferredTrigger = if (sw.item.category == SupplementCategory.PRE_WORKOUT) {
                SupplementTrigger.BEFORE_WORKOUT
            } else {
                SupplementTrigger.AFTER_WORKOUT
            }
            val candidate = allSchedules.firstOrNull {
                it.id !in matchedByScheduleId && it.triggerType == preferredTrigger
            } ?: allSchedules.firstOrNull {
                it.id !in matchedByScheduleId &&
                    (it.triggerType == SupplementTrigger.BEFORE_WORKOUT || it.triggerType == SupplementTrigger.AFTER_WORKOUT)
            }
            if (candidate != null) {
                matchedByScheduleId[candidate.id] = log
                usedLogIds += log.id
            }
        }

        // Pass 3: match remaining unconsumed logs to required schedules first,
        // and only pass still-unconsumed logs to optional workout-day schedules.
        fun matchRemainingGroup(groupSchedules: List<SupplementScheduleEntity>) {
            if (groupSchedules.isEmpty()) return

            // 3a: globally closest timed pair within 360 min
            while (true) {
                var bestLog: SupplementLogEntity? = null
                var bestSched: SupplementScheduleEntity? = null
                var bestDiff = Int.MAX_VALUE
                for (log in itemLogs) {
                    if (log.id in usedLogIds) continue
                    val localT = log.takenAt.atZone(zoneId).toLocalTime()
                    val logMin = localT.hour * 60 + localT.minute
                    for (sched in groupSchedules) {
                        if (sched.id in matchedByScheduleId) continue
                        val targetMin = targetMinuteOfDay(sched, bedtimeMinutesOfDay) ?: continue
                        val rawDiff = abs(logMin - targetMin)
                        val diff = minOf(rawDiff, 1440 - rawDiff)
                        if (diff <= 360 && diff < bestDiff) {
                            bestDiff = diff
                            bestLog = log
                            bestSched = sched
                        }
                    }
                }
                if (bestLog != null && bestSched != null) {
                    matchedByScheduleId[bestSched.id] = bestLog
                    usedLogIds += bestLog.id
                } else {
                    break
                }
            }

            // 3b: chronological fallback for remaining unmatched schedules in this group
            for (log in itemLogs) {
                if (log.id in usedLogIds) continue
                val unmatched = groupSchedules.firstOrNull { it.id !in matchedByScheduleId } ?: break
                matchedByScheduleId[unmatched.id] = log
                usedLogIds += log.id
            }
        }

        matchRemainingGroup(dueSchedules)
        matchRemainingGroup(optionalSchedules)

        return DailyDoseMatchSplit(
            required = dueSchedules.map { sched ->
                DoseMatchResult(
                    schedule = sched,
                    slot = slotForSchedule(sched),
                    matchedLog = matchedByScheduleId[sched.id]
                )
            },
            optionalWorkout = optionalSchedules.map { sched ->
                DoseMatchResult(
                    schedule = sched,
                    slot = slotForSchedule(sched),
                    matchedLog = matchedByScheduleId[sched.id]
                )
            }
        )
    }

    fun estimateDaysRemaining(
        item: SupplementItemEntity,
        schedules: List<SupplementScheduleEntity>
    ): Int? {
        val rem = item.servingsRemaining ?: return null
        if (rem <= 0.0) return 0
        val active = schedules.filter { it.enabled && it.deletedAt == null }
        val dosesPerWeek = if (active.isEmpty()) {
            7
        } else {
            var total = 0
            for (s in active) {
                var schedDays = 0
                for (bit in 0 until 7) {
                    val mask = 1 shl bit
                    if (s.daysOfWeekMask == 0 || (s.daysOfWeekMask and mask) != 0) schedDays++
                }
                total += schedDays.coerceAtLeast(1)
            }
            total.coerceAtLeast(1)
        }
        val avgPerDay = dosesPerWeek / 7.0
        return (rem / avgPerDay).roundToInt().coerceAtLeast(0)
    }

    fun computeStreakAndAdherence(
        items: List<SupplementWithSchedules>,
        logs: List<SupplementLogEntity>,
        today: LocalDate,
        zoneId: ZoneId,
        days: Int = 14,
        workoutDates: Set<LocalDate>? = null,
        now: Instant? = null,
        bedtimeMinutesOfDay: Int = 0
    ): Pair<Int, Int> {
        if (items.isEmpty()) return 0 to 0
        val cleanLogs = logs.filter { it.deletedAt == null }
        val logsByDate = cleanLogs.groupBy { StackDayClock.logicalDateFor(it.takenAt, zoneId) }
        val earliestLogDateByItem = cleanLogs
            .groupBy { it.supplementId }
            .mapValues { (_, list) -> list.minOf { StackDayClock.logicalDateFor(it.takenAt, zoneId) } }

        // Determine each item's earliest active date so newly added supplements never penalize prior days
        val itemStartDateById = items.associate { sw ->
            val createdDate = sw.item.createdAt
                .takeIf { it.epochSecond > 0L }
                ?.let { StackDayClock.logicalDateFor(it, zoneId) }
                ?.takeIf { !it.isAfter(today) }
            val earliestLog = earliestLogDateByItem[sw.item.id]
            val start = if (createdDate != null) {
                listOfNotNull(createdDate, earliestLog, sw.item.cycleStartDate).minOrNull()
            } else {
                sw.item.cycleStartDate
            }
            sw.item.id to start
        }

        val nowLocalMinOfDay = now?.let {
            val lt = it.atZone(zoneId).toLocalTime()
            val raw = lt.hour * 60 + lt.minute
            if (raw < StackDayClock.DEFAULT_CUTOFF_HOUR * 60) raw + 1440 else raw
        }

        fun evaluateDay(date: LocalDate): Pair<Int, Int> {
            val isWorkoutDay = workoutDates == null || date in workoutDates
            val logsOnDateByItem = logsByDate[date]?.groupBy { it.supplementId }.orEmpty()
            var expectedDay = 0
            var hitDay = 0
            for (sw in items) {
                val activeScheds = sw.schedules.filter { it.enabled && it.deletedAt == null }
                // Unscheduled PRN items never penalize adherence or streak
                if (activeScheds.isEmpty()) continue
                if (!isCycleActiveOnDate(sw.item, date)) continue
                val itemStart = itemStartDateById[sw.item.id]
                if (itemStart != null && date.isBefore(itemStart)) continue

                var dueScheds = activeSchedulesForDate(sw.schedules, date, isWorkoutDay)
                if (dueScheds.isEmpty()) continue

                // Do not penalize future time slots later today
                if (date == today && nowLocalMinOfDay != null) {
                    dueScheds = dueScheds.filter { sched ->
                        val targetMin = targetMinuteOfDay(sched, bedtimeMinutesOfDay) ?: return@filter true
                        val wrappedTarget = if (targetMin < StackDayClock.DEFAULT_CUTOFF_HOUR * 60) targetMin + 1440 else targetMin
                        wrappedTarget <= nowLocalMinOfDay
                    }
                    if (dueScheds.isEmpty()) continue
                }

                val expectedForItem = dueScheds.size
                val takenForItem = (logsOnDateByItem[sw.item.id]?.size ?: 0).coerceAtMost(expectedForItem)
                expectedDay += expectedForItem
                hitDay += takenForItem
            }
            return expectedDay to hitDay
        }

        // 1. Adherence over the requested window (default 14 days)
        var expectedTotal = 0
        var takenTotal = 0
        for (offset in 0 until days) {
            val date = today.minusDays(offset.toLong())
            val (exp, hit) = evaluateDay(date)
            expectedTotal += exp
            takenTotal += hit
        }
        val adherencePct = if (expectedTotal == 0) 0 else ((takenTotal.toDouble() / expectedTotal) * 100.0).roundToInt()

        // 2. Uncapped streak walking backward (up to 365 days), skipping rest/off days where expected == 0
        val (todayExp, todayHit) = evaluateDay(today)
        var streak = 0
        var cursor = if (todayExp > 0 && todayHit >= todayExp) today else today.minusDays(1)
        val earliestPossibleDate = listOfNotNull(
            logsByDate.keys.minOrNull(),
            today.minusDays(days.toLong())
        ).minOrNull() ?: today.minusDays(365)
        val floorDate = maxOf(earliestPossibleDate, today.minusDays(365))

        var daysChecked = 0
        while (!cursor.isBefore(floorDate) && daysChecked < 366) {
            daysChecked++
            val (exp, hit) = evaluateDay(cursor)
            if (exp == 0) {
                // Rest day with only workout-day-only items or cycle-off day: does not break streak
                cursor = cursor.minusDays(1)
                continue
            }
            if (hit >= exp) {
                streak++
                cursor = cursor.minusDays(1)
            } else {
                break
            }
        }

        return streak to adherencePct
    }
}
