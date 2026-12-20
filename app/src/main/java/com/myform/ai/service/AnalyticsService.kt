package com.myform.ai.service

import com.myform.ai.data.local.BodyDao
import com.myform.ai.data.local.ExerciseHistoryHeader
import com.myform.ai.data.local.MilestoneEntity
import com.myform.ai.data.local.SessionDao
import com.myform.ai.di.Clock
import com.myform.ai.domain.model.Experience
import com.myform.ai.domain.model.MuscleGroup
import com.myform.ai.domain.model.SessionPerformance
import com.myform.ai.domain.model.SetRecord
import com.myform.ai.domain.progress.MilestoneEngine
import com.myform.ai.domain.progress.MilestoneFacts
import com.myform.ai.domain.training.ExerciseTrend
import com.myform.ai.domain.training.MuscleSet
import com.myform.ai.domain.training.MuscleVolume
import com.myform.ai.domain.training.PlateauDetector
import com.myform.ai.domain.training.ProgressionEngine
import com.myform.ai.domain.training.StrengthMath
import com.myform.ai.domain.training.VolumeAnalyzer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

data class SessionPoint(
    val epochDay: Long,
    val bestE1rm: Double,
    val volumeKg: Double,
    val bestSet: SetRecord?,
    val sets: List<SetRecord>,
)

data class ExerciseHistory(val points: List<SessionPoint>, val trend: ExerciseTrend) {
    val bestE1rm: Double get() = points.maxOfOrNull { it.bestE1rm } ?: 0.0
    val heaviest: Double get() = points.flatMap { it.sets }.maxOfOrNull { it.weightKg } ?: 0.0
    val maxReps: Int get() = points.flatMap { it.sets }.maxOfOrNull { it.reps } ?: 0
    val totalVolume: Double get() = points.sumOf { it.volumeKg }
}

data class ExerciseTrendRow(val exerciseId: String, val name: String, val sessions: Int, val trend: ExerciseTrend, val lastSummary: String?)

data class WeekCount(val weekStartDay: Long, val sessions: Int)

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class AnalyticsService @Inject constructor(
    private val sessionDao: SessionDao,
    private val bodyDao: BodyDao,
    private val profiles: ProfileService,
    private val clock: Clock,
) {
    fun exerciseHistory(exerciseId: String): Flow<ExerciseHistory> =
        profiles.activeProfileId.flatMapLatest { pid ->
            if (pid == null) flowOf(ExerciseHistory(emptyList(), PlateauDetector.analyze(emptyList())))
            else sessionDao.observeHistory(pid, exerciseId).map { rows ->
                val sessions = rows.groupBy { it.sessionId }.values.map { list ->
                    SessionPerformance(list.first().epochDay, list.map { SetRecord(it.weightKg, it.reps, it.rir, it.isWarmup, it.completed) })
                }
                val points = sessions.map { s ->
                    SessionPoint(s.epochDay, StrengthMath.bestE1rm(s), StrengthMath.volume(s.workingSets), StrengthMath.bestSet(s.workingSets), s.workingSets)
                }
                ExerciseHistory(points, PlateauDetector.analyze(sessions))
            }
        }

    val records: Flow<List<com.myform.ai.data.local.PersonalRecordEntity>> = profiles.activeProfileId.flatMapLatest { pid ->
        if (pid == null) flowOf(emptyList()) else sessionDao.observeRecords(pid)
    }

    val trainedExercises: Flow<List<ExerciseHistoryHeader>> = profiles.activeProfileId.flatMapLatest { pid ->
        if (pid == null) flowOf(emptyList()) else sessionDao.observeTrainedExercises(pid)
    }

    suspend fun trends(limit: Int = 12): List<ExerciseTrendRow> {
        val pid = profiles.profileIdOrNull() ?: return emptyList()
        val headers = sessionDao.observeTrainedExercises(pid).first().take(limit)
        return headers.map { h ->
            val rows = sessionDao.history(pid, h.exerciseId)
            val sessions = rows.groupBy { it.sessionId }.values.map { list ->
                SessionPerformance(list.first().epochDay, list.map { SetRecord(it.weightKg, it.reps, it.rir, it.isWarmup, it.completed) })
            }.sortedBy { it.epochDay }
            val last = sessions.lastOrNull()?.workingSets?.let { ProgressionEngine.describe(it) }
            ExerciseTrendRow(h.exerciseId, h.name, h.sessions, PlateauDetector.analyze(sessions), last)
        }
    }

    suspend fun weeklyVolume(experience: Experience, days: Int = 7): List<MuscleVolume> {
        val pid = profiles.profileIdOrNull() ?: return emptyList()
        val rows = sessionDao.workingSetsSince(pid, clock.today() - days + 1)
        return VolumeAnalyzer.weekly(
            rows.filter { it.primaryMuscle != null }.map { MuscleSet(it.primaryMuscle!!, it.secondaryMuscles ?: emptyList()) },
            experience,
        )
    }

    /** Hard sets per muscle group for each of the last [weeks] weeks (Monday-based), oldest first. */
    suspend fun muscleVolumeByWeek(weeks: Int = 8): Map<MuscleGroup, List<Double>> {
        val pid = profiles.profileIdOrNull() ?: return emptyMap()
        val thisMonday = LocalDate.ofEpochDay(clock.today()).with(DayOfWeek.MONDAY).toEpochDay()
        val start = thisMonday - 7L * (weeks - 1)
        val rows = sessionDao.workingSetsSince(pid, start)
        val out = HashMap<MuscleGroup, DoubleArray>()
        for (r in rows) {
            val w = ((r.epochDay - start) / 7).toInt().coerceIn(0, weeks - 1)
            r.primaryMuscle?.let { out.getOrPut(it) { DoubleArray(weeks) }[w] += 1.0 }
            r.secondaryMuscles?.filter { it != r.primaryMuscle }?.forEach { out.getOrPut(it) { DoubleArray(weeks) }[w] += 0.5 }
        }
        return out.mapValues { it.value.toList() }
    }

    suspend fun weeklyConsistency(weeks: Int = 8): List<WeekCount> {
        val pid = profiles.profileIdOrNull() ?: return emptyList()
        val thisMonday = LocalDate.ofEpochDay(clock.today()).with(DayOfWeek.MONDAY).toEpochDay()
        val start = thisMonday - 7L * (weeks - 1)
        val sessions = sessionDao.completedBetween(pid, start, clock.today())
        return (0 until weeks).map { i ->
            val ws = start + 7L * i
            WeekCount(ws, sessions.count { it.epochDay in ws until ws + 7 })
        }
    }

    suspend fun refreshMilestones() {
        val pid = profiles.profileIdOrNull() ?: return
        val days = sessionDao.completedDays(pid)
        if (days.isEmpty()) return
        val sets = sessionDao.workingSetsSince(pid, 0).filter { it.exerciseId != null }
        var firstOverload: Long? = null
        var firstFive: Long? = null
        sets.groupBy { it.exerciseId!! }.values.forEach { list ->
            val perDay = list.groupBy { it.epochDay }.toSortedMap().map { (day, s) ->
                day to s.maxOf { StrengthMath.e1rm(it.weightKg, it.reps, it.rir) }
            }
            if (perDay.size < 2) return@forEach
            val baseline = perDay.first().second
            var best = baseline
            for ((day, e) in perDay.drop(1)) {
                if (e > best + 0.01 && (firstOverload == null || day < firstOverload!!)) firstOverload = day
                if (baseline > 0 && e >= baseline * 1.05 && (firstFive == null || day < firstFive!!)) firstFive = day
                best = maxOf(best, e)
            }
        }
        val achieved = MilestoneEngine.evaluate(MilestoneFacts(days, firstOverload, sessionDao.firstRecordDay(pid), firstFive))
        bodyDao.insertMilestones(achieved.map { MilestoneEntity(id = "$pid:${it.type.name}", profileId = pid, type = it.type, epochDay = it.epochDay) })
    }
}
