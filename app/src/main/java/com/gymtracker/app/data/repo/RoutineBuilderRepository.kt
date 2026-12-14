package com.gymtracker.app.data.repo

import android.content.Context
import androidx.room.withTransaction
import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.ExerciseDao
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.RoutineDao
import com.gymtracker.app.data.db.RoutineDayEntity
import com.gymtracker.app.data.db.RoutineDayExerciseEntity
import com.gymtracker.app.data.db.RoutineEntity
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.work.CloudSyncWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoutineBuilderRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: GymTrackerDatabase,
    private val routineDao: RoutineDao,
    private val exerciseDao: ExerciseDao
) {
    suspend fun createCustomExercise(
        nameEn: String,
        nameUk: String,
        type: ExerciseType,
        primaryMuscle: Muscle,
        secondaryMuscles: List<Muscle>,
        calorieTier: CalorieTier
    ): Long = withContext(Dispatchers.IO) {
        val cleanEn = nameEn.trim().ifBlank { nameUk.trim() }
        val cleanUk = nameUk.trim().ifBlank { cleanEn }
        require(cleanEn.isNotBlank()) { "Exercise name cannot be blank" }

        val slugBase = cleanEn.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "custom" }
        val slug = "custom-${slugBase.take(28)}-${UUID.randomUUID().toString().take(6)}"

        val id = exerciseDao.insertIgnore(
            ExerciseEntity(
                slug = slug,
                nameEn = cleanEn,
                nameUk = cleanUk,
                type = type,
                primaryMuscle = primaryMuscle,
                secondaryMuscles = secondaryMuscles.filter { it != primaryMuscle && it != Muscle.CARDIO }.distinct(),
                calorieTier = calorieTier,
                updatedAt = Instant.now(),
                syncState = SyncState.PENDING_UPLOAD
            )
        )
        CloudSyncWorker.enqueueDebouncedIncremental(context)
        id
    }

    suspend fun updateCustomExercise(
        exerciseId: Long,
        nameEn: String,
        nameUk: String,
        type: ExerciseType,
        primaryMuscle: Muscle,
        secondaryMuscles: List<Muscle>,
        calorieTier: CalorieTier
    ) = withContext(Dispatchers.IO) {
        val existing = exerciseDao.getById(exerciseId) ?: return@withContext
        val cleanEn = nameEn.trim().ifBlank { nameUk.trim() }
        val cleanUk = nameUk.trim().ifBlank { cleanEn }
        if (cleanEn.isBlank()) return@withContext
        exerciseDao.update(
            existing.copy(
                nameEn = cleanEn,
                nameUk = cleanUk,
                type = type,
                primaryMuscle = primaryMuscle,
                secondaryMuscles = secondaryMuscles.filter { it != primaryMuscle && it != Muscle.CARDIO }.distinct(),
                calorieTier = calorieTier,
                updatedAt = Instant.now(),
                syncState = SyncState.PENDING_UPLOAD
            )
        )
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun archiveCustomExercise(exerciseId: Long) = withContext(Dispatchers.IO) {
        val existing = exerciseDao.getById(exerciseId) ?: return@withContext
        exerciseDao.update(
            existing.copy(
                isArchived = true,
                updatedAt = Instant.now(),
                syncState = SyncState.PENDING_UPLOAD
            )
        )
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun createRoutine(
        name: String,
        initialDayName: String = "Day 1"
    ): Long = withContext(Dispatchers.IO) {
        val clean = name.trim()
        require(clean.isNotBlank()) { "Routine name cannot be blank" }
        val now = Instant.now()
        val rId = database.withTransaction {
            val routineId = routineDao.insertRoutine(
                RoutineEntity(
                    name = clean,
                    source = DataSource.APP,
                    updatedAt = now,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )
            routineDao.insertDay(
                RoutineDayEntity(
                    routineId = routineId,
                    name = initialDayName.trim().ifBlank { "Day 1" },
                    orderIndex = 0,
                    source = DataSource.APP,
                    updatedAt = now,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )
            routineId
        }
        CloudSyncWorker.enqueueDebouncedIncremental(context)
        rId
    }

    suspend fun renameRoutine(routineId: Long, newName: String) = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        if (clean.isBlank()) return@withContext
        val existing = routineDao.getRoutineById(routineId) ?: return@withContext
        routineDao.updateRoutine(
            existing.copy(name = clean, updatedAt = Instant.now(), syncState = SyncState.PENDING_UPLOAD)
        )
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun deleteRoutine(routineId: Long) = withContext(Dispatchers.IO) {
        val existing = routineDao.getRoutineById(routineId) ?: return@withContext
        val now = Instant.now()
        database.withTransaction {
            val days = routineDao.getActiveDaysForRoutine(routineId)
            days.forEach { d ->
                routineDao.updateDay(d.copy(deletedAt = now, updatedAt = now, syncState = SyncState.PENDING_UPLOAD))
            }
            routineDao.updateRoutine(
                existing.copy(deletedAt = now, updatedAt = now, syncState = SyncState.PENDING_UPLOAD)
            )
        }
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun addDayToRoutine(routineId: Long, dayName: String): Long = withContext(Dispatchers.IO) {
        val clean = dayName.trim()
        require(clean.isNotBlank()) { "Day name cannot be blank" }
        val now = Instant.now()
        val id = database.withTransaction {
            val nextOrder = routineDao.getActiveDaysForRoutine(routineId).size
            routineDao.insertDay(
                RoutineDayEntity(
                    routineId = routineId,
                    name = clean,
                    orderIndex = nextOrder,
                    source = DataSource.APP,
                    updatedAt = now,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )
        }
        CloudSyncWorker.enqueueDebouncedIncremental(context)
        id
    }

    suspend fun renameRoutineDay(dayId: Long, newName: String) = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        if (clean.isBlank()) return@withContext
        val existing = routineDao.getDayById(dayId) ?: return@withContext
        routineDao.updateDay(
            existing.copy(name = clean, updatedAt = Instant.now(), syncState = SyncState.PENDING_UPLOAD)
        )
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun moveRoutineDay(routineId: Long, dayId: Long, delta: Int) = withContext(Dispatchers.IO) {
        val days = routineDao.getActiveDaysForRoutine(routineId).toMutableList()
        val idx = days.indexOfFirst { it.id == dayId }
        val target = idx + delta
        if (idx < 0 || target !in days.indices) return@withContext
        val moved = days.removeAt(idx)
        days.add(target, moved)
        val now = Instant.now()
        database.withTransaction {
            days.forEachIndexed { i, day ->
                if (day.orderIndex != i) {
                    routineDao.updateDay(
                        day.copy(orderIndex = i, updatedAt = now, syncState = SyncState.PENDING_UPLOAD)
                    )
                }
            }
        }
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun deleteRoutineDay(dayId: Long) = withContext(Dispatchers.IO) {
        val existing = routineDao.getDayById(dayId) ?: return@withContext
        val now = Instant.now()
        database.withTransaction {
            routineDao.updateDay(
                existing.copy(deletedAt = now, updatedAt = now, syncState = SyncState.PENDING_UPLOAD)
            )
            val remaining = routineDao.getActiveDaysForRoutine(existing.routineId)
            remaining.forEachIndexed { idx, day ->
                if (day.orderIndex != idx) {
                    routineDao.updateDay(
                        day.copy(orderIndex = idx, updatedAt = now, syncState = SyncState.PENDING_UPLOAD)
                    )
                }
            }
        }
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun addExerciseToDay(
        dayId: Long,
        exerciseId: Long,
        targetSets: Int = 3,
        targetReps: String? = "8-12",
        restSeconds: Int? = 90
    ): Long = withContext(Dispatchers.IO) {
        val now = Instant.now()
        val id = database.withTransaction {
            val nextOrder = routineDao.getActiveDayExercises(dayId).size
            routineDao.upsertDayExercise(
                RoutineDayExerciseEntity(
                    routineDayId = dayId,
                    exerciseId = exerciseId,
                    orderIndex = nextOrder,
                    targetSets = targetSets.coerceIn(1, 20),
                    targetReps = targetReps?.trim()?.takeIf { it.isNotEmpty() },
                    restSeconds = restSeconds?.coerceIn(15, 600),
                    updatedAt = now,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )
        }
        CloudSyncWorker.enqueueDebouncedIncremental(context)
        id
    }

    suspend fun updateDayExercise(
        dayExerciseId: Long,
        targetSets: Int,
        targetReps: String?,
        restSeconds: Int?
    ) = withContext(Dispatchers.IO) {
        val existing = routineDao.getDayExerciseById(dayExerciseId) ?: return@withContext
        routineDao.upsertDayExercise(
            existing.copy(
                targetSets = targetSets.coerceIn(1, 20),
                targetReps = targetReps?.trim()?.takeIf { it.isNotEmpty() },
                restSeconds = restSeconds?.coerceIn(15, 600),
                updatedAt = Instant.now(),
                syncState = SyncState.PENDING_UPLOAD
            )
        )
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun moveDayExercise(dayId: Long, dayExerciseId: Long, delta: Int) = withContext(Dispatchers.IO) {
        val list = routineDao.getActiveDayExercises(dayId).toMutableList()
        val idx = list.indexOfFirst { it.id == dayExerciseId }
        val target = idx + delta
        if (idx < 0 || target !in list.indices) return@withContext
        val moved = list.removeAt(idx)
        list.add(target, moved)
        val now = Instant.now()
        database.withTransaction {
            list.forEachIndexed { i, item ->
                if (item.orderIndex != i) {
                    routineDao.upsertDayExercise(
                        item.copy(orderIndex = i, updatedAt = now, syncState = SyncState.PENDING_UPLOAD)
                    )
                }
            }
        }
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun toggleSupersetWithNext(dayId: Long, dayExerciseId: Long) = withContext(Dispatchers.IO) {
        val list = routineDao.getActiveDayExercises(dayId)
        val idx = list.indexOfFirst { it.id == dayExerciseId }
        if (idx < 0 || idx >= list.lastIndex) return@withContext
        val cur = list[idx]
        val next = list[idx + 1]
        val now = Instant.now()
        database.withTransaction {
            val shared = cur.supersetGroup != null && cur.supersetGroup == next.supersetGroup
            if (shared) {
                // Break link between cur and next: if cur was also linked to prev, keep prev/cur group and clear next unless next is linked to idx+2
                val linkedPrev = idx > 0 && list[idx - 1].supersetGroup == cur.supersetGroup
                val linkedNext2 = idx + 2 < list.size && list[idx + 2].supersetGroup == next.supersetGroup
                if (!linkedPrev) {
                    routineDao.upsertDayExercise(cur.copy(supersetGroup = null, updatedAt = now, syncState = SyncState.PENDING_UPLOAD))
                }
                if (!linkedNext2) {
                    routineDao.upsertDayExercise(next.copy(supersetGroup = null, updatedAt = now, syncState = SyncState.PENDING_UPLOAD))
                } else {
                    val freshGroup = ((list.mapNotNull { it.supersetGroup }.maxOrNull() ?: 0) + 1)
                    routineDao.upsertDayExercise(next.copy(supersetGroup = freshGroup, updatedAt = now, syncState = SyncState.PENDING_UPLOAD))
                }
            } else {
                val targetGroup = cur.supersetGroup
                    ?: next.supersetGroup
                    ?: ((list.mapNotNull { it.supersetGroup }.maxOrNull() ?: 0) + 1)
                routineDao.upsertDayExercise(cur.copy(supersetGroup = targetGroup, updatedAt = now, syncState = SyncState.PENDING_UPLOAD))
                routineDao.upsertDayExercise(next.copy(supersetGroup = targetGroup, updatedAt = now, syncState = SyncState.PENDING_UPLOAD))
            }
        }
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun removeExerciseFromDay(dayId: Long, dayExerciseId: Long) = withContext(Dispatchers.IO) {
        val now = Instant.now()
        database.withTransaction {
            routineDao.softDeleteDayExerciseById(dayExerciseId, now)
            val remaining = routineDao.getActiveDayExercises(dayId)
            remaining.forEachIndexed { idx, item ->
                if (item.orderIndex != idx) {
                    routineDao.upsertDayExercise(
                        item.copy(orderIndex = idx, updatedAt = now, syncState = SyncState.PENDING_UPLOAD)
                    )
                }
            }
        }
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }
}
