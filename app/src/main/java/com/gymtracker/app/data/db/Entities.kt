package com.gymtracker.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

@Entity(
    tableName = "exercises",
    indices = [
        Index(value = ["slug"], unique = true),
        Index(value = ["jefitEid"]),
        Index(value = ["remoteId"])
    ]
)
data class ExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val slug: String,
    val nameEn: String,
    val nameUk: String,
    val type: ExerciseType,
    val primaryMuscle: Muscle,
    val secondaryMuscles: List<Muscle> = emptyList(),
    val calorieTier: CalorieTier,
    val jefitEid: Int? = null,
    val jefitNameMatch: String? = null,
    val isArchived: Boolean = false,
    val techniqueJsonUk: String? = null,
    val techniqueJsonEn: String? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "routines",
    indices = [
        Index(value = ["source", "externalId"], unique = true),
        Index(value = ["remoteId"])
    ]
)
data class RoutineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val source: DataSource,
    val externalId: String? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "routine_days",
    foreignKeys = [
        ForeignKey(
            entity = RoutineEntity::class,
            parentColumns = ["id"],
            childColumns = ["routineId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["routineId"]),
        Index(value = ["source", "externalId"], unique = true),
        Index(value = ["remoteId"])
    ]
)
data class RoutineDayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val routineId: Long,
    val name: String,
    val orderIndex: Int,
    val source: DataSource,
    val externalId: String? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "routine_day_exercises",
    foreignKeys = [
        ForeignKey(
            entity = RoutineDayEntity::class,
            parentColumns = ["id"],
            childColumns = ["routineDayId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["routineDayId"]),
        Index(value = ["exerciseId"]),
        Index(value = ["remoteId"])
    ]
)
data class RoutineDayExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val routineDayId: Long,
    val exerciseId: Long,
    val orderIndex: Int,
    val targetSets: Int,
    val targetReps: String? = null,
    val restSeconds: Int? = null,
    val supersetGroup: Int? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "workouts",
    indices = [
        Index(value = ["source", "externalId"], unique = true),
        Index(value = ["startedAt"]),
        Index(value = ["hcStatus"]),
        Index(value = ["remoteId"])
    ]
)
data class WorkoutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Instant,
    val endedAt: Instant? = null,
    val routineDayId: Long? = null,
    val title: String? = null,
    val source: DataSource,
    val externalId: String? = null,
    val notes: String? = null,
    val tookPreWorkout: Boolean = false,
    val excludedFromStats: Boolean = false,
    val isInProgress: Boolean = false,
    val hcStatus: HcStatus = HcStatus.NOT_ATTEMPTED,
    val hcSessionId: String? = null,
    val hcSessionStart: Instant? = null,
    val hcSessionEnd: Instant? = null,
    val hcExerciseType: String? = null,
    val hcLastAttemptAt: Instant? = null,
    val aiPlanJson: String? = null,
    val aiRecapJson: String? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "workout_exercises",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutEntity::class,
            parentColumns = ["id"],
            childColumns = ["workoutId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["exerciseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["workoutId"]),
        Index(value = ["exerciseId"]),
        Index(value = ["remoteId"])
    ]
)
data class WorkoutExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutId: Long,
    val exerciseId: Long,
    val orderIndex: Int,
    val note: String? = null,
    val supersetGroup: Int? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "workout_sets",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["workoutExerciseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["workoutExerciseId"]),
        Index(value = ["completedAt"]),
        Index(value = ["remoteId"])
    ]
)
data class WorkoutSetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutExerciseId: Long,
    val setIndex: Int,
    val weightKg: Double? = null,
    val reps: Int? = null,
    val rpe: Float? = null,
    val rir: Int? = null,
    val durationSec: Int? = null,
    val distanceKm: Double? = null,
    val calories: Double? = null,
    val setType: SetType = SetType.WORK,
    val startedAt: Instant? = null,
    val completedAt: Instant? = null,
    val isEstimatedTime: Boolean = false,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "hr_samples",
    primaryKeys = ["workoutId", "time"],
    foreignKeys = [
        ForeignKey(
            entity = WorkoutEntity::class,
            parentColumns = ["id"],
            childColumns = ["workoutId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["workoutId"])]
)
data class HrSampleEntity(
    val workoutId: Long,
    val time: Instant,
    val bpm: Int
)

@Entity(
    tableName = "calorie_buckets",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutEntity::class,
            parentColumns = ["id"],
            childColumns = ["workoutId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["workoutId"])]
)
data class CalorieBucketEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutId: Long,
    val startTime: Instant,
    val endTime: Instant,
    val kcal: Double,
    val kind: CalorieKind
)

@Entity(
    tableName = "workout_metrics",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutEntity::class,
            parentColumns = ["id"],
            childColumns = ["workoutId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class WorkoutMetricsEntity(
    @PrimaryKey val workoutId: Long,
    val avgHr: Int? = null,
    val maxHr: Int? = null,
    val minHr: Int? = null,
    val kcalWatch: Double = 0.0,
    val kcalAnaerobicDelta: Double = 0.0,
    val kcalEpoc: Double = 0.0,
    val kcalSmartTotal: Double = 0.0,
    val kcalActive: Double? = null,
    val zoneSeconds: IntArray = intArrayOf(0, 0, 0, 0, 0),
    val edwardsTrimp: Double = 0.0,
    val volumeKg: Double = 0.0,
    val totalSets: Int = 0,
    val totalReps: Int = 0,
    val durationSec: Int = 0,
    val hasWatchCalories: Boolean = false
)

@Entity(
    tableName = "set_metrics",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutSetEntity::class,
            parentColumns = ["id"],
            childColumns = ["setId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class SetMetricsEntity(
    @PrimaryKey val setId: Long,
    val peakHr: Int? = null,
    val endHr: Int? = null,
    val restSec: Int? = null,
    val restAvgHr: Int? = null,
    val hrRecovery60: Int? = null,
    val sampleCount: Int = 0,
    val e1rmEpley: Double? = null,
    val e1rmBrzycki: Double? = null,
    val e1rmLombardi: Double? = null
)

@Entity(
    tableName = "exercise_block_metrics",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["workoutExerciseId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class ExerciseBlockMetricsEntity(
    @PrimaryKey val workoutExerciseId: Long,
    val startTime: Instant? = null,
    val endTime: Instant? = null,
    val avgHr: Int? = null,
    val maxHr: Int? = null,
    val kcalWatch: Double = 0.0,
    val kcalSmart: Double = 0.0
)

@Entity(
    tableName = "body_weights",
    indices = [
        Index(value = ["date", "source"], unique = true),
        Index(value = ["remoteId"])
    ]
)
data class BodyWeightEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: LocalDate,
    val kg: Double,
    val source: DataSource,
    val fatPercent: Double? = null,
    val chestCm: Double? = null,
    val armsCm: Double? = null,
    val waistCm: Double? = null,
    val hipsCm: Double? = null,
    val thighsCm: Double? = null,
    val calvesCm: Double? = null,
    val shouldersCm: Double? = null,
    val neckCm: Double? = null,
    val forearmsCm: Double? = null,
    val flaggedOutlier: Boolean = false,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(tableName = "import_runs")
data class ImportRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val importedAt: Instant,
    val fileName: String,
    val reportJson: String
)

// =========================================================================
// Phase 2-4 Forward-Compatible Tables (Schema seeded from v1)
// =========================================================================

@Entity(
    tableName = "supplement_items",
    indices = [Index(value = ["remoteId"])]
)
data class SupplementItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nameEn: String,
    val nameUk: String,
    val category: SupplementCategory,
    val defaultDose: Double,
    val unit: SupplementUnit,
    val caffeineMgPerServing: Int? = null,
    val servingsRemaining: Double? = null,
    val lowStockThreshold: Double? = null,
    val cycleDaysOn: Int? = null,
    val cycleDaysOff: Int? = null,
    val cycleStartDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val notes: String? = null,
    @ColumnInfo(defaultValue = "0") val createdAt: Instant = Instant.now(),
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "supplement_schedules",
    foreignKeys = [
        ForeignKey(
            entity = SupplementItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["supplementId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["supplementId"]), Index(value = ["remoteId"])]
)
data class SupplementScheduleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val supplementId: Long,
    val triggerType: SupplementTrigger,
    val timeOfDay: LocalTime? = null,
    val offsetMinutes: Int? = null,
    val daysOfWeekMask: Int = 0b1111111,
    val enabled: Boolean = true,
    @ColumnInfo(defaultValue = "0") val onlyOnWorkoutDays: Boolean = false,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "supplement_logs",
    foreignKeys = [
        ForeignKey(
            entity = SupplementItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["supplementId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["supplementId"]), Index(value = ["takenAt"]), Index(value = ["remoteId"])]
)
data class SupplementLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val supplementId: Long,
    val takenAt: Instant,
    val dose: Double,
    val caffeineMg: Int? = null,
    val linkedWorkoutId: Long? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "lab_reports",
    indices = [Index(value = ["remoteId"])]
)
data class LabReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val reportDate: LocalDate,
    val labName: String? = null,
    val notes: String? = null,
    val attachmentPath: String? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "lab_markers",
    foreignKeys = [
        ForeignKey(
            entity = LabReportEntity::class,
            parentColumns = ["id"],
            childColumns = ["labReportId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["labReportId"]), Index(value = ["markerCode"]), Index(value = ["remoteId"])]
)
data class LabMarkerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val labReportId: Long,
    val markerCode: String,
    val markerName: String,
    val value: Double,
    val unit: String,
    val labRefMin: Double? = null,
    val labRefMax: Double? = null,
    val athleteOptMin: Double? = null,
    val athleteOptMax: Double? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "daily_vitals",
    indices = [
        Index(value = ["date"], unique = true),
        Index(value = ["remoteId"])
    ]
)
data class DailyVitalsEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: LocalDate,
    val sleepMinutes: Int? = null,
    val restingHr: Int? = null,
    val hrvMs: Double? = null,
    val spo2Avg: Double? = null,
    val spo2MinNight: Double? = null,
    val respiratoryRateAvg: Double? = null,
    val wristTempDeltaC: Double? = null,
    val vascularAge: Int? = null,
    val stressScore: Int? = null,
    val steps: Int? = null,
    val activeKcal: Double? = null,
    val sleepStartEpochMs: Long? = null,
    val sleepEndEpochMs: Long? = null,
    val sleepAwakeMinutes: Int? = null,
    val sleepLightMinutes: Int? = null,
    val sleepDeepMinutes: Int? = null,
    val sleepRemMinutes: Int? = null,
    val sleepEfficiencyPct: Double? = null,
    val sleepStagesSource: String? = null,
    val sleepStagesJson: String? = null,
    val sleepFragmentCount: Int? = null,
    val spo2Odi3: Double? = null,
    val spo2Odi4: Double? = null,
    val spo2DesatRemCount: Int? = null,
    val spo2MedianNight: Double? = null,
    val sleepHrNadirPct: Double? = null,
    val sleepHrMinNight: Double? = null,
    val sleepDebt3dMinutes: Int? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "health_events",
    indices = [Index(value = ["remoteId"]), Index(value = ["medicalCaseId"])]
)
data class HealthEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: HealthEventType,
    val title: String,
    val startDate: LocalDate,
    val endDate: LocalDate? = null,
    val severity: Int? = null,
    val symptoms: String? = null,
    val medications: String? = null,
    val notes: String? = null,
    val medicalCaseId: Long? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "body_pain_logs",
    indices = [Index(value = ["remoteId"])]
)
data class BodyPainLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val loggedAt: Instant,
    val bodyZone: BodyZone,
    val painLevel1To10: Int,
    val note: String? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "periodic_reports",
    indices = [Index(value = ["remoteId"])]
)
data class PeriodicReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val periodType: ReportPeriodType,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val metricsJson: String,
    val aiSummaryMarkdown: String,
    val actionItemsJson: String,
    val createdAt: Instant = Instant.now(),
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

// =========================================================================
// v1.6.5 Personal Medical Card (EMR) Entities
// =========================================================================

@Entity(
    tableName = "medical_cases",
    indices = [Index(value = ["remoteId"])]
)
data class MedicalCaseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val status: MedicalCaseStatus = MedicalCaseStatus.ACTIVE,
    val diagnosisCode: String? = null,
    val startDate: LocalDate,
    val endDate: LocalDate? = null,
    val followUpDate: LocalDate? = null,
    val summaryNotes: String? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "doctor_visits",
    foreignKeys = [
        ForeignKey(
            entity = MedicalCaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["caseId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["caseId"]), Index(value = ["remoteId"])]
)
data class DoctorVisitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val caseId: Long? = null,
    val visitDate: LocalDate,
    val clinicName: String? = null,
    val doctorName: String? = null,
    val specialty: String,
    val complaints: String? = null,
    val diagnosis: String? = null,
    val conclusionNotes: String? = null,
    val attachmentPathsJson: String = "[]",
    val linkedLabReportId: Long? = null,
    val followUpDate: LocalDate? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "medical_prescriptions",
    foreignKeys = [
        ForeignKey(
            entity = DoctorVisitEntity::class,
            parentColumns = ["id"],
            childColumns = ["visitId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = MedicalCaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["caseId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index(value = ["visitId"]), Index(value = ["caseId"]), Index(value = ["remoteId"])]
)
data class MedicalPrescriptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val visitId: Long? = null,
    val caseId: Long? = null,
    val medicationName: String,
    val activeIngredient: String? = null,
    val doseAmount: Double = 1.0,
    val unit: SupplementUnit = SupplementUnit.CAPSULE,
    val timesPerDay: Int = 1,
    val mealRelation: MealRelation = MealRelation.AFTER_MEAL,
    val durationDays: Int? = null,
    val startDate: LocalDate,
    val endDate: LocalDate? = null,
    val instructions: String? = null,
    val linkedSupplementId: Long? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

@Entity(
    tableName = "allergy_records",
    indices = [Index(value = ["remoteId"])]
)
data class AllergyRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val substanceName: String,
    val type: AllergyType = AllergyType.DRUG_ALLERGY,
    val reaction: String,
    val severity1To5: Int = 3,
    val recordedDate: LocalDate,
    val notes: String? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
)

// =========================================================================
// v2.1.0-a1 Nutrition Data Layer Entities
// =========================================================================

@Entity(
    tableName = "saved_foods",
    indices = [Index(value = ["name"]), Index(value = ["remoteId"])]
)
data class SavedFoodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(defaultValue = "''") val nameUk: String = "",
    @ColumnInfo(defaultValue = "''") val nameEn: String = "",
    val defaultGrams: Double = 100.0,
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val fatPer100g: Double,
    val carbsPer100g: Double,
    val fiberPer100g: Double = 0.0,
    /** Caffeine content in mg per 100g/ml (matching how macros are stored). */
    @ColumnInfo(defaultValue = "0") val caffeineMg: Int = 0,
    val useCount: Int = 1,
    val lastUsedAt: Instant = Instant.now(),
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
) {
    fun localizedName(isUk: Boolean): String =
        if (isUk) nameUk.ifBlank { name } else nameEn.ifBlank { name }

    fun secondaryName(isUk: Boolean): String? {
        val primary = localizedName(isUk)
        val alt = if (isUk) nameEn else nameUk
        return alt.takeIf { it.isNotBlank() && !it.equals(primary, ignoreCase = true) }
    }

    fun matchesQuery(query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isBlank()) return true
        return name.lowercase().contains(q) ||
            nameUk.lowercase().contains(q) ||
            nameEn.lowercase().contains(q)
    }
}

@Entity(
    tableName = "food_logs",
    foreignKeys = [
        ForeignKey(
            entity = SavedFoodEntity::class,
            parentColumns = ["id"],
            childColumns = ["savedFoodId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["logicalDate"]),
        Index(value = ["savedFoodId"]),
        Index(value = ["remoteId"])
    ]
)
data class FoodLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val logicalDate: LocalDate,
    val loggedAt: Instant = Instant.now(),
    val mealType: MealType = MealType.SNACK,
    val name: String,
    @ColumnInfo(defaultValue = "''") val nameUk: String = "",
    @ColumnInfo(defaultValue = "''") val nameEn: String = "",
    val grams: Double,
    val kcal: Double,
    val proteinG: Double,
    val fatG: Double,
    val carbsG: Double,
    val fiberG: Double = 0.0,
    /** Actual logged caffeine in mg for this entry. */
    @ColumnInfo(defaultValue = "0") val caffeineMg: Int = 0,
    val source: FoodLogSource = FoodLogSource.MANUAL,
    val savedFoodId: Long? = null,
    val remoteId: String = UUID.randomUUID().toString(),
    val updatedAt: Instant = Instant.now(),
    val deletedAt: Instant? = null,
    val syncState: SyncState = SyncState.PENDING_UPLOAD
) {
    fun localizedName(isUk: Boolean): String =
        if (isUk) nameUk.ifBlank { name } else nameEn.ifBlank { name }
}
