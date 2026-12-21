package com.myform.ai.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.myform.ai.domain.model.MuscleGroup
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM user_profile WHERE id = :id")
    fun observe(id: String): Flow<UserProfileEntity?>

    @Query("SELECT * FROM user_profile WHERE id = :id")
    suspend fun get(id: String): UserProfileEntity?

    @Query("SELECT * FROM user_profile ORDER BY updatedAt DESC")
    suspend fun all(): List<UserProfileEntity>

    @Upsert
    suspend fun upsert(profile: UserProfileEntity)

    @Query("SELECT * FROM fitness_goal WHERE profileId = :profileId AND active = 1 ORDER BY startEpochDay DESC LIMIT 1")
    fun observeActiveGoal(profileId: String): Flow<FitnessGoalEntity?>

    @Query("SELECT * FROM fitness_goal WHERE profileId = :profileId AND active = 1 ORDER BY startEpochDay DESC LIMIT 1")
    suspend fun activeGoal(profileId: String): FitnessGoalEntity?

    @Query("UPDATE fitness_goal SET active = 0, updatedAt = :now WHERE profileId = :profileId AND active = 1")
    suspend fun deactivateGoals(profileId: String, now: Long = System.currentTimeMillis())

    @Upsert
    suspend fun upsertGoal(goal: FitnessGoalEntity)

    @Query("SELECT * FROM nutrition_target WHERE profileId = :profileId AND effectiveFromEpochDay <= :day ORDER BY effectiveFromEpochDay DESC, createdAt DESC LIMIT 1")
    fun observeTarget(profileId: String, day: Long): Flow<NutritionTargetEntity?>

    @Query("SELECT * FROM nutrition_target WHERE profileId = :profileId AND effectiveFromEpochDay <= :day ORDER BY effectiveFromEpochDay DESC, createdAt DESC LIMIT 1")
    suspend fun target(profileId: String, day: Long): NutritionTargetEntity?

    @Query("SELECT * FROM nutrition_target WHERE profileId = :profileId ORDER BY effectiveFromEpochDay DESC, createdAt DESC")
    fun observeTargetHistory(profileId: String): Flow<List<NutritionTargetEntity>>

    @Insert
    suspend fun insertTarget(target: NutritionTargetEntity)
}

data class PlannedExerciseRow(
    @Embedded val planned: ProgramExerciseEntity,
    @Relation(parentColumn = "exerciseId", entityColumn = "id") val exercise: ExerciseEntity,
)

@Dao
interface ExerciseDao {
    @Query("SELECT COUNT(*) FROM exercise WHERE isCustom = 0")
    suspend fun builtinCount(): Int

    @Upsert
    suspend fun upsertAll(list: List<ExerciseEntity>)

    @Upsert
    suspend fun upsert(exercise: ExerciseEntity)

    @Query("SELECT * FROM exercise ORDER BY isCurated DESC, name")
    fun observeAll(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercise ORDER BY name")
    suspend fun all(): List<ExerciseEntity>

    @Query("SELECT * FROM exercise WHERE id = :id")
    suspend fun get(id: String): ExerciseEntity?

    @Query("SELECT * FROM exercise WHERE id = :id")
    fun observe(id: String): Flow<ExerciseEntity?>

    @Query("SELECT * FROM exercise WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<ExerciseEntity>

    @Query("DELETE FROM exercise WHERE id = :id AND isCustom = 1")
    suspend fun deleteCustom(id: String)

    @Query("SELECT * FROM exercise_media WHERE exerciseId = :exerciseId ORDER BY sortOrder")
    fun observeMedia(exerciseId: String): Flow<List<ExerciseMediaEntity>>

    @Query("SELECT * FROM exercise_media WHERE id = :id")
    suspend fun media(id: String): ExerciseMediaEntity?

    @Query("SELECT * FROM exercise_media WHERE exerciseId = :exerciseId ORDER BY sortOrder")
    suspend fun mediaFor(exerciseId: String): List<ExerciseMediaEntity>

    @Query("SELECT * FROM exercise_media WHERE downloadAllowed = 1 AND type IN ('IMAGE','VIDEO')")
    suspend fun downloadableMedia(): List<ExerciseMediaEntity>

    @Query("SELECT * FROM exercise_media WHERE exerciseId IN (:exerciseIds) AND downloadAllowed = 1 AND type IN ('IMAGE','VIDEO')")
    suspend fun downloadableMediaFor(exerciseIds: List<String>): List<ExerciseMediaEntity>

    @Upsert
    suspend fun upsertMedia(list: List<ExerciseMediaEntity>)

    @Query("DELETE FROM exercise_media WHERE id = :id AND isUserAdded = 1")
    suspend fun deleteUserMedia(id: String)

    @Query("SELECT * FROM downloaded_media ORDER BY updatedAt DESC")
    fun observeDownloads(): Flow<List<DownloadedMediaEntity>>

    @Query("SELECT * FROM downloaded_media WHERE mediaId = :mediaId")
    suspend fun download(mediaId: String): DownloadedMediaEntity?

    @Query("SELECT * FROM downloaded_media WHERE status = 'DONE'")
    fun observeCompletedDownloads(): Flow<List<DownloadedMediaEntity>>

    @Upsert
    suspend fun upsertDownload(d: DownloadedMediaEntity)

    @Query("DELETE FROM downloaded_media WHERE id = :id")
    suspend fun deleteDownload(id: String)

    @Query("DELETE FROM downloaded_media")
    suspend fun deleteAllDownloads()
}

@Dao
interface ProgramDao {
    @Query("SELECT * FROM workout_program WHERE profileId = :profileId AND active = 1 AND archived = 0 LIMIT 1")
    fun observeActive(profileId: String): Flow<WorkoutProgramEntity?>

    @Query("SELECT * FROM workout_program WHERE profileId = :profileId AND active = 1 AND archived = 0 LIMIT 1")
    suspend fun active(profileId: String): WorkoutProgramEntity?

    @Query("SELECT * FROM workout_program WHERE profileId = :profileId AND archived = 0 ORDER BY active DESC, updatedAt DESC")
    fun observePrograms(profileId: String): Flow<List<WorkoutProgramEntity>>

    @Query("UPDATE workout_program SET active = 0, updatedAt = :now WHERE profileId = :profileId")
    suspend fun deactivateAll(profileId: String, now: Long = System.currentTimeMillis())

    @Upsert
    suspend fun upsertProgram(p: WorkoutProgramEntity)

    @Query("SELECT * FROM workout_program WHERE id = :id")
    suspend fun program(id: String): WorkoutProgramEntity?

    @Query("SELECT * FROM workout_program WHERE id = :id")
    fun observeProgram(id: String): Flow<WorkoutProgramEntity?>

    @Query("DELETE FROM workout_day WHERE id = :id")
    suspend fun deleteDay(id: String)

    @Query("SELECT * FROM workout_day WHERE programId = :programId ORDER BY dayOrder")
    fun observeDays(programId: String): Flow<List<WorkoutDayEntity>>

    @Query("SELECT * FROM workout_day WHERE programId = :programId ORDER BY dayOrder")
    suspend fun days(programId: String): List<WorkoutDayEntity>

    @Query("SELECT * FROM workout_day WHERE id = :id")
    suspend fun day(id: String): WorkoutDayEntity?

    @Query("SELECT * FROM workout_day WHERE id = :id")
    fun observeDay(id: String): Flow<WorkoutDayEntity?>

    @Upsert
    suspend fun upsertDays(days: List<WorkoutDayEntity>)

    @Upsert
    suspend fun upsertDay(day: WorkoutDayEntity)

    @Transaction
    @Query("SELECT * FROM program_exercise WHERE dayId = :dayId ORDER BY position")
    fun observePlanned(dayId: String): Flow<List<PlannedExerciseRow>>

    @Transaction
    @Query("SELECT * FROM program_exercise WHERE dayId = :dayId ORDER BY position")
    suspend fun planned(dayId: String): List<PlannedExerciseRow>

    @Transaction
    @Query("SELECT pe.* FROM program_exercise pe JOIN workout_day d ON d.id = pe.dayId WHERE d.programId = :programId ORDER BY d.dayOrder, pe.position")
    suspend fun plannedForProgram(programId: String): List<PlannedExerciseRow>

    @Upsert
    suspend fun upsertPlanned(list: List<ProgramExerciseEntity>)

    @Upsert
    suspend fun upsertPlanned(item: ProgramExerciseEntity)

    @Query("DELETE FROM program_exercise WHERE id = :id")
    suspend fun deletePlanned(id: String)

    @Query("SELECT COALESCE(MAX(position), -1) FROM program_exercise WHERE dayId = :dayId")
    suspend fun maxPosition(dayId: String): Int
}

data class HistorySetRow(
    val sessionId: String,
    val epochDay: Long,
    val weightKg: Double,
    val reps: Int,
    val rir: Int?,
    val isWarmup: Boolean,
    val completed: Boolean,
    val setNumber: Int,
)

data class MuscleSetRow(
    val exerciseId: String?,
    val epochDay: Long,
    val primaryMuscle: MuscleGroup?,
    val secondaryMuscles: List<MuscleGroup>?,
    val weightKg: Double,
    val reps: Int,
    val rir: Int?,
)

data class ExerciseHistoryHeader(val exerciseId: String, val name: String, val sessions: Int, val lastDay: Long)

@Dao
interface SessionDao {
    @Insert
    suspend fun insertSession(s: WorkoutSessionEntity)

    @Update
    suspend fun updateSession(s: WorkoutSessionEntity)

    @Query("SELECT * FROM workout_session WHERE id = :id")
    suspend fun session(id: String): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_session WHERE id = :id")
    fun observeSession(id: String): Flow<WorkoutSessionEntity?>

    @Query("SELECT * FROM workout_session WHERE profileId = :profileId AND status = 'IN_PROGRESS' ORDER BY startedAt DESC LIMIT 1")
    fun observeInProgress(profileId: String): Flow<WorkoutSessionEntity?>

    @Query("SELECT * FROM workout_session WHERE profileId = :profileId AND status = 'IN_PROGRESS' ORDER BY startedAt DESC LIMIT 1")
    suspend fun inProgress(profileId: String): WorkoutSessionEntity?

    @Query("SELECT * FROM workout_session WHERE profileId = :profileId AND status = 'COMPLETED' ORDER BY startedAt DESC")
    fun observeCompleted(profileId: String): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT * FROM workout_session WHERE profileId = :profileId AND status = 'COMPLETED' AND epochDay BETWEEN :from AND :to ORDER BY startedAt")
    suspend fun completedBetween(profileId: String, from: Long, to: Long): List<WorkoutSessionEntity>

    @Query("SELECT * FROM workout_session WHERE profileId = :profileId AND status = 'COMPLETED' AND epochDay BETWEEN :from AND :to ORDER BY startedAt")
    fun observeCompletedBetween(profileId: String, from: Long, to: Long): Flow<List<WorkoutSessionEntity>>

    @Query("SELECT DISTINCT epochDay FROM workout_session WHERE profileId = :profileId AND status = 'COMPLETED' ORDER BY epochDay")
    suspend fun completedDays(profileId: String): List<Long>

    @Query("DELETE FROM workout_session WHERE id = :id")
    suspend fun deleteSession(id: String)

    @Query("SELECT * FROM session_exercise WHERE sessionId = :sessionId ORDER BY position")
    fun observeSessionExercises(sessionId: String): Flow<List<SessionExerciseEntity>>

    @Query("SELECT * FROM session_exercise WHERE sessionId = :sessionId ORDER BY position")
    suspend fun sessionExercises(sessionId: String): List<SessionExerciseEntity>

    @Query("SELECT * FROM session_exercise WHERE id = :id")
    suspend fun sessionExercise(id: String): SessionExerciseEntity?

    @Insert
    suspend fun insertSessionExercises(list: List<SessionExerciseEntity>)

    @Update
    suspend fun updateSessionExercise(e: SessionExerciseEntity)

    @Query("SELECT COALESCE(MAX(position), -1) FROM session_exercise WHERE sessionId = :sessionId")
    suspend fun maxSessionPosition(sessionId: String): Int

    @Query("SELECT * FROM exercise_set WHERE sessionId = :sessionId ORDER BY setNumber")
    fun observeSets(sessionId: String): Flow<List<ExerciseSetEntity>>

    @Query("SELECT * FROM exercise_set WHERE sessionId = :sessionId ORDER BY setNumber")
    suspend fun sets(sessionId: String): List<ExerciseSetEntity>

    @Query("SELECT * FROM exercise_set WHERE sessionExerciseId = :seId ORDER BY setNumber")
    suspend fun setsFor(seId: String): List<ExerciseSetEntity>

    @Insert
    suspend fun insertSet(s: ExerciseSetEntity)

    @Update
    suspend fun updateSet(s: ExerciseSetEntity)

    @Query("DELETE FROM exercise_set WHERE id = :id")
    suspend fun deleteSet(id: String)

    /** Completed working history of one exercise, newest session first, excluding a given session. */
    @Query(
        """SELECT s.sessionId, s.epochDay, s.weightKg, s.reps, s.rir, s.isWarmup, s.completed, s.setNumber
           FROM exercise_set s JOIN workout_session w ON w.id = s.sessionId
           WHERE s.exerciseId = :exerciseId AND w.profileId = :profileId AND w.status = 'COMPLETED' AND w.id != :excludeSessionId
           ORDER BY w.startedAt DESC, s.setNumber""",
    )
    suspend fun history(profileId: String, exerciseId: String, excludeSessionId: String = ""): List<HistorySetRow>

    @Query(
        """SELECT s.sessionId, s.epochDay, s.weightKg, s.reps, s.rir, s.isWarmup, s.completed, s.setNumber
           FROM exercise_set s JOIN workout_session w ON w.id = s.sessionId
           WHERE s.exerciseId = :exerciseId AND w.profileId = :profileId AND w.status = 'COMPLETED'
           ORDER BY w.startedAt, s.setNumber""",
    )
    fun observeHistory(profileId: String, exerciseId: String): Flow<List<HistorySetRow>>

    @Query(
        """SELECT s.exerciseId, s.epochDay, e.primaryMuscle, e.secondaryMuscles, s.weightKg, s.reps, s.rir
           FROM exercise_set s JOIN workout_session w ON w.id = s.sessionId LEFT JOIN exercise e ON e.id = s.exerciseId
           WHERE w.profileId = :profileId AND w.status = 'COMPLETED' AND s.completed = 1 AND s.isWarmup = 0 AND s.epochDay >= :fromDay""",
    )
    suspend fun workingSetsSince(profileId: String, fromDay: Long): List<MuscleSetRow>

    @Query(
        """SELECT se.exerciseId AS exerciseId, se.exerciseNameSnapshot AS name, COUNT(DISTINCT w.id) AS sessions, MAX(w.epochDay) AS lastDay
           FROM session_exercise se JOIN workout_session w ON w.id = se.sessionId
           WHERE w.profileId = :profileId AND w.status = 'COMPLETED' AND se.exerciseId IS NOT NULL AND se.status = 'DONE'
           GROUP BY se.exerciseId ORDER BY lastDay DESC""",
    )
    fun observeTrainedExercises(profileId: String): Flow<List<ExerciseHistoryHeader>>

    @Insert
    suspend fun insertRecords(list: List<PersonalRecordEntity>)

    @Query("SELECT * FROM personal_record WHERE profileId = :profileId ORDER BY epochDay DESC, createdAt DESC")
    fun observeRecords(profileId: String): Flow<List<PersonalRecordEntity>>

    @Query("SELECT MIN(epochDay) FROM personal_record WHERE profileId = :profileId")
    suspend fun firstRecordDay(profileId: String): Long?

    @Query("SELECT * FROM personal_record WHERE sessionId = :sessionId")
    suspend fun recordsForSession(sessionId: String): List<PersonalRecordEntity>

    @Query("DELETE FROM personal_record WHERE sessionId = :sessionId")
    suspend fun deleteRecordsForSession(sessionId: String)
}

data class SavedMealWithItems(
    @Embedded val meal: SavedMealEntity,
    @Relation(entity = SavedMealItemEntity::class, parentColumn = "id", entityColumn = "mealId") val items: List<SavedMealItemWithFood>,
)

data class SavedMealItemWithFood(
    @Embedded val item: SavedMealItemEntity,
    @Relation(parentColumn = "foodId", entityColumn = "id") val food: FoodEntity,
)

@Dao
interface NutritionDao {
    @Query("SELECT COUNT(*) FROM food WHERE source = 'BUILTIN'")
    suspend fun builtinCount(): Int

    @Upsert
    suspend fun upsertFoods(list: List<FoodEntity>)

    @Upsert
    suspend fun upsertFood(food: FoodEntity)

    @Query(
        """SELECT * FROM food WHERE name LIKE '%' || :q || '%' OR brand LIKE '%' || :q || '%' OR (source = 'BUILTIN' AND id LIKE '%' || REPLACE(:q, ' ', '') || '%')
           ORDER BY isFavorite DESC, (lastUsedAt IS NULL), lastUsedAt DESC, length(name), name LIMIT 80""",
    )
    fun search(q: String): Flow<List<FoodEntity>>

    @Query("SELECT * FROM food WHERE lastUsedAt IS NOT NULL ORDER BY lastUsedAt DESC LIMIT 30")
    fun observeRecent(): Flow<List<FoodEntity>>

    @Query("SELECT * FROM food WHERE id = :id")
    suspend fun food(id: String): FoodEntity?

    @Query("SELECT * FROM food ORDER BY name")
    suspend fun allFoods(): List<FoodEntity>

    @Query("SELECT * FROM food WHERE id = :id")
    fun observeFood(id: String): Flow<FoodEntity?>

    @Query("SELECT * FROM food WHERE barcode = :barcode LIMIT 1")
    suspend fun byBarcode(barcode: String): FoodEntity?

    @Query("UPDATE food SET lastUsedAt = :now WHERE id = :id")
    suspend fun touch(id: String, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM food WHERE id = :id AND source != 'BUILTIN'")
    suspend fun deleteNonBuiltin(id: String)

    @Query("SELECT * FROM meal_entry WHERE profileId = :profileId AND epochDay = :day ORDER BY loggedAt")
    fun observeEntries(profileId: String, day: Long): Flow<List<MealEntryEntity>>

    @Query("SELECT * FROM meal_entry WHERE profileId = :profileId AND epochDay = :day ORDER BY loggedAt")
    suspend fun entries(profileId: String, day: Long): List<MealEntryEntity>

    @Query("SELECT * FROM meal_entry WHERE id = :id")
    suspend fun entry(id: String): MealEntryEntity?

    @Insert
    suspend fun insertEntries(list: List<MealEntryEntity>)

    @Update
    suspend fun updateEntry(e: MealEntryEntity)

    @Query("DELETE FROM meal_entry WHERE id = :id")
    suspend fun deleteEntry(id: String)

    @Query("SELECT * FROM daily_nutrition_totals WHERE profileId = :profileId AND epochDay = :day")
    fun observeTotals(profileId: String, day: Long): Flow<DailyNutritionTotals?>

    @Query("SELECT * FROM daily_nutrition_totals WHERE profileId = :profileId AND epochDay BETWEEN :from AND :to ORDER BY epochDay")
    suspend fun totalsBetween(profileId: String, from: Long, to: Long): List<DailyNutritionTotals>

    @Query("SELECT * FROM daily_nutrition_totals WHERE profileId = :profileId AND epochDay BETWEEN :from AND :to ORDER BY epochDay")
    fun observeTotalsBetween(profileId: String, from: Long, to: Long): Flow<List<DailyNutritionTotals>>

    @Query("SELECT * FROM daily_nutrition WHERE profileId = :profileId AND epochDay = :day")
    fun observeDayStatus(profileId: String, day: Long): Flow<DailyNutritionEntity?>

    @Query("SELECT * FROM daily_nutrition WHERE profileId = :profileId AND epochDay BETWEEN :from AND :to")
    suspend fun dayStatusBetween(profileId: String, from: Long, to: Long): List<DailyNutritionEntity>

    @Upsert
    suspend fun upsertDayStatus(s: DailyNutritionEntity)

    @Transaction
    @Query("SELECT * FROM saved_meal WHERE profileId = :profileId ORDER BY isFavorite DESC, updatedAt DESC")
    fun observeSavedMeals(profileId: String): Flow<List<SavedMealWithItems>>

    @Transaction
    @Query("SELECT * FROM saved_meal WHERE id = :id")
    suspend fun savedMeal(id: String): SavedMealWithItems?

    @Upsert
    suspend fun upsertSavedMeal(m: SavedMealEntity)

    @Insert
    suspend fun insertSavedMealItems(items: List<SavedMealItemEntity>)

    @Query("DELETE FROM saved_meal WHERE id = :id")
    suspend fun deleteSavedMeal(id: String)

    @Query("SELECT * FROM meal_plan WHERE profileId = :profileId AND epochDay = :day ORDER BY createdAt DESC LIMIT 1")
    fun observeMealPlan(profileId: String, day: Long): Flow<MealPlanEntity?>

    @Upsert
    suspend fun upsertMealPlan(p: MealPlanEntity)
}

@Dao
interface BodyDao {
    @Query("SELECT * FROM body_measurement WHERE profileId = :profileId ORDER BY epochDay DESC, createdAt DESC")
    fun observeMeasurements(profileId: String): Flow<List<BodyMeasurementEntity>>

    @Query("SELECT * FROM body_measurement WHERE profileId = :profileId ORDER BY epochDay DESC, createdAt DESC")
    suspend fun measurements(profileId: String): List<BodyMeasurementEntity>

    @Query("SELECT * FROM body_measurement WHERE id = :id")
    suspend fun measurement(id: String): BodyMeasurementEntity?

    @Upsert
    suspend fun upsertMeasurement(m: BodyMeasurementEntity)

    @Query("DELETE FROM body_measurement WHERE id = :id")
    suspend fun deleteMeasurement(id: String)

    @Query("SELECT * FROM weight_entry WHERE profileId = :profileId ORDER BY epochDay, recordedAt")
    fun observeWeights(profileId: String): Flow<List<WeightEntryEntity>>

    @Query("SELECT * FROM weight_entry WHERE profileId = :profileId AND epochDay >= :fromDay ORDER BY epochDay, recordedAt")
    suspend fun weightsSince(profileId: String, fromDay: Long): List<WeightEntryEntity>

    @Query("SELECT * FROM weight_entry WHERE profileId = :profileId ORDER BY epochDay DESC, recordedAt DESC LIMIT 1")
    suspend fun latestWeight(profileId: String): WeightEntryEntity?

    @Query("SELECT * FROM weight_entry WHERE profileId = :profileId AND epochDay = :day AND source = :source LIMIT 1")
    suspend fun weightOn(profileId: String, day: Long, source: WeightSource): WeightEntryEntity?

    @Upsert
    suspend fun upsertWeight(w: WeightEntryEntity)

    @Query("DELETE FROM weight_entry WHERE id = :id")
    suspend fun deleteWeight(id: String)

    @Query("SELECT * FROM progress_photo WHERE profileId = :profileId ORDER BY epochDay DESC, capturedAt DESC")
    fun observePhotos(profileId: String): Flow<List<ProgressPhotoEntity>>

    @Query("SELECT * FROM progress_photo WHERE profileId = :profileId ORDER BY epochDay DESC")
    suspend fun photos(profileId: String): List<ProgressPhotoEntity>

    @Query("SELECT * FROM progress_photo")
    suspend fun allPhotos(): List<ProgressPhotoEntity>

    @Query("SELECT * FROM progress_photo WHERE id = :id")
    suspend fun photo(id: String): ProgressPhotoEntity?

    @Upsert
    suspend fun upsertPhoto(p: ProgressPhotoEntity)

    @Query("DELETE FROM progress_photo WHERE id = :id")
    suspend fun deletePhoto(id: String)

    @Query("SELECT * FROM milestone WHERE profileId = :profileId ORDER BY epochDay")
    fun observeMilestones(profileId: String): Flow<List<MilestoneEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMilestones(list: List<MilestoneEntity>)
}

@Dao
interface DailyDao {
    @Query("SELECT * FROM recovery_log WHERE profileId = :profileId AND epochDay = :day")
    fun observeRecovery(profileId: String, day: Long): Flow<RecoveryLogEntity?>

    @Query("SELECT * FROM recovery_log WHERE profileId = :profileId AND epochDay = :day")
    suspend fun recovery(profileId: String, day: Long): RecoveryLogEntity?

    @Query("SELECT * FROM recovery_log WHERE profileId = :profileId AND epochDay BETWEEN :from AND :to ORDER BY epochDay")
    fun observeRecoveryBetween(profileId: String, from: Long, to: Long): Flow<List<RecoveryLogEntity>>

    @Upsert
    suspend fun upsertRecovery(r: RecoveryLogEntity)

    @Query("SELECT COALESCE(SUM(amountMl), 0) FROM water_log WHERE profileId = :profileId AND epochDay = :day")
    fun observeWater(profileId: String, day: Long): Flow<Int>

    @Query("SELECT COALESCE(SUM(amountMl), 0) FROM water_log WHERE profileId = :profileId AND epochDay = :day")
    suspend fun water(profileId: String, day: Long): Int

    @Insert
    suspend fun insertWater(w: WaterLogEntity)

    @Query("DELETE FROM water_log WHERE id = (SELECT id FROM water_log WHERE profileId = :profileId AND epochDay = :day ORDER BY loggedAt DESC LIMIT 1)")
    suspend fun undoLastWater(profileId: String, day: Long)

    @Query("SELECT * FROM daily_activity WHERE profileId = :profileId AND epochDay = :day")
    fun observeActivity(profileId: String, day: Long): Flow<DailyActivityEntity?>

    @Query("SELECT * FROM daily_activity WHERE profileId = :profileId AND epochDay BETWEEN :from AND :to ORDER BY epochDay")
    suspend fun activityBetween(profileId: String, from: Long, to: Long): List<DailyActivityEntity>

    @Upsert
    suspend fun upsertActivity(a: DailyActivityEntity)
}

@Dao
interface CoachDao {
    @Query("SELECT * FROM ai_conversation WHERE profileId = :profileId ORDER BY updatedAt DESC")
    fun observeConversations(profileId: String): Flow<List<AiConversationEntity>>

    @Query("SELECT * FROM ai_conversation WHERE id = :id")
    suspend fun conversation(id: String): AiConversationEntity?

    @Upsert
    suspend fun upsertConversation(c: AiConversationEntity)

    @Query("DELETE FROM ai_conversation WHERE id = :id")
    suspend fun deleteConversation(id: String)

    @Query("SELECT * FROM ai_message WHERE conversationId = :conversationId ORDER BY createdAt")
    fun observeMessages(conversationId: String): Flow<List<AiMessageEntity>>

    @Query("SELECT * FROM ai_message WHERE conversationId = :conversationId ORDER BY createdAt")
    suspend fun messages(conversationId: String): List<AiMessageEntity>

    @Insert
    suspend fun insertMessage(m: AiMessageEntity)
}

@Dao
interface SystemDao {
    @Query("SELECT * FROM reminder ORDER BY type")
    fun observeReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminder")
    suspend fun reminders(): List<ReminderEntity>

    @Query("SELECT * FROM reminder WHERE id = :id")
    suspend fun reminder(id: String): ReminderEntity?

    @Upsert
    suspend fun upsertReminders(list: List<ReminderEntity>)

    @Query("SELECT * FROM cloud_backup_record ORDER BY createdAt DESC")
    fun observeBackups(): Flow<List<CloudBackupRecordEntity>>

    @Upsert
    suspend fun upsertBackup(b: CloudBackupRecordEntity)
}
