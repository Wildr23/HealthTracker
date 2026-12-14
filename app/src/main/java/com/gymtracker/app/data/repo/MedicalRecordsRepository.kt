package com.gymtracker.app.data.repo

import android.content.Context
import androidx.room.withTransaction
import com.gymtracker.app.data.db.AllergyRecordEntity
import com.gymtracker.app.data.db.DoctorVisitEntity
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.MealRelation
import com.gymtracker.app.data.db.MedicalCaseEntity
import com.gymtracker.app.data.db.MedicalCaseStatus
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.MedicalRecordDao
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementDao
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.db.SupplementTrigger
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.data.health.EmrAttachmentStorage
import com.gymtracker.app.work.CloudSyncWorker
import com.gymtracker.app.work.StackReminderScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MedicalRecordsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: GymTrackerDatabase,
    private val medicalRecordDao: MedicalRecordDao,
    private val supplementDao: SupplementDao,
    private val reminderScheduler: StackReminderScheduler,
    private val emrAttachmentStorage: EmrAttachmentStorage
) {

    fun observeCases(): Flow<List<MedicalCaseEntity>> = medicalRecordDao.observeCases()
    fun observeVisits(): Flow<List<DoctorVisitEntity>> = medicalRecordDao.observeVisits()
    fun observePrescriptions(): Flow<List<MedicalPrescriptionEntity>> = medicalRecordDao.observePrescriptions()
    fun observeAllergies(): Flow<List<AllergyRecordEntity>> = medicalRecordDao.observeAllergies()

    suspend fun saveCase(entity: MedicalCaseEntity): Long = withContext(Dispatchers.IO) {
        val now = Instant.now()
        val id = if (entity.id == 0L) {
            medicalRecordDao.insertCase(
                entity.copy(updatedAt = now, deletedAt = null, syncState = SyncState.PENDING_UPLOAD)
            )
        } else {
            val existing = medicalRecordDao.getCaseById(entity.id)
            medicalRecordDao.updateCase(
                entity.copy(
                    remoteId = existing?.remoteId ?: entity.remoteId,
                    updatedAt = now,
                    deletedAt = null,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )
            if (entity.status == MedicalCaseStatus.RESOLVED) {
                database.healthJournalDao().findEventByMedicalCaseId(entity.id)?.let { linkedEv ->
                    if (linkedEv.endDate == null) {
                        database.healthJournalDao().updateEvent(
                            linkedEv.copy(
                                endDate = entity.endDate ?: LocalDate.now(),
                                updatedAt = now,
                                syncState = SyncState.PENDING_UPLOAD
                            )
                        )
                    }
                }
            }
            entity.id
        }
        CloudSyncWorker.enqueueDebouncedIncremental(context)
        id
    }

    suspend fun updateCaseStatus(caseId: Long, status: MedicalCaseStatus) = withContext(Dispatchers.IO) {
        val existing = medicalRecordDao.getCaseById(caseId) ?: return@withContext
        val now = Instant.now()
        val end = if (status == MedicalCaseStatus.RESOLVED) existing.endDate ?: LocalDate.now() else null
        medicalRecordDao.updateCase(
            existing.copy(
                status = status,
                endDate = end,
                updatedAt = now,
                syncState = SyncState.PENDING_UPLOAD
            )
        )
        if (status == MedicalCaseStatus.RESOLVED) {
            database.healthJournalDao().findEventByMedicalCaseId(caseId)?.let { linkedEv ->
                if (linkedEv.endDate == null) {
                    database.healthJournalDao().updateEvent(
                        linkedEv.copy(
                            endDate = end,
                            updatedAt = now,
                            syncState = SyncState.PENDING_UPLOAD
                        )
                    )
                }
            }
        }
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun deleteCase(caseId: Long) = withContext(Dispatchers.IO) {
        val existing = medicalRecordDao.getCaseById(caseId) ?: return@withContext
        val now = Instant.now()
        medicalRecordDao.updateCase(
            existing.copy(deletedAt = now, updatedAt = now, syncState = SyncState.PENDING_UPLOAD)
        )
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun saveVisitWithPrescriptions(
        visit: DoctorVisitEntity,
        prescriptions: List<MedicalPrescriptionEntity>,
        createCaseTitleIfMissing: String? = null
    ): Long = withContext(Dispatchers.IO) {
        val now = Instant.now()
        val sanitizedCaseTitle = createCaseTitleIfMissing
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !isGenericPlaceholderCaseTitle(it) }
        database.withTransaction {
            val resolvedCaseId = visit.caseId ?: sanitizedCaseTitle?.let { title ->
                medicalRecordDao.insertCase(
                    MedicalCaseEntity(
                        title = title,
                        status = MedicalCaseStatus.ACTIVE,
                        startDate = visit.visitDate,
                        followUpDate = visit.followUpDate,
                        summaryNotes = visit.diagnosis,
                        updatedAt = now,
                        syncState = SyncState.PENDING_UPLOAD
                    )
                )
            }

            val savedVisitId = if (visit.id == 0L) {
                medicalRecordDao.insertVisit(
                    visit.copy(
                        caseId = resolvedCaseId,
                        updatedAt = now,
                        deletedAt = null,
                        syncState = SyncState.PENDING_UPLOAD
                    )
                )
            } else {
                val existing = medicalRecordDao.getVisitById(visit.id)
                medicalRecordDao.updateVisit(
                    visit.copy(
                        caseId = resolvedCaseId ?: existing?.caseId,
                        remoteId = existing?.remoteId ?: visit.remoteId,
                        updatedAt = now,
                        deletedAt = null,
                        syncState = SyncState.PENDING_UPLOAD
                    )
                )
                visit.id
            }

            for (rx in prescriptions) {
                val computedEnd = rx.endDate ?: rx.durationDays?.let {
                    rx.startDate.plusDays((it - 1).coerceAtLeast(0).toLong())
                }
                if (rx.id == 0L) {
                    medicalRecordDao.insertPrescription(
                        rx.copy(
                            visitId = savedVisitId,
                            caseId = resolvedCaseId ?: rx.caseId,
                            endDate = computedEnd,
                            updatedAt = now,
                            deletedAt = null,
                            syncState = SyncState.PENDING_UPLOAD
                        )
                    )
                } else {
                    val existing = medicalRecordDao.getPrescriptionById(rx.id)
                    medicalRecordDao.updatePrescription(
                        rx.copy(
                            visitId = savedVisitId,
                            caseId = resolvedCaseId ?: rx.caseId,
                            endDate = computedEnd,
                            remoteId = existing?.remoteId ?: rx.remoteId,
                            updatedAt = now,
                            deletedAt = null,
                            syncState = SyncState.PENDING_UPLOAD
                        )
                    )
                }
            }
            savedVisitId
        }.also {
            emrAttachmentStorage.notifyDataChanged()
            CloudSyncWorker.enqueueDebouncedIncremental(context)
        }
    }

    suspend fun deleteVisit(visitId: Long) = withContext(Dispatchers.IO) {
        val existing = medicalRecordDao.getVisitById(visitId) ?: return@withContext
        val now = Instant.now()
        database.withTransaction {
            medicalRecordDao.updateVisit(
                existing.copy(deletedAt = now, updatedAt = now, syncState = SyncState.PENDING_UPLOAD)
            )
            medicalRecordDao.softDeletePrescriptionsForVisit(visitId, now)
        }
        val paths = runCatching {
            Json.decodeFromString<List<String>>(existing.attachmentPathsJson)
        }.getOrDefault(emptyList())
        paths.forEach { emrAttachmentStorage.deleteAttachment(it) }
        emrAttachmentStorage.notifyDataChanged()
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun deletePrescription(rxId: Long) = withContext(Dispatchers.IO) {
        val existing = medicalRecordDao.getPrescriptionById(rxId) ?: return@withContext
        val now = Instant.now()
        medicalRecordDao.updatePrescription(
            existing.copy(deletedAt = now, updatedAt = now, syncState = SyncState.PENDING_UPLOAD)
        )
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun saveAllergy(entity: AllergyRecordEntity): Long = withContext(Dispatchers.IO) {
        val now = Instant.now()
        val id = if (entity.id == 0L) {
            medicalRecordDao.insertAllergy(
                entity.copy(updatedAt = now, deletedAt = null, syncState = SyncState.PENDING_UPLOAD)
            )
        } else {
            val existing = medicalRecordDao.getAllergyById(entity.id)
            medicalRecordDao.updateAllergy(
                entity.copy(
                    remoteId = existing?.remoteId ?: entity.remoteId,
                    updatedAt = now,
                    deletedAt = null,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )
            entity.id
        }
        CloudSyncWorker.enqueueDebouncedIncremental(context)
        id
    }

    suspend fun deleteAllergy(id: Long) = withContext(Dispatchers.IO) {
        val existing = medicalRecordDao.getAllergyById(id) ?: return@withContext
        val now = Instant.now()
        medicalRecordDao.updateAllergy(
            existing.copy(deletedAt = now, updatedAt = now, syncState = SyncState.PENDING_UPLOAD)
        )
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    /**
     * Converts a prescription into a timed MEDICATION supplement entry in Stack with finite endDate,
     * reminders, and automatic stack-conflict checks. Safe & idempotent if already linked.
     */
    suspend fun importPrescriptionToStack(prescriptionId: Long): Long? = withContext(Dispatchers.IO) {
        val rx = medicalRecordDao.getPrescriptionById(prescriptionId) ?: return@withContext null
        val alreadyLinked = rx.linkedSupplementId?.let { supplementDao.getItemById(it) }
        if (alreadyLinked != null && alreadyLinked.deletedAt == null) {
            return@withContext alreadyLinked.id
        }

        val now = Instant.now()
        val endDate = rx.endDate ?: rx.durationDays?.let {
            rx.startDate.plusDays((it - 1).coerceAtLeast(0).toLong())
        }
        val times = rx.timesPerDay.coerceIn(1, 4)
        val totalDoses = rx.durationDays?.let { (it * times).toDouble() }

        val suppId = database.withTransaction {
            val newSuppId = supplementDao.insertItem(
                SupplementItemEntity(
                    nameEn = rx.medicationName,
                    nameUk = rx.medicationName,
                    category = SupplementCategory.MEDICATION,
                    defaultDose = rx.doseAmount,
                    unit = rx.unit,
                    caffeineMgPerServing = 0,
                    servingsRemaining = totalDoses,
                    lowStockThreshold = 3.0,
                    cycleStartDate = rx.startDate,
                    endDate = endDate,
                    notes = listOfNotNull(rx.activeIngredient, rx.instructions).distinct().joinToString(" • ").takeIf { it.isNotBlank() },
                    updatedAt = now,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )
            val schedules = buildSchedulesForCourse(newSuppId, times, rx.mealRelation, now)
            for (sc in schedules) {
                supplementDao.insertSchedule(sc)
            }
            medicalRecordDao.updatePrescription(
                rx.copy(
                    linkedSupplementId = newSuppId,
                    endDate = endDate,
                    updatedAt = now,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )
            newSuppId
        }
        reminderScheduler.rescheduleAll()
        suppId
    }

    private fun buildSchedulesForCourse(
        suppId: Long,
        timesPerDay: Int,
        meal: MealRelation,
        now: Instant
    ): List<SupplementScheduleEntity> {
        val mealTrigger = when (meal) {
            MealRelation.WITH_MEAL -> SupplementTrigger.WITH_MEAL
            MealRelation.BEDTIME -> SupplementTrigger.BEDTIME
            else -> SupplementTrigger.FIXED_TIME
        }
        val times: List<LocalTime?> = when {
            timesPerDay == 1 && meal == MealRelation.BEDTIME -> listOf(null)
            timesPerDay == 1 && (meal == MealRelation.EMPTY_STOMACH || meal == MealRelation.BEFORE_MEAL) -> listOf(LocalTime.of(8, 0))
            timesPerDay == 1 && meal == MealRelation.ANYTIME -> listOf(LocalTime.of(12, 0))
            timesPerDay == 1 -> listOf(LocalTime.of(9, 0))
            timesPerDay == 2 -> listOf(LocalTime.of(9, 0), LocalTime.of(21, 0))
            timesPerDay == 3 -> listOf(LocalTime.of(9, 0), LocalTime.of(14, 0), LocalTime.of(21, 0))
            else -> listOf(LocalTime.of(8, 0), LocalTime.of(12, 30), LocalTime.of(17, 0), LocalTime.of(21, 30))
        }
        return times.map { t ->
            SupplementScheduleEntity(
                supplementId = suppId,
                triggerType = if (t == null) SupplementTrigger.BEDTIME else mealTrigger,
                timeOfDay = t,
                updatedAt = now,
                syncState = SyncState.PENDING_UPLOAD
            )
        }
    }

    companion object {
        private val GENERIC_CASE_TITLES = setOf(
            "основний", "основной", "супутній", "сопутствующий",
            "консультація", "консультация", "consultation", "primary", "main", "general", "візит", "visit"
        )

        fun isGenericPlaceholderCaseTitle(title: String): Boolean =
            title.trim().lowercase().trimEnd(':', '.', '-') in GENERIC_CASE_TITLES
    }
}
