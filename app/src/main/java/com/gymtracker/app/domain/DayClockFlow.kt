package com.gymtracker.app.domain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reactive singleton emitting the current logical waking day (`04:00 AM` cutoff via [StackDayClock]).
 * Refreshed on Activity `ON_RESUME` and day rollover so RAM-resident ViewModels never stay frozen
 * on yesterday overnight.
 */
@Singleton
class DayClockFlow @Inject constructor() {

    private val _logicalToday = MutableStateFlow(StackDayClock.logicalToday())
    val logicalToday: StateFlow<LocalDate> = _logicalToday.asStateFlow()

    fun refresh(
        now: Instant = Instant.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        cutoffHour: Int = StackDayClock.DEFAULT_CUTOFF_HOUR
    ): LocalDate {
        val current = StackDayClock.logicalDateFor(now, zoneId, cutoffHour)
        if (_logicalToday.value != current) {
            _logicalToday.value = current
        }
        return current
    }
}
