package com.myform.ai.domain.training

import com.myform.ai.domain.i18n.tr
import com.myform.ai.domain.model.SessionPerformance
import com.myform.ai.domain.model.SetRecord
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

object StrengthMath {

    /**
     * Estimated one-repetition maximum (Epley). Reps in reserve are added to the reps performed,
     * because 8 reps with 2 in reserve reflects the strength of a 10-rep max. Estimates above
     * 12 effective reps are unreliable, so they are capped there.
     */
    fun e1rm(weightKg: Double, reps: Int, rir: Int? = null): Double {
        if (weightKg <= 0.0 || reps <= 0) return 0.0
        val effective = (reps + (rir ?: 0).coerceIn(0, 5)).coerceAtMost(12)
        return if (effective == 1) weightKg else weightKg * (1.0 + effective / 30.0)
    }

    fun e1rm(set: SetRecord): Double = e1rm(set.weightKg, set.reps, set.rir)

    fun volume(set: SetRecord): Double = set.weightKg * set.reps

    /** Sets × reps × weight over the working sets. */
    fun volume(sets: List<SetRecord>): Double = sets.filter { it.completed && !it.isWarmup }.sumOf { volume(it) }

    fun bestSet(sets: List<SetRecord>): SetRecord? =
        sets.filter { it.completed && !it.isWarmup && it.reps > 0 }
            .maxWithOrNull(compareBy<SetRecord> { e1rm(it) }.thenBy { it.weightKg }.thenBy { it.reps })

    fun bestE1rm(session: SessionPerformance): Double = session.workingSets.maxOfOrNull { e1rm(it) } ?: 0.0

    fun round1(v: Double): Double = (v * 10).roundToInt() / 10.0
}

@Serializable
enum class RecordType(private val en: String, private val ar: String) {
    ESTIMATED_1RM("Estimated 1RM", "أقصى تكرار واحد تقديري"),
    HEAVIEST_WEIGHT("Heaviest weight", "أثقل وزن"),
    MOST_REPS("Most reps at a weight", "أكثر تكرارات بنفس الوزن"),
    BEST_SET_VOLUME("Best set volume", "أعلى حجم لمجموعة"),
    ;

    val label: String get() = tr(en, ar)
}

@Serializable
data class RecordCandidate(val type: RecordType, val value: Double, val weightKg: Double, val reps: Int)

/** Current bests for one exercise, used to recognise new personal records. */
@Serializable
data class ExerciseBests(
    val e1rm: Double = 0.0,
    val heaviestKg: Double = 0.0,
    val bestSetVolume: Double = 0.0,
    /** Most reps achieved at each weight (kg rounded to 0.25). */
    val mostRepsAtWeight: Map<Double, Int> = emptyMap(),
)

object PersonalRecords {
    private fun key(w: Double) = (w * 4).roundToInt() / 4.0

    /** Returns the records this set beats. The first ever set of an exercise is a baseline, not a record. */
    fun detect(set: SetRecord, bests: ExerciseBests, isFirstEver: Boolean): List<RecordCandidate> {
        if (!set.completed || set.isWarmup || set.reps <= 0 || isFirstEver) return emptyList()
        val out = mutableListOf<RecordCandidate>()
        val e = StrengthMath.e1rm(set)
        if (set.weightKg > 0 && e > bests.e1rm + 0.01) out += RecordCandidate(RecordType.ESTIMATED_1RM, StrengthMath.round1(e), set.weightKg, set.reps)
        if (set.weightKg > bests.heaviestKg + 0.01) out += RecordCandidate(RecordType.HEAVIEST_WEIGHT, set.weightKg, set.weightKg, set.reps)
        val prevReps = bests.mostRepsAtWeight[key(set.weightKg)]
        if (prevReps != null && set.reps > prevReps) out += RecordCandidate(RecordType.MOST_REPS, set.reps.toDouble(), set.weightKg, set.reps)
        val vol = StrengthMath.volume(set)
        if (set.weightKg > 0 && vol > bests.bestSetVolume + 0.01) out += RecordCandidate(RecordType.BEST_SET_VOLUME, vol, set.weightKg, set.reps)
        return out
    }

    fun update(bests: ExerciseBests, set: SetRecord): ExerciseBests {
        if (!set.completed || set.isWarmup || set.reps <= 0) return bests
        val k = key(set.weightKg)
        return bests.copy(
            e1rm = maxOf(bests.e1rm, StrengthMath.e1rm(set)),
            heaviestKg = maxOf(bests.heaviestKg, set.weightKg),
            bestSetVolume = maxOf(bests.bestSetVolume, StrengthMath.volume(set)),
            mostRepsAtWeight = bests.mostRepsAtWeight + (k to maxOf(bests.mostRepsAtWeight[k] ?: 0, set.reps)),
        )
    }

    fun fromHistory(sets: List<SetRecord>): ExerciseBests = sets.fold(ExerciseBests()) { acc, s -> update(acc, s) }
}
