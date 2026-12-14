package com.gymtracker.app.data.repo

import android.content.Context
import androidx.room.withTransaction
import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.ExerciseCatalogSeeder
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.HcStatus
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.data.db.WorkoutEntity
import com.gymtracker.app.data.db.WorkoutExerciseEntity
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.db.WorkoutSetEntity
import com.gymtracker.app.domain.EffectiveLoadCalculator
import com.gymtracker.app.domain.ExerciseSessionInput
import com.gymtracker.app.domain.LivePrHit
import com.gymtracker.app.domain.PrEngine
import com.gymtracker.app.domain.PrSetInput
import com.gymtracker.app.widget.WidgetRefresher
import com.gymtracker.app.work.CloudSyncWorker
import com.gymtracker.app.work.MergeWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WorkoutRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: GymTrackerDatabase,
    private val seeder: ExerciseCatalogSeeder,
    private val metricsRecomputer: WorkoutMetricsRecomputer,
    private val supplementRepository: SupplementRepository
) {
    private fun WorkoutFull.withoutDeletedChildren(): WorkoutFull = copy(
        exercises = exercises
            .filter { it.workoutExercise.deletedAt == null }
            .map { ex -> ex.copy(sets = ex.sets.filter { it.deletedAt == null }) }
    )

    fun observeCompletedWorkouts(): Flow<List<WorkoutFull>> =
        database.workoutDao().observeCompletedWorkoutsFull()
            .map { list -> list.map { it.withoutDeletedChildren() } }

    fun observeActiveWorkout(): Flow<WorkoutFull?> =
        database.workoutDao().observeActiveWorkout()
            .map { it?.withoutDeletedChildren() }

    fun observeWorkout(workoutId: Long): Flow<WorkoutFull?> =
        database.workoutDao().observeWorkoutFull(workoutId)
            .map { it?.withoutDeletedChildren() }

    fun observePendingHcCount(): Flow<Int> =
        database.workoutDao().observePendingHcCount()

    suspend fun startWorkout(routineDayId: Long?, tookPreWorkout: Boolean, customTitle: String? = null): Long =
        withContext(Dispatchers.IO) {
            seeder.ensureSeeded()
            val existing = database.workoutDao().getActiveWorkoutOnce()
            if (existing != null) return@withContext existing.workout.id

            val now = Instant.now()
            val hasRecentPre = supplementRepository.findRecentPreWorkoutLog(90L) != null
            val effectivePre = tookPreWorkout || hasRecentPre
            val dayWithExercises = routineDayId?.let { database.routineDao().getDayWithExercises(it) }
            val title = customTitle?.takeIf { it.isNotBlank() } ?: dayWithExercises?.day?.name

            val workoutId = database.withTransaction {
                val wId = database.workoutDao().insertWorkout(
                    WorkoutEntity(
                        startedAt = now,
                        routineDayId = routineDayId,
                        title = title,
                        source = DataSource.APP,
                        externalId = null,
                        tookPreWorkout = effectivePre,
                        isInProgress = true,
                        hcStatus = HcStatus.NOT_ATTEMPTED,
                        updatedAt = now,
                        syncState = SyncState.PENDING_UPLOAD
                    )
                )

                val planned = dayWithExercises?.exercises?.sortedBy { it.dayExercise.orderIndex }.orEmpty()
                planned.forEachIndexed { idx, item ->
                    val weId = database.workoutDao().insertWorkoutExercise(
                        WorkoutExerciseEntity(
                            workoutId = wId,
                            exerciseId = item.exercise.id,
                            orderIndex = idx,
                            supersetGroup = item.dayExercise.supersetGroup,
                            updatedAt = now
                        )
                    )
                    val lastSets = database.workoutDao().getLastCompletedSetsForExercise(item.exercise.id)
                    val targetSetCount = item.dayExercise.targetSets.coerceAtLeast(lastSets.size.coerceAtLeast(1))
                    val prefilled = (0 until targetSetCount).map { sIdx ->
                        val prev = lastSets.getOrNull(sIdx) ?: lastSets.lastOrNull()
                        WorkoutSetEntity(
                            workoutExerciseId = weId,
                            setIndex = sIdx,
                            weightKg = prev?.weightKg ?: if (item.exercise.type == ExerciseType.BODYWEIGHT) 0.0 else null,
                            reps = prev?.reps ?: item.dayExercise.targetReps
                                ?.split(",")?.getOrNull(sIdx)?.trim()?.toIntOrNull(),
                            setType = SetType.WORK,
                            completedAt = null,
                            updatedAt = now
                        )
                    }
                    if (prefilled.isNotEmpty()) {
                        database.workoutDao().insertWorkoutSets(prefilled)
                    }
                }
                wId
            }
            supplementRepository.syncPreWorkoutOnWorkoutStart(workoutId, effectivePre)
            workoutId
        }

    suspend fun togglePreWorkout(workoutId: Long, took: Boolean) = withContext(Dispatchers.IO) {
        val w = database.workoutDao().getWorkoutById(workoutId) ?: return@withContext
        database.workoutDao().updateWorkout(
            w.copy(tookPreWorkout = took, updatedAt = Instant.now(), syncState = SyncState.PENDING_UPLOAD)
        )
        supplementRepository.syncPreWorkoutOnWorkoutToggle(workoutId, took)
    }

    suspend fun addExerciseToWorkout(workoutId: Long, exerciseId: Long) = withContext(Dispatchers.IO) {
        val full = database.workoutDao().getWorkoutFullOnce(workoutId) ?: return@withContext
        val exercise = database.exerciseDao().getById(exerciseId) ?: return@withContext
        val nextOrder = (full.exercises.maxOfOrNull { it.workoutExercise.orderIndex } ?: -1) + 1
        val lastSets = database.workoutDao().getLastCompletedSetsForExercise(exerciseId)
        val now = Instant.now()

        database.withTransaction {
            val weId = database.workoutDao().insertWorkoutExercise(
                WorkoutExerciseEntity(
                    workoutId = workoutId,
                    exerciseId = exerciseId,
                    orderIndex = nextOrder,
                    updatedAt = now
                )
            )
            val initialSets = if (lastSets.isNotEmpty()) {
                lastSets.mapIndexed { idx, prev ->
                    WorkoutSetEntity(
                        workoutExerciseId = weId,
                        setIndex = idx,
                        weightKg = prev.weightKg,
                        reps = prev.reps,
                        setType = SetType.WORK,
                        completedAt = null,
                        updatedAt = now
                    )
                }
            } else {
                listOf(
                    WorkoutSetEntity(
                        workoutExerciseId = weId,
                        setIndex = 0,
                        weightKg = if (exercise.type == ExerciseType.BODYWEIGHT) 0.0 else null,
                        reps = null,
                        setType = SetType.WORK,
                        completedAt = null,
                        updatedAt = now
                    )
                )
            }
            database.workoutDao().insertWorkoutSets(initialSets)
        }
    }

    suspend fun removeExerciseFromWorkout(workoutExerciseId: Long) = withContext(Dispatchers.IO) {
        val now = Instant.now()
        database.withTransaction {
            database.workoutDao().softDeleteWorkoutSetsForExercise(workoutExerciseId, now)
            database.workoutDao().softDeleteWorkoutExerciseById(workoutExerciseId, now)
        }
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun moveExercise(workoutId: Long, workoutExerciseId: Long, delta: Int) = withContext(Dispatchers.IO) {
        val full = database.workoutDao().getWorkoutFullOnce(workoutId) ?: return@withContext
        val sorted = full.exercises.map { it.workoutExercise }.sortedBy { it.orderIndex }.toMutableList()
        val idx = sorted.indexOfFirst { it.id == workoutExerciseId }
        val target = idx + delta
        if (idx < 0 || target !in sorted.indices) return@withContext
        val moved = sorted.removeAt(idx)
        sorted.add(target, moved)
        val now = Instant.now()
        database.withTransaction {
            sorted.forEachIndexed { i, item ->
                database.workoutDao().updateWorkoutExercise(
                    item.copy(orderIndex = i, updatedAt = now, syncState = SyncState.PENDING_UPLOAD)
                )
            }
        }
    }

    suspend fun updateExerciseNote(workoutExerciseId: Long, note: String?) = withContext(Dispatchers.IO) {
        val target = database.workoutDao().getWorkoutExerciseById(workoutExerciseId) ?: return@withContext
        database.workoutDao().updateWorkoutExercise(
            target.copy(note = note?.takeIf { it.isNotBlank() }, updatedAt = Instant.now(), syncState = SyncState.PENDING_UPLOAD)
        )
    }

    suspend fun addSet(workoutExerciseId: Long) = withContext(Dispatchers.IO) {
        val last = database.workoutDao().getLastSetForWorkoutExercise(workoutExerciseId)
        val maxIdx = database.workoutDao().getMaxSetIndexForWorkoutExercise(workoutExerciseId)
        val nextIdx = (maxIdx ?: -1) + 1
        database.workoutDao().insertWorkoutSet(
            WorkoutSetEntity(
                workoutExerciseId = workoutExerciseId,
                setIndex = nextIdx,
                weightKg = last?.weightKg,
                reps = last?.reps,
                setType = SetType.WORK,
                completedAt = null,
                updatedAt = Instant.now()
            )
        )
    }

    suspend fun updateSetValues(
        set: WorkoutSetEntity,
        weightKg: Double?,
        reps: Int?,
        setType: SetType,
        rpe: Float?,
        recomputeWorkoutId: Long? = null
    ) = withContext(Dispatchers.IO) {
        val updated = set.copy(
            weightKg = weightKg,
            reps = reps,
            setType = setType,
            rpe = rpe,
            rir = rpe?.let { (10f - it).toInt().coerceIn(0, 5) },
            updatedAt = Instant.now(),
            syncState = SyncState.PENDING_UPLOAD
        )
        database.workoutDao().updateWorkoutSet(updated)
        if (recomputeWorkoutId != null) {
            metricsRecomputer.recompute(recomputeWorkoutId)
            CloudSyncWorker.enqueueDebouncedIncremental(context)
        }
    }

    suspend fun toggleSetCompleted(
        workoutId: Long,
        workoutExerciseId: Long,
        exerciseId: Long,
        set: WorkoutSetEntity,
        weightKg: Double?,
        reps: Int?,
        rpe: Float?,
        setType: SetType,
        bodyWeightKg: Double = 0.0
    ): List<LivePrHit> = withContext(Dispatchers.IO) {
        val now = Instant.now()
        val completing = set.completedAt == null
        val updated = set.copy(
            weightKg = weightKg,
            reps = reps,
            rpe = rpe,
            rir = rpe?.let { (10f - it).toInt().coerceIn(0, 5) },
            setType = setType,
            completedAt = if (completing) now else null,
            updatedAt = now,
            syncState = SyncState.PENDING_UPLOAD
        )
        database.workoutDao().updateWorkoutSet(updated)

        if (!completing) return@withContext emptyList()

        val exercise = database.exerciseDao().getById(exerciseId) ?: return@withContext emptyList()
        val effectiveBw = if (bodyWeightKg > 0.0) {
            bodyWeightKg
        } else {
            database.bodyWeightDao().getLatestValid()?.kg ?: 105.0
        }
        val fullWorkout = database.workoutDao().getWorkoutFullOnce(workoutId)
        val currentSessionVol = fullWorkout?.exercises
            ?.firstOrNull { it.workoutExercise.id == workoutExerciseId }
            ?.sets
            ?.filter { it.setType != SetType.WARMUP && it.completedAt != null }
            ?.sumOf {
                EffectiveLoadCalculator.effectiveWeightKg(exercise.type, it.weightKg, effectiveBw) *
                    (it.reps ?: 0)
            }
            ?: 0.0

        val priorCompleted = database.workoutDao().getCompletedWorkoutsOnceForExercise(exerciseId)
        PrEngine.detectLiveSetPrs(
            exerciseType = exercise.type,
            weightKg = weightKg,
            reps = reps,
            rpe = rpe,
            setType = setType,
            priorSessions = priorCompleted,
            currentSessionWeightVolume = currentSessionVol,
            bodyWeightKg = effectiveBw
        )
    }

    suspend fun deleteSet(setId: Long, recomputeWorkoutId: Long? = null) = withContext(Dispatchers.IO) {
        database.workoutDao().softDeleteWorkoutSetById(setId, Instant.now())
        if (recomputeWorkoutId != null) {
            metricsRecomputer.recompute(recomputeWorkoutId)
        }
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun finishWorkout(workoutId: Long): Long = withContext(Dispatchers.IO) {
        val full = database.workoutDao().getWorkoutFullOnce(workoutId) ?: return@withContext workoutId
        val now = Instant.now()
        val hasAnyCompleted = full.exercises.any { ex ->
            ex.sets.any { it.deletedAt == null && it.completedAt != null }
        }

        database.withTransaction {
            val activePairs = mutableListOf<Pair<com.gymtracker.app.data.db.WorkoutExerciseWithSets, List<WorkoutSetEntity>>>()
            for (ex in full.exercises.sortedBy { it.workoutExercise.orderIndex }) {
                val uncompleted = ex.sets.filter { it.completedAt == null }
                uncompleted.forEach { database.workoutDao().deleteWorkoutSetById(it.id) }
                val completedSets = ex.sets
                    .filter { it.deletedAt == null && it.completedAt != null }
                    .sortedWith(compareBy<WorkoutSetEntity>({ it.completedAt }, { it.setIndex }))
                if (completedSets.isEmpty()) {
                    database.workoutDao().deleteWorkoutExerciseById(ex.workoutExercise.id)
                } else {
                    activePairs += ex to completedSets
                }
            }

            // Record actual chronological execution order (earliest completed set per exercise)
            val chronological = activePairs.sortedWith(
                compareBy<Pair<com.gymtracker.app.data.db.WorkoutExerciseWithSets, List<WorkoutSetEntity>>>(
                    { (_, sets) -> sets.minOf { it.completedAt!! } },
                    { (ex, _) -> ex.workoutExercise.orderIndex }
                )
            )
            chronological.forEachIndexed { nextExOrder, (ex, completedSets) ->
                if (ex.workoutExercise.orderIndex != nextExOrder) {
                    database.workoutDao().updateWorkoutExercise(
                        ex.workoutExercise.copy(
                            orderIndex = nextExOrder,
                            updatedAt = now,
                            syncState = SyncState.PENDING_UPLOAD
                        )
                    )
                }
                completedSets.forEachIndexed { idx, s ->
                    if (s.setIndex != idx) {
                        database.workoutDao().updateWorkoutSet(
                            s.copy(
                                setIndex = idx,
                                updatedAt = now,
                                syncState = SyncState.PENDING_UPLOAD
                            )
                        )
                    }
                }
            }
            database.workoutDao().updateWorkout(
                full.workout.copy(
                    endedAt = now,
                    isInProgress = false,
                    excludedFromStats = !hasAnyCompleted || full.workout.excludedFromStats,
                    hcStatus = if (hasAnyCompleted) HcStatus.PENDING else HcStatus.NOT_ATTEMPTED,
                    updatedAt = now,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )
        }

        metricsRecomputer.recompute(workoutId)
        if (hasAnyCompleted) {
            MergeWorker.enqueueForWorkout(context, workoutId, initialDelayMinutes = 2)
        }
        WidgetRefresher.refreshAll(context)
        CloudSyncWorker.enqueueDebouncedIncremental(context)
        workoutId
    }

    suspend fun discardWorkout(workoutId: Long) = withContext(Dispatchers.IO) {
        val now = Instant.now()
        database.withTransaction {
            database.workoutDao().softDeleteWorkoutSetsForWorkout(workoutId, now)
            database.workoutDao().softDeleteWorkoutExercisesForWorkout(workoutId, now)
            database.workoutDao().softDeleteWorkoutById(workoutId, now)
        }
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun addManualBodyWeight(date: LocalDate, kg: Double) = withContext(Dispatchers.IO) {
        val existing = database.bodyWeightDao().findByDateAndSource(date, DataSource.APP)
        val now = Instant.now()
        database.bodyWeightDao().upsert(
            if (existing != null) {
                // Preserve existing fatPercent and all 9 tape measurements
                existing.copy(
                    kg = kg,
                    flaggedOutlier = false,
                    deletedAt = null,
                    updatedAt = now,
                    syncState = SyncState.PENDING_UPLOAD
                )
            } else {
                BodyWeightEntity(
                    date = date,
                    kg = kg,
                    source = DataSource.APP,
                    flaggedOutlier = false,
                    deletedAt = null,
                    updatedAt = now,
                    syncState = SyncState.PENDING_UPLOAD
                )
            }
        )
        com.gymtracker.app.widget.WidgetRefresher.refreshAll(context)
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun toggleBodyWeightOutlier(entry: BodyWeightEntity) = withContext(Dispatchers.IO) {
        database.bodyWeightDao().upsert(
            entry.copy(flaggedOutlier = !entry.flaggedOutlier, updatedAt = Instant.now(), syncState = SyncState.PENDING_UPLOAD)
        )
        com.gymtracker.app.widget.WidgetRefresher.refreshAll(context)
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    private suspend fun com.gymtracker.app.data.db.WorkoutDao.getCompletedWorkoutsOnceForExercise(
        exerciseId: Long
    ): List<ExerciseSessionInput> {
        val rows = getExerciseHistorySetsDesc(exerciseId)
        if (rows.isEmpty()) return emptyList()
        return rows.groupBy { it.workoutId }.map { (wId, setRows) ->
            val first = setRows.first()
            ExerciseSessionInput(
                workoutId = wId,
                startedAt = first.startedAt,
                workoutTitle = first.workoutTitle,
                note = first.note,
                blockAvgHr = null,
                blockMaxHr = null,
                sets = setRows.map { s ->
                    PrSetInput(s.setId, s.setIndex, s.weightKg, s.reps, s.rpe, s.setType, null)
                }
            )
        }
    }
}
