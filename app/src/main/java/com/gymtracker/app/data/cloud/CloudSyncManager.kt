package com.gymtracker.app.data.cloud

import androidx.room.withTransaction
import com.gymtracker.app.data.db.AllergyRecordEntity
import com.gymtracker.app.data.db.AllergyType
import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.CalorieBucketEntity
import com.gymtracker.app.data.db.CalorieKind
import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.DoctorVisitEntity
import com.gymtracker.app.data.db.ExerciseCatalogSeeder
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.FoodLogEntity
import com.gymtracker.app.data.db.FoodLogSource
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.HcStatus
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.HealthEventType
import com.gymtracker.app.data.db.HrSampleEntity
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.MealRelation
import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.data.db.MedicalCaseEntity
import com.gymtracker.app.data.db.MedicalCaseStatus
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.OneRmFormula
import com.gymtracker.app.data.db.PeriodicReportEntity
import com.gymtracker.app.data.db.ReportPeriodType
import com.gymtracker.app.data.db.RoutineDayEntity
import com.gymtracker.app.data.db.RoutineDayExerciseEntity
import com.gymtracker.app.data.db.RoutineEntity
import com.gymtracker.app.data.db.SavedFoodEntity
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementLogEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.db.SupplementTrigger
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.data.db.WorkoutEntity
import com.gymtracker.app.data.db.WorkoutExerciseEntity
import com.gymtracker.app.data.db.WorkoutSetEntity
import com.gymtracker.app.data.health.WatchActivityRepository
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.WorkoutMetricsRecomputer
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import com.gymtracker.app.work.StackReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class CloudSyncSummary(
    val workoutsUploaded: Int,
    val setsUploaded: Int,
    val bodyWeightsUploaded: Int,
    val scaleReadingsUploaded: Int
)

data class CloudRestoreSummary(
    val exercisesRestored: Int,
    val workoutsRestored: Int,
    val bodyWeightsRestored: Int,
    val scaleReadingsRestored: Int
)

@Singleton
class CloudSyncManager @Inject constructor(
    private val database: GymTrackerDatabase,
    private val prefsRepo: UserPreferencesRepository,
    private val scaleReadingsRepository: ScaleReadingsRepository,
    private val watchActivityRepository: WatchActivityRepository,
    private val http: SupabaseHttpClient,
    private val metricsRecomputer: WorkoutMetricsRecomputer,
    private val seeder: ExerciseCatalogSeeder,
    private val stackReminderScheduler: StackReminderScheduler
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val refreshMutex = Mutex()

    suspend fun signUp(email: String, password: String): SupabaseAuthResult {
        val prefs = prefsRepo.getOnce()
        val (url, key) = requireConfig(prefs)
        val result = http.signUp(url, key, email, password)
        if (result is SupabaseAuthResult.Session) {
            prefsRepo.setSupabaseSession(
                userId = result.userId,
                email = result.email,
                accessToken = result.accessToken,
                refreshToken = result.refreshToken,
                expiresAtSec = result.expiresAtSec
            )
        }
        return result
    }

    suspend fun signIn(email: String, password: String): SupabaseAuthResult.Session {
        val prefs = prefsRepo.getOnce()
        val (url, key) = requireConfig(prefs)
        val session = http.signIn(url, key, email, password)
        prefsRepo.setSupabaseSession(
            userId = session.userId,
            email = session.email,
            accessToken = session.accessToken,
            refreshToken = session.refreshToken,
            expiresAtSec = session.expiresAtSec
        )
        return session
    }

    suspend fun signOut() {
        prefsRepo.clearSupabaseSession()
    }

    suspend fun syncNow(): CloudSyncSummary = syncInternal(incrementalOnly = false)

    suspend fun syncIncremental(): CloudSyncSummary = syncInternal(incrementalOnly = true)

    private suspend fun syncInternal(incrementalOnly: Boolean): CloudSyncSummary = withContext(Dispatchers.IO) {
        val auth = ensureValidSession()
        seeder.ensureSeeded()
        val syncCutoff = Instant.now()
        val prefsSnapshot = prefsRepo.getOnce()
        val lastSyncSec = prefsSnapshot.supabaseLastSyncEpochSec
        fun shouldUpload(state: SyncState): Boolean = !incrementalOnly || state != SyncState.SYNCED

        val exDao = database.exerciseDao()
        val routineDao = database.routineDao()
        val workoutDao = database.workoutDao()
        val metricsDao = database.metricsDao()
        val bwDao = database.bodyWeightDao()

        var localExercises = exDao.getAllOnce()
        if (!incrementalOnly || localExercises.any { shouldUpload(it.syncState) }) {
            // Unify local seeded exercise remoteIds with any already existing cloud exercises by slug
            val remoteExercises = http.selectAllRows(
                baseUrl = auth.url,
                publishableKey = auth.key,
                accessToken = auth.accessToken,
                table = "exercises",
                select = "remote_id,slug"
            )
            val cloudRemoteIdBySlug = remoteExercises.mapNotNull { row ->
                val slug = row.str("slug") ?: return@mapNotNull null
                val rid = row.str("remote_id") ?: return@mapNotNull null
                slug to rid
            }.toMap()

            for (ex in localExercises) {
                val cloudRid = cloudRemoteIdBySlug[ex.slug]
                if (cloudRid != null && cloudRid != ex.remoteId) {
                    exDao.update(ex.copy(remoteId = cloudRid))
                }
            }
            localExercises = exDao.getAllOnce()
        }
        val exById = localExercises.associateBy { it.id }

        // 1. Exercises (fallback without v1.9.0 technique columns if remote schema not yet migrated)
        val pendingExercises = localExercises.filter { shouldUpload(it.syncState) }
        val exWithTech = runCatching {
            uploadBatched(auth, "exercises", "remote_id", pendingExercises.map { ex ->
                buildJsonObject {
                    put("remote_id", ex.remoteId)
                    put("user_id", auth.userId)
                    put("slug", ex.slug)
                    put("name_en", ex.nameEn)
                    put("name_uk", ex.nameUk)
                    put("exercise_type", ex.type.name)
                    put("primary_muscle", ex.primaryMuscle.name)
                    put("secondary_muscles", JsonArray(ex.secondaryMuscles.map { JsonPrimitive(it.name) }))
                    put("calorie_tier", ex.calorieTier.name)
                    putNullableInt("jefit_eid", ex.jefitEid)
                    putNullableString("jefit_name_match", ex.jefitNameMatch)
                    put("is_archived", ex.isArchived)
                    putNullableString("technique_json_uk", ex.techniqueJsonUk)
                    putNullableString("technique_json_en", ex.techniqueJsonEn)
                    put("updated_at", ex.updatedAt.toString())
                    putNullableString("deleted_at", ex.deletedAt?.toString())
                }
            })
        }.isSuccess
        if (!exWithTech) {
            uploadBatched(auth, "exercises", "remote_id", pendingExercises.map { ex ->
                buildJsonObject {
                    put("remote_id", ex.remoteId)
                    put("user_id", auth.userId)
                    put("slug", ex.slug)
                    put("name_en", ex.nameEn)
                    put("name_uk", ex.nameUk)
                    put("exercise_type", ex.type.name)
                    put("primary_muscle", ex.primaryMuscle.name)
                    put("secondary_muscles", JsonArray(ex.secondaryMuscles.map { JsonPrimitive(it.name) }))
                    put("calorie_tier", ex.calorieTier.name)
                    putNullableInt("jefit_eid", ex.jefitEid)
                    putNullableString("jefit_name_match", ex.jefitNameMatch)
                    put("is_archived", ex.isArchived)
                    put("updated_at", ex.updatedAt.toString())
                    putNullableString("deleted_at", ex.deletedAt?.toString())
                }
            })
        }

        // 2. Routines, Days, DayExercises (tombstone-inclusive so soft-deletes propagate to cloud)
        val routines = routineDao.getAllRoutinesIncludingDeletedOnce()
        val routineById = routines.associateBy { it.id }
        uploadBatched(auth, "routines", "remote_id", routines.filter { shouldUpload(it.syncState) }.map { r ->
            buildJsonObject {
                put("remote_id", r.remoteId)
                put("user_id", auth.userId)
                put("name", r.name)
                put("source", r.source.name)
                putNullableString("external_id", r.externalId)
                put("updated_at", r.updatedAt.toString())
                putNullableString("deleted_at", r.deletedAt?.toString())
            }
        })

        val days = routineDao.getAllDaysIncludingDeletedOnce()
        val dayById = days.associateBy { it.id }
        uploadBatched(auth, "routine_days", "remote_id", days.filter { shouldUpload(it.syncState) }.mapNotNull { d ->
            val parent = routineById[d.routineId] ?: return@mapNotNull null
            buildJsonObject {
                put("remote_id", d.remoteId)
                put("user_id", auth.userId)
                put("routine_remote_id", parent.remoteId)
                put("name", d.name)
                put("order_index", d.orderIndex)
                putNullableString("external_id", d.externalId)
                put("updated_at", d.updatedAt.toString())
                putNullableString("deleted_at", d.deletedAt?.toString())
            }
        })

        val dayExercises = routineDao.getAllDayExercisesIncludingDeletedOnce()
        uploadBatched(auth, "routine_day_exercises", "remote_id", dayExercises.filter { shouldUpload(it.syncState) }.mapNotNull { de ->
            val parentDay = dayById[de.routineDayId] ?: return@mapNotNull null
            val ex = exById[de.exerciseId] ?: return@mapNotNull null
            buildJsonObject {
                put("remote_id", de.remoteId)
                put("user_id", auth.userId)
                put("routine_day_remote_id", parentDay.remoteId)
                put("exercise_remote_id", ex.remoteId)
                put("order_index", de.orderIndex)
                put("target_sets", de.targetSets)
                putNullableString("target_reps", de.targetReps)
                putNullableInt("rest_seconds", de.restSeconds)
                putNullableInt("superset_group", de.supersetGroup)
                put("updated_at", de.updatedAt.toString())
                putNullableString("deleted_at", de.deletedAt?.toString())
            }
        })

        // 3. Workouts, WorkoutExercises, WorkoutSets, Compressed HR Streams (tombstone-inclusive)
        val workouts = workoutDao.getAllWorkoutsIncludingDeletedOnce().filter { !it.isInProgress }
        val pendingWorkouts = workouts.filter { shouldUpload(it.syncState) }
        val workoutById = workouts.associateBy { it.id }
        val metricsByWorkout = metricsDao.getAllWorkoutMetricsOnce().associateBy { it.workoutId }

        val workoutsWithAi = runCatching {
            uploadBatched(auth, "workouts", "remote_id", pendingWorkouts.map { w ->
                val wm = metricsByWorkout[w.id]
                buildJsonObject {
                    put("remote_id", w.remoteId)
                    put("user_id", auth.userId)
                    put("started_at", w.startedAt.toString())
                    putNullableString("ended_at", w.endedAt?.toString())
                    putNullableString("routine_day_remote_id", w.routineDayId?.let { dayById[it]?.remoteId })
                    putNullableString("title", w.title)
                    put("source", w.source.name)
                    putNullableString("external_id", w.externalId)
                    putNullableString("notes", w.notes)
                    put("took_pre_workout", w.tookPreWorkout)
                    put("excluded_from_stats", w.excludedFromStats)
                    put("hc_status", w.hcStatus.name)
                    putNullableString("hc_session_id", w.hcSessionId)
                    putNullableString("hc_session_start", w.hcSessionStart?.toString())
                    putNullableString("hc_session_end", w.hcSessionEnd?.toString())
                    putNullableString("hc_exercise_type", w.hcExerciseType)
                    putNullableDouble("kcal_watch", wm?.kcalWatch)
                    putNullableDouble("kcal_smart_total", wm?.kcalSmartTotal)
                    putNullableInt("avg_hr", wm?.avgHr)
                    putNullableInt("max_hr", wm?.maxHr)
                    putNullableDouble("volume_kg", wm?.volumeKg)
                    putNullableString("ai_plan_json", w.aiPlanJson)
                    putNullableString("ai_recap_json", w.aiRecapJson)
                    put("updated_at", w.updatedAt.toString())
                    putNullableString("deleted_at", w.deletedAt?.toString())
                }
            })
        }.isSuccess
        if (!workoutsWithAi) {
            uploadBatched(auth, "workouts", "remote_id", pendingWorkouts.map { w ->
                val wm = metricsByWorkout[w.id]
                buildJsonObject {
                    put("remote_id", w.remoteId)
                    put("user_id", auth.userId)
                    put("started_at", w.startedAt.toString())
                    putNullableString("ended_at", w.endedAt?.toString())
                    putNullableString("routine_day_remote_id", w.routineDayId?.let { dayById[it]?.remoteId })
                    putNullableString("title", w.title)
                    put("source", w.source.name)
                    putNullableString("external_id", w.externalId)
                    putNullableString("notes", w.notes)
                    put("took_pre_workout", w.tookPreWorkout)
                    put("excluded_from_stats", w.excludedFromStats)
                    put("hc_status", w.hcStatus.name)
                    putNullableString("hc_session_id", w.hcSessionId)
                    putNullableString("hc_session_start", w.hcSessionStart?.toString())
                    putNullableString("hc_session_end", w.hcSessionEnd?.toString())
                    putNullableString("hc_exercise_type", w.hcExerciseType)
                    putNullableDouble("kcal_watch", wm?.kcalWatch)
                    putNullableDouble("kcal_smart_total", wm?.kcalSmartTotal)
                    putNullableInt("avg_hr", wm?.avgHr)
                    putNullableInt("max_hr", wm?.maxHr)
                    putNullableDouble("volume_kg", wm?.volumeKg)
                    put("updated_at", w.updatedAt.toString())
                    putNullableString("deleted_at", w.deletedAt?.toString())
                }
            })
        }

        val workoutExercises = workoutDao.getAllWorkoutExercisesIncludingDeletedOnce()
            .filter { workoutById.containsKey(it.workoutId) }
        val weById = workoutExercises.associateBy { it.id }
        uploadBatched(auth, "workout_exercises", "remote_id", workoutExercises.filter { shouldUpload(it.syncState) }.mapNotNull { we ->
            val parentWorkout = workoutById[we.workoutId] ?: return@mapNotNull null
            val ex = exById[we.exerciseId] ?: return@mapNotNull null
            buildJsonObject {
                put("remote_id", we.remoteId)
                put("user_id", auth.userId)
                put("workout_remote_id", parentWorkout.remoteId)
                put("exercise_remote_id", ex.remoteId)
                put("order_index", we.orderIndex)
                putNullableString("note", we.note)
                putNullableInt("superset_group", we.supersetGroup)
                put("updated_at", we.updatedAt.toString())
                putNullableString("deleted_at", we.deletedAt?.toString())
            }
        })

        val workoutSets = workoutDao.getAllWorkoutSetsIncludingDeletedOnce()
            .filter { weById.containsKey(it.workoutExerciseId) }
        val pendingWorkoutSets = workoutSets.filter { shouldUpload(it.syncState) }
        uploadBatched(auth, "workout_sets", "remote_id", pendingWorkoutSets.mapNotNull { s ->
            val parentWe = weById[s.workoutExerciseId] ?: return@mapNotNull null
            buildJsonObject {
                put("remote_id", s.remoteId)
                put("user_id", auth.userId)
                put("workout_exercise_remote_id", parentWe.remoteId)
                put("set_index", s.setIndex)
                putNullableDouble("weight_kg", s.weightKg)
                putNullableInt("reps", s.reps)
                putNullableDouble("rpe", s.rpe?.toDouble())
                putNullableInt("rir", s.rir)
                putNullableInt("duration_sec", s.durationSec)
                putNullableDouble("distance_km", s.distanceKm)
                putNullableDouble("calories", s.calories)
                put("set_type", s.setType.name)
                putNullableString("completed_at", s.completedAt?.toString())
                put("is_estimated_time", s.isEstimatedTime)
                put("updated_at", s.updatedAt.toString())
                putNullableString("deleted_at", s.deletedAt?.toString())
            }
        })

        // 4. Compressed HR & Calorie Streams (only query telemetry when there are pending workouts)
        if (pendingWorkouts.isNotEmpty()) {
            val hrByWorkout = metricsDao.getAllHrSamplesOnce().groupBy { it.workoutId }
            val calByWorkout = metricsDao.getAllCalorieBucketsOnce().groupBy { it.workoutId }
            val streamRows = pendingWorkouts.mapNotNull { w ->
                val hrs = hrByWorkout[w.id].orEmpty()
                val cals = calByWorkout[w.id].orEmpty()
                if (hrs.isEmpty() && cals.isEmpty()) return@mapNotNull null
                val baseSec = w.startedAt.epochSecond
                buildJsonObject {
                    put("workout_remote_id", w.remoteId)
                    put("user_id", auth.userId)
                    put("hr_samples_json", buildJsonArray {
                        hrs.forEach { h ->
                            add(buildJsonArray {
                                add(JsonPrimitive(h.time.epochSecond - baseSec))
                                add(JsonPrimitive(h.bpm))
                            })
                        }
                    })
                    put("calorie_buckets_json", buildJsonArray {
                        cals.forEach { c ->
                            add(buildJsonArray {
                                add(JsonPrimitive(c.startTime.epochSecond - baseSec))
                                add(JsonPrimitive(c.endTime.epochSecond - baseSec))
                                add(JsonPrimitive(c.kcal))
                                add(JsonPrimitive(c.kind.name))
                            })
                        }
                    })
                    put("updated_at", w.updatedAt.toString())
                }
            }
            uploadBatched(auth, "workout_hr_streams", "workout_remote_id", streamRows, chunkSize = 40)
        }

        // 5. Body Weights & Xiaomi Scale Snapshots (tombstone-inclusive)
        val bodyWeights = bwDao.getAllIncludingDeletedOnce().filter { shouldUpload(it.syncState) }
        uploadBatched(auth, "body_weights", "user_id,measured_date,source", bodyWeights.map { bw ->
            buildJsonObject {
                put("remote_id", bw.remoteId)
                put("user_id", auth.userId)
                put("measured_date", bw.date.toString())
                put("kg", bw.kg)
                put("source", bw.source.name)
                putNullableDouble("fat_percent", bw.fatPercent)
                putNullableDouble("chest_cm", bw.chestCm)
                putNullableDouble("arms_cm", bw.armsCm)
                putNullableDouble("waist_cm", bw.waistCm)
                putNullableDouble("hips_cm", bw.hipsCm)
                putNullableDouble("thighs_cm", bw.thighsCm)
                putNullableDouble("calves_cm", bw.calvesCm)
                putNullableDouble("shoulders_cm", bw.shouldersCm)
                putNullableDouble("neck_cm", bw.neckCm)
                putNullableDouble("forearms_cm", bw.forearmsCm)
                put("flagged_outlier", bw.flaggedOutlier)
                put("updated_at", bw.updatedAt.toString())
                putNullableString("deleted_at", bw.deletedAt?.toString())
            }
        })

        val scaleSnapshots = scaleReadingsRepository.readingsByDate.first().values
            .filter { !incrementalOnly || lastSyncSec <= 0L || it.capturedAtEpochSec >= lastSyncSec - 60L }
            .toList()
        uploadBatched(auth, "scale_readings", "user_id,measured_date", scaleSnapshots.map { snap ->
            val stableUuid = UUID.nameUUIDFromBytes("scale_${snap.dateIso}".toByteArray()).toString()
            val capturedInstant = Instant.ofEpochSecond(snap.capturedAtEpochSec).toString()
            buildJsonObject {
                put("remote_id", stableUuid)
                put("user_id", auth.userId)
                put("measured_date", snap.dateIso)
                put("captured_at", capturedInstant)
                put("weight_kg", snap.weightKg)
                putNullableInt("impedance_ohm", snap.impedanceOhm)
                put("bmi", snap.bmi)
                put("ideal_weight_kg", snap.idealWeightKg)
                put("bmr_kcal", snap.bmrKcal)
                put("visceral_fat", snap.visceralFat)
                putNullableDouble("fat_percent", snap.fatPercent)
                putNullableDouble("lean_body_mass_kg", snap.leanBodyMassKg)
                putNullableDouble("water_percent", snap.waterPercent)
                putNullableDouble("muscle_mass_kg", snap.muscleMassKg)
                putNullableDouble("bone_mass_kg", snap.boneMassKg)
                putNullableDouble("protein_percent", snap.proteinPercent)
                putNullableInt("metabolic_age", snap.metabolicAge)
                putNullableString("body_type", snap.bodyTypeName)
                putNullableString("device_name", snap.deviceName)
                putNullableString("mac_address", snap.macAddress)
                put("updated_at", capturedInstant)
            }
        })

        // 6. Watch Activities (non-gym sessions from Health Connect / OHealth)
        val watchSessions = watchActivityRepository.watchActivities.first()
            .filter { !incrementalOnly || lastSyncSec <= 0L || it.endEpochSec >= lastSyncSec - 60L }
        uploadBatched(auth, "watch_activities", "user_id,hc_session_id", watchSessions.map { wa ->
            val stableUuid = UUID.nameUUIDFromBytes("watch_${wa.id}".toByteArray()).toString()
            buildJsonObject {
                put("remote_id", stableUuid)
                put("user_id", auth.userId)
                put("hc_session_id", wa.id)
                put("started_at", Instant.ofEpochSecond(wa.startEpochSec).toString())
                put("ended_at", Instant.ofEpochSecond(wa.endEpochSec).toString())
                put("duration_sec", wa.durationSec.toInt())
                putNullableString("title", wa.title)
                put("exercise_type", wa.exerciseTypeName)
                put("origin_package", wa.originPackage)
                putNullableDouble("distance_km", wa.distanceKm)
                putNullableDouble("active_kcal", wa.activeKcal)
                putNullableDouble("total_kcal", wa.totalKcal)
                putNullableInt("avg_hr", wa.avgHr)
                putNullableInt("max_hr", wa.maxHr)
                putNullableInt("steps", wa.steps?.toInt())
                put("updated_at", Instant.ofEpochSecond(wa.endEpochSec).toString())
            }
        })

        // 7. Synced Preferences (convert exerciseGoalsKg keys to slug so goals transfer across phones)
        val prefs = prefsRepo.getOnce()
        val slugGoals = prefs.exerciseGoalsKg.mapNotNull { (exId, goal) ->
            exById[exId]?.slug?.let { it to goal }
        }.toMap()
        if (!incrementalOnly) {
            val prefRow = buildJsonObject {
                put("user_id", auth.userId)
                put("height_cm", prefs.heightCm)
                put("birth_year", prefs.birthYear)
                put("is_male", prefs.isMale)
                put("daily_step_goal", prefs.dailyStepGoal)
                put("hr_max", prefs.hrMax)
                put("preferred_formula", prefs.preferredFormula.name)
                put("exercise_goals_json", buildJsonObject {
                    slugGoals.forEach { (slug, kg) -> put(slug, kg) }
                })
                put("injured_muscles_json", buildJsonObject {
                    prefs.injuredMuscles.forEach { (k, v) -> put(k, v) }
                })
                putNullableDouble("scale_min_weight_kg", prefs.scaleMinWeightKg)
                putNullableDouble("scale_max_weight_kg", prefs.scaleMaxWeightKg)
                put("updated_at", Instant.now().toString())
            }
            uploadBatched(auth, "user_preferences_sync", "user_id", listOf(prefRow))
        }

        // 8. Stack Supplements, Schedules & Logs
        val suppDao = database.supplementDao()
        val suppItemsAll = suppDao.getAllItemsOnce()
        val suppItems = suppItemsAll.filter { shouldUpload(it.syncState) }
        val suppItemRemoteById = suppItemsAll.associate { it.id to it.remoteId }
        val workoutRemoteByIdMap = workouts.associate { it.id to it.remoteId }

        val suppItemPayloadV8 = suppItems.map { si ->
            buildJsonObject {
                put("remote_id", si.remoteId)
                put("user_id", auth.userId)
                put("name_en", si.nameEn)
                put("name_uk", si.nameUk)
                put("category", si.category.name)
                put("default_dose", si.defaultDose)
                put("unit", si.unit.name)
                putNullableInt("caffeine_mg_per_serving", si.caffeineMgPerServing)
                putNullableDouble("servings_remaining", si.servingsRemaining)
                putNullableDouble("low_stock_threshold", si.lowStockThreshold)
                putNullableInt("cycle_days_on", si.cycleDaysOn)
                putNullableInt("cycle_days_off", si.cycleDaysOff)
                putNullableString("cycle_start_date", si.cycleStartDate?.toString())
                putNullableString("end_date", si.endDate?.toString())
                putNullableString("notes", si.notes)
                put("created_at", si.createdAt.toString())
                put("updated_at", si.updatedAt.toString())
                putNullableString("deleted_at", si.deletedAt?.toString())
            }
        }
        val uploadedWithEnd = runCatching {
            uploadBatched(auth, "supplement_items", "remote_id", suppItemPayloadV8)
        }.isSuccess
        if (!uploadedWithEnd) {
            val uploadedWithEndLegacy = runCatching {
                uploadBatched(auth, "supplement_items", "remote_id", suppItems.map { si ->
                    buildJsonObject {
                        put("remote_id", si.remoteId)
                        put("user_id", auth.userId)
                        put("name_en", si.nameEn)
                        put("name_uk", si.nameUk)
                        put("category", si.category.name)
                        put("default_dose", si.defaultDose)
                        put("unit", si.unit.name)
                        putNullableInt("caffeine_mg_per_serving", si.caffeineMgPerServing)
                        putNullableDouble("servings_remaining", si.servingsRemaining)
                        putNullableDouble("low_stock_threshold", si.lowStockThreshold)
                        putNullableInt("cycle_days_on", si.cycleDaysOn)
                        putNullableInt("cycle_days_off", si.cycleDaysOff)
                        putNullableString("cycle_start_date", si.cycleStartDate?.toString())
                        putNullableString("end_date", si.endDate?.toString())
                        putNullableString("notes", si.notes)
                        put("updated_at", si.updatedAt.toString())
                        putNullableString("deleted_at", si.deletedAt?.toString())
                    }
                })
            }.isSuccess
            if (!uploadedWithEndLegacy) {
                uploadBatched(auth, "supplement_items", "remote_id", suppItems.map { si ->
                    buildJsonObject {
                        put("remote_id", si.remoteId)
                        put("user_id", auth.userId)
                        put("name_en", si.nameEn)
                        put("name_uk", si.nameUk)
                        put("category", si.category.name)
                        put("default_dose", si.defaultDose)
                        put("unit", si.unit.name)
                        putNullableInt("caffeine_mg_per_serving", si.caffeineMgPerServing)
                        putNullableDouble("servings_remaining", si.servingsRemaining)
                        putNullableDouble("low_stock_threshold", si.lowStockThreshold)
                        putNullableInt("cycle_days_on", si.cycleDaysOn)
                        putNullableInt("cycle_days_off", si.cycleDaysOff)
                        putNullableString("cycle_start_date", si.cycleStartDate?.toString())
                        putNullableString("notes", si.notes)
                        put("updated_at", si.updatedAt.toString())
                        putNullableString("deleted_at", si.deletedAt?.toString())
                    }
                })
            }
        }

        val suppSchedules = suppDao.getAllSchedulesOnce().filter { shouldUpload(it.syncState) }
        val suppSchedulesOk = runCatching {
            val uploadedV8 = runCatching {
                uploadBatched(auth, "supplement_schedules", "remote_id", suppSchedules.mapNotNull { sc ->
                    val suppRid = suppItemRemoteById[sc.supplementId] ?: return@mapNotNull null
                    buildJsonObject {
                        put("remote_id", sc.remoteId)
                        put("user_id", auth.userId)
                        put("supplement_remote_id", suppRid)
                        put("trigger_type", sc.triggerType.name)
                        putNullableString("time_of_day", sc.timeOfDay?.toString())
                        putNullableInt("offset_minutes", sc.offsetMinutes)
                        put("days_of_week_mask", sc.daysOfWeekMask)
                        put("enabled", sc.enabled)
                        put("only_on_workout_days", sc.onlyOnWorkoutDays)
                        put("updated_at", sc.updatedAt.toString())
                        putNullableString("deleted_at", sc.deletedAt?.toString())
                    }
                })
            }.isSuccess
            if (!uploadedV8) {
                uploadBatched(auth, "supplement_schedules", "remote_id", suppSchedules.mapNotNull { sc ->
                    val suppRid = suppItemRemoteById[sc.supplementId] ?: return@mapNotNull null
                    buildJsonObject {
                        put("remote_id", sc.remoteId)
                        put("user_id", auth.userId)
                        put("supplement_remote_id", suppRid)
                        put("trigger_type", sc.triggerType.name)
                        putNullableString("time_of_day", sc.timeOfDay?.toString())
                        putNullableInt("offset_minutes", sc.offsetMinutes)
                        put("days_of_week_mask", sc.daysOfWeekMask)
                        put("enabled", sc.enabled)
                        put("updated_at", sc.updatedAt.toString())
                        putNullableString("deleted_at", sc.deletedAt?.toString())
                    }
                })
            }
        }.isSuccess

        val suppLogs = suppDao.getAllLogsOnce().filter { shouldUpload(it.syncState) }
        uploadBatched(auth, "supplement_logs", "remote_id", suppLogs.mapNotNull { sl ->
            val suppRid = suppItemRemoteById[sl.supplementId] ?: return@mapNotNull null
            val workoutRid = sl.linkedWorkoutId?.let { workoutRemoteByIdMap[it] }
            buildJsonObject {
                put("remote_id", sl.remoteId)
                put("user_id", auth.userId)
                put("supplement_remote_id", suppRid)
                put("taken_at", sl.takenAt.toString())
                put("dose", sl.dose)
                putNullableInt("caffeine_mg", sl.caffeineMg)
                putNullableString("linked_workout_remote_id", workoutRid)
                put("updated_at", sl.updatedAt.toString())
                putNullableString("deleted_at", sl.deletedAt?.toString())
            }
        })

        // 9. Health+ tables (v1.6.0 — per-table success tracking so failed tables stay PENDING_UPLOAD)
        val vitalsDao = database.dailyVitalsDao()
        val labDao = database.labDao()
        val journalDao = database.healthJournalDao()

        val vitalsRows = vitalsDao.getAllOnce().filter { shouldUpload(it.syncState) }
        val dailyVitalsOk = runCatching {
            val vitalsUploaded = runCatching {
                uploadBatched(auth, "daily_vitals", "user_id,vital_date", vitalsRows.map { v ->
                    buildJsonObject {
                        put("remote_id", v.remoteId)
                        put("user_id", auth.userId)
                        put("vital_date", v.date.toString())
                        putNullableInt("sleep_minutes", v.sleepMinutes)
                        putNullableInt("resting_hr", v.restingHr)
                        putNullableDouble("hrv_ms", v.hrvMs)
                        putNullableDouble("spo2_avg", v.spo2Avg)
                        putNullableDouble("spo2_min_night", v.spo2MinNight)
                        putNullableDouble("respiratory_rate_avg", v.respiratoryRateAvg)
                        putNullableDouble("wrist_temp_delta_c", v.wristTempDeltaC)
                        putNullableInt("vascular_age", v.vascularAge)
                        putNullableInt("stress_score", v.stressScore)
                        putNullableInt("steps", v.steps)
                        putNullableDouble("distance_km", null)
                        putNullableDouble("active_kcal", v.activeKcal)
                        putNullableLong("sleep_start_epoch_ms", v.sleepStartEpochMs)
                        putNullableLong("sleep_end_epoch_ms", v.sleepEndEpochMs)
                        putNullableInt("sleep_awake_minutes", v.sleepAwakeMinutes)
                        putNullableInt("sleep_light_minutes", v.sleepLightMinutes)
                        putNullableInt("sleep_deep_minutes", v.sleepDeepMinutes)
                        putNullableInt("sleep_rem_minutes", v.sleepRemMinutes)
                        putNullableDouble("sleep_efficiency_pct", v.sleepEfficiencyPct)
                        putNullableString("sleep_stages_source", v.sleepStagesSource)
                        putNullableString("sleep_stages_json", v.sleepStagesJson)
                        putNullableInt("sleep_fragment_count", v.sleepFragmentCount)
                        putNullableDouble("spo2_odi3", v.spo2Odi3)
                        putNullableDouble("spo2_odi4", v.spo2Odi4)
                        putNullableInt("spo2_desat_rem_count", v.spo2DesatRemCount)
                        putNullableDouble("spo2_median_night", v.spo2MedianNight)
                        putNullableDouble("sleep_hr_nadir_pct", v.sleepHrNadirPct)
                        putNullableDouble("sleep_hr_min_night", v.sleepHrMinNight)
                        putNullableInt("sleep_debt_3d_minutes", v.sleepDebt3dMinutes)
                        put("updated_at", v.updatedAt.toString())
                        putNullableString("deleted_at", v.deletedAt?.toString())
                    }
                })
            }.isSuccess
            if (!vitalsUploaded) {
                val vitalsV110Uploaded = runCatching {
                    uploadBatched(auth, "daily_vitals", "user_id,vital_date", vitalsRows.map { v ->
                        buildJsonObject {
                            put("remote_id", v.remoteId)
                            put("user_id", auth.userId)
                            put("vital_date", v.date.toString())
                            putNullableInt("sleep_minutes", v.sleepMinutes)
                            putNullableInt("resting_hr", v.restingHr)
                            putNullableDouble("hrv_ms", v.hrvMs)
                            putNullableDouble("spo2_avg", v.spo2Avg)
                            putNullableDouble("spo2_min_night", v.spo2MinNight)
                            putNullableDouble("respiratory_rate_avg", v.respiratoryRateAvg)
                            putNullableDouble("wrist_temp_delta_c", v.wristTempDeltaC)
                            putNullableInt("vascular_age", v.vascularAge)
                            putNullableInt("stress_score", v.stressScore)
                            putNullableInt("steps", v.steps)
                            putNullableDouble("distance_km", null)
                            putNullableDouble("active_kcal", v.activeKcal)
                            putNullableLong("sleep_start_epoch_ms", v.sleepStartEpochMs)
                            putNullableLong("sleep_end_epoch_ms", v.sleepEndEpochMs)
                            putNullableInt("sleep_awake_minutes", v.sleepAwakeMinutes)
                            putNullableInt("sleep_light_minutes", v.sleepLightMinutes)
                            putNullableInt("sleep_deep_minutes", v.sleepDeepMinutes)
                            putNullableInt("sleep_rem_minutes", v.sleepRemMinutes)
                            putNullableDouble("sleep_efficiency_pct", v.sleepEfficiencyPct)
                            putNullableString("sleep_stages_source", v.sleepStagesSource)
                            putNullableString("sleep_stages_json", v.sleepStagesJson)
                            putNullableInt("sleep_fragment_count", v.sleepFragmentCount)
                            putNullableDouble("spo2_odi3", v.spo2Odi3)
                            putNullableDouble("spo2_odi4", v.spo2Odi4)
                            putNullableInt("spo2_desat_rem_count", v.spo2DesatRemCount)
                            putNullableDouble("spo2_median_night", v.spo2MedianNight)
                            put("updated_at", v.updatedAt.toString())
                            putNullableString("deleted_at", v.deletedAt?.toString())
                        }
                    })
                }.isSuccess
                if (!vitalsV110Uploaded) {
                    uploadBatched(auth, "daily_vitals", "user_id,vital_date", vitalsRows.map { v ->
                        buildJsonObject {
                            put("remote_id", v.remoteId)
                            put("user_id", auth.userId)
                            put("vital_date", v.date.toString())
                            putNullableInt("sleep_minutes", v.sleepMinutes)
                            putNullableInt("resting_hr", v.restingHr)
                            putNullableDouble("hrv_ms", v.hrvMs)
                            putNullableDouble("spo2_avg", v.spo2Avg)
                            putNullableDouble("wrist_temp_delta_c", v.wristTempDeltaC)
                            putNullableInt("vascular_age", v.vascularAge)
                            putNullableInt("stress_score", v.stressScore)
                            putNullableInt("steps", v.steps)
                            putNullableDouble("distance_km", null)
                            putNullableDouble("active_kcal", v.activeKcal)
                            put("updated_at", v.updatedAt.toString())
                            putNullableString("deleted_at", v.deletedAt?.toString())
                        }
                    })
                }
            }
        }.isSuccess

        val allLabReports = labDao.getAllReportsOnce()
        val reportRemoteById = allLabReports.associate { it.id to it.remoteId }
        val labReports = allLabReports.filter { shouldUpload(it.syncState) }
        val labReportsOk = runCatching {
            uploadBatched(auth, "lab_reports", "remote_id", labReports.map { r ->
                buildJsonObject {
                    put("remote_id", r.remoteId)
                    put("user_id", auth.userId)
                    put("report_date", r.reportDate.toString())
                    putNullableString("lab_name", r.labName)
                    putNullableString("notes", r.notes)
                    putNullableString("attachment_path", r.attachmentPath)
                    put("updated_at", r.updatedAt.toString())
                    putNullableString("deleted_at", r.deletedAt?.toString())
                }
            })
        }.isSuccess

        val labMarkers = labDao.getAllMarkersOnce().filter { shouldUpload(it.syncState) }
        val labMarkersOk = labReportsOk && runCatching {
            uploadBatched(auth, "lab_markers", "remote_id", labMarkers.mapNotNull { m ->
                val reportRid = reportRemoteById[m.labReportId] ?: return@mapNotNull null
                buildJsonObject {
                    put("remote_id", m.remoteId)
                    put("user_id", auth.userId)
                    put("lab_report_remote_id", reportRid)
                    put("marker_code", m.markerCode)
                    put("marker_name", m.markerName)
                    put("value", m.value)
                    put("unit", m.unit)
                    putNullableDouble("lab_ref_min", m.labRefMin)
                    putNullableDouble("lab_ref_max", m.labRefMax)
                    putNullableDouble("athlete_opt_min", m.athleteOptMin)
                    putNullableDouble("athlete_opt_max", m.athleteOptMax)
                    put("updated_at", m.updatedAt.toString())
                    putNullableString("deleted_at", m.deletedAt?.toString())
                }
            })
        }.isSuccess

        val emrDao = database.medicalRecordDao()
        val allCases = emrDao.getAllCasesOnce()
        val caseRemoteById = allCases.associate { it.id to it.remoteId }

        val events = journalDao.getAllEventsOnce().filter { shouldUpload(it.syncState) }
        val healthEventsOk = runCatching {
            val uploadedV8 = runCatching {
                uploadBatched(auth, "health_events", "remote_id", events.map { ev ->
                    buildJsonObject {
                        put("remote_id", ev.remoteId)
                        put("user_id", auth.userId)
                        put("event_type", ev.type.name)
                        put("title", ev.title)
                        put("start_date", ev.startDate.toString())
                        putNullableString("end_date", ev.endDate?.toString())
                        putNullableInt("severity", ev.severity)
                        putNullableString("symptoms", ev.symptoms)
                        putNullableString("medications", ev.medications)
                        putNullableString("notes", ev.notes)
                        putNullableString("medical_case_remote_id", ev.medicalCaseId?.let { caseRemoteById[it] })
                        put("updated_at", ev.updatedAt.toString())
                        putNullableString("deleted_at", ev.deletedAt?.toString())
                    }
                })
            }.isSuccess
            if (!uploadedV8) {
                uploadBatched(auth, "health_events", "remote_id", events.map { ev ->
                    buildJsonObject {
                        put("remote_id", ev.remoteId)
                        put("user_id", auth.userId)
                        put("event_type", ev.type.name)
                        put("title", ev.title)
                        put("start_date", ev.startDate.toString())
                        putNullableString("end_date", ev.endDate?.toString())
                        putNullableInt("severity", ev.severity)
                        putNullableString("symptoms", ev.symptoms)
                        putNullableString("medications", ev.medications)
                        putNullableString("notes", ev.notes)
                        put("updated_at", ev.updatedAt.toString())
                        putNullableString("deleted_at", ev.deletedAt?.toString())
                    }
                })
            }
        }.isSuccess

        val painLogs = journalDao.getAllPainLogsOnce().filter { shouldUpload(it.syncState) }
        val bodyPainLogsOk = runCatching {
            uploadBatched(auth, "body_pain_logs", "remote_id", painLogs.map { p ->
                buildJsonObject {
                    put("remote_id", p.remoteId)
                    put("user_id", auth.userId)
                    put("logged_at", p.loggedAt.toString())
                    put("body_zone", p.bodyZone.name)
                    put("pain_level", p.painLevel1To10)
                    putNullableString("note", p.note)
                    put("updated_at", p.updatedAt.toString())
                    putNullableString("deleted_at", p.deletedAt?.toString())
                }
            })
        }.isSuccess

        // 10. EMR v1.6.5 tables (per-table success tracking)
        val cases = allCases.filter { shouldUpload(it.syncState) }
        val medicalCasesOk = runCatching {
            uploadBatched(auth, "medical_cases", "remote_id", cases.map { c ->
                buildJsonObject {
                    put("remote_id", c.remoteId)
                    put("user_id", auth.userId)
                    put("title", c.title)
                    put("status", c.status.name)
                    putNullableString("diagnosis_code", c.diagnosisCode)
                    put("start_date", c.startDate.toString())
                    putNullableString("end_date", c.endDate?.toString())
                    putNullableString("follow_up_date", c.followUpDate?.toString())
                    putNullableString("summary_notes", c.summaryNotes)
                    put("updated_at", c.updatedAt.toString())
                    putNullableString("deleted_at", c.deletedAt?.toString())
                }
            })
        }.isSuccess

        val allVisits = emrDao.getAllVisitsOnce()
        val visitRemoteById = allVisits.associate { it.id to it.remoteId }
        val visits = allVisits.filter { shouldUpload(it.syncState) }
        val doctorVisitsOk = runCatching {
            uploadBatched(auth, "doctor_visits", "remote_id", visits.map { v ->
                buildJsonObject {
                    put("remote_id", v.remoteId)
                    put("user_id", auth.userId)
                    putNullableString("case_remote_id", v.caseId?.let { caseRemoteById[it] })
                    put("visit_date", v.visitDate.toString())
                    putNullableString("clinic_name", v.clinicName)
                    putNullableString("doctor_name", v.doctorName)
                    put("specialty", v.specialty)
                    putNullableString("complaints", v.complaints)
                    putNullableString("diagnosis", v.diagnosis)
                    putNullableString("conclusion_notes", v.conclusionNotes)
                    put("attachment_paths_json", v.attachmentPathsJson)
                    putNullableString("follow_up_date", v.followUpDate?.toString())
                    put("updated_at", v.updatedAt.toString())
                    putNullableString("deleted_at", v.deletedAt?.toString())
                }
            })
        }.isSuccess

        val rxs = emrDao.getAllPrescriptionsOnce().filter { shouldUpload(it.syncState) }
        val medicalPrescriptionsOk = runCatching {
            uploadBatched(auth, "medical_prescriptions", "remote_id", rxs.map { rx ->
                buildJsonObject {
                    put("remote_id", rx.remoteId)
                    put("user_id", auth.userId)
                    putNullableString("visit_remote_id", rx.visitId?.let { visitRemoteById[it] })
                    putNullableString("case_remote_id", rx.caseId?.let { caseRemoteById[it] })
                    put("medication_name", rx.medicationName)
                    putNullableString("active_ingredient", rx.activeIngredient)
                    put("dose_amount", rx.doseAmount)
                    put("unit", rx.unit.name)
                    put("times_per_day", rx.timesPerDay)
                    put("meal_relation", rx.mealRelation.name)
                    putNullableInt("duration_days", rx.durationDays)
                    put("start_date", rx.startDate.toString())
                    putNullableString("end_date", rx.endDate?.toString())
                    putNullableString("instructions", rx.instructions)
                    putNullableString("linked_supplement_remote_id", rx.linkedSupplementId?.let { suppItemRemoteById[it] })
                    put("updated_at", rx.updatedAt.toString())
                    putNullableString("deleted_at", rx.deletedAt?.toString())
                }
            })
        }.isSuccess

        val allergies = emrDao.getAllAllergiesOnce().filter { shouldUpload(it.syncState) }
        val allergyRecordsOk = runCatching {
            uploadBatched(auth, "allergy_records", "remote_id", allergies.map { a ->
                buildJsonObject {
                    put("remote_id", a.remoteId)
                    put("user_id", auth.userId)
                    put("substance_name", a.substanceName)
                    put("allergy_type", a.type.name)
                    put("reaction", a.reaction)
                    put("severity", a.severity1To5)
                    put("recorded_date", a.recordedDate.toString())
                    putNullableString("notes", a.notes)
                    put("updated_at", a.updatedAt.toString())
                    putNullableString("deleted_at", a.deletedAt?.toString())
                }
            })
        }.isSuccess

        // 11. Periodic AI/Offline Reports (v1.7.0 / v1.8.0)
        val reports = database.periodicReportDao().getAllOnce().filter { shouldUpload(it.syncState) }
        val periodicReportsOk = runCatching {
            uploadBatched(auth, "periodic_reports", "remote_id", reports.map { rep ->
                val actionElem = runCatching { json.parseToJsonElement(rep.actionItemsJson) }
                    .getOrElse { JsonArray(emptyList()) }
                buildJsonObject {
                    put("remote_id", rep.remoteId)
                    put("user_id", auth.userId)
                    put("period_type", rep.periodType.name)
                    put("start_date", rep.startDate.toString())
                    put("end_date", rep.endDate.toString())
                    put("metrics_json", JsonObject(emptyMap()))
                    put("ai_summary_markdown", rep.aiSummaryMarkdown)
                    put("action_items_json", actionElem)
                    put("created_at", rep.createdAt.toString())
                    put("updated_at", rep.updatedAt.toString())
                    putNullableString("deleted_at", rep.deletedAt?.toString())
                }
            })
        }.isSuccess

        // 12. Nutrition tables (v2.1.0-a1 — per-table success tracking)
        val savedFoodDao = database.savedFoodDao()
        val foodLogDao = database.foodLogDao()

        val allSavedFoods = savedFoodDao.getAllOnce()
        val savedFoodRemoteById = allSavedFoods.associate { it.id to it.remoteId }
        val pendingSavedFoods = allSavedFoods.filter { shouldUpload(it.syncState) }
        val savedFoodsOk = runCatching {
            val uploadedV8 = runCatching {
                uploadBatched(auth, "saved_foods", "remote_id", pendingSavedFoods.map { sf ->
                    buildJsonObject {
                        put("remote_id", sf.remoteId)
                        put("user_id", auth.userId)
                        put("name", sf.name)
                        put("name_uk", sf.nameUk)
                        put("name_en", sf.nameEn)
                        put("default_grams", sf.defaultGrams)
                        put("kcal_per_100g", sf.kcalPer100g)
                        put("protein_per_100g", sf.proteinPer100g)
                        put("fat_per_100g", sf.fatPer100g)
                        put("carbs_per_100g", sf.carbsPer100g)
                        put("fiber_per_100g", sf.fiberPer100g)
                        put("caffeine_mg", sf.caffeineMg)
                        put("use_count", sf.useCount)
                        put("last_used_at", sf.lastUsedAt.toString())
                        put("updated_at", sf.updatedAt.toString())
                        putNullableString("deleted_at", sf.deletedAt?.toString())
                    }
                })
            }.isSuccess
            if (!uploadedV8) {
                uploadBatched(auth, "saved_foods", "remote_id", pendingSavedFoods.map { sf ->
                    buildJsonObject {
                        put("remote_id", sf.remoteId)
                        put("user_id", auth.userId)
                        put("name", sf.name)
                        put("default_grams", sf.defaultGrams)
                        put("kcal_per_100g", sf.kcalPer100g)
                        put("protein_per_100g", sf.proteinPer100g)
                        put("fat_per_100g", sf.fatPer100g)
                        put("carbs_per_100g", sf.carbsPer100g)
                        put("fiber_per_100g", sf.fiberPer100g)
                        put("use_count", sf.useCount)
                        put("last_used_at", sf.lastUsedAt.toString())
                        put("updated_at", sf.updatedAt.toString())
                        putNullableString("deleted_at", sf.deletedAt?.toString())
                    }
                })
            }
        }.isSuccess

        val pendingFoodLogs = foodLogDao.getAllOnce().filter { shouldUpload(it.syncState) }
        val foodLogsOk = runCatching {
            val uploadedV8 = runCatching {
                uploadBatched(auth, "food_logs", "remote_id", pendingFoodLogs.map { fl ->
                    buildJsonObject {
                        put("remote_id", fl.remoteId)
                        put("user_id", auth.userId)
                        put("logical_date", fl.logicalDate.toString())
                        put("logged_at", fl.loggedAt.toString())
                        put("meal_type", fl.mealType.name)
                        put("name", fl.name)
                        put("name_uk", fl.nameUk)
                        put("name_en", fl.nameEn)
                        put("grams", fl.grams)
                        put("kcal", fl.kcal)
                        put("protein_g", fl.proteinG)
                        put("fat_g", fl.fatG)
                        put("carbs_g", fl.carbsG)
                        put("fiber_g", fl.fiberG)
                        put("caffeine_mg", fl.caffeineMg)
                        put("source", fl.source.name)
                        putNullableString("saved_food_remote_id", fl.savedFoodId?.let { savedFoodRemoteById[it] })
                        put("updated_at", fl.updatedAt.toString())
                        putNullableString("deleted_at", fl.deletedAt?.toString())
                    }
                })
            }.isSuccess
            if (!uploadedV8) {
                uploadBatched(auth, "food_logs", "remote_id", pendingFoodLogs.map { fl ->
                    buildJsonObject {
                        put("remote_id", fl.remoteId)
                        put("user_id", auth.userId)
                        put("logical_date", fl.logicalDate.toString())
                        put("logged_at", fl.loggedAt.toString())
                        put("meal_type", fl.mealType.name)
                        put("name", fl.name)
                        put("grams", fl.grams)
                        put("kcal", fl.kcal)
                        put("protein_g", fl.proteinG)
                        put("fat_g", fl.fatG)
                        put("carbs_g", fl.carbsG)
                        put("fiber_g", fl.fiberG)
                        put("source", fl.source.name)
                        putNullableString("saved_food_remote_id", fl.savedFoodId?.let { savedFoodRemoteById[it] })
                        put("updated_at", fl.updatedAt.toString())
                        putNullableString("deleted_at", fl.deletedAt?.toString())
                    }
                })
            }
        }.isSuccess

        val syncStateDao = database.syncStateDao()
        markSucceededTablesSynced(
            syncStateDao = syncStateDao,
            cutoff = syncCutoff,
            outcomes = TableSyncOutcomes(
                exercises = true,
                routines = true,
                routineDays = true,
                routineDayExercises = true,
                workouts = true,
                workoutExercises = true,
                workoutSets = true,
                bodyWeights = true,
                supplementItems = true,
                supplementSchedules = suppSchedulesOk,
                supplementLogs = true,
                dailyVitals = dailyVitalsOk,
                labReports = labReportsOk,
                labMarkers = labMarkersOk,
                healthEvents = healthEventsOk,
                bodyPainLogs = bodyPainLogsOk,
                medicalCases = medicalCasesOk,
                doctorVisits = doctorVisitsOk,
                medicalPrescriptions = medicalPrescriptionsOk,
                allergyRecords = allergyRecordsOk,
                periodicReports = periodicReportsOk,
                savedFoods = savedFoodsOk,
                foodLogs = foodLogsOk
            )
        )
        prefsRepo.setSupabaseLastSync(Instant.now().epochSecond)
        CloudSyncSummary(
            workoutsUploaded = pendingWorkouts.size,
            setsUploaded = pendingWorkoutSets.size,
            bodyWeightsUploaded = bodyWeights.size,
            scaleReadingsUploaded = scaleSnapshots.size
        )
    }

    suspend fun restoreFromCloud(): CloudRestoreSummary = withContext(Dispatchers.IO) {
        val auth = ensureValidSession()
        seeder.ensureSeeded()

        val remoteExercises = http.selectAllRows(auth.url, auth.key, auth.accessToken, "exercises")
        val remoteRoutines = http.selectAllRows(auth.url, auth.key, auth.accessToken, "routines")
        val remoteDays = http.selectAllRows(auth.url, auth.key, auth.accessToken, "routine_days")
        val remoteDayEx = http.selectAllRows(auth.url, auth.key, auth.accessToken, "routine_day_exercises")
        val remoteWorkouts = http.selectAllRows(auth.url, auth.key, auth.accessToken, "workouts", orderBy = "started_at.asc")
        val remoteWorkoutEx = http.selectAllRows(auth.url, auth.key, auth.accessToken, "workout_exercises")
        val remoteSets = http.selectAllRows(auth.url, auth.key, auth.accessToken, "workout_sets")
        val remoteStreams = http.selectAllRows(auth.url, auth.key, auth.accessToken, "workout_hr_streams")
        val remoteBw = http.selectAllRows(auth.url, auth.key, auth.accessToken, "body_weights")
        val remoteScale = http.selectAllRows(auth.url, auth.key, auth.accessToken, "scale_readings")
        val remotePrefs = http.selectAllRows(auth.url, auth.key, auth.accessToken, "user_preferences_sync")
        val remoteSuppItems = runCatching {
            http.selectAllRows(auth.url, auth.key, auth.accessToken, "supplement_items")
        }.getOrDefault(emptyList())
        val remoteSuppScheds = runCatching {
            http.selectAllRows(auth.url, auth.key, auth.accessToken, "supplement_schedules")
        }.getOrDefault(emptyList())
        val remoteSuppLogs = runCatching {
            http.selectAllRows(auth.url, auth.key, auth.accessToken, "supplement_logs")
        }.getOrDefault(emptyList())
        val remoteVitals = runCatching {
            http.selectAllRows(auth.url, auth.key, auth.accessToken, "daily_vitals")
        }.getOrDefault(emptyList())
        val remoteLabReports = runCatching {
            http.selectAllRows(auth.url, auth.key, auth.accessToken, "lab_reports")
        }.getOrDefault(emptyList())
        val remoteLabMarkers = runCatching {
            http.selectAllRows(auth.url, auth.key, auth.accessToken, "lab_markers")
        }.getOrDefault(emptyList())
        val remoteHealthEvents = runCatching {
            http.selectAllRows(auth.url, auth.key, auth.accessToken, "health_events")
        }.getOrDefault(emptyList())
        val remotePainLogs = runCatching {
            http.selectAllRows(auth.url, auth.key, auth.accessToken, "body_pain_logs")
        }.getOrDefault(emptyList())
        val remoteMedCases = runCatching {
            http.selectAllRows(auth.url, auth.key, auth.accessToken, "medical_cases")
        }.getOrDefault(emptyList())
        val remoteVisits = runCatching {
            http.selectAllRows(auth.url, auth.key, auth.accessToken, "doctor_visits")
        }.getOrDefault(emptyList())
        val remotePrescriptions = runCatching {
            http.selectAllRows(auth.url, auth.key, auth.accessToken, "medical_prescriptions")
        }.getOrDefault(emptyList())
        val remoteAllergies = runCatching {
            http.selectAllRows(auth.url, auth.key, auth.accessToken, "allergy_records")
        }.getOrDefault(emptyList())
        val remotePeriodicReports = runCatching {
            http.selectAllRows(auth.url, auth.key, auth.accessToken, "periodic_reports")
        }.getOrDefault(emptyList())
        val remoteSavedFoods = runCatching {
            http.selectAllRows(auth.url, auth.key, auth.accessToken, "saved_foods")
        }.getOrDefault(emptyList())
        val remoteFoodLogs = runCatching {
            http.selectAllRows(auth.url, auth.key, auth.accessToken, "food_logs")
        }.getOrDefault(emptyList())

        val restoredWorkoutIds = mutableListOf<Long>()
        var exCount = 0
        var workoutCount = 0
        var bwCount = 0
        val scaleSnaps = mutableListOf<ScaleReadingSnapshot>()

        database.withTransaction {
            val exDao = database.exerciseDao()
            val routineDao = database.routineDao()
            val workoutDao = database.workoutDao()
            val metricsDao = database.metricsDao()
            val bwDao = database.bodyWeightDao()

            val exIdByRemoteId = mutableMapOf<String, Long>()
            for (row in remoteExercises) {
                val rId = row.str("remote_id") ?: continue
                val slug = row.str("slug") ?: "custom_${rId.take(8)}"
                val existing = exDao.getByRemoteId(rId) ?: exDao.getBySlug(slug)
                val secList = row["secondary_muscles"]?.let { elem ->
                    runCatching {
                        elem.jsonArray.mapNotNull { runCatching { Muscle.valueOf(it.jsonPrimitive.content) }.getOrNull() }
                    }.getOrDefault(emptyList())
                } ?: emptyList()

                val entity = ExerciseEntity(
                    id = existing?.id ?: 0,
                    slug = slug,
                    nameEn = row.str("name_en") ?: slug,
                    nameUk = row.str("name_uk") ?: (row.str("name_en") ?: slug),
                    type = row.enum("exercise_type", ExerciseType.WEIGHTED),
                    primaryMuscle = row.enum("primary_muscle", Muscle.CHEST),
                    secondaryMuscles = secList,
                    calorieTier = row.enum("calorie_tier", CalorieTier.TIER_2_UPPER_COMPOUND),
                    jefitEid = row.int("jefit_eid"),
                    jefitNameMatch = row.str("jefit_name_match"),
                    isArchived = row.bool("is_archived") ?: false,
                    techniqueJsonUk = row.str("technique_json_uk") ?: existing?.techniqueJsonUk,
                    techniqueJsonEn = row.str("technique_json_en") ?: existing?.techniqueJsonEn,
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                val localId = if (existing == null) {
                    val inserted = exDao.insertIgnore(entity)
                    if (inserted > 0L) inserted
                    else {
                        val fallback = exDao.getBySlug(slug) ?: exDao.getByRemoteId(rId)
                        if (fallback != null) {
                            exDao.update(entity.copy(id = fallback.id))
                            fallback.id
                        } else 0L
                    }
                } else {
                    exDao.update(entity)
                    existing.id
                }
                if (localId > 0L) exIdByRemoteId[rId] = localId
                exCount++
            }

            val routineIdByRemoteId = mutableMapOf<String, Long>()
            val routineSourceByRemoteId = mutableMapOf<String, DataSource>()
            for (row in remoteRoutines) {
                val rId = row.str("remote_id") ?: continue
                val src = row.enum("source", DataSource.APP)
                val extId = row.str("external_id")
                val existing = routineDao.findRoutineByRemoteId(rId)
                    ?: extId?.let { routineDao.findRoutineByExternalId(src, it) }
                val entity = RoutineEntity(
                    id = existing?.id ?: 0,
                    name = row.str("name") ?: "Routine",
                    source = src,
                    externalId = extId,
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                val localId = if (existing == null) routineDao.insertRoutine(entity) else {
                    if (shouldOverwriteLocalOnRestore(existing.syncState, existing.updatedAt, entity.updatedAt)) {
                        routineDao.updateRoutine(entity)
                    }
                    existing.id
                }
                routineIdByRemoteId[rId] = localId
                routineSourceByRemoteId[rId] = src
            }

            val dayIdByRemoteId = mutableMapOf<String, Long>()
            for (row in remoteDays) {
                val rId = row.str("remote_id") ?: continue
                val routineRid = row.str("routine_remote_id") ?: continue
                val routineLocalId = routineIdByRemoteId[routineRid] ?: continue
                val src = routineSourceByRemoteId[routineRid] ?: DataSource.APP
                val extId = row.str("external_id")
                val existing = routineDao.findDayByRemoteId(rId)
                    ?: extId?.let { routineDao.findDayByExternalId(src, it) }
                val entity = RoutineDayEntity(
                    id = existing?.id ?: 0,
                    routineId = routineLocalId,
                    name = row.str("name") ?: "Day",
                    orderIndex = row.int("order_index") ?: 0,
                    source = src,
                    externalId = extId,
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                val localId = if (existing == null) routineDao.insertDay(entity) else {
                    if (shouldOverwriteLocalOnRestore(existing.syncState, existing.updatedAt, entity.updatedAt)) {
                        routineDao.updateDay(entity)
                    }
                    existing.id
                }
                dayIdByRemoteId[rId] = localId
            }

            for (row in remoteDayEx) {
                val rId = row.str("remote_id") ?: continue
                val dayRid = row.str("routine_day_remote_id") ?: continue
                val exRid = row.str("exercise_remote_id") ?: continue
                val dayLocalId = dayIdByRemoteId[dayRid] ?: continue
                val exLocalId = exIdByRemoteId[exRid] ?: exDao.getByRemoteId(exRid)?.id ?: continue
                val existing = routineDao.findDayExerciseByRemoteId(rId)
                val remoteUpdatedAt = row.instant("updated_at") ?: Instant.now()
                if (existing == null || shouldOverwriteLocalOnRestore(existing.syncState, existing.updatedAt, remoteUpdatedAt)) {
                    routineDao.upsertDayExercise(
                        RoutineDayExerciseEntity(
                            id = existing?.id ?: 0,
                            routineDayId = dayLocalId,
                            exerciseId = exLocalId,
                            orderIndex = row.int("order_index") ?: 0,
                            targetSets = row.int("target_sets") ?: 3,
                            targetReps = row.str("target_reps"),
                            restSeconds = row.int("rest_seconds"),
                            supersetGroup = row.int("superset_group"),
                            remoteId = rId,
                            updatedAt = remoteUpdatedAt,
                            deletedAt = row.instant("deleted_at"),
                            syncState = SyncState.SYNCED
                        )
                    )
                }
            }

            val workoutIdByRemoteId = mutableMapOf<String, Long>()
            val workoutStartByRemoteId = mutableMapOf<String, Instant>()
            for (row in remoteWorkouts) {
                val rId = row.str("remote_id") ?: continue
                val startedAt = row.instant("started_at") ?: continue
                val src = row.enum("source", DataSource.APP)
                val extId = row.str("external_id")
                val existing = workoutDao.findWorkoutByRemoteId(rId)
                    ?: extId?.let { workoutDao.findByExternalId(src, it) }
                val entity = WorkoutEntity(
                    id = existing?.id ?: 0,
                    startedAt = startedAt,
                    endedAt = row.instant("ended_at"),
                    routineDayId = row.str("routine_day_remote_id")?.let { dayIdByRemoteId[it] },
                    title = row.str("title"),
                    source = src,
                    externalId = extId,
                    notes = row.str("notes"),
                    tookPreWorkout = row.bool("took_pre_workout") ?: false,
                    excludedFromStats = row.bool("excluded_from_stats") ?: false,
                    isInProgress = false,
                    hcStatus = row.enum("hc_status", HcStatus.NOT_ATTEMPTED),
                    hcSessionId = row.str("hc_session_id"),
                    hcSessionStart = row.instant("hc_session_start"),
                    hcSessionEnd = row.instant("hc_session_end"),
                    hcExerciseType = row.str("hc_exercise_type"),
                    hcLastAttemptAt = existing?.hcLastAttemptAt,
                    aiPlanJson = row.str("ai_plan_json") ?: existing?.aiPlanJson,
                    aiRecapJson = row.str("ai_recap_json") ?: existing?.aiRecapJson,
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                val localId = if (existing == null) workoutDao.insertWorkout(entity) else {
                    if (shouldOverwriteLocalOnRestore(existing.syncState, existing.updatedAt, entity.updatedAt)) {
                        workoutDao.updateWorkout(entity)
                    }
                    existing.id
                }
                workoutIdByRemoteId[rId] = localId
                workoutStartByRemoteId[rId] = startedAt
                restoredWorkoutIds += localId
                workoutCount++
            }

            val weIdByRemoteId = mutableMapOf<String, Long>()
            for (row in remoteWorkoutEx) {
                val rId = row.str("remote_id") ?: continue
                val wRid = row.str("workout_remote_id") ?: continue
                val exRid = row.str("exercise_remote_id") ?: continue
                val wLocalId = workoutIdByRemoteId[wRid] ?: continue
                val exLocalId = exIdByRemoteId[exRid] ?: exDao.getByRemoteId(exRid)?.id ?: continue
                val existing = workoutDao.findWorkoutExerciseByRemoteId(rId)
                val entity = WorkoutExerciseEntity(
                    id = existing?.id ?: 0,
                    workoutId = wLocalId,
                    exerciseId = exLocalId,
                    orderIndex = row.int("order_index") ?: 0,
                    note = row.str("note"),
                    supersetGroup = row.int("superset_group"),
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                val localId = if (existing == null) workoutDao.insertWorkoutExercise(entity) else {
                    if (shouldOverwriteLocalOnRestore(existing.syncState, existing.updatedAt, entity.updatedAt)) {
                        workoutDao.updateWorkoutExercise(entity)
                    }
                    existing.id
                }
                weIdByRemoteId[rId] = localId
            }

            for (row in remoteSets) {
                val rId = row.str("remote_id") ?: continue
                val weRid = row.str("workout_exercise_remote_id") ?: continue
                val weLocalId = weIdByRemoteId[weRid] ?: continue
                val existing = workoutDao.findWorkoutSetByRemoteId(rId)
                val entity = WorkoutSetEntity(
                    id = existing?.id ?: 0,
                    workoutExerciseId = weLocalId,
                    setIndex = row.int("set_index") ?: 1,
                    weightKg = row.double("weight_kg"),
                    reps = row.int("reps"),
                    rpe = row.double("rpe")?.toFloat(),
                    rir = row.int("rir"),
                    durationSec = row.int("duration_sec"),
                    distanceKm = row.double("distance_km"),
                    calories = row.double("calories"),
                    setType = row.enum("set_type", SetType.WORK),
                    completedAt = row.instant("completed_at"),
                    isEstimatedTime = row.bool("is_estimated_time") ?: false,
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                if (existing == null) workoutDao.insertWorkoutSet(entity) else workoutDao.updateWorkoutSet(entity)
            }

            for (row in remoteStreams) {
                val wRid = row.str("workout_remote_id") ?: continue
                val wLocalId = workoutIdByRemoteId[wRid] ?: continue
                val baseStart = workoutStartByRemoteId[wRid] ?: continue
                val hrSamples = row["hr_samples_json"]?.jsonArray?.mapNotNull { pair ->
                    val arr = pair.jsonArray
                    val off = arr.getOrNull(0)?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: return@mapNotNull null
                    val bpm = arr.getOrNull(1)?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                    HrSampleEntity(wLocalId, baseStart.plusSeconds(off), bpm)
                }.orEmpty()
                if (hrSamples.isNotEmpty()) {
                    metricsDao.deleteHrSamples(wLocalId)
                    metricsDao.insertHrSamples(hrSamples)
                }
                val buckets = row["calorie_buckets_json"]?.jsonArray?.mapNotNull { tup ->
                    val arr = tup.jsonArray
                    val sOff = arr.getOrNull(0)?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: return@mapNotNull null
                    val eOff = arr.getOrNull(1)?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: return@mapNotNull null
                    val kcal = arr.getOrNull(2)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                    val kind = arr.getOrNull(3)?.jsonPrimitive?.contentOrNull
                        ?.let { runCatching { CalorieKind.valueOf(it) }.getOrNull() } ?: CalorieKind.TOTAL
                    CalorieBucketEntity(
                        workoutId = wLocalId,
                        startTime = baseStart.plusSeconds(sOff),
                        endTime = baseStart.plusSeconds(eOff),
                        kcal = kcal,
                        kind = kind
                    )
                }.orEmpty()
                if (buckets.isNotEmpty()) {
                    metricsDao.deleteCalorieBuckets(wLocalId)
                    metricsDao.insertCalorieBuckets(buckets)
                }
            }

            for (row in remoteBw) {
                val rId = row.str("remote_id") ?: continue
                val date = row.str("measured_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: continue
                val src = row.enum("source", DataSource.APP)
                val existing = bwDao.findByRemoteId(rId) ?: bwDao.findByDateAndSource(date, src)
                bwDao.upsert(
                    BodyWeightEntity(
                        id = existing?.id ?: 0,
                        date = date,
                        kg = row.double("kg") ?: continue,
                        source = src,
                        fatPercent = row.double("fat_percent"),
                        chestCm = row.double("chest_cm"),
                        armsCm = row.double("arms_cm"),
                        waistCm = row.double("waist_cm"),
                        hipsCm = row.double("hips_cm"),
                        thighsCm = row.double("thighs_cm"),
                        calvesCm = row.double("calves_cm"),
                        shouldersCm = row.double("shoulders_cm"),
                        neckCm = row.double("neck_cm"),
                        forearmsCm = row.double("forearms_cm"),
                        flaggedOutlier = row.bool("flagged_outlier") ?: false,
                        remoteId = rId,
                        updatedAt = row.instant("updated_at") ?: Instant.now(),
                        deletedAt = row.instant("deleted_at"),
                        syncState = SyncState.SYNCED
                    )
                )
                bwCount++
            }

            // Restore Stack Supplements, Schedules & Logs
            val suppDao = database.supplementDao()
            val suppLocalIdByRemoteId = mutableMapOf<String, Long>()
            for (row in remoteSuppItems) {
                val rId = row.str("remote_id") ?: continue
                val existing = suppDao.findItemByRemoteId(rId)
                val itemEntity = SupplementItemEntity(
                    id = existing?.id ?: 0L,
                    nameEn = row.str("name_en") ?: "Supplement",
                    nameUk = row.str("name_uk") ?: (row.str("name_en") ?: "Добавка"),
                    category = row.enum("category", SupplementCategory.OTHER),
                    defaultDose = row.double("default_dose") ?: 1.0,
                    unit = row.enum("unit", SupplementUnit.CAPSULE),
                    caffeineMgPerServing = row.int("caffeine_mg_per_serving"),
                    servingsRemaining = row.double("servings_remaining"),
                    lowStockThreshold = row.double("low_stock_threshold"),
                    cycleDaysOn = row.int("cycle_days_on"),
                    cycleDaysOff = row.int("cycle_days_off"),
                    cycleStartDate = row.str("cycle_start_date")?.let { raw ->
                        runCatching { LocalDate.parse(raw) }.getOrNull()
                    },
                    endDate = row.str("end_date")?.let { raw ->
                        runCatching { LocalDate.parse(raw) }.getOrNull()
                    },
                    notes = row.str("notes"),
                    createdAt = row.instant("created_at") ?: existing?.createdAt ?: row.instant("updated_at") ?: Instant.now(),
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                val localId = if (existing == null) {
                    suppDao.insertItem(itemEntity)
                } else {
                    suppDao.updateItem(itemEntity)
                    existing.id
                }
                suppLocalIdByRemoteId[rId] = localId
            }

            for (row in remoteSuppScheds) {
                val rId = row.str("remote_id") ?: continue
                val suppRid = row.str("supplement_remote_id") ?: continue
                val suppLocalId = suppLocalIdByRemoteId[suppRid]
                    ?: suppDao.findItemByRemoteId(suppRid)?.id ?: continue
                val existing = suppDao.findScheduleByRemoteId(rId)
                val schedEntity = SupplementScheduleEntity(
                    id = existing?.id ?: 0L,
                    supplementId = suppLocalId,
                    triggerType = row.enum("trigger_type", SupplementTrigger.FIXED_TIME),
                    timeOfDay = row.str("time_of_day")?.let { raw ->
                        runCatching { LocalTime.parse(raw) }.getOrNull()
                    },
                    offsetMinutes = row.int("offset_minutes"),
                    daysOfWeekMask = row.int("days_of_week_mask") ?: 0b1111111,
                    enabled = row.bool("enabled") ?: true,
                    onlyOnWorkoutDays = row.bool("only_on_workout_days") ?: false,
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                if (existing == null) {
                    suppDao.insertSchedule(schedEntity)
                } else {
                    suppDao.updateSchedule(schedEntity)
                }
            }

            for (row in remoteSuppLogs) {
                val rId = row.str("remote_id") ?: continue
                val suppRid = row.str("supplement_remote_id") ?: continue
                val suppLocalId = suppLocalIdByRemoteId[suppRid]
                    ?: suppDao.findItemByRemoteId(suppRid)?.id ?: continue
                val takenAt = row.instant("taken_at") ?: continue
                val linkedWId = row.str("linked_workout_remote_id")?.let { wRid ->
                    workoutIdByRemoteId[wRid] ?: workoutDao.findWorkoutByRemoteId(wRid)?.id
                }
                val existing = suppDao.findLogByRemoteId(rId)
                val logEntity = SupplementLogEntity(
                    id = existing?.id ?: 0L,
                    supplementId = suppLocalId,
                    takenAt = takenAt,
                    dose = row.double("dose") ?: 1.0,
                    caffeineMg = row.int("caffeine_mg"),
                    linkedWorkoutId = linkedWId,
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                if (existing == null) {
                    suppDao.insertLog(logEntity)
                } else {
                    suppDao.updateLog(logEntity)
                }
            }

            // Restore Health+ v1.6.0 entities inside transaction (NEVER REPLACE on lab_reports!)
            val vitalsDao = database.dailyVitalsDao()
            for (row in remoteVitals) {
                val rId = row.str("remote_id") ?: continue
                val vDate = row.str("vital_date")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: continue
                val existing = vitalsDao.findByRemoteId(rId) ?: vitalsDao.findByDate(vDate)
                val entity = DailyVitalsEntity(
                    id = existing?.id ?: 0L,
                    date = vDate,
                    sleepMinutes = row.int("sleep_minutes") ?: existing?.sleepMinutes,
                    restingHr = row.int("resting_hr") ?: existing?.restingHr,
                    hrvMs = row.double("hrv_ms") ?: existing?.hrvMs,
                    spo2Avg = row.double("spo2_avg") ?: existing?.spo2Avg,
                    spo2MinNight = row.double("spo2_min_night") ?: existing?.spo2MinNight,
                    respiratoryRateAvg = row.double("respiratory_rate_avg") ?: existing?.respiratoryRateAvg,
                    wristTempDeltaC = row.double("wrist_temp_delta_c") ?: existing?.wristTempDeltaC,
                    vascularAge = row.int("vascular_age") ?: existing?.vascularAge,
                    stressScore = row.int("stress_score") ?: existing?.stressScore,
                    steps = row.int("steps") ?: existing?.steps,
                    activeKcal = row.double("active_kcal") ?: existing?.activeKcal,
                    sleepStartEpochMs = row.long("sleep_start_epoch_ms") ?: existing?.sleepStartEpochMs,
                    sleepEndEpochMs = row.long("sleep_end_epoch_ms") ?: existing?.sleepEndEpochMs,
                    sleepAwakeMinutes = row.int("sleep_awake_minutes") ?: existing?.sleepAwakeMinutes,
                    sleepLightMinutes = row.int("sleep_light_minutes") ?: existing?.sleepLightMinutes,
                    sleepDeepMinutes = row.int("sleep_deep_minutes") ?: existing?.sleepDeepMinutes,
                    sleepRemMinutes = row.int("sleep_rem_minutes") ?: existing?.sleepRemMinutes,
                    sleepEfficiencyPct = row.double("sleep_efficiency_pct") ?: existing?.sleepEfficiencyPct,
                    sleepStagesSource = row.str("sleep_stages_source") ?: existing?.sleepStagesSource,
                    sleepStagesJson = row.str("sleep_stages_json") ?: existing?.sleepStagesJson,
                    sleepFragmentCount = row.int("sleep_fragment_count") ?: existing?.sleepFragmentCount,
                    spo2Odi3 = row.double("spo2_odi3") ?: existing?.spo2Odi3,
                    spo2Odi4 = row.double("spo2_odi4") ?: existing?.spo2Odi4,
                    spo2DesatRemCount = row.int("spo2_desat_rem_count") ?: existing?.spo2DesatRemCount,
                    spo2MedianNight = row.double("spo2_median_night") ?: existing?.spo2MedianNight,
                    sleepHrNadirPct = row.double("sleep_hr_nadir_pct") ?: existing?.sleepHrNadirPct,
                    sleepHrMinNight = row.double("sleep_hr_min_night") ?: existing?.sleepHrMinNight,
                    sleepDebt3dMinutes = row.int("sleep_debt_3d_minutes") ?: existing?.sleepDebt3dMinutes,
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                if (existing == null) vitalsDao.insert(entity) else vitalsDao.update(entity)
            }

            val labDao = database.labDao()
            val labReportIdByRemote = mutableMapOf<String, Long>()
            for (row in remoteLabReports) {
                val rId = row.str("remote_id") ?: continue
                val rDate = row.str("report_date")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: continue
                val existing = labDao.findReportByRemoteId(rId)
                val entity = LabReportEntity(
                    id = existing?.id ?: 0L,
                    reportDate = rDate,
                    labName = row.str("lab_name"),
                    notes = row.str("notes"),
                    attachmentPath = row.str("attachment_path"),
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                val localId = if (existing == null) labDao.insertReport(entity) else {
                    labDao.updateReport(entity)
                    existing.id
                }
                labReportIdByRemote[rId] = localId
            }

            for (row in remoteLabMarkers) {
                val rId = row.str("remote_id") ?: continue
                val reportRid = row.str("lab_report_remote_id") ?: continue
                val localReportId = labReportIdByRemote[reportRid]
                    ?: labDao.findReportByRemoteId(reportRid)?.id
                    ?: continue
                val existing = labDao.findMarkerByRemoteId(rId)
                val entity = LabMarkerEntity(
                    id = existing?.id ?: 0L,
                    labReportId = localReportId,
                    markerCode = row.str("marker_code") ?: continue,
                    markerName = row.str("marker_name") ?: "",
                    value = row.double("value") ?: continue,
                    unit = row.str("unit") ?: "",
                    labRefMin = row.double("lab_ref_min"),
                    labRefMax = row.double("lab_ref_max"),
                    athleteOptMin = row.double("athlete_opt_min"),
                    athleteOptMax = row.double("athlete_opt_max"),
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                if (existing == null) labDao.insertMarker(entity) else labDao.updateMarker(entity)
            }

            // Restore EMR v1.6.5 medical cases first so health_events.medicalCaseId can link cleanly
            val emrDao = database.medicalRecordDao()
            val caseLocalByRemote = mutableMapOf<String, Long>()
            for (row in remoteMedCases) {
                val rId = row.str("remote_id") ?: continue
                val sDate = row.str("start_date")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: continue
                val existing = emrDao.findCaseByRemoteId(rId)
                val entity = MedicalCaseEntity(
                    id = existing?.id ?: 0L,
                    title = row.str("title") ?: "Medical Case",
                    status = row.enum("status", MedicalCaseStatus.ACTIVE),
                    diagnosisCode = row.str("diagnosis_code"),
                    startDate = sDate,
                    endDate = row.str("end_date")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() },
                    followUpDate = row.str("follow_up_date")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() },
                    summaryNotes = row.str("summary_notes"),
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                val localId = if (existing == null) emrDao.insertCase(entity) else {
                    emrDao.updateCase(entity)
                    existing.id
                }
                caseLocalByRemote[rId] = localId
            }

            val journalDao = database.healthJournalDao()
            for (row in remoteHealthEvents) {
                val rId = row.str("remote_id") ?: continue
                val sDate = row.str("start_date")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: continue
                val existing = journalDao.findEventByRemoteId(rId)
                val caseRid = row.str("medical_case_remote_id")
                val localCaseId = caseRid?.let { caseLocalByRemote[it] ?: emrDao.findCaseByRemoteId(it)?.id }
                val entity = HealthEventEntity(
                    id = existing?.id ?: 0L,
                    type = row.enum("event_type", HealthEventType.ILLNESS),
                    title = row.str("title") ?: "Health Event",
                    startDate = sDate,
                    endDate = row.str("end_date")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() },
                    severity = row.int("severity"),
                    symptoms = row.str("symptoms"),
                    medications = row.str("medications"),
                    notes = row.str("notes"),
                    medicalCaseId = localCaseId,
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                if (existing == null) journalDao.insertEvent(entity) else journalDao.updateEvent(entity)
            }

            for (row in remotePainLogs) {
                val rId = row.str("remote_id") ?: continue
                val zone = row.str("body_zone")?.let { runCatching { BodyZone.valueOf(it) }.getOrNull() } ?: continue
                val level = row.int("pain_level") ?: continue
                val loggedAt = row.instant("logged_at") ?: continue
                val existing = journalDao.findPainLogByRemoteId(rId)
                val entity = BodyPainLogEntity(
                    id = existing?.id ?: 0L,
                    loggedAt = loggedAt,
                    bodyZone = zone,
                    painLevel1To10 = level.coerceIn(1, 10),
                    note = row.str("note"),
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                if (existing == null) journalDao.insertPainLog(entity) else journalDao.updatePainLog(entity)
            }

            // Restore remaining EMR v1.6.5 entities

            val visitLocalByRemote = mutableMapOf<String, Long>()
            for (row in remoteVisits) {
                val rId = row.str("remote_id") ?: continue
                val vDate = row.str("visit_date")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: continue
                val caseRid = row.str("case_remote_id")
                val localCaseId = caseRid?.let { caseLocalByRemote[it] ?: emrDao.findCaseByRemoteId(it)?.id }
                val existing = emrDao.findVisitByRemoteId(rId)
                val entity = DoctorVisitEntity(
                    id = existing?.id ?: 0L,
                    caseId = localCaseId,
                    visitDate = vDate,
                    clinicName = row.str("clinic_name"),
                    doctorName = row.str("doctor_name"),
                    specialty = row.str("specialty") ?: "Consultation",
                    complaints = row.str("complaints"),
                    diagnosis = row.str("diagnosis"),
                    conclusionNotes = row.str("conclusion_notes"),
                    attachmentPathsJson = row.str("attachment_paths_json") ?: "[]",
                    followUpDate = row.str("follow_up_date")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() },
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                val localId = if (existing == null) emrDao.insertVisit(entity) else {
                    emrDao.updateVisit(entity)
                    existing.id
                }
                visitLocalByRemote[rId] = localId
            }

            for (row in remotePrescriptions) {
                val rId = row.str("remote_id") ?: continue
                val sDate = row.str("start_date")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: continue
                val visitRid = row.str("visit_remote_id")
                val caseRid = row.str("case_remote_id")
                val suppRid = row.str("linked_supplement_remote_id")
                val existing = emrDao.findPrescriptionByRemoteId(rId)
                val entity = MedicalPrescriptionEntity(
                    id = existing?.id ?: 0L,
                    visitId = visitRid?.let { visitLocalByRemote[it] ?: emrDao.findVisitByRemoteId(it)?.id },
                    caseId = caseRid?.let { caseLocalByRemote[it] ?: emrDao.findCaseByRemoteId(it)?.id },
                    medicationName = row.str("medication_name") ?: continue,
                    activeIngredient = row.str("active_ingredient"),
                    doseAmount = row.double("dose_amount") ?: 1.0,
                    unit = row.enum("unit", SupplementUnit.CAPSULE),
                    timesPerDay = row.int("times_per_day") ?: 1,
                    mealRelation = row.enum("meal_relation", MealRelation.AFTER_MEAL),
                    durationDays = row.int("duration_days"),
                    startDate = sDate,
                    endDate = row.str("end_date")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() },
                    instructions = row.str("instructions"),
                    linkedSupplementId = suppRid?.let { suppLocalIdByRemoteId[it] ?: suppDao.findItemByRemoteId(it)?.id },
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                if (existing == null) emrDao.insertPrescription(entity) else emrDao.updatePrescription(entity)
            }

            for (row in remoteAllergies) {
                val rId = row.str("remote_id") ?: continue
                val recDate = row.str("recorded_date")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: continue
                val existing = emrDao.findAllergyByRemoteId(rId)
                val entity = AllergyRecordEntity(
                    id = existing?.id ?: 0L,
                    substanceName = row.str("substance_name") ?: continue,
                    type = row.enum("allergy_type", AllergyType.DRUG_ALLERGY),
                    reaction = row.str("reaction") ?: "",
                    severity1To5 = (row.int("severity") ?: 3).coerceIn(1, 5),
                    recordedDate = recDate,
                    notes = row.str("notes"),
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                if (existing == null) emrDao.insertAllergy(entity) else emrDao.updateAllergy(entity)
            }

            val reportDao = database.periodicReportDao()
            for (row in remotePeriodicReports) {
                val rId = row.str("remote_id") ?: continue
                val sDate = row.str("start_date")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: continue
                val eDate = row.str("end_date")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: continue
                val existing = reportDao.findByRemoteId(rId)
                val metricsStr = row["metrics_json"]?.toString() ?: "{}"
                val actionStr = row["action_items_json"]?.toString() ?: "[]"
                val entity = PeriodicReportEntity(
                    id = existing?.id ?: 0L,
                    periodType = row.enum("period_type", ReportPeriodType.WEEKLY),
                    startDate = sDate,
                    endDate = eDate,
                    metricsJson = metricsStr,
                    aiSummaryMarkdown = row.str("ai_summary_markdown") ?: "",
                    actionItemsJson = actionStr,
                    createdAt = row.instant("created_at") ?: Instant.now(),
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                if (existing == null) reportDao.insert(entity) else reportDao.update(entity)
            }

            // Restore Nutrition v2.1.0-a1 entities
            val savedFoodDao = database.savedFoodDao()
            val savedFoodLocalByRemote = mutableMapOf<String, Long>()
            for (row in remoteSavedFoods) {
                val rId = row.str("remote_id") ?: continue
                val name = row.str("name")?.takeIf { it.isNotBlank() } ?: continue
                val existing = savedFoodDao.findByRemoteId(rId) ?: savedFoodDao.findByNormalizedName(name)
                val entity = SavedFoodEntity(
                    id = existing?.id ?: 0L,
                    name = name,
                    nameUk = row.str("name_uk")?.takeIf { it.isNotBlank() } ?: name,
                    nameEn = row.str("name_en")?.takeIf { it.isNotBlank() } ?: name,
                    defaultGrams = row.double("default_grams") ?: 100.0,
                    kcalPer100g = row.double("kcal_per_100g") ?: 0.0,
                    proteinPer100g = row.double("protein_per_100g") ?: 0.0,
                    fatPer100g = row.double("fat_per_100g") ?: 0.0,
                    carbsPer100g = row.double("carbs_per_100g") ?: 0.0,
                    fiberPer100g = row.double("fiber_per_100g") ?: 0.0,
                    caffeineMg = row.int("caffeine_mg") ?: 0,
                    useCount = row.int("use_count") ?: 1,
                    lastUsedAt = row.instant("last_used_at") ?: Instant.now(),
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                val localId = if (existing == null) savedFoodDao.insert(entity) else {
                    savedFoodDao.update(entity)
                    existing.id
                }
                savedFoodLocalByRemote[rId] = localId
            }

            val foodLogDao = database.foodLogDao()
            for (row in remoteFoodLogs) {
                val rId = row.str("remote_id") ?: continue
                val lDate = row.str("logical_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: continue
                val name = row.str("name")?.takeIf { it.isNotBlank() } ?: continue
                val sfRid = row.str("saved_food_remote_id")
                val localSavedFoodId = sfRid?.let { savedFoodLocalByRemote[it] ?: savedFoodDao.findByRemoteId(it)?.id }
                val existing = foodLogDao.findByRemoteId(rId)
                val entity = FoodLogEntity(
                    id = existing?.id ?: 0L,
                    logicalDate = lDate,
                    loggedAt = row.instant("logged_at") ?: Instant.now(),
                    mealType = row.enum("meal_type", MealType.SNACK),
                    name = name,
                    nameUk = row.str("name_uk")?.takeIf { it.isNotBlank() } ?: name,
                    nameEn = row.str("name_en")?.takeIf { it.isNotBlank() } ?: name,
                    grams = row.double("grams") ?: 100.0,
                    kcal = row.double("kcal") ?: 0.0,
                    proteinG = row.double("protein_g") ?: 0.0,
                    fatG = row.double("fat_g") ?: 0.0,
                    carbsG = row.double("carbs_g") ?: 0.0,
                    fiberG = row.double("fiber_g") ?: 0.0,
                    caffeineMg = row.int("caffeine_mg") ?: 0,
                    source = row.enum("source", FoodLogSource.MANUAL),
                    savedFoodId = localSavedFoodId,
                    remoteId = rId,
                    updatedAt = row.instant("updated_at") ?: Instant.now(),
                    deletedAt = row.instant("deleted_at"),
                    syncState = SyncState.SYNCED
                )
                if (existing == null) foodLogDao.insert(entity) else foodLogDao.update(entity)
            }
        }

        val deletedBwDates = database.bodyWeightDao().getAllIncludingDeletedOnce()
            .filter { it.deletedAt != null }
            .map { it.date.toString() }
            .toSet()
        for (row in remoteScale) {
            if (row.instant("deleted_at") != null) continue
            val dateIso = row.str("measured_date") ?: continue
            if (dateIso in deletedBwDates) continue
            val captured = row.instant("captured_at")?.epochSecond ?: Instant.now().epochSecond
            scaleSnaps += ScaleReadingSnapshot(
                dateIso = dateIso,
                capturedAtEpochSec = captured,
                weightKg = row.double("weight_kg") ?: continue,
                impedanceOhm = row.int("impedance_ohm"),
                bmi = row.double("bmi") ?: continue,
                idealWeightKg = row.double("ideal_weight_kg") ?: 75.0,
                bmrKcal = row.int("bmr_kcal") ?: 1800,
                visceralFat = row.int("visceral_fat") ?: 10,
                fatPercent = row.double("fat_percent"),
                leanBodyMassKg = row.double("lean_body_mass_kg"),
                waterPercent = row.double("water_percent"),
                muscleMassKg = row.double("muscle_mass_kg"),
                boneMassKg = row.double("bone_mass_kg"),
                proteinPercent = row.double("protein_percent"),
                metabolicAge = row.int("metabolic_age"),
                bodyTypeName = row.str("body_type"),
                deviceName = row.str("device_name"),
                macAddress = row.str("mac_address")
            )
        }
        scaleReadingsRepository.upsertSnapshots(scaleSnaps)

        remotePrefs.firstOrNull()?.let { pref ->
            val allLocalEx = database.exerciseDao().getAllOnce().associateBy { it.slug }
            val goalsBySlug: Map<String, Double> = pref["exercise_goals_json"]?.let { el ->
                runCatching {
                    el.jsonObject.entries.mapNotNull { (slug, valEl) ->
                        val localId = allLocalEx[slug]?.id ?: return@mapNotNull null
                        val kg = valEl.jsonPrimitive.doubleOrNull ?: return@mapNotNull null
                        localId.toString() to kg
                    }.toMap()
                }.getOrDefault(emptyMap())
            } ?: emptyMap()

            val injuredMap: Map<String, String> = pref["injured_muscles_json"]?.let { el ->
                runCatching {
                    el.jsonObject.entries.associate { (k, v) -> k to v.jsonPrimitive.content }
                }.getOrDefault(emptyMap())
            } ?: emptyMap()

            prefsRepo.applyCloudSyncedPrefs(
                heightCm = pref.int("height_cm") ?: 182,
                birthYear = pref.int("birth_year") ?: 1993,
                isMale = pref.bool("is_male") ?: true,
                dailyStepGoal = pref.int("daily_step_goal") ?: 10000,
                hrMax = pref.int("hr_max") ?: 185,
                preferredFormula = pref.enum("preferred_formula", OneRmFormula.EPLEY),
                exerciseGoalsJson = json.encodeToString(goalsBySlug),
                injuredMusclesJson = json.encodeToString(injuredMap),
                scaleMinKg = pref.double("scale_min_weight_kg"),
                scaleMaxKg = pref.double("scale_max_weight_kg")
            )
        }

        for (wId in restoredWorkoutIds) {
            metricsRecomputer.recompute(wId)
        }

        stackReminderScheduler.rescheduleAll()
        prefsRepo.setSupabaseLastSync(Instant.now().epochSecond)
        CloudRestoreSummary(
            exercisesRestored = exCount,
            workoutsRestored = workoutCount,
            bodyWeightsRestored = bwCount,
            scaleReadingsRestored = scaleSnaps.size
        )
    }

    private data class AuthContext(
        val url: String,
        val key: String,
        val userId: String,
        val accessToken: String
    )

    private suspend fun ensureValidSession(): AuthContext = refreshMutex.withLock {
        val prefs = prefsRepo.getOnce()
        val (url, key) = requireConfig(prefs)
        val userId = prefs.supabaseUserId
        val token = prefs.supabaseAccessToken
        val refresh = prefs.supabaseRefreshToken
        if (userId.isNullOrBlank() || token.isNullOrBlank()) {
            throw IOException("Sign in to Supabase first")
        }
        val nowSec = Instant.now().epochSecond
        if (prefs.supabaseAccessExpiresAtSec > 0L && nowSec >= prefs.supabaseAccessExpiresAtSec - 60L) {
            if (!refresh.isNullOrBlank()) {
                val refreshed = http.refreshToken(url, key, refresh)
                prefsRepo.setSupabaseSession(
                    userId = refreshed.userId,
                    email = refreshed.email ?: prefs.supabaseUserEmail,
                    accessToken = refreshed.accessToken,
                    refreshToken = refreshed.refreshToken ?: refresh,
                    expiresAtSec = refreshed.expiresAtSec
                )
                return@withLock AuthContext(url, key, refreshed.userId, refreshed.accessToken)
            }
        }
        AuthContext(url, key, userId, token)
    }

    private fun requireConfig(prefs: UserPreferences): Pair<String, String> {
        val url = prefs.supabaseUrl.trim().trimEnd('/')
        val key = prefs.supabasePublishableKey.trim()
        if (url.isBlank() || key.isBlank()) {
            throw IOException("Configure Supabase URL & Publishable Key first")
        }
        return url to key
    }

    private suspend fun uploadBatched(
        auth: AuthContext,
        table: String,
        onConflict: String,
        rows: List<JsonObject>,
        chunkSize: Int = 100
    ) {
        if (rows.isEmpty()) return
        rows.chunked(chunkSize).forEach { chunk ->
            http.upsertRows(
                baseUrl = auth.url,
                publishableKey = auth.key,
                accessToken = auth.accessToken,
                table = table,
                rowsJson = JsonArray(chunk),
                onConflict = onConflict
            )
        }
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.intOrNull

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.longOrNull

    private fun JsonObject.double(key: String): Double? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.booleanOrNull

    private fun JsonObject.instant(key: String): Instant? =
        str(key)?.let { raw ->
            runCatching { OffsetDateTime.parse(raw).toInstant() }
                .getOrElse { runCatching { Instant.parse(raw) }.getOrNull() }
        }

    private inline fun <reified T : Enum<T>> JsonObject.enum(key: String, default: T): T =
        str(key)?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default

    private fun kotlinx.serialization.json.JsonObjectBuilder.putNullableString(key: String, value: String?) {
        if (value == null) put(key, JsonNull) else put(key, value)
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putNullableInt(key: String, value: Int?) {
        if (value == null) put(key, JsonNull) else put(key, value)
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putNullableLong(key: String, value: Long?) {
        if (value == null) put(key, JsonNull) else put(key, value)
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putNullableDouble(key: String, value: Double?) {
        if (value == null) put(key, JsonNull) else put(key, value)
    }

    internal data class TableSyncOutcomes(
        val exercises: Boolean = false,
        val routines: Boolean = false,
        val routineDays: Boolean = false,
        val routineDayExercises: Boolean = false,
        val workouts: Boolean = false,
        val workoutExercises: Boolean = false,
        val workoutSets: Boolean = false,
        val bodyWeights: Boolean = false,
        val supplementItems: Boolean = false,
        val supplementSchedules: Boolean = false,
        val supplementLogs: Boolean = false,
        val dailyVitals: Boolean = false,
        val labReports: Boolean = false,
        val labMarkers: Boolean = false,
        val healthEvents: Boolean = false,
        val bodyPainLogs: Boolean = false,
        val medicalCases: Boolean = false,
        val doctorVisits: Boolean = false,
        val medicalPrescriptions: Boolean = false,
        val allergyRecords: Boolean = false,
        val periodicReports: Boolean = false,
        val savedFoods: Boolean = false,
        val foodLogs: Boolean = false
    )

    companion object {
        /**
         * Protects newer local pending edits during [restoreFromCloud]:
         * overwrite local row only if local is already [SyncState.SYNCED] or remote is strictly newer.
         */
        fun shouldOverwriteLocalOnRestore(
            localSyncState: SyncState,
            localUpdatedAt: Instant,
            remoteUpdatedAt: Instant
        ): Boolean = localSyncState == SyncState.SYNCED || remoteUpdatedAt.isAfter(localUpdatedAt)

        internal suspend fun markSucceededTablesSynced(
            syncStateDao: com.gymtracker.app.data.db.SyncStateDao,
            cutoff: Instant,
            outcomes: TableSyncOutcomes
        ) {
            if (outcomes.exercises) syncStateDao.markExercisesSynced(cutoff)
            if (outcomes.routines) syncStateDao.markRoutinesSynced(cutoff)
            if (outcomes.routineDays) syncStateDao.markRoutineDaysSynced(cutoff)
            if (outcomes.routineDayExercises) syncStateDao.markRoutineDayExercisesSynced(cutoff)
            if (outcomes.workouts) syncStateDao.markWorkoutsSynced(cutoff)
            if (outcomes.workoutExercises) syncStateDao.markWorkoutExercisesSynced(cutoff)
            if (outcomes.workoutSets) syncStateDao.markWorkoutSetsSynced(cutoff)
            if (outcomes.bodyWeights) syncStateDao.markBodyWeightsSynced(cutoff)
            if (outcomes.supplementItems) syncStateDao.markSupplementItemsSynced(cutoff)
            if (outcomes.supplementSchedules) syncStateDao.markSupplementSchedulesSynced(cutoff)
            if (outcomes.supplementLogs) syncStateDao.markSupplementLogsSynced(cutoff)
            if (outcomes.dailyVitals) syncStateDao.markDailyVitalsSynced(cutoff)
            if (outcomes.labReports) syncStateDao.markLabReportsSynced(cutoff)
            if (outcomes.labMarkers) syncStateDao.markLabMarkersSynced(cutoff)
            if (outcomes.healthEvents) syncStateDao.markHealthEventsSynced(cutoff)
            if (outcomes.bodyPainLogs) syncStateDao.markBodyPainLogsSynced(cutoff)
            if (outcomes.medicalCases) syncStateDao.markMedicalCasesSynced(cutoff)
            if (outcomes.doctorVisits) syncStateDao.markDoctorVisitsSynced(cutoff)
            if (outcomes.medicalPrescriptions) syncStateDao.markMedicalPrescriptionsSynced(cutoff)
            if (outcomes.allergyRecords) syncStateDao.markAllergiesSynced(cutoff)
            if (outcomes.periodicReports) syncStateDao.markPeriodicReportsSynced(cutoff)
            if (outcomes.savedFoods) syncStateDao.markSavedFoodsSynced(cutoff)
            if (outcomes.foodLogs) syncStateDao.markFoodLogsSynced(cutoff)
        }
    }
}
