package com.myform.ai.domain.training

import com.myform.ai.domain.model.Equipment
import com.myform.ai.domain.model.SessionPerformance
import com.myform.ai.domain.model.SetRecord
import kotlinx.serialization.Serializable
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Serializable
data class Prescription(
    val repMin: Int,
    val repMax: Int,
    val targetSets: Int,
    val equipment: Equipment,
    /** Smallest load step available for this exercise. Null = equipment default. */
    val incrementKg: Double? = null,
    val targetRir: Int = 2,
) {
    val increment: Double get() = incrementKg?.takeIf { it > 0 } ?: equipment.defaultIncrementKg
}

@Serializable
enum class RecommendationAction {
    ESTABLISH_BASELINE,
    INCREASE_WEIGHT,
    ADD_REPS,
    REPEAT,
    HOLD_AFTER_HARD_SESSION,
    REDUCE_WEIGHT,
    RETURN_AFTER_BREAK,
    PROGRESS_BODYWEIGHT,
}

@Serializable
data class WeightRecommendation(
    val action: RecommendationAction,
    /** Null when there is no recorded performance to base a number on. */
    val weightKg: Double?,
    val targetRepsLow: Int,
    val targetRepsHigh: Int,
    val headline: String,
    val explanation: String,
    val lastSessionSummary: String?,
)

/**
 * Double progression with conservative guard rails:
 *
 * * No history → ask for a baseline; never guess a load.
 * * All working sets at the top of the rep range with at least 1 rep in reserve → add the smallest
 *   available increment and restart at the bottom of the range.
 * * Inside the range → keep the load and add a rep where possible.
 * * Below the range once → hold the load (one hard day is not a trend).
 * * Below the range in two consecutive sessions → reduce by ~7.5 %.
 * * More than 21 days since the last session → resume about 10 % lighter.
 */
object ProgressionEngine {

    const val BREAK_DAYS = 21

    fun recommend(
        prescription: Prescription,
        historyNewestFirst: List<SessionPerformance>,
        todayEpochDay: Long,
    ): WeightRecommendation {
        val p = prescription
        val sessions = historyNewestFirst.filter { it.workingSets.isNotEmpty() }
        if (sessions.isEmpty()) return baseline(p)

        val last = sessions.first()
        val summary = describe(last.workingSets)
        val working = workingWeight(last.workingSets)
        val atWeight = last.workingSets.filter { same(it.weightKg, working) }

        if (working <= 0.0) return bodyweight(p, atWeight, summary)

        val daysSince = todayEpochDay - last.epochDay
        if (daysSince > BREAK_DAYS) {
            val w = roundDown(working * 0.9, p.increment)
            return WeightRecommendation(
                RecommendationAction.RETURN_AFTER_BREAK, w, p.repMin, p.repMax,
                "Ease back in: ${fmt(w)} kg × ${p.repMin}–${p.repMax}",
                "It has been $daysSince days since you last trained this. Strength returns quickly, but tendons " +
                    "and technique need a session to readjust, so start about 10 % lighter than your last ${fmt(working)} kg.",
                summary,
            )
        }

        val minReps = atWeight.minOf { it.reps }
        val maxReps = atWeight.maxOf { it.reps }
        val minRir = atWeight.mapNotNull { it.rir }.minOrNull()
        val enoughSets = atWeight.size >= min(p.targetSets, 2)
        val allAtTop = enoughSets && atWeight.all { it.reps >= p.repMax }

        if (allAtTop && (minRir == null || minRir >= 1)) {
            val step = p.increment
            val next = roundNearest(working + step, step)
            val pct = (next - working) / working * 100.0
            val note = if (pct > 10.0) {
                " That jump is ${pct.roundToInt()} % because ${fmt(step)} kg is the smallest step for this equipment, so expect fewer reps at first."
            } else ""
            return WeightRecommendation(
                RecommendationAction.INCREASE_WEIGHT, next, p.repMin, p.repMax,
                "Add weight: ${fmt(next)} kg × ${p.repMin}–${p.repMax}",
                "Last time every working set at ${fmt(working)} kg reached ${p.repMax}+ reps" +
                    (if (minRir != null) " with $minRir+ reps in reserve" else "") +
                    ". That is the signal to progress: add the smallest increment (${fmt(step)} kg) and build the reps back up " +
                    "from ${p.repMin}. Keep the same controlled technique.$note",
                summary,
            )
        }
        if (allAtTop) {
            return WeightRecommendation(
                RecommendationAction.REPEAT, working, p.repMax, p.repMax,
                "Consolidate: ${fmt(working)} kg × ${p.repMax}",
                "You reached ${p.repMax} reps but with no reps in reserve. Repeat ${fmt(working)} kg and own those reps " +
                    "with 1–2 in reserve before adding weight. Grinding to failure every session slows recovery.",
                summary,
            )
        }

        if (minReps >= p.repMin) {
            val low = min(minReps + 1, p.repMax)
            val high = min(max(maxReps, low) + 1, p.repMax)
            return WeightRecommendation(
                RecommendationAction.ADD_REPS, working, low, max(low, high),
                "Same weight: ${fmt(working)} kg, aim for $low–${max(low, high)} reps",
                "Last session you were inside your ${p.repMin}–${p.repMax} range ($summary). Keep ${fmt(working)} kg and add a " +
                    "controlled rep to your weaker sets. When every set reaches ${p.repMax} with good technique, the weight goes up.",
                summary,
            )
        }

        // Below the bottom of the range.
        val previous = sessions.getOrNull(1)
        val previousAlsoShort = previous?.let { prev ->
            val pw = workingWeight(prev.workingSets)
            pw >= working - 0.01 && prev.workingSets.filter { same(it.weightKg, pw) }.any { it.reps < p.repMin }
        } ?: false
        if (previousAlsoShort) {
            val reduced = roundDown(working * 0.925, p.increment).let { if (it >= working) working - p.increment else it }.coerceAtLeast(0.0)
            return WeightRecommendation(
                RecommendationAction.REDUCE_WEIGHT, reduced, p.repMin, p.repMax,
                "Reset: ${fmt(reduced)} kg × ${p.repMin}–${p.repMax}",
                "Two sessions in a row fell below ${p.repMin} reps at ${fmt(working)} kg. That is a pattern rather than a bad day, " +
                    "so drop about 7.5 % and rebuild with clean reps. Check sleep, food and recovery too.",
                summary,
            )
        }
        return WeightRecommendation(
            RecommendationAction.HOLD_AFTER_HARD_SESSION, working, p.repMin, p.repMax,
            "Hold: ${fmt(working)} kg, aim for ${p.repMin}+ reps",
            "Last session dipped below ${p.repMin} reps ($summary). One hard session is not a plateau, so keep the weight " +
                "and aim for ${p.repMin}–${p.repMax} reps. If it happens again next time, the load will be reduced slightly.",
            summary,
        )
    }

    private fun baseline(p: Prescription) = WeightRecommendation(
        RecommendationAction.ESTABLISH_BASELINE, null, p.repMax, p.repMax,
        "Find your starting weight",
        "There is no recorded performance for this exercise yet, so no number is suggested. Warm up with an empty bar or " +
            "light weight, then add load in small steps until you find a weight you can lift for ${p.repMax} clean reps with " +
            "about 3 reps left in reserve. Log that set — the next recommendation will be based on it.",
        null,
    )

    private fun bodyweight(p: Prescription, sets: List<SetRecord>, summary: String): WeightRecommendation {
        val minReps = sets.minOf { it.reps }
        return if (sets.all { it.reps >= p.repMax }) {
            WeightRecommendation(
                RecommendationAction.PROGRESS_BODYWEIGHT, 0.0, p.repMin, p.repMax,
                "Make it harder",
                "Every set reached ${p.repMax}+ reps. Add a small external load (2.5 kg belt or dumbbell) or slow the " +
                    "lowering phase to 3 seconds, then build back up from ${p.repMin}.",
                summary,
            )
        } else {
            val low = min(minReps + 1, p.repMax)
            WeightRecommendation(
                RecommendationAction.ADD_REPS, 0.0, low, p.repMax,
                "Bodyweight: aim for $low–${p.repMax} reps",
                "Add a rep to your weakest set while keeping full range of motion.",
                summary,
            )
        }
    }

    /** The load used for most working sets (ties → heavier). */
    fun workingWeight(sets: List<SetRecord>): Double =
        sets.groupBy { (it.weightKg * 4).roundToInt() }
            .maxWithOrNull(compareBy<Map.Entry<Int, List<SetRecord>>> { it.value.size }.thenBy { it.key })
            ?.value?.first()?.weightKg ?: 0.0

    fun describe(sets: List<SetRecord>): String =
        sets.joinToString(", ") { s -> if (s.weightKg > 0) "${fmt(s.weightKg)} kg × ${s.reps}" else "${s.reps} reps" }

    private fun same(a: Double, b: Double) = kotlin.math.abs(a - b) < 0.01
    fun roundNearest(v: Double, step: Double): Double = if (step <= 0) v else (v / step).roundToInt() * step
    fun roundDown(v: Double, step: Double): Double = if (step <= 0) v else floor(v / step + 1e-9) * step
    fun fmt(v: Double): String = if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(v).trimEnd('0').trimEnd('.')
}
