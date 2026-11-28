package com.gymtracker.app.data.repo

import androidx.room.withTransaction
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.LabDao
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.data.health.EmrAttachmentStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LabsRepository @Inject constructor(
    private val database: GymTrackerDatabase,
    private val labDao: LabDao,
    private val emrAttachmentStorage: EmrAttachmentStorage
) {

    fun observeReportsWithMarkers(): Flow<List<LabReportWithMarkers>> =
        labDao.observeReportsWithMarkers().map { list ->
            list.map { rwm ->
                rwm.copy(markers = rwm.markers.filter { it.deletedAt == null })
            }
        }

    suspend fun saveReportWithMarkers(
        report: LabReportEntity,
        markers: List<LabMarkerEntity>
    ): Long = withContext(Dispatchers.IO) {
        val now = Instant.now()
        val savedId = database.withTransaction {
            val savedReportId = if (report.id == 0L) {
                labDao.insertReport(
                    report.copy(updatedAt = now, deletedAt = null, syncState = SyncState.PENDING_UPLOAD)
                )
            } else {
                labDao.updateReport(
                    report.copy(updatedAt = now, deletedAt = null, syncState = SyncState.PENDING_UPLOAD)
                )
                report.id
            }

            val existingMarkers = labDao.getMarkersForReport(savedReportId)
            val keptIds = markers.mapNotNull { it.id.takeIf { id -> id > 0L } }.toSet()
            for (old in existingMarkers) {
                if (old.id !in keptIds) {
                    labDao.softDeleteMarkerById(old.id, now)
                }
            }

            for (marker in markers) {
                val existing = existingMarkers.firstOrNull { it.id == marker.id && marker.id > 0L }
                if (existing != null) {
                    labDao.updateMarker(
                        marker.copy(
                            labReportId = savedReportId,
                            remoteId = existing.remoteId,
                            updatedAt = now,
                            deletedAt = null,
                            syncState = SyncState.PENDING_UPLOAD
                        )
                    )
                } else {
                    labDao.insertMarker(
                        marker.copy(
                            id = 0L,
                            labReportId = savedReportId,
                            updatedAt = now,
                            deletedAt = null,
                            syncState = SyncState.PENDING_UPLOAD
                        )
                    )
                }
            }
            savedReportId
        }
        emrAttachmentStorage.notifyDataChanged()
        savedId
    }

    suspend fun deleteReport(reportId: Long) = withContext(Dispatchers.IO) {
        val now = Instant.now()
        var attachmentToDelete: String? = null
        database.withTransaction {
            val existing = labDao.getReportById(reportId) ?: return@withTransaction
            attachmentToDelete = existing.attachmentPath
            labDao.updateReport(
                existing.copy(deletedAt = now, updatedAt = now, syncState = SyncState.PENDING_UPLOAD)
            )
            labDao.softDeleteMarkersForReport(reportId, now)
        }
        emrAttachmentStorage.deleteAttachment(attachmentToDelete)
        emrAttachmentStorage.notifyDataChanged()
    }
}
