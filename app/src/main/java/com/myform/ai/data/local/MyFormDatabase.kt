package com.myform.ai.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import com.myform.ai.domain.model.MuscleGroup
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Database(
    entities = [
        UserProfileEntity::class, FitnessGoalEntity::class, NutritionTargetEntity::class,
        ExerciseEntity::class, ExerciseMediaEntity::class, DownloadedMediaEntity::class,
        WorkoutProgramEntity::class, WorkoutDayEntity::class, ProgramExerciseEntity::class,
        WorkoutSessionEntity::class, SessionExerciseEntity::class, ExerciseSetEntity::class, PersonalRecordEntity::class,
        FoodEntity::class, SavedMealEntity::class, SavedMealItemEntity::class, MealEntryEntity::class,
        DailyNutritionEntity::class, MealPlanEntity::class,
        BodyMeasurementEntity::class, WeightEntryEntity::class, ProgressPhotoEntity::class, MilestoneEntity::class,
        RecoveryLogEntity::class, WaterLogEntity::class, DailyActivityEntity::class,
        AiConversationEntity::class, AiMessageEntity::class,
        ReminderEntity::class, CloudBackupRecordEntity::class,
    ],
    views = [DailyNutritionTotals::class],
    version = MyFormDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class MyFormDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun exerciseDao(): ExerciseDao
    abstract fun programDao(): ProgramDao
    abstract fun sessionDao(): SessionDao
    abstract fun nutritionDao(): NutritionDao
    abstract fun bodyDao(): BodyDao
    abstract fun dailyDao(): DailyDao
    abstract fun coachDao(): CoachDao
    abstract fun systemDao(): SystemDao

    companion object {
        const val VERSION = 1
        const val NAME = "myform.db"

        /**
         * Schema changes must add a Migration here (and bump VERSION); destructive migration is
         * never enabled, so a missing migration fails loudly in tests instead of wiping user data.
         */
        val MIGRATIONS: Array<Migration> = emptyArray()
    }
}

/**
 * Tables included in backups, parents before children so foreign keys hold during restore.
 * `filter` limits catalog tables to rows the user created or changed.
 */
object BackupTables {
    data class Table(val name: String, val filter: String? = null)

    val ALL = listOf(
        Table("user_profile"),
        Table("fitness_goal"),
        Table("nutrition_target"),
        Table("exercise", "isCustom = 1 OR updatedAt > createdAt"),
        Table("exercise_media", "isUserAdded = 1"),
        Table("workout_program"),
        Table("workout_day"),
        Table("program_exercise"),
        Table("workout_session"),
        Table("session_exercise"),
        Table("exercise_set"),
        Table("personal_record"),
        Table("food", "source != 'BUILTIN' OR isFavorite = 1 OR lastUsedAt IS NOT NULL"),
        Table("saved_meal"),
        Table("saved_meal_item"),
        Table("meal_entry"),
        Table("daily_nutrition"),
        Table("meal_plan"),
        Table("body_measurement"),
        Table("weight_entry"),
        Table("progress_photo"),
        Table("milestone"),
        Table("recovery_log"),
        Table("water_log"),
        Table("daily_activity"),
        Table("ai_conversation"),
        Table("ai_message"),
        Table("reminder"),
    )
}

class Converters {
    private val json = Json { ignoreUnknownKeys = true }
    private val strings = ListSerializer(String.serializer())

    @TypeConverter
    fun fromStringList(v: List<String>?): String? = v?.let { json.encodeToString(strings, it) }

    @TypeConverter
    fun toStringList(v: String?): List<String>? = v?.let { runCatching { json.decodeFromString(strings, it) }.getOrDefault(emptyList()) }

    @TypeConverter
    fun fromMuscles(v: List<MuscleGroup>?): String? = v?.let { json.encodeToString(strings, it.map { m -> m.name }) }

    @TypeConverter
    fun toMuscles(v: String?): List<MuscleGroup>? = v?.let {
        runCatching { json.decodeFromString(strings, it) }.getOrDefault(emptyList())
            .mapNotNull { name -> runCatching { MuscleGroup.valueOf(name) }.getOrNull() }
    }
}
