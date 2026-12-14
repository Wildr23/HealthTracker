package com.gymtracker.app.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

data class WorkoutExerciseWithSets(
    @Embedded val workoutExercise: WorkoutExerciseEntity,
    @Relation(parentColumn = "exerciseId", entityColumn = "id")
    val exercise: ExerciseEntity,
    @Relation(parentColumn = "id", entityColumn = "workoutExerciseId")
    val sets: List<WorkoutSetEntity>,
    @Relation(parentColumn = "id", entityColumn = "workoutExerciseId")
    val blockMetrics: ExerciseBlockMetricsEntity?
)

data class WorkoutFull(
    @Embedded val workout: WorkoutEntity,
    @Relation(
        entity = WorkoutExerciseEntity::class,
        parentColumn = "id",
        entityColumn = "workoutId"
    )
    val exercises: List<WorkoutExerciseWithSets>,
    @Relation(parentColumn = "id", entityColumn = "workoutId")
    val metrics: WorkoutMetricsEntity?
)

data class RoutineDayExerciseWithExercise(
    @Embedded val dayExercise: RoutineDayExerciseEntity,
    @Relation(parentColumn = "exerciseId", entityColumn = "id")
    val exercise: ExerciseEntity
)

data class RoutineDayWithExercises(
    @Embedded val day: RoutineDayEntity,
    @Relation(
        entity = RoutineDayExerciseEntity::class,
        parentColumn = "id",
        entityColumn = "routineDayId"
    )
    val exercises: List<RoutineDayExerciseWithExercise>
)

data class RoutineWithDays(
    @Embedded val routine: RoutineEntity,
    @Relation(
        entity = RoutineDayEntity::class,
        parentColumn = "id",
        entityColumn = "routineId"
    )
    val days: List<RoutineDayWithExercises>
)

data class ExerciseSessionRow(
    val workoutId: Long,
    val workoutStartedAt: Instant,
    val workoutTitle: String?,
    val workoutExerciseId: Long,
    val note: String?,
    val blockAvgHr: Int?,
    val blockMaxHr: Int?
)

@Dao
interface ExerciseDao {
    @Query("SELECT * FROM exercises WHERE deletedAt IS NULL AND isArchived = 0 ORDER BY nameEn ASC")
    fun observeAll(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercises WHERE deletedAt IS NULL")
    suspend fun getAllOnce(): List<ExerciseEntity>

    @Query("SELECT * FROM exercises WHERE id = :id")
    suspend fun getById(id: Long): ExerciseEntity?

    @Query("SELECT * FROM exercises WHERE id = :id")
    fun observeById(id: Long): Flow<ExerciseEntity?>

    @Query("SELECT * FROM exercises WHERE slug = :slug LIMIT 1")
    suspend fun getBySlug(slug: String): ExerciseEntity?

    @Query("SELECT * FROM exercises WHERE remoteId = :remoteId LIMIT 1")
    suspend fun getByRemoteId(remoteId: String): ExerciseEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: ExerciseEntity): Long

    @Update
    suspend fun update(entity: ExerciseEntity)

    @Query("UPDATE exercises SET techniqueJsonUk = :json, updatedAt = :updatedAt, syncState = 'PENDING_UPLOAD' WHERE id = :exerciseId")
    suspend fun updateTechniqueJsonUk(exerciseId: Long, json: String?, updatedAt: Instant = Instant.now())

    @Query("UPDATE exercises SET techniqueJsonEn = :json, updatedAt = :updatedAt, syncState = 'PENDING_UPLOAD' WHERE id = :exerciseId")
    suspend fun updateTechniqueJsonEn(exerciseId: Long, json: String?, updatedAt: Instant = Instant.now())

    @Query(
        """
        SELECT exerciseId, COUNT(*) as cnt
        FROM workout_exercises we
        INNER JOIN workouts w ON w.id = we.workoutId
        WHERE w.excludedFromStats = 0 AND w.deletedAt IS NULL AND we.deletedAt IS NULL
        GROUP BY exerciseId
        """
    )
    fun observeUsageCounts(): Flow<List<ExerciseUsageCount>>
}

data class ExerciseUsageCount(
    val exerciseId: Long,
    val cnt: Int
)

data class ExerciseHistorySetRow(
    val workoutId: Long,
    val startedAt: Instant,
    val workoutTitle: String,
    val note: String?,
    val setId: Long,
    val setIndex: Int,
    val weightKg: Double?,
    val reps: Int?,
    val rpe: Float?,
    val setType: SetType
)

@Dao
interface RoutineDao {
    @Transaction
    @Query("SELECT * FROM routines WHERE deletedAt IS NULL ORDER BY id DESC")
    fun observeRoutinesWithDays(): Flow<List<RoutineWithDays>>

    @Transaction
    @Query("SELECT * FROM routine_days WHERE id = :dayId")
    suspend fun getDayWithExercises(dayId: Long): RoutineDayWithExercises?

    @Query("SELECT * FROM routines WHERE source = :source AND externalId = :externalId LIMIT 1")
    suspend fun findRoutineByExternalId(source: DataSource, externalId: String): RoutineEntity?

    @Query("SELECT * FROM routine_days WHERE source = :source AND externalId = :externalId LIMIT 1")
    suspend fun findDayByExternalId(source: DataSource, externalId: String): RoutineDayEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertRoutine(routine: RoutineEntity): Long

    @Update
    suspend fun updateRoutine(routine: RoutineEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDay(day: RoutineDayEntity): Long

    @Update
    suspend fun updateDay(day: RoutineDayEntity)

    @Query("DELETE FROM routine_day_exercises WHERE routineDayId = :dayId")
    suspend fun deleteDayExercises(dayId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDayExerciseIgnore(item: RoutineDayExerciseEntity): Long

    @Update
    suspend fun updateDayExercise(item: RoutineDayExerciseEntity)

    @Transaction
    suspend fun insertDayExercises(items: List<RoutineDayExerciseEntity>) {
        for (item in items) {
            upsertDayExercise(item)
        }
    }

    @Query("SELECT * FROM routines WHERE deletedAt IS NULL")
    suspend fun getAllRoutinesOnce(): List<RoutineEntity>

    @Query("SELECT * FROM routines")
    suspend fun getAllRoutinesIncludingDeletedOnce(): List<RoutineEntity>

    @Query("SELECT * FROM routine_days WHERE deletedAt IS NULL")
    suspend fun getAllDaysOnce(): List<RoutineDayEntity>

    @Query("SELECT * FROM routine_days")
    suspend fun getAllDaysIncludingDeletedOnce(): List<RoutineDayEntity>

    @Query("SELECT * FROM routine_day_exercises WHERE deletedAt IS NULL")
    suspend fun getAllDayExercisesOnce(): List<RoutineDayExerciseEntity>

    @Query("SELECT * FROM routine_day_exercises")
    suspend fun getAllDayExercisesIncludingDeletedOnce(): List<RoutineDayExerciseEntity>

    @Query("SELECT * FROM routines WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findRoutineByRemoteId(remoteId: String): RoutineEntity?

    @Query("SELECT * FROM routine_days WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findDayByRemoteId(remoteId: String): RoutineDayEntity?

    @Query("SELECT * FROM routine_day_exercises WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findDayExerciseByRemoteId(remoteId: String): RoutineDayExerciseEntity?

    @Transaction
    suspend fun upsertDayExercise(item: RoutineDayExerciseEntity): Long {
        val insertedId = insertDayExerciseIgnore(item)
        if (insertedId != -1L) return insertedId
        updateDayExercise(item)
        return item.id
    }

    @Query("SELECT * FROM routines WHERE id = :id LIMIT 1")
    suspend fun getRoutineById(id: Long): RoutineEntity?

    @Query("SELECT * FROM routine_days WHERE id = :id LIMIT 1")
    suspend fun getDayById(id: Long): RoutineDayEntity?

    @Query("SELECT * FROM routine_days WHERE routineId = :routineId AND deletedAt IS NULL ORDER BY orderIndex ASC, id ASC")
    suspend fun getActiveDaysForRoutine(routineId: Long): List<RoutineDayEntity>

    @Query("SELECT * FROM routine_day_exercises WHERE routineDayId = :dayId AND deletedAt IS NULL ORDER BY orderIndex ASC, id ASC")
    suspend fun getActiveDayExercises(dayId: Long): List<RoutineDayExerciseEntity>

    @Query("SELECT * FROM routine_day_exercises WHERE id = :id LIMIT 1")
    suspend fun getDayExerciseById(id: Long): RoutineDayExerciseEntity?

    @Query("DELETE FROM routine_day_exercises WHERE id = :id")
    suspend fun deleteDayExerciseById(id: Long)

    @Query("UPDATE routine_day_exercises SET deletedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE id = :id")
    suspend fun softDeleteDayExerciseById(id: Long, now: Instant)
}

@Dao
interface WorkoutDao {
    @Transaction
    @Query("SELECT * FROM workouts WHERE deletedAt IS NULL AND isInProgress = 0 ORDER BY startedAt DESC")
    fun observeCompletedWorkoutsFull(): Flow<List<WorkoutFull>>

    @Transaction
    @Query("SELECT * FROM workouts WHERE deletedAt IS NULL AND isInProgress = 1 ORDER BY startedAt DESC LIMIT 1")
    fun observeActiveWorkout(): Flow<WorkoutFull?>

    @Transaction
    @Query("SELECT * FROM workouts WHERE deletedAt IS NULL AND isInProgress = 1 ORDER BY startedAt DESC LIMIT 1")
    suspend fun getActiveWorkoutOnce(): WorkoutFull?

    @Transaction
    @Query("SELECT * FROM workouts WHERE id = :workoutId")
    fun observeWorkoutFull(workoutId: Long): Flow<WorkoutFull?>

    @Transaction
    @Query("SELECT * FROM workouts WHERE id = :workoutId")
    suspend fun getWorkoutFullOnce(workoutId: Long): WorkoutFull?

    @Query("SELECT * FROM workouts WHERE id = :workoutId")
    suspend fun getWorkoutById(workoutId: Long): WorkoutEntity?

    @Query("SELECT * FROM workouts WHERE source = :source AND externalId = :externalId LIMIT 1")
    suspend fun findByExternalId(source: DataSource, externalId: String): WorkoutEntity?

    @Query("SELECT * FROM workouts WHERE deletedAt IS NULL AND isInProgress = 0 AND hcStatus IN (:statuses)")
    suspend fun getByHcStatus(statuses: List<HcStatus>): List<WorkoutEntity>

    @Query("SELECT COUNT(*) FROM workouts WHERE deletedAt IS NULL AND isInProgress = 0 AND hcStatus = 'PENDING'")
    fun observePendingHcCount(): Flow<Int>

    @Query("SELECT * FROM workouts WHERE deletedAt IS NULL AND isInProgress = 0 AND excludedFromStats = 0 AND startedAt >= :fromInstant ORDER BY startedAt ASC")
    suspend fun getWorkoutsSince(fromInstant: Instant): List<WorkoutEntity>

    @Query("SELECT * FROM workouts WHERE deletedAt IS NULL")
    suspend fun getAllWorkoutsOnce(): List<WorkoutEntity>

    @Query("SELECT * FROM workouts")
    suspend fun getAllWorkoutsIncludingDeletedOnce(): List<WorkoutEntity>

    @Query("SELECT * FROM workout_exercises WHERE deletedAt IS NULL")
    suspend fun getAllWorkoutExercisesOnce(): List<WorkoutExerciseEntity>

    @Query("SELECT * FROM workout_exercises")
    suspend fun getAllWorkoutExercisesIncludingDeletedOnce(): List<WorkoutExerciseEntity>

    @Query("SELECT * FROM workout_sets WHERE deletedAt IS NULL")
    suspend fun getAllWorkoutSetsOnce(): List<WorkoutSetEntity>

    @Query("SELECT * FROM workout_sets")
    suspend fun getAllWorkoutSetsIncludingDeletedOnce(): List<WorkoutSetEntity>

    @Query("UPDATE workouts SET deletedAt = :now, updatedAt = :now, isInProgress = 0, syncState = 'PENDING_UPLOAD' WHERE id = :id")
    suspend fun softDeleteWorkoutById(id: Long, now: Instant)

    @Query("UPDATE workout_exercises SET deletedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE workoutId = :workoutId AND deletedAt IS NULL")
    suspend fun softDeleteWorkoutExercisesForWorkout(workoutId: Long, now: Instant)

    @Query("UPDATE workout_sets SET deletedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE workoutExerciseId IN (SELECT id FROM workout_exercises WHERE workoutId = :workoutId) AND deletedAt IS NULL")
    suspend fun softDeleteWorkoutSetsForWorkout(workoutId: Long, now: Instant)

    @Query("UPDATE workout_exercises SET deletedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE id = :id")
    suspend fun softDeleteWorkoutExerciseById(id: Long, now: Instant)

    @Query("UPDATE workout_sets SET deletedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE workoutExerciseId = :workoutExerciseId AND deletedAt IS NULL")
    suspend fun softDeleteWorkoutSetsForExercise(workoutExerciseId: Long, now: Instant)

    @Query("UPDATE workout_sets SET deletedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE id = :id")
    suspend fun softDeleteWorkoutSetById(id: Long, now: Instant)

    @Query("SELECT * FROM workout_exercises WHERE id = :id LIMIT 1")
    suspend fun getWorkoutExerciseById(id: Long): WorkoutExerciseEntity?

    @Query("SELECT MAX(setIndex) FROM workout_sets WHERE workoutExerciseId = :workoutExerciseId AND deletedAt IS NULL")
    suspend fun getMaxSetIndexForWorkoutExercise(workoutExerciseId: Long): Int?

    @Query("SELECT * FROM workout_sets WHERE workoutExerciseId = :workoutExerciseId AND deletedAt IS NULL ORDER BY setIndex DESC LIMIT 1")
    suspend fun getLastSetForWorkoutExercise(workoutExerciseId: Long): WorkoutSetEntity?

    @Query(
        """
        SELECT w.id AS workoutId, w.startedAt AS startedAt, w.title AS workoutTitle, we.note AS note,
               ws.id AS setId, ws.setIndex AS setIndex, ws.weightKg AS weightKg, ws.reps AS reps,
               ws.rpe AS rpe, ws.setType AS setType
        FROM workout_sets ws
        INNER JOIN workout_exercises we ON ws.workoutExerciseId = we.id
        INNER JOIN workouts w ON we.workoutId = w.id
        WHERE we.exerciseId = :exerciseId
          AND w.isInProgress = 0
          AND w.excludedFromStats = 0
          AND w.deletedAt IS NULL
          AND we.deletedAt IS NULL
          AND ws.deletedAt IS NULL
        ORDER BY w.startedAt DESC, ws.setIndex ASC
        """
    )
    suspend fun getExerciseHistorySetsDesc(exerciseId: Long): List<ExerciseHistorySetRow>

    @Query("SELECT * FROM workouts WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findWorkoutByRemoteId(remoteId: String): WorkoutEntity?

    @Query("SELECT * FROM workout_exercises WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findWorkoutExerciseByRemoteId(remoteId: String): WorkoutExerciseEntity?

    @Query("SELECT * FROM workout_sets WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findWorkoutSetByRemoteId(remoteId: String): WorkoutSetEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertWorkout(workout: WorkoutEntity): Long

    @Update
    suspend fun updateWorkout(workout: WorkoutEntity)

    @Query("UPDATE workouts SET aiPlanJson = :json, updatedAt = :updatedAt, syncState = 'PENDING_UPLOAD' WHERE id = :workoutId")
    suspend fun updateAiPlanJson(workoutId: Long, json: String?, updatedAt: Instant = Instant.now())

    @Query("UPDATE workouts SET aiRecapJson = :json, updatedAt = :updatedAt, syncState = 'PENDING_UPLOAD' WHERE id = :workoutId")
    suspend fun updateAiRecapJson(workoutId: Long, json: String?, updatedAt: Instant = Instant.now())

    @Query("DELETE FROM workout_exercises WHERE workoutId = :workoutId")
    suspend fun deleteWorkoutExercisesForWorkout(workoutId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWorkoutExerciseIgnore(item: WorkoutExerciseEntity): Long

    @Transaction
    suspend fun insertWorkoutExercise(item: WorkoutExerciseEntity): Long {
        val insertedId = insertWorkoutExerciseIgnore(item)
        if (insertedId != -1L) return insertedId
        updateWorkoutExercise(item)
        return item.id
    }

    @Update
    suspend fun updateWorkoutExercise(item: WorkoutExerciseEntity)

    @Query("DELETE FROM workout_exercises WHERE id = :workoutExerciseId")
    suspend fun deleteWorkoutExerciseById(workoutExerciseId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWorkoutSetIgnore(item: WorkoutSetEntity): Long

    @Transaction
    suspend fun insertWorkoutSet(item: WorkoutSetEntity): Long {
        val insertedId = insertWorkoutSetIgnore(item)
        if (insertedId != -1L) return insertedId
        updateWorkoutSet(item)
        return item.id
    }

    @Transaction
    suspend fun insertWorkoutSets(items: List<WorkoutSetEntity>): List<Long> =
        items.map { insertWorkoutSet(it) }

    @Update
    suspend fun updateWorkoutSet(item: WorkoutSetEntity)

    @Query("DELETE FROM workout_sets WHERE id = :setId")
    suspend fun deleteWorkoutSetById(setId: Long)

    @Query("DELETE FROM workouts WHERE id = :workoutId")
    suspend fun deleteWorkoutById(workoutId: Long)

    @Query(
        """
        SELECT w.id as workoutId, w.startedAt as workoutStartedAt, w.title as workoutTitle,
               we.id as workoutExerciseId, we.note as note,
               ebm.avgHr as blockAvgHr, ebm.maxHr as blockMaxHr
        FROM workout_exercises we
        INNER JOIN workouts w ON w.id = we.workoutId
        LEFT JOIN exercise_block_metrics ebm ON ebm.workoutExerciseId = we.id
        WHERE we.exerciseId = :exerciseId
          AND w.deletedAt IS NULL AND w.isInProgress = 0 AND w.excludedFromStats = 0
          AND we.deletedAt IS NULL
        ORDER BY w.startedAt ASC
        """
    )
    fun observeExerciseHistoryRows(exerciseId: Long): Flow<List<ExerciseSessionRow>>

    @Query(
        """
        SELECT ws.*
        FROM workout_sets ws
        INNER JOIN workout_exercises we ON we.id = ws.workoutExerciseId
        INNER JOIN workouts w ON w.id = we.workoutId
        WHERE we.exerciseId = :exerciseId
          AND w.deletedAt IS NULL AND w.isInProgress = 0 AND w.excludedFromStats = 0
          AND we.deletedAt IS NULL AND ws.deletedAt IS NULL
        ORDER BY w.startedAt ASC, ws.setIndex ASC
        """
    )
    fun observeSetsForExercise(exerciseId: Long): Flow<List<WorkoutSetEntity>>

    @Query(
        """
        SELECT ws.*
        FROM workout_sets ws
        INNER JOIN workout_exercises we ON we.id = ws.workoutExerciseId
        INNER JOIN workouts w ON w.id = we.workoutId
        WHERE we.exerciseId = :exerciseId
          AND w.deletedAt IS NULL AND w.isInProgress = 0 AND w.excludedFromStats = 0
          AND we.deletedAt IS NULL AND ws.deletedAt IS NULL
        ORDER BY w.startedAt DESC, ws.setIndex ASC
        """
    )
    suspend fun getSetsForExerciseDesc(exerciseId: Long): List<WorkoutSetEntity>

    @Query(
        """
        SELECT ws.*
        FROM workout_sets ws
        INNER JOIN workout_exercises we ON we.id = ws.workoutExerciseId
        INNER JOIN workouts w ON w.id = we.workoutId
        WHERE we.exerciseId = :exerciseId
          AND w.deletedAt IS NULL AND w.isInProgress = 0 AND w.excludedFromStats = 0
          AND we.id = (
              SELECT we2.id FROM workout_exercises we2
              INNER JOIN workouts w2 ON w2.id = we2.workoutId
              WHERE we2.exerciseId = :exerciseId AND w2.isInProgress = 0 AND w2.excludedFromStats = 0 AND w2.deletedAt IS NULL
              ORDER BY w2.startedAt DESC LIMIT 1
          )
        ORDER BY ws.setIndex ASC
        """
    )
    suspend fun getLastCompletedSetsForExercise(exerciseId: Long): List<WorkoutSetEntity>
}

@Dao
interface MetricsDao {
    @Query("SELECT * FROM hr_samples WHERE workoutId = :workoutId ORDER BY time ASC")
    fun observeHrSamples(workoutId: Long): Flow<List<HrSampleEntity>>

    @Query("SELECT * FROM hr_samples WHERE workoutId = :workoutId ORDER BY time ASC")
    suspend fun getHrSamplesOnce(workoutId: Long): List<HrSampleEntity>

    @Query("DELETE FROM hr_samples WHERE workoutId = :workoutId")
    suspend fun deleteHrSamples(workoutId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHrSamples(samples: List<HrSampleEntity>)

    @Query("SELECT * FROM calorie_buckets WHERE workoutId = :workoutId ORDER BY startTime ASC")
    suspend fun getCalorieBucketsOnce(workoutId: Long): List<CalorieBucketEntity>

    @Query("DELETE FROM calorie_buckets WHERE workoutId = :workoutId")
    suspend fun deleteCalorieBuckets(workoutId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCalorieBuckets(buckets: List<CalorieBucketEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkoutMetrics(metrics: WorkoutMetricsEntity)

    @Query("SELECT * FROM workout_metrics WHERE workoutId = :workoutId")
    suspend fun getWorkoutMetrics(workoutId: Long): WorkoutMetricsEntity?

    @Query("SELECT * FROM workout_metrics")
    suspend fun getAllWorkoutMetricsOnce(): List<WorkoutMetricsEntity>

    @Query("SELECT * FROM hr_samples ORDER BY workoutId ASC, time ASC")
    suspend fun getAllHrSamplesOnce(): List<HrSampleEntity>

    @Query("SELECT * FROM calorie_buckets ORDER BY workoutId ASC, startTime ASC")
    suspend fun getAllCalorieBucketsOnce(): List<CalorieBucketEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSetMetrics(metrics: List<SetMetricsEntity>)

    @Query(
        """
        SELECT sm.* FROM set_metrics sm
        INNER JOIN workout_sets ws ON ws.id = sm.setId
        INNER JOIN workout_exercises we ON we.id = ws.workoutExerciseId
        WHERE we.workoutId = :workoutId
        """
    )
    fun observeSetMetricsForWorkout(workoutId: Long): Flow<List<SetMetricsEntity>>

    @Query(
        """
        SELECT sm.* FROM set_metrics sm
        INNER JOIN workout_sets ws ON ws.id = sm.setId
        INNER JOIN workout_exercises we ON we.id = ws.workoutExerciseId
        WHERE we.workoutId = :workoutId
        """
    )
    suspend fun getSetMetricsForWorkoutOnce(workoutId: Long): List<SetMetricsEntity>

    @Query(
        """
        SELECT sm.* FROM set_metrics sm
        INNER JOIN workout_sets ws ON ws.id = sm.setId
        INNER JOIN workout_exercises we ON we.id = ws.workoutExerciseId
        WHERE we.exerciseId = :exerciseId
        """
    )
    fun observeSetMetricsForExercise(exerciseId: Long): Flow<List<SetMetricsEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExerciseBlockMetrics(metrics: List<ExerciseBlockMetricsEntity>)
}

@Dao
interface BodyWeightDao {
    @Query("SELECT * FROM body_weights WHERE deletedAt IS NULL ORDER BY date DESC")
    fun observeAll(): Flow<List<BodyWeightEntity>>

    @Query("SELECT * FROM body_weights WHERE deletedAt IS NULL ORDER BY date ASC")
    suspend fun getAllAsc(): List<BodyWeightEntity>

    @Query("SELECT * FROM body_weights ORDER BY date ASC")
    suspend fun getAllIncludingDeletedOnce(): List<BodyWeightEntity>

    @Query("SELECT * FROM body_weights WHERE deletedAt IS NULL AND flaggedOutlier = 0 ORDER BY date DESC LIMIT 1")
    suspend fun getLatestValid(): BodyWeightEntity?

    @Query("SELECT * FROM body_weights WHERE date = :date AND source = :source LIMIT 1")
    suspend fun findByDateAndSource(date: LocalDate, source: DataSource): BodyWeightEntity?

    @Query("SELECT * FROM body_weights WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): BodyWeightEntity?

    @Query("SELECT * FROM body_weights WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findByRemoteId(remoteId: String): BodyWeightEntity?

    @Query("UPDATE body_weights SET deletedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE id = :id")
    suspend fun softDelete(id: Long, now: Instant)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entry: BodyWeightEntity): Long

    @Update
    suspend fun update(entry: BodyWeightEntity)

    @Transaction
    suspend fun upsert(entry: BodyWeightEntity): Long {
        val insertedId = insertIgnore(entry)
        if (insertedId != -1L) return insertedId
        val targetId = if (entry.id > 0L) {
            entry.id
        } else {
            findByDateAndSource(entry.date, entry.source)?.id ?: entry.id
        }
        update(entry.copy(id = targetId))
        return targetId
    }
}

@Dao
interface ImportRunDao {
    @Query("SELECT * FROM import_runs ORDER BY importedAt DESC")
    fun observeAll(): Flow<List<ImportRunEntity>>

    @Insert
    suspend fun insert(run: ImportRunEntity): Long
}

data class SupplementWithSchedules(
    @Embedded val item: SupplementItemEntity,
    @Relation(parentColumn = "id", entityColumn = "supplementId")
    val schedules: List<SupplementScheduleEntity>
)

@Dao
interface SupplementDao {
    @Transaction
    @Query("SELECT * FROM supplement_items WHERE deletedAt IS NULL ORDER BY id ASC")
    fun observeActiveWithSchedules(): Flow<List<SupplementWithSchedules>>

    @Transaction
    @Query("SELECT * FROM supplement_items WHERE deletedAt IS NULL ORDER BY id ASC")
    suspend fun getActiveWithSchedulesOnce(): List<SupplementWithSchedules>

    @Query("SELECT * FROM supplement_items ORDER BY id ASC")
    fun observeAllItems(): Flow<List<SupplementItemEntity>>

    @Query("SELECT * FROM supplement_items ORDER BY id ASC")
    suspend fun getAllItemsOnce(): List<SupplementItemEntity>

    @Query("SELECT * FROM supplement_items WHERE id = :id LIMIT 1")
    suspend fun getItemById(id: Long): SupplementItemEntity?

    @Query("SELECT * FROM supplement_items WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findItemByRemoteId(remoteId: String): SupplementItemEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItem(item: SupplementItemEntity): Long

    @Update
    suspend fun updateItem(item: SupplementItemEntity)

    @Query("UPDATE supplement_items SET servingsRemaining = :servings, updatedAt = :updatedAt, syncState = 'PENDING_UPLOAD' WHERE id = :itemId")
    suspend fun updateItemServings(itemId: Long, servings: Double, updatedAt: Instant)

    @Query("SELECT * FROM supplement_schedules ORDER BY id ASC")
    suspend fun getAllSchedulesOnce(): List<SupplementScheduleEntity>

    @Query("SELECT * FROM supplement_schedules WHERE supplementId = :supplementId AND deletedAt IS NULL")
    suspend fun getSchedulesForItem(supplementId: Long): List<SupplementScheduleEntity>

    @Query("SELECT * FROM supplement_schedules WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findScheduleByRemoteId(remoteId: String): SupplementScheduleEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSchedule(schedule: SupplementScheduleEntity): Long

    @Update
    suspend fun updateSchedule(schedule: SupplementScheduleEntity)

    @Query("UPDATE supplement_schedules SET deletedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE id = :scheduleId")
    suspend fun softDeleteScheduleById(scheduleId: Long, now: Instant)

    @Query("UPDATE supplement_schedules SET deletedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE supplementId = :supplementId AND deletedAt IS NULL")
    suspend fun softDeleteSchedulesForItem(supplementId: Long, now: Instant)

    @Query("SELECT * FROM supplement_logs WHERE deletedAt IS NULL AND takenAt >= :since ORDER BY takenAt DESC")
    fun observeLogsSince(since: Instant): Flow<List<SupplementLogEntity>>

    @Query("SELECT * FROM supplement_logs ORDER BY takenAt DESC")
    suspend fun getAllLogsOnce(): List<SupplementLogEntity>

    @Query("SELECT * FROM supplement_logs WHERE id = :id LIMIT 1")
    suspend fun getLogById(id: Long): SupplementLogEntity?

    @Query("SELECT * FROM supplement_logs WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findLogByRemoteId(remoteId: String): SupplementLogEntity?

    @Query(
        """
        SELECT sl.* FROM supplement_logs sl
        INNER JOIN supplement_items si ON si.id = sl.supplementId
        WHERE sl.deletedAt IS NULL AND si.deletedAt IS NULL
          AND si.category = 'PRE_WORKOUT' AND sl.takenAt >= :since
        ORDER BY sl.takenAt DESC LIMIT 1
        """
    )
    fun observeRecentPreWorkoutLog(since: Instant): Flow<SupplementLogEntity?>

    @Query(
        """
        SELECT sl.* FROM supplement_logs sl
        INNER JOIN supplement_items si ON si.id = sl.supplementId
        WHERE sl.deletedAt IS NULL AND si.deletedAt IS NULL
          AND si.category = 'PRE_WORKOUT' AND sl.takenAt >= :since
        ORDER BY sl.takenAt DESC LIMIT 1
        """
    )
    suspend fun findRecentPreWorkoutLog(since: Instant): SupplementLogEntity?

    @Query(
        """
        SELECT sl.* FROM supplement_logs sl
        INNER JOIN supplement_items si ON si.id = sl.supplementId
        WHERE sl.deletedAt IS NULL AND si.category = 'PRE_WORKOUT'
          AND sl.linkedWorkoutId = :workoutId
        ORDER BY sl.takenAt DESC
        """
    )
    suspend fun findPreWorkoutLogsForWorkout(workoutId: Long): List<SupplementLogEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLog(log: SupplementLogEntity): Long

    @Update
    suspend fun updateLog(log: SupplementLogEntity)
}

@Dao
interface DailyVitalsDao {
    @Query("SELECT * FROM daily_vitals WHERE deletedAt IS NULL AND date >= :fromDate ORDER BY date ASC")
    fun observeSince(fromDate: LocalDate): Flow<List<DailyVitalsEntity>>

    @Query("SELECT * FROM daily_vitals WHERE deletedAt IS NULL AND date = :date LIMIT 1")
    fun observeByDate(date: LocalDate): Flow<DailyVitalsEntity?>

    @Query("SELECT * FROM daily_vitals WHERE deletedAt IS NULL AND date <= :toDate ORDER BY date DESC LIMIT :limit")
    suspend fun getRecentUpTo(toDate: LocalDate, limit: Int): List<DailyVitalsEntity>

    @Query("SELECT * FROM daily_vitals ORDER BY date ASC")
    suspend fun getAllOnce(): List<DailyVitalsEntity>

    @Query("SELECT * FROM daily_vitals WHERE date = :date LIMIT 1")
    suspend fun findByDate(date: LocalDate): DailyVitalsEntity?

    @Query("SELECT * FROM daily_vitals WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findByRemoteId(remoteId: String): DailyVitalsEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: DailyVitalsEntity): Long

    @Update
    suspend fun update(entity: DailyVitalsEntity)

    @Transaction
    suspend fun upsertMerged(incoming: DailyVitalsEntity): Long {
        val existing = findByDate(incoming.date)
        if (existing == null) {
            return insert(incoming)
        }
        val merged = existing.copy(
            sleepMinutes = incoming.sleepMinutes ?: existing.sleepMinutes,
            restingHr = incoming.restingHr ?: existing.restingHr,
            hrvMs = incoming.hrvMs ?: existing.hrvMs,
            spo2Avg = incoming.spo2Avg ?: existing.spo2Avg,
            spo2MinNight = incoming.spo2MinNight ?: existing.spo2MinNight,
            respiratoryRateAvg = incoming.respiratoryRateAvg ?: existing.respiratoryRateAvg,
            wristTempDeltaC = incoming.wristTempDeltaC ?: existing.wristTempDeltaC,
            vascularAge = incoming.vascularAge ?: existing.vascularAge,
            stressScore = incoming.stressScore ?: existing.stressScore,
            steps = incoming.steps?.takeIf { it > 0 } ?: existing.steps,
            activeKcal = incoming.activeKcal?.takeIf { it > 0.0 } ?: existing.activeKcal,
            sleepStartEpochMs = incoming.sleepStartEpochMs ?: existing.sleepStartEpochMs,
            sleepEndEpochMs = incoming.sleepEndEpochMs ?: existing.sleepEndEpochMs,
            sleepAwakeMinutes = incoming.sleepAwakeMinutes ?: existing.sleepAwakeMinutes,
            sleepLightMinutes = incoming.sleepLightMinutes ?: existing.sleepLightMinutes,
            sleepDeepMinutes = incoming.sleepDeepMinutes ?: existing.sleepDeepMinutes,
            sleepRemMinutes = incoming.sleepRemMinutes ?: existing.sleepRemMinutes,
            sleepEfficiencyPct = incoming.sleepEfficiencyPct ?: existing.sleepEfficiencyPct,
            sleepStagesSource = incoming.sleepStagesSource ?: existing.sleepStagesSource,
            sleepStagesJson = incoming.sleepStagesJson ?: existing.sleepStagesJson,
            sleepFragmentCount = incoming.sleepFragmentCount ?: existing.sleepFragmentCount,
            spo2Odi3 = incoming.spo2Odi3 ?: existing.spo2Odi3,
            spo2Odi4 = incoming.spo2Odi4 ?: existing.spo2Odi4,
            spo2DesatRemCount = incoming.spo2DesatRemCount ?: existing.spo2DesatRemCount,
            spo2MedianNight = incoming.spo2MedianNight ?: existing.spo2MedianNight,
            sleepHrNadirPct = incoming.sleepHrNadirPct ?: existing.sleepHrNadirPct,
            sleepHrMinNight = incoming.sleepHrMinNight ?: existing.sleepHrMinNight,
            sleepDebt3dMinutes = incoming.sleepDebt3dMinutes ?: existing.sleepDebt3dMinutes,
            deletedAt = null
        )
        if (merged != existing) {
            update(
                merged.copy(
                    updatedAt = incoming.updatedAt,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )
        }
        return existing.id
    }
}

data class LabReportWithMarkers(
    @Embedded val report: LabReportEntity,
    @Relation(parentColumn = "id", entityColumn = "labReportId")
    val markers: List<LabMarkerEntity>
)

@Dao
interface LabDao {
    @Transaction
    @Query("SELECT * FROM lab_reports WHERE deletedAt IS NULL ORDER BY reportDate DESC")
    fun observeReportsWithMarkers(): Flow<List<LabReportWithMarkers>>

    @Query("SELECT * FROM lab_reports ORDER BY reportDate DESC")
    suspend fun getAllReportsOnce(): List<LabReportEntity>

    @Query("SELECT * FROM lab_markers ORDER BY id ASC")
    suspend fun getAllMarkersOnce(): List<LabMarkerEntity>

    @Query("SELECT * FROM lab_reports WHERE id = :id LIMIT 1")
    suspend fun getReportById(id: Long): LabReportEntity?

    @Query("SELECT * FROM lab_reports WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findReportByRemoteId(remoteId: String): LabReportEntity?

    @Query("SELECT * FROM lab_markers WHERE labReportId = :reportId AND deletedAt IS NULL")
    suspend fun getMarkersForReport(reportId: Long): List<LabMarkerEntity>

    @Query("SELECT * FROM lab_markers WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findMarkerByRemoteId(remoteId: String): LabMarkerEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertReport(report: LabReportEntity): Long

    @Update
    suspend fun updateReport(report: LabReportEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMarker(marker: LabMarkerEntity): Long

    @Update
    suspend fun updateMarker(marker: LabMarkerEntity)

    @Query("UPDATE lab_markers SET deletedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE labReportId = :reportId AND deletedAt IS NULL")
    suspend fun softDeleteMarkersForReport(reportId: Long, now: Instant)

    @Query("UPDATE lab_markers SET deletedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE id = :markerId")
    suspend fun softDeleteMarkerById(markerId: Long, now: Instant)
}

@Dao
interface HealthJournalDao {
    @Query("SELECT * FROM health_events WHERE deletedAt IS NULL ORDER BY startDate DESC")
    fun observeEvents(): Flow<List<HealthEventEntity>>

    @Query("SELECT * FROM health_events ORDER BY startDate DESC")
    suspend fun getAllEventsOnce(): List<HealthEventEntity>

    @Query("SELECT * FROM health_events WHERE id = :id LIMIT 1")
    suspend fun getEventById(id: Long): HealthEventEntity?

    @Query("SELECT * FROM health_events WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findEventByRemoteId(remoteId: String): HealthEventEntity?

    @Query("SELECT * FROM health_events WHERE medicalCaseId = :caseId AND deletedAt IS NULL LIMIT 1")
    suspend fun findEventByMedicalCaseId(caseId: Long): HealthEventEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEvent(event: HealthEventEntity): Long

    @Update
    suspend fun updateEvent(event: HealthEventEntity)

    @Query("SELECT * FROM body_pain_logs WHERE deletedAt IS NULL AND loggedAt >= :since ORDER BY loggedAt DESC")
    fun observePainLogsSince(since: Instant): Flow<List<BodyPainLogEntity>>

    @Query("SELECT * FROM body_pain_logs WHERE deletedAt IS NULL ORDER BY loggedAt DESC")
    fun observeAllPainLogs(): Flow<List<BodyPainLogEntity>>

    @Query("SELECT * FROM body_pain_logs ORDER BY loggedAt DESC")
    suspend fun getAllPainLogsOnce(): List<BodyPainLogEntity>

    @Query("SELECT * FROM body_pain_logs WHERE id = :id LIMIT 1")
    suspend fun getPainLogById(id: Long): BodyPainLogEntity?

    @Query("SELECT * FROM body_pain_logs WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findPainLogByRemoteId(remoteId: String): BodyPainLogEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPainLog(log: BodyPainLogEntity): Long

    @Update
    suspend fun updatePainLog(log: BodyPainLogEntity)
}

@Dao
interface MedicalRecordDao {
    @Query("SELECT * FROM medical_cases WHERE deletedAt IS NULL ORDER BY startDate DESC, id DESC")
    fun observeCases(): Flow<List<MedicalCaseEntity>>

    @Query("SELECT * FROM medical_cases ORDER BY startDate DESC, id DESC")
    suspend fun getAllCasesOnce(): List<MedicalCaseEntity>

    @Query("SELECT * FROM medical_cases WHERE id = :id LIMIT 1")
    suspend fun getCaseById(id: Long): MedicalCaseEntity?

    @Query("SELECT * FROM medical_cases WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findCaseByRemoteId(remoteId: String): MedicalCaseEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCase(entity: MedicalCaseEntity): Long

    @Update
    suspend fun updateCase(entity: MedicalCaseEntity)

    @Query("SELECT * FROM doctor_visits WHERE deletedAt IS NULL ORDER BY visitDate DESC, id DESC")
    fun observeVisits(): Flow<List<DoctorVisitEntity>>

    @Query("SELECT * FROM doctor_visits ORDER BY visitDate DESC, id DESC")
    suspend fun getAllVisitsOnce(): List<DoctorVisitEntity>

    @Query("SELECT * FROM doctor_visits WHERE id = :id LIMIT 1")
    suspend fun getVisitById(id: Long): DoctorVisitEntity?

    @Query("SELECT * FROM doctor_visits WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findVisitByRemoteId(remoteId: String): DoctorVisitEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertVisit(entity: DoctorVisitEntity): Long

    @Update
    suspend fun updateVisit(entity: DoctorVisitEntity)

    @Query("SELECT * FROM medical_prescriptions WHERE deletedAt IS NULL ORDER BY startDate DESC, id DESC")
    fun observePrescriptions(): Flow<List<MedicalPrescriptionEntity>>

    @Query("SELECT * FROM medical_prescriptions ORDER BY startDate DESC, id DESC")
    suspend fun getAllPrescriptionsOnce(): List<MedicalPrescriptionEntity>

    @Query("SELECT * FROM medical_prescriptions WHERE id = :id LIMIT 1")
    suspend fun getPrescriptionById(id: Long): MedicalPrescriptionEntity?

    @Query("SELECT * FROM medical_prescriptions WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findPrescriptionByRemoteId(remoteId: String): MedicalPrescriptionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPrescription(entity: MedicalPrescriptionEntity): Long

    @Update
    suspend fun updatePrescription(entity: MedicalPrescriptionEntity)

    @Query("UPDATE medical_prescriptions SET deletedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE visitId = :visitId AND deletedAt IS NULL")
    suspend fun softDeletePrescriptionsForVisit(visitId: Long, now: Instant)

    @Query("SELECT * FROM allergy_records WHERE deletedAt IS NULL ORDER BY severity1To5 DESC, recordedDate DESC")
    fun observeAllergies(): Flow<List<AllergyRecordEntity>>

    @Query("SELECT * FROM allergy_records ORDER BY id ASC")
    suspend fun getAllAllergiesOnce(): List<AllergyRecordEntity>

    @Query("SELECT * FROM allergy_records WHERE id = :id LIMIT 1")
    suspend fun getAllergyById(id: Long): AllergyRecordEntity?

    @Query("SELECT * FROM allergy_records WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findAllergyByRemoteId(remoteId: String): AllergyRecordEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAllergy(entity: AllergyRecordEntity): Long

    @Update
    suspend fun updateAllergy(entity: AllergyRecordEntity)
}

@Dao
interface PeriodicReportDao {
    @Query("SELECT * FROM periodic_reports WHERE deletedAt IS NULL ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<PeriodicReportEntity>>

    @Query("SELECT * FROM periodic_reports ORDER BY createdAt DESC, id DESC")
    suspend fun getAllOnce(): List<PeriodicReportEntity>

    @Query("SELECT * FROM periodic_reports WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PeriodicReportEntity?

    @Query("SELECT * FROM periodic_reports WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findByRemoteId(remoteId: String): PeriodicReportEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: PeriodicReportEntity): Long

    @Update
    suspend fun update(entity: PeriodicReportEntity)

    @Query("UPDATE periodic_reports SET deletedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE id = :id")
    suspend fun softDelete(id: Long, now: Instant)
}

@Dao
interface SavedFoodDao {
    @Query("SELECT * FROM saved_foods WHERE deletedAt IS NULL ORDER BY useCount DESC, lastUsedAt DESC, id DESC")
    fun observeActive(): Flow<List<SavedFoodEntity>>

    @Query("SELECT * FROM saved_foods WHERE deletedAt IS NULL ORDER BY useCount DESC, lastUsedAt DESC, id DESC")
    suspend fun getActiveOnce(): List<SavedFoodEntity>

    @Query("SELECT * FROM saved_foods ORDER BY id ASC")
    suspend fun getAllOnce(): List<SavedFoodEntity>

    @Query("SELECT * FROM saved_foods WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SavedFoodEntity?

    @Query("SELECT * FROM saved_foods WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findByRemoteId(remoteId: String): SavedFoodEntity?

    suspend fun findByNormalizedName(name: String): SavedFoodEntity? {
        val target = name.trim().lowercase()
        return getActiveOnce().firstOrNull {
            it.name.trim().lowercase() == target ||
                (it.nameUk.isNotBlank() && it.nameUk.trim().lowercase() == target) ||
                (it.nameEn.isNotBlank() && it.nameEn.trim().lowercase() == target)
        }
    }

    suspend fun searchByName(query: String, limit: Int = 20): List<SavedFoodEntity> {
        val target = query.trim().lowercase()
        if (target.isBlank()) return getActiveOnce().take(limit)
        return getActiveOnce()
            .filter { it.matchesQuery(target) }
            .take(limit)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: SavedFoodEntity): Long

    @Update
    suspend fun update(entity: SavedFoodEntity)

    @Query("UPDATE saved_foods SET useCount = useCount + 1, lastUsedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE id = :id")
    suspend fun incrementUsage(id: Long, now: Instant)

    @Query("UPDATE saved_foods SET deletedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE id = :id")
    suspend fun softDelete(id: Long, now: Instant)
}

@Dao
interface FoodLogDao {
    @Query("SELECT * FROM food_logs WHERE deletedAt IS NULL AND logicalDate = :logicalDate ORDER BY loggedAt ASC, id ASC")
    fun observeByLogicalDate(logicalDate: LocalDate): Flow<List<FoodLogEntity>>

    @Query("SELECT * FROM food_logs WHERE deletedAt IS NULL AND logicalDate = :logicalDate ORDER BY loggedAt ASC, id ASC")
    suspend fun getByLogicalDateOnce(logicalDate: LocalDate): List<FoodLogEntity>

    @Query("SELECT * FROM food_logs WHERE deletedAt IS NULL AND logicalDate >= :startDate AND logicalDate <= :endDate ORDER BY logicalDate ASC, loggedAt ASC")
    fun observeRange(startDate: LocalDate, endDate: LocalDate): Flow<List<FoodLogEntity>>

    @Query("SELECT * FROM food_logs WHERE deletedAt IS NULL AND logicalDate >= :startDate AND logicalDate <= :endDate ORDER BY logicalDate ASC, loggedAt ASC")
    suspend fun getRangeOnce(startDate: LocalDate, endDate: LocalDate): List<FoodLogEntity>

    @Query("SELECT * FROM food_logs WHERE deletedAt IS NULL AND caffeineMg > 0 AND loggedAt >= :since ORDER BY loggedAt DESC")
    fun observeCaffeinatedSince(since: Instant): Flow<List<FoodLogEntity>>

    @Query("SELECT * FROM food_logs WHERE deletedAt IS NULL AND caffeineMg > 0 AND loggedAt >= :since ORDER BY loggedAt DESC")
    suspend fun getCaffeinatedSinceOnce(since: Instant): List<FoodLogEntity>

    @Query("SELECT * FROM food_logs ORDER BY loggedAt DESC, id DESC")
    suspend fun getAllOnce(): List<FoodLogEntity>

    @Query("SELECT * FROM food_logs WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): FoodLogEntity?

    @Query("SELECT * FROM food_logs WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findByRemoteId(remoteId: String): FoodLogEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: FoodLogEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(entities: List<FoodLogEntity>): List<Long>

    @Update
    suspend fun update(entity: FoodLogEntity)

    @Query("UPDATE food_logs SET deletedAt = :now, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE id = :id")
    suspend fun softDelete(id: Long, now: Instant)

    @Query("UPDATE food_logs SET deletedAt = NULL, updatedAt = :now, syncState = 'PENDING_UPLOAD' WHERE id = :id")
    suspend fun restore(id: Long, now: Instant)
}

@Dao
interface SyncStateDao {
    @Query("UPDATE exercises SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markExercisesSynced(cutoff: Instant)

    @Query("UPDATE routines SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markRoutinesSynced(cutoff: Instant)

    @Query("UPDATE routine_days SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markRoutineDaysSynced(cutoff: Instant)

    @Query("UPDATE routine_day_exercises SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markRoutineDayExercisesSynced(cutoff: Instant)

    @Query("UPDATE workouts SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND isInProgress = 0 AND updatedAt <= :cutoff")
    suspend fun markWorkoutsSynced(cutoff: Instant)

    @Query("UPDATE workout_exercises SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff AND workoutId IN (SELECT id FROM workouts WHERE isInProgress = 0)")
    suspend fun markWorkoutExercisesSynced(cutoff: Instant)

    @Query("UPDATE workout_sets SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff AND workoutExerciseId IN (SELECT we.id FROM workout_exercises we INNER JOIN workouts w ON we.workoutId = w.id WHERE w.isInProgress = 0)")
    suspend fun markWorkoutSetsSynced(cutoff: Instant)

    @Query("UPDATE body_weights SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markBodyWeightsSynced(cutoff: Instant)

    @Query("UPDATE supplement_items SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markSupplementItemsSynced(cutoff: Instant)

    @Query("UPDATE supplement_schedules SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markSupplementSchedulesSynced(cutoff: Instant)

    @Query("UPDATE supplement_logs SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markSupplementLogsSynced(cutoff: Instant)

    @Query("UPDATE daily_vitals SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markDailyVitalsSynced(cutoff: Instant)

    @Query("UPDATE lab_reports SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markLabReportsSynced(cutoff: Instant)

    @Query("UPDATE lab_markers SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markLabMarkersSynced(cutoff: Instant)

    @Query("UPDATE health_events SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markHealthEventsSynced(cutoff: Instant)

    @Query("UPDATE body_pain_logs SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markBodyPainLogsSynced(cutoff: Instant)

    @Query("UPDATE medical_cases SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markMedicalCasesSynced(cutoff: Instant)

    @Query("UPDATE doctor_visits SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markDoctorVisitsSynced(cutoff: Instant)

    @Query("UPDATE medical_prescriptions SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markMedicalPrescriptionsSynced(cutoff: Instant)

    @Query("UPDATE allergy_records SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markAllergiesSynced(cutoff: Instant)

    @Query("UPDATE periodic_reports SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markPeriodicReportsSynced(cutoff: Instant)

    @Query("UPDATE saved_foods SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markSavedFoodsSynced(cutoff: Instant)

    @Query("UPDATE food_logs SET syncState = 'SYNCED' WHERE syncState != 'SYNCED' AND updatedAt <= :cutoff")
    suspend fun markFoodLogsSynced(cutoff: Instant)

    @Transaction
    suspend fun markAllSyncedUpTo(cutoff: Instant) {
        markExercisesSynced(cutoff)
        markRoutinesSynced(cutoff)
        markRoutineDaysSynced(cutoff)
        markRoutineDayExercisesSynced(cutoff)
        markWorkoutsSynced(cutoff)
        markWorkoutExercisesSynced(cutoff)
        markWorkoutSetsSynced(cutoff)
        markBodyWeightsSynced(cutoff)
        markSupplementItemsSynced(cutoff)
        markSupplementSchedulesSynced(cutoff)
        markSupplementLogsSynced(cutoff)
        markDailyVitalsSynced(cutoff)
        markLabReportsSynced(cutoff)
        markLabMarkersSynced(cutoff)
        markHealthEventsSynced(cutoff)
        markBodyPainLogsSynced(cutoff)
        markMedicalCasesSynced(cutoff)
        markDoctorVisitsSynced(cutoff)
        markMedicalPrescriptionsSynced(cutoff)
        markAllergiesSynced(cutoff)
        markPeriodicReportsSynced(cutoff)
        markSavedFoodsSynced(cutoff)
        markFoodLogsSynced(cutoff)
    }
}
