package com.gymtracker.app.data.repo

import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.HealthJournalDao
import com.gymtracker.app.data.db.SyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HealthJournalRepository @Inject constructor(
    private val dao: HealthJournalDao
) {

    fun observeEvents(): Flow<List<HealthEventEntity>> = dao.observeEvents()

    fun observeAllPainLogs(): Flow<List<BodyPainLogEntity>> = dao.observeAllPainLogs()

    fun observeActivePainLogs(hoursBack: Long = 72L): Flow<List<BodyPainLogEntity>> =
        dao.observePainLogsSince(Instant.now().minusSeconds(hoursBack * 3600L))

    suspend fun saveEvent(event: HealthEventEntity): Long = withContext(Dispatchers.IO) {
        val now = Instant.now()
        if (event.id == 0L) {
            dao.insertEvent(
                event.copy(updatedAt = now, deletedAt = null, syncState = SyncState.PENDING_UPLOAD)
            )
        } else {
            dao.updateEvent(
                event.copy(updatedAt = now, deletedAt = null, syncState = SyncState.PENDING_UPLOAD)
            )
            event.id
        }
    }

    suspend fun closeEvent(eventId: Long, endDate: LocalDate = LocalDate.now()) = withContext(Dispatchers.IO) {
        val existing = dao.getEventById(eventId) ?: return@withContext
        dao.updateEvent(
            existing.copy(
                endDate = endDate,
                updatedAt = Instant.now(),
                syncState = SyncState.PENDING_UPLOAD
            )
        )
    }

    suspend fun deleteEvent(eventId: Long) = withContext(Dispatchers.IO) {
        val existing = dao.getEventById(eventId) ?: return@withContext
        val now = Instant.now()
        dao.updateEvent(
            existing.copy(deletedAt = now, updatedAt = now, syncState = SyncState.PENDING_UPLOAD)
        )
    }

    suspend fun logPain(
        zone: BodyZone,
        level1To10: Int,
        note: String? = null,
        loggedAt: Instant = Instant.now()
    ): Long = withContext(Dispatchers.IO) {
        dao.insertPainLog(
            BodyPainLogEntity(
                loggedAt = loggedAt,
                bodyZone = zone,
                painLevel1To10 = level1To10.coerceIn(1, 10),
                note = note?.trim()?.takeIf { it.isNotEmpty() },
                updatedAt = Instant.now(),
                syncState = SyncState.PENDING_UPLOAD
            )
        )
    }

    suspend fun deletePainLog(id: Long) = withContext(Dispatchers.IO) {
        val existing = dao.getPainLogById(id) ?: return@withContext
        val now = Instant.now()
        dao.updatePainLog(
            existing.copy(deletedAt = now, updatedAt = now, syncState = SyncState.PENDING_UPLOAD)
        )
    }
}
