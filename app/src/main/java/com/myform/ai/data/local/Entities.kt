package com.myform.ai.data.local

import com.myform.ai.domain.i18n.tr
import androidx.room.DatabaseView
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.myform.ai.domain.model.ActivityLevel
import com.myform.ai.domain.model.DietaryPreference
import com.myform.ai.domain.model.Equipment
import com.myform.ai.domain.model.Experience
import com.myform.ai.domain.model.GoalType
import com.myform.ai.domain.model.MealType
import com.myform.ai.domain.model.MuscleGroup
import com.myform.ai.domain.model.PhotoPose
import com.myform.ai.domain.model.Sex
import com.myform.ai.domain.model.TrainingLocation
import com.myform.ai.domain.progress.MilestoneType
import com.myform.ai.domain.training.RecordType
import java.util.UUID

/*
 * Every user-data row has a String UUID primary key and an updatedAt timestamp (epoch millis).
 * Backups and restores rely on both: ids make restore idempotent, updatedAt decides which copy is newer.
 * Dates are stored as epochDay (days since 1970-01-01, local calendar).
 */

fun newId(): String = UUID.randomUUID().toString()

// ───────────────────────────── Profile & goals ─────────────────────────────

@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val sex: Sex,
    val ageYears: Int,
    /** Day the age was entered; current age is derived so it does not go stale. */
    val ageSetEpochDay: Long,
    val heightCm: Double,
    val activityLevel: ActivityLevel,
    val experience: Experience,
    val trainingDaysPerWeek: Int,
    val location: TrainingLocation,
    val dietaryPreference: DietaryPreference,
    val averageDailySteps: Int? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "fitness_goal",
    foreignKeys = [ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("profileId")],
)
data class FitnessGoalEntity(
    @PrimaryKey val id: String = newId(),
    val profileId: String,
    val goalType: GoalType,
    val targetWeightKg: Double?,
    /** Desired weekly change; null = engine default for goal and experience. */
    val weeklyRateKg: Double?,
    val phaseName: String,
    val startEpochDay: Long,
    val active: Boolean = true,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

enum class TargetSource { CALCULATED, ADAPTIVE, MANUAL }

@Entity(
    tableName = "nutrition_target",
    foreignKeys = [ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["profileId", "effectiveFromEpochDay"])],
)
data class NutritionTargetEntity(
    @PrimaryKey val id: String = newId(),
    val profileId: String,
    val effectiveFromEpochDay: Long,
    val calories: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int,
    val fiberG: Int,
    val waterMl: Int,
    val maintenanceEstimate: Int?,
    val source: TargetSource,
    val rationale: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

// ───────────────────────────── Exercises & media ─────────────────────────────

@Entity(tableName = "exercise", indices = [Index("name"), Index("primaryMuscle")])
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val name: String,
    val primaryMuscle: MuscleGroup,
    val secondaryMuscles: List<MuscleGroup>,
    val equipment: Equipment,
    val level: String,
    val mechanic: String?,
    val force: String?,
    val instructions: List<String>,
    val startPosition: String?,
    val breathing: String,
    val commonMistakes: List<String>,
    /** "Correct: … / Incorrect: …" pairs. */
    val correctVsIncorrect: List<String>,
    val safetyTips: List<String>,
    val defaultSets: Int,
    val defaultRepMin: Int,
    val defaultRepMax: Int,
    val defaultRestSeconds: Int,
    /** Smallest load step; null = equipment default. Editable per exercise. */
    val incrementKg: Double?,
    val alternativeIds: List<String>,
    val isCustom: Boolean,
    /** Has hand-written coaching content (breathing, mistakes, safety). */
    val isCurated: Boolean,
    val sourceName: String,
    val sourceLicense: String,
    val sourceUrl: String?,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

enum class MediaType { IMAGE, VIDEO, YOUTUBE, WEB_LINK }
enum class MediaRole { START, END, DEMO, TECHNIQUE, MISTAKE }

@Entity(
    tableName = "exercise_media",
    foreignKeys = [ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["exerciseId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("exerciseId")],
)
data class ExerciseMediaEntity(
    @PrimaryKey val id: String = newId(),
    val exerciseId: String,
    val type: MediaType,
    val role: MediaRole,
    val url: String,
    val title: String,
    val description: String = "",
    val sourceName: String,
    val license: String,
    val attributionUrl: String?,
    /** True only when the licence explicitly allows keeping a copy. */
    val downloadAllowed: Boolean,
    val sortOrder: Int,
    val isUserAdded: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

enum class DownloadStatus { QUEUED, DOWNLOADING, DONE, FAILED }

@Entity(
    tableName = "downloaded_media",
    foreignKeys = [ForeignKey(entity = ExerciseMediaEntity::class, parentColumns = ["id"], childColumns = ["mediaId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("mediaId", unique = true)],
)
data class DownloadedMediaEntity(
    @PrimaryKey val id: String = newId(),
    val mediaId: String,
    val url: String,
    val localPath: String?,
    val sizeBytes: Long,
    val status: DownloadStatus,
    val error: String? = null,
    val downloadedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

// ───────────────────────────── Programs ─────────────────────────────

enum class ProgramOrigin { TEMPLATE, AI, USER }

@Entity(
    tableName = "workout_program",
    foreignKeys = [ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("profileId")],
)
data class WorkoutProgramEntity(
    @PrimaryKey val id: String = newId(),
    val profileId: String,
    val name: String,
    val description: String,
    val splitType: String,
    val weeks: Int,
    val active: Boolean,
    val origin: ProgramOrigin,
    /** Archived programs stay for history but are hidden from the program list. */
    val archived: Boolean = false,
    val startEpochDay: Long,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "workout_day",
    foreignKeys = [ForeignKey(entity = WorkoutProgramEntity::class, parentColumns = ["id"], childColumns = ["programId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("programId")],
)
data class WorkoutDayEntity(
    @PrimaryKey val id: String = newId(),
    val programId: String,
    val name: String,
    val focus: String,
    /** ISO day of week 1..7, or null for a floating day. */
    val weekday: Int?,
    val dayOrder: Int,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "program_exercise",
    foreignKeys = [
        ForeignKey(entity = WorkoutDayEntity::class, parentColumns = ["id"], childColumns = ["dayId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["exerciseId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("dayId"), Index("exerciseId")],
)
data class ProgramExerciseEntity(
    @PrimaryKey val id: String = newId(),
    val dayId: String,
    val exerciseId: String,
    val position: Int,
    val sets: Int,
    val repMin: Int,
    val repMax: Int,
    val restSeconds: Int,
    val targetRir: Int,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

// ───────────────────────────── Training history ─────────────────────────────

enum class SessionStatus { IN_PROGRESS, COMPLETED, ABANDONED }

@Entity(
    tableName = "workout_session",
    foreignKeys = [
        ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE),
        // Editing or deleting plans never deletes history.
        ForeignKey(entity = WorkoutProgramEntity::class, parentColumns = ["id"], childColumns = ["programId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(entity = WorkoutDayEntity::class, parentColumns = ["id"], childColumns = ["dayId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index(value = ["profileId", "epochDay"]), Index("programId"), Index("dayId"), Index("status")],
)
data class WorkoutSessionEntity(
    @PrimaryKey val id: String = newId(),
    val profileId: String,
    val programId: String?,
    val dayId: String?,
    val nameSnapshot: String,
    val epochDay: Long,
    val startedAt: Long,
    val endedAt: Long? = null,
    val status: SessionStatus = SessionStatus.IN_PROGRESS,
    val notes: String = "",
    /** 1 (very easy) … 10 (maximal), the user's rating of the whole session. */
    val perceivedDifficulty: Int? = null,
    val totalVolumeKg: Double = 0.0,
    val totalSets: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

enum class SessionExerciseStatus { PENDING, DONE, SKIPPED }

@Entity(
    tableName = "session_exercise",
    foreignKeys = [
        ForeignKey(entity = WorkoutSessionEntity::class, parentColumns = ["id"], childColumns = ["sessionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ExerciseEntity::class, parentColumns = ["id"], childColumns = ["exerciseId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("sessionId"), Index("exerciseId")],
)
data class SessionExerciseEntity(
    @PrimaryKey val id: String = newId(),
    val sessionId: String,
    val exerciseId: String?,
    val exerciseNameSnapshot: String,
    val position: Int,
    val status: SessionExerciseStatus = SessionExerciseStatus.PENDING,
    val replacedFromName: String? = null,
    val targetSets: Int,
    val repMin: Int,
    val repMax: Int,
    val restSeconds: Int,
    val targetRir: Int,
    val recommendedWeightKg: Double?,
    val recommendationHeadline: String,
    val recommendationText: String,
    val notes: String = "",
    /** 1 (easy) … 5 (very hard), reported after the exercise. */
    val difficulty: Int? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "exercise_set",
    foreignKeys = [ForeignKey(entity = SessionExerciseEntity::class, parentColumns = ["id"], childColumns = ["sessionExerciseId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("sessionExerciseId"), Index("sessionId"), Index(value = ["exerciseId", "epochDay"])],
)
data class ExerciseSetEntity(
    @PrimaryKey val id: String = newId(),
    val sessionExerciseId: String,
    val sessionId: String,
    /** Denormalised for fast history queries; survives a custom exercise being deleted. */
    val exerciseId: String?,
    val setNumber: Int,
    val weightKg: Double,
    val reps: Int,
    val rir: Int?,
    val isWarmup: Boolean = false,
    val completed: Boolean = true,
    val completedAt: Long? = System.currentTimeMillis(),
    val epochDay: Long,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "personal_record",
    foreignKeys = [ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("profileId"), Index("exerciseId")],
)
data class PersonalRecordEntity(
    @PrimaryKey val id: String = newId(),
    val profileId: String,
    val exerciseId: String?,
    val exerciseNameSnapshot: String,
    val type: RecordType,
    val value: Double,
    val weightKg: Double,
    val reps: Int,
    val sessionId: String?,
    val setId: String?,
    val epochDay: Long,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

// ───────────────────────────── Nutrition ─────────────────────────────

enum class FoodSource { BUILTIN, CUSTOM, OPEN_FOOD_FACTS, AI_ESTIMATE }

@Entity(tableName = "food", indices = [Index("name"), Index("barcode")])
data class FoodEntity(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val brand: String?,
    val servingSizeG: Double,
    val servingLabel: String,
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val fiberPer100g: Double,
    val barcode: String?,
    val source: FoodSource,
    val isFavorite: Boolean = false,
    val lastUsedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "saved_meal",
    foreignKeys = [ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("profileId")],
)
data class SavedMealEntity(
    @PrimaryKey val id: String = newId(),
    val profileId: String,
    val name: String,
    val isFavorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "saved_meal_item",
    foreignKeys = [
        ForeignKey(entity = SavedMealEntity::class, parentColumns = ["id"], childColumns = ["mealId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = FoodEntity::class, parentColumns = ["id"], childColumns = ["foodId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("mealId"), Index("foodId")],
)
data class SavedMealItemEntity(
    @PrimaryKey val id: String = newId(),
    val mealId: String,
    val foodId: String,
    val grams: Double,
    val position: Int,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "meal_entry",
    foreignKeys = [
        ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = FoodEntity::class, parentColumns = ["id"], childColumns = ["foodId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index(value = ["profileId", "epochDay"]), Index("foodId")],
)
data class MealEntryEntity(
    @PrimaryKey val id: String = newId(),
    val profileId: String,
    val epochDay: Long,
    val mealType: MealType,
    val foodId: String?,
    /** Name and nutrients are snapshots so editing a food never rewrites past days. */
    val foodNameSnapshot: String,
    val grams: Double,
    val calories: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double,
    val isEstimate: Boolean = false,
    val loggedAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** Per-day nutrition status set by the user (the totals come from [DailyNutritionTotals]). */
@Entity(
    tableName = "daily_nutrition",
    foreignKeys = [ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["profileId", "epochDay"], unique = true)],
)
data class DailyNutritionEntity(
    @PrimaryKey val id: String,
    val profileId: String,
    val epochDay: Long,
    val markedComplete: Boolean,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@DatabaseView(
    viewName = "daily_nutrition_totals",
    value = """
        SELECT profileId, epochDay,
               SUM(calories) AS calories, SUM(proteinG) AS proteinG, SUM(carbsG) AS carbsG,
               SUM(fatG) AS fatG, SUM(fiberG) AS fiberG,
               COUNT(*) AS entries, COUNT(DISTINCT mealType) AS mealsLogged
        FROM meal_entry GROUP BY profileId, epochDay
    """,
)
data class DailyNutritionTotals(
    val profileId: String,
    val epochDay: Long,
    val calories: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double,
    val entries: Int,
    val mealsLogged: Int,
)

@Entity(
    tableName = "meal_plan",
    foreignKeys = [ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["profileId", "epochDay"])],
)
data class MealPlanEntity(
    @PrimaryKey val id: String = newId(),
    val profileId: String,
    val epochDay: Long,
    val title: String,
    /** Serialized [com.myform.ai.domain.nutrition.MealPlan]. */
    val planJson: String,
    val source: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

// ───────────────────────────── Body ─────────────────────────────

@Entity(
    tableName = "body_measurement",
    foreignKeys = [ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["profileId", "epochDay"])],
)
data class BodyMeasurementEntity(
    @PrimaryKey val id: String = newId(),
    val profileId: String,
    val epochDay: Long,
    val weightKg: Double? = null,
    val waistCm: Double? = null,
    val chestCm: Double? = null,
    val shouldersCm: Double? = null,
    val armRightCm: Double? = null,
    val armLeftCm: Double? = null,
    val thighRightCm: Double? = null,
    val thighLeftCm: Double? = null,
    val neckCm: Double? = null,
    val hipCm: Double? = null,
    /** Entered by the user (e.g. from a DEXA scan) — the app's own estimate is computed, not stored. */
    val bodyFatPct: Double? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

enum class WeightSource { MANUAL, MEASUREMENT, HEALTH_CONNECT, PHOTO }

@Entity(
    tableName = "weight_entry",
    foreignKeys = [ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["profileId", "epochDay"])],
)
data class WeightEntryEntity(
    @PrimaryKey val id: String = newId(),
    val profileId: String,
    val epochDay: Long,
    val weightKg: Double,
    val source: WeightSource,
    val recordedAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "progress_photo",
    foreignKeys = [ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["profileId", "epochDay"]), Index("sha256")],
)
data class ProgressPhotoEntity(
    @PrimaryKey val id: String = newId(),
    val profileId: String,
    val epochDay: Long,
    val pose: PhotoPose,
    /** File name inside the app's private photos directory. Bytes are stored exactly as captured. */
    val fileName: String,
    val sha256: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val weightKgAtCapture: Double?,
    val notes: String = "",
    val capturedAt: Long,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "milestone",
    foreignKeys = [ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("profileId")],
)
data class MilestoneEntity(
    /** "$profileId:$type" — each milestone is earned once. */
    @PrimaryKey val id: String,
    val profileId: String,
    val type: MilestoneType,
    val epochDay: Long,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

// ───────────────────────────── Daily health ─────────────────────────────

@Entity(
    tableName = "recovery_log",
    foreignKeys = [ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["profileId", "epochDay"], unique = true)],
)
data class RecoveryLogEntity(
    @PrimaryKey val id: String,
    val profileId: String,
    val epochDay: Long,
    val sleepHours: Double?,
    val energy: Int?,
    val soreness: Int?,
    val recoveryFeeling: Int?,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "water_log",
    foreignKeys = [ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["profileId", "epochDay"])],
)
data class WaterLogEntity(
    @PrimaryKey val id: String = newId(),
    val profileId: String,
    val epochDay: Long,
    val amountMl: Int,
    val loggedAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "daily_activity",
    foreignKeys = [ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["profileId", "epochDay"], unique = true)],
)
data class DailyActivityEntity(
    @PrimaryKey val id: String,
    val profileId: String,
    val epochDay: Long,
    val steps: Int?,
    val activeCalories: Int?,
    val source: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

// ───────────────────────────── Coach ─────────────────────────────

@Entity(
    tableName = "ai_conversation",
    foreignKeys = [ForeignKey(entity = UserProfileEntity::class, parentColumns = ["id"], childColumns = ["profileId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("profileId")],
)
data class AiConversationEntity(
    @PrimaryKey val id: String = newId(),
    val profileId: String,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

enum class MessageSource { USER, AI, OFFLINE, ERROR }

@Entity(
    tableName = "ai_message",
    foreignKeys = [ForeignKey(entity = AiConversationEntity::class, parentColumns = ["id"], childColumns = ["conversationId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("conversationId")],
)
data class AiMessageEntity(
    @PrimaryKey val id: String = newId(),
    val conversationId: String,
    val source: MessageSource,
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

// ───────────────────────────── System ─────────────────────────────

enum class ReminderType(private val en: String, private val ar: String, val defaultHour: Int, val defaultMinute: Int, val defaultDays: Int) {
    WORKOUT("Workout time", "وقت التمرين", 17, 30, 0b0011011),           // Mon, Tue, Thu, Fri
    MEAL_LOGGING("Log your meals", "سجّل وجباتك", 20, 30, 0b1111111),
    PROTEIN("Protein check", "متابعة البروتين", 18, 0, 0b1111111),
    WATER("Drink water", "اشرب ماء", 15, 0, 0b1111111),
    WEIGH_IN("Morning weigh-in", "الوزن الصباحي", 7, 30, 0b0000001),        // Monday
    MEASUREMENTS("Weekly measurements", "القياسات الأسبوعية", 8, 0, 0b1000000), // Sunday
    PROGRESS_PHOTOS("Weekly progress photos", "صور التقدم الأسبوعية", 8, 15, 0b1000000),
    RECOVERY("Recovery check-in", "متابعة الاستشفاء", 9, 0, 0b1111111),
    ;

    val label: String get() = tr(en, ar)
}

@Entity(tableName = "reminder")
data class ReminderEntity(
    @PrimaryKey val id: String,
    val type: ReminderType,
    val enabled: Boolean,
    val hour: Int,
    val minute: Int,
    /** Bit 0 = Monday … bit 6 = Sunday. */
    val daysMask: Int,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

enum class CloudProviderType(private val en: String, private val ar: String) {
    GOOGLE_DRIVE("Google Drive", "Google Drive"), ONEDRIVE("OneDrive", "OneDrive"), LOCAL_FILE("Local file", "ملف محلي");

    val label: String get() = tr(en, ar)
}
enum class BackupStatus { IN_PROGRESS, VERIFIED, FAILED }

@Entity(tableName = "cloud_backup_record", indices = [Index("provider")])
data class CloudBackupRecordEntity(
    @PrimaryKey val id: String = newId(),
    val provider: CloudProviderType,
    val remoteId: String?,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String?,
    val rows: Int,
    val photos: Int,
    val uploadedBlobs: Int,
    val status: BackupStatus,
    val message: String?,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

// ───────────────────────────── Display labels ─────────────────────────────

val TargetSource.label: String get() = when (this) {
    TargetSource.CALCULATED -> tr("Estimated", "تقديري")
    TargetSource.ADAPTIVE -> tr("Adapted to your trend", "معدّل حسب اتجاهك")
    TargetSource.MANUAL -> tr("Set by you", "حددته بنفسك")
}

val ProgramOrigin.label: String get() = when (this) {
    ProgramOrigin.TEMPLATE -> tr("template", "قالب")
    ProgramOrigin.AI -> tr("AI coach", "المدرب الذكي")
    ProgramOrigin.USER -> tr("custom", "مخصص")
}

val BackupStatus.label: String get() = when (this) {
    BackupStatus.IN_PROGRESS -> tr("In progress", "جارٍ")
    BackupStatus.VERIFIED -> tr("Verified", "تم التحقق")
    BackupStatus.FAILED -> tr("Failed", "فشل")
}

val DownloadStatus.label: String get() = when (this) {
    DownloadStatus.QUEUED -> tr("Queued", "في الانتظار")
    DownloadStatus.DOWNLOADING -> tr("Downloading", "جارٍ التنزيل")
    DownloadStatus.DONE -> tr("Offline", "متاح بدون إنترنت")
    DownloadStatus.FAILED -> tr("Failed", "فشل")
}

val FoodSource.label: String get() = when (this) {
    FoodSource.BUILTIN -> tr("Food database", "قاعدة الأطعمة")
    FoodSource.CUSTOM -> tr("Custom", "مخصص")
    FoodSource.OPEN_FOOD_FACTS -> "Open Food Facts"
    FoodSource.AI_ESTIMATE -> tr("AI estimate", "تقدير ذكي")
}
