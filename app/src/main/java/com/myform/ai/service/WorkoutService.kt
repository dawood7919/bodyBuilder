package com.myform.ai.service

import com.myform.ai.domain.i18n.tr
import androidx.room.withTransaction
import com.myform.ai.data.local.ExerciseDao
import com.myform.ai.data.local.ExerciseEntity
import com.myform.ai.data.local.ExerciseSetEntity
import com.myform.ai.data.local.HistorySetRow
import com.myform.ai.data.local.MyFormDatabase
import com.myform.ai.data.local.PersonalRecordEntity
import com.myform.ai.data.local.ProgramDao
import com.myform.ai.data.local.SessionDao
import com.myform.ai.data.local.SessionExerciseEntity
import com.myform.ai.data.local.SessionExerciseStatus
import com.myform.ai.data.local.SessionStatus
import com.myform.ai.data.local.WorkoutSessionEntity
import com.myform.ai.di.Clock
import com.myform.ai.domain.model.SessionPerformance
import com.myform.ai.domain.model.SetRecord
import com.myform.ai.domain.training.PersonalRecords
import com.myform.ai.domain.training.Prescription
import com.myform.ai.domain.training.ProgressionEngine
import com.myform.ai.domain.training.RecordCandidate
import com.myform.ai.domain.training.StrengthMath
import com.myform.ai.domain.training.WeightRecommendation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject
import javax.inject.Singleton

data class FinishSummary(
    val sessionId: String,
    val durationMinutes: Int,
    val workingSets: Int,
    val volumeKg: Double,
    val records: List<PersonalRecordEntity>,
)

/**
 * Runs live workouts. Every change is written to Room immediately, so closing the app (or the
 * process being killed) never loses a set; an IN_PROGRESS session is offered for resumption.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class WorkoutService @Inject constructor(
    private val db: MyFormDatabase,
    private val sessionDao: SessionDao,
    private val programDao: ProgramDao,
    private val exerciseDao: ExerciseDao,
    private val profiles: ProfileService,
    private val analytics: AnalyticsService,
    private val clock: Clock,
) {
    val inProgress: Flow<WorkoutSessionEntity?> =
        profiles.activeProfileId.flatMapLatest { id -> if (id == null) flowOf(null) else sessionDao.observeInProgress(id) }

    val completedSessions: Flow<List<WorkoutSessionEntity>> =
        profiles.activeProfileId.flatMapLatest { id -> if (id == null) flowOf(emptyList()) else sessionDao.observeCompleted(id) }

    fun session(id: String) = sessionDao.observeSession(id)
    fun sessionExercises(id: String) = sessionDao.observeSessionExercises(id)
    fun sets(id: String) = sessionDao.observeSets(id)

    /** History grouped into sessions, newest first, for the progression engine. */
    suspend fun historyFor(exerciseId: String, excludeSessionId: String = ""): List<SessionPerformance> {
        val pid = profiles.requireProfileId()
        return group(sessionDao.history(pid, exerciseId, excludeSessionId))
    }

    private fun group(rows: List<HistorySetRow>): List<SessionPerformance> =
        rows.groupBy { it.sessionId }.values.map { list ->
            SessionPerformance(list.first().epochDay, list.map { SetRecord(it.weightKg, it.reps, it.rir, it.isWarmup, it.completed) })
        }

    suspend fun recommend(exercise: ExerciseEntity, repMin: Int, repMax: Int, sets: Int, rir: Int, excludeSessionId: String = ""): WeightRecommendation =
        ProgressionEngine.recommend(
            Prescription(repMin, repMax, sets, exercise.equipment, exercise.incrementKg, rir),
            historyFor(exercise.id, excludeSessionId),
            clock.today(),
        )

    suspend fun startFromDay(dayId: String): String {
        val pid = profiles.requireProfileId()
        sessionDao.inProgress(pid)?.let { return it.id }
        val day = programDao.day(dayId) ?: error(tr("Workout day not found", "يوم التمرين غير موجود"))
        val planned = programDao.planned(dayId)
        val session = WorkoutSessionEntity(
            profileId = pid, programId = day.programId, dayId = day.id, nameSnapshot = day.name,
            epochDay = clock.today(), startedAt = clock.now(),
        )
        val items = planned.mapIndexed { i, row ->
            val rec = recommend(row.exercise, row.planned.repMin, row.planned.repMax, row.planned.sets, row.planned.targetRir)
            SessionExerciseEntity(
                sessionId = session.id, exerciseId = row.exercise.id, exerciseNameSnapshot = row.exercise.name, position = i,
                targetSets = row.planned.sets, repMin = row.planned.repMin, repMax = row.planned.repMax,
                restSeconds = row.planned.restSeconds, targetRir = row.planned.targetRir,
                recommendedWeightKg = rec.weightKg, recommendationHeadline = rec.headline,
                recommendationText = rec.explanation + (rec.lastSessionSummary?.let { tr("\nLast time: $it", "\nالمرة السابقة: $it") } ?: ""),
            )
        }
        db.withTransaction {
            sessionDao.insertSession(session)
            sessionDao.insertSessionExercises(items)
        }
        return session.id
    }

    suspend fun startEmpty(name: String): String {
        val pid = profiles.requireProfileId()
        sessionDao.inProgress(pid)?.let { return it.id }
        val session = WorkoutSessionEntity(profileId = pid, programId = null, dayId = null, nameSnapshot = name, epochDay = clock.today(), startedAt = clock.now())
        sessionDao.insertSession(session)
        return session.id
    }

    suspend fun addExercise(sessionId: String, exerciseId: String) {
        val e = exerciseDao.get(exerciseId) ?: return
        val rec = recommend(e, e.defaultRepMin, e.defaultRepMax, e.defaultSets, 2, sessionId)
        sessionDao.insertSessionExercises(
            listOf(
                SessionExerciseEntity(
                    sessionId = sessionId, exerciseId = e.id, exerciseNameSnapshot = e.name,
                    position = sessionDao.maxSessionPosition(sessionId) + 1,
                    targetSets = e.defaultSets, repMin = e.defaultRepMin, repMax = e.defaultRepMax, restSeconds = e.defaultRestSeconds,
                    targetRir = 2, recommendedWeightKg = rec.weightKg, recommendationHeadline = rec.headline,
                    recommendationText = rec.explanation + (rec.lastSessionSummary?.let { tr("\nLast time: $it", "\nالمرة السابقة: $it") } ?: ""),
                ),
            ),
        )
    }

    /** Swaps an exercise that has no logged sets yet; history of the original is untouched. */
    suspend fun replaceExercise(sessionExerciseId: String, newExerciseId: String): Boolean {
        val se = sessionDao.sessionExercise(sessionExerciseId) ?: return false
        if (sessionDao.setsFor(se.id).isNotEmpty()) return false
        val e = exerciseDao.get(newExerciseId) ?: return false
        val rec = recommend(e, se.repMin, se.repMax, se.targetSets, se.targetRir, se.sessionId)
        sessionDao.updateSessionExercise(
            se.copy(
                exerciseId = e.id, exerciseNameSnapshot = e.name, replacedFromName = se.replacedFromName ?: se.exerciseNameSnapshot,
                recommendedWeightKg = rec.weightKg, recommendationHeadline = rec.headline,
                recommendationText = rec.explanation + (rec.lastSessionSummary?.let { tr("\nLast time: $it", "\nالمرة السابقة: $it") } ?: ""),
                updatedAt = clock.now(),
            ),
        )
        return true
    }

    suspend fun logSet(sessionExerciseId: String, weightKg: Double, reps: Int, rir: Int?, isWarmup: Boolean): ExerciseSetEntity {
        val se = sessionDao.sessionExercise(sessionExerciseId) ?: error(tr("Exercise not in session", "التمرين ليس ضمن الجلسة"))
        val existing = sessionDao.setsFor(se.id)
        val set = ExerciseSetEntity(
            sessionExerciseId = se.id, sessionId = se.sessionId, exerciseId = se.exerciseId,
            setNumber = (existing.maxOfOrNull { it.setNumber } ?: 0) + 1,
            weightKg = weightKg.coerceAtLeast(0.0), reps = reps.coerceAtLeast(0), rir = rir?.coerceIn(0, 10), isWarmup = isWarmup,
            epochDay = clock.today(),
        )
        db.withTransaction {
            sessionDao.insertSet(set)
            refreshTotals(se.sessionId)
        }
        return set
    }

    suspend fun updateSet(set: ExerciseSetEntity) {
        db.withTransaction {
            sessionDao.updateSet(set.copy(updatedAt = clock.now()))
            refreshTotals(set.sessionId)
        }
    }

    suspend fun deleteSet(set: ExerciseSetEntity) {
        db.withTransaction {
            sessionDao.deleteSet(set.id)
            refreshTotals(set.sessionId)
        }
    }

    suspend fun setExerciseStatus(sessionExerciseId: String, status: SessionExerciseStatus) {
        val se = sessionDao.sessionExercise(sessionExerciseId) ?: return
        sessionDao.updateSessionExercise(se.copy(status = status, updatedAt = clock.now()))
    }

    suspend fun updateExerciseMeta(sessionExerciseId: String, notes: String? = null, difficulty: Int? = null, targetSets: Int? = null) {
        val se = sessionDao.sessionExercise(sessionExerciseId) ?: return
        sessionDao.updateSessionExercise(
            se.copy(
                notes = notes ?: se.notes, difficulty = difficulty ?: se.difficulty, targetSets = targetSets ?: se.targetSets,
                updatedAt = clock.now(),
            ),
        )
    }

    private suspend fun refreshTotals(sessionId: String) {
        val s = sessionDao.session(sessionId) ?: return
        val working = sessionDao.sets(sessionId).filter { it.completed && !it.isWarmup }
        sessionDao.updateSession(
            s.copy(totalSets = working.size, totalVolumeKg = working.sumOf { it.weightKg * it.reps }, updatedAt = clock.now()),
        )
    }

    suspend fun finish(sessionId: String, perceivedDifficulty: Int?, notes: String): FinishSummary {
        val s = sessionDao.session(sessionId) ?: error(tr("Session not found", "الجلسة غير موجودة"))
        val exercises = sessionDao.sessionExercises(sessionId)
        val sets = sessionDao.sets(sessionId)
        val records = mutableListOf<PersonalRecordEntity>()
        // Records compare against completed history only, so they are computed before completing this session.
        for (se in exercises) {
            val exId = se.exerciseId ?: continue
            val mine = sets.filter { it.sessionExerciseId == se.id && it.completed && !it.isWarmup }
            if (mine.isEmpty()) continue
            val history = historyFor(exId, sessionId).flatMap { it.sets }
            var bests = PersonalRecords.fromHistory(history)
            val firstEver = history.none { it.completed && !it.isWarmup }
            val found = mutableMapOf<String, Pair<RecordCandidate, ExerciseSetEntity>>()
            for (set in mine) {
                val record = SetRecord(set.weightKg, set.reps, set.rir)
                PersonalRecords.detect(record, bests, firstEver).forEach { c ->
                    val prev = found[c.type.name]
                    if (prev == null || c.value > prev.first.value) found[c.type.name] = c to set
                }
                bests = PersonalRecords.update(bests, record)
            }
            found.values.forEach { (c, set) ->
                records += PersonalRecordEntity(
                    profileId = s.profileId, exerciseId = exId, exerciseNameSnapshot = se.exerciseNameSnapshot, type = c.type,
                    value = c.value, weightKg = c.weightKg, reps = c.reps, sessionId = sessionId, setId = set.id, epochDay = s.epochDay,
                )
            }
        }
        val working = sets.filter { it.completed && !it.isWarmup }
        val end = clock.now()
        db.withTransaction {
            exercises.forEach { se ->
                if (se.status == SessionExerciseStatus.PENDING) {
                    val has = sets.any { it.sessionExerciseId == se.id }
                    sessionDao.updateSessionExercise(se.copy(status = if (has) SessionExerciseStatus.DONE else SessionExerciseStatus.SKIPPED, updatedAt = end))
                }
            }
            if (records.isNotEmpty()) sessionDao.insertRecords(records)
            sessionDao.updateSession(
                s.copy(
                    status = SessionStatus.COMPLETED, endedAt = end, perceivedDifficulty = perceivedDifficulty, notes = notes,
                    totalSets = working.size, totalVolumeKg = working.sumOf { it.weightKg * it.reps }, updatedAt = end,
                ),
            )
        }
        analytics.refreshMilestones()
        return FinishSummary(sessionId, ((end - s.startedAt) / 60000).toInt(), working.size, StrengthMath.round1(working.sumOf { it.weightKg * it.reps }), records)
    }

    /** Discards an unfinished session. Sessions with logged sets are kept as ABANDONED for honesty in history. */
    suspend fun discard(sessionId: String) {
        val s = sessionDao.session(sessionId) ?: return
        if (sessionDao.sets(sessionId).isEmpty()) sessionDao.deleteSession(sessionId)
        else sessionDao.updateSession(s.copy(status = SessionStatus.ABANDONED, endedAt = clock.now(), updatedAt = clock.now()))
    }

    /** Deletes a logged workout (e.g. one entered by mistake) together with the records it produced. */
    suspend fun deleteCompleted(sessionId: String) {
        db.withTransaction {
            sessionDao.deleteRecordsForSession(sessionId)
            sessionDao.deleteSession(sessionId)
        }
        analytics.refreshMilestones()
    }

    suspend fun records(sessionId: String): List<PersonalRecordEntity> = sessionDao.recordsForSession(sessionId)

    /** The most recent completed session of [exerciseId] before [sessionId], for side-by-side comparison. */
    suspend fun previousPerformance(exerciseId: String, sessionId: String): SessionPerformance? =
        historyFor(exerciseId, sessionId).firstOrNull()
}
