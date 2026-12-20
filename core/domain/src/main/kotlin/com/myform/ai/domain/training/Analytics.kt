package com.myform.ai.domain.training

import com.myform.ai.domain.model.Experience
import com.myform.ai.domain.model.MuscleGroup
import com.myform.ai.domain.model.SessionPerformance
import kotlinx.serialization.Serializable

@Serializable
enum class TrendStatus(val label: String) {
    NOT_ENOUGH_DATA("Not enough data"),
    IMPROVING("Improving"),
    STEADY("Steady"),
    STALLED("Stalled"),
    POSSIBLE_FATIGUE("Possible fatigue"),
}

@Serializable
data class ExerciseTrend(val status: TrendStatus, val explanation: String, val changePercent: Double?)

/**
 * Classifies an exercise's recent trend from session best e1RM. It needs at least four sessions over
 * three weeks before it calls anything a plateau, so one bad workout is never a confirmed stall.
 */
object PlateauDetector {
    fun analyze(historyOldestFirst: List<SessionPerformance>): ExerciseTrend {
        val sessions = historyOldestFirst.filter { it.workingSets.isNotEmpty() && StrengthMath.bestE1rm(it) > 0 }
        if (sessions.size < 4 || sessions.last().epochDay - sessions.first().epochDay < 21) {
            return ExerciseTrend(TrendStatus.NOT_ENOUGH_DATA, "Needs at least 4 sessions across 3 weeks.", null)
        }
        val e = sessions.map { StrengthMath.bestE1rm(it) }
        val recent = e.takeLast(3)
        val before = e.dropLast(3)
        val bestBefore = before.max()
        val first = e.first()
        val change = (e.last() - first) / first * 100.0
        val lastTwoDrop = e.size >= 3 && e[e.size - 1] < e[e.size - 3] * 0.95 && e[e.size - 2] < e[e.size - 3] * 0.97
        return when {
            lastTwoDrop -> ExerciseTrend(
                TrendStatus.POSSIBLE_FATIGUE,
                "Your last two sessions were more than 3–5 % below your recent level. Look at sleep, food and total training " +
                    "stress before changing the program; a lighter week often fixes this.",
                change,
            )
            recent.max() <= bestBefore * 1.01 -> ExerciseTrend(
                TrendStatus.STALLED,
                "Your estimated 1RM has not improved for 3 sessions. Options: add a set, change the rep range, check technique " +
                    "and rest times, or swap to a close variation for 4–6 weeks.",
                change,
            )
            recent.last() > recent.first() && recent.last() > bestBefore -> ExerciseTrend(
                TrendStatus.IMPROVING, "Estimated 1RM is rising — keep doing what you are doing.", change,
            )
            else -> ExerciseTrend(TrendStatus.STEADY, "Holding steady with small fluctuations.", change)
        }
    }
}

@Serializable
data class MuscleVolume(val muscle: MuscleGroup, val hardSets: Double, val minRecommended: Int, val maxRecommended: Int) {
    val status: String
        get() = when {
            hardSets < minRecommended -> "Below target"
            hardSets > maxRecommended -> "Above target"
            else -> "On target"
        }
}

/** A completed working set with the muscles the exercise trains. */
@Serializable
data class MuscleSet(val primary: MuscleGroup, val secondary: List<MuscleGroup>)

object VolumeAnalyzer {
    /** Weekly hard-set landmarks for natural lifters; primary muscle counts 1, secondary 0.5. */
    fun range(experience: Experience): IntRange = when (experience) {
        Experience.BEGINNER -> 8..14
        Experience.INTERMEDIATE -> 10..18
        Experience.ADVANCED -> 12..22
    }

    val tracked = listOf(
        MuscleGroup.CHEST, MuscleGroup.BACK, MuscleGroup.SHOULDERS, MuscleGroup.BICEPS, MuscleGroup.TRICEPS,
        MuscleGroup.QUADRICEPS, MuscleGroup.HAMSTRINGS, MuscleGroup.GLUTES, MuscleGroup.CALVES, MuscleGroup.ABDOMINALS,
    )

    fun weekly(sets: List<MuscleSet>, experience: Experience): List<MuscleVolume> {
        val totals = HashMap<MuscleGroup, Double>()
        for (s in sets) {
            totals.merge(s.primary, 1.0, Double::plus)
            s.secondary.filter { it != s.primary }.forEach { totals.merge(it, 0.5, Double::plus) }
        }
        val r = range(experience)
        return tracked.map { m ->
            val lo = if (m == MuscleGroup.CALVES || m == MuscleGroup.ABDOMINALS) r.first / 2 else r.first
            MuscleVolume(m, totals[m] ?: 0.0, lo, r.last)
        }
    }
}
