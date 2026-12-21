package com.myform.ai.domain.training

import com.myform.ai.domain.i18n.tr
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
                tr("Ease back in: ${fmt(w)} kg × ${p.repMin}–${p.repMax}", "عودة تدريجية: ${fmt(w)} كجم × ${p.repMin}–${p.repMax}"),
                tr("It has been $daysSince days since you last trained this. Strength returns quickly, but tendons ", "مرّ $daysSince يومًا منذ آخر مرة تمرّنت فيها على هذا التمرين. القوة تعود بسرعة، لكن الأوتار ") +
                    tr("and technique need a session to readjust, so start about 10 % lighter than your last ${fmt(working)} kg.", "والأداء يحتاجان جلسة للتأقلم، فابدأ بوزن أخف بحوالي 10% من آخر وزن ${fmt(working)} كجم."),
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
                tr(" That jump is ${pct.roundToInt()} % because ${fmt(step)} kg is the smallest step for this equipment, so expect fewer reps at first.", " هذه الزيادة ${pct.roundToInt()}% لأن ${fmt(step)} كجم هي أصغر زيادة متاحة لهذه الأداة، فتوقّع تكرارات أقل في البداية.")
            } else ""
            return WeightRecommendation(
                RecommendationAction.INCREASE_WEIGHT, next, p.repMin, p.repMax,
                tr("Add weight: ${fmt(next)} kg × ${p.repMin}–${p.repMax}", "زِد الوزن: ${fmt(next)} كجم × ${p.repMin}–${p.repMax}"),
                tr("Last time every working set at ${fmt(working)} kg reached ${p.repMax}+ reps", "في المرة السابقة وصلت كل مجموعة بوزن ${fmt(working)} كجم إلى ${p.repMax}+ تكرار") +
                    (if (minRir != null) tr(" with $minRir+ reps in reserve", " مع بقاء $minRir+ تكرار في الاحتياط") else "") +
                    tr(". That is the signal to progress: add the smallest increment (${fmt(step)} kg) and build the reps back up ", ". هذه إشارة التقدّم: أضف أصغر زيادة (${fmt(step)} كجم) وابنِ التكرارات من جديد ") +
                    tr("from ${p.repMin}. Keep the same controlled technique.$note", "بدءًا من ${p.repMin}. حافظ على نفس الأداء المتحكَّم به.$note"),
                summary,
            )
        }
        if (allAtTop) {
            return WeightRecommendation(
                RecommendationAction.REPEAT, working, p.repMax, p.repMax,
                tr("Consolidate: ${fmt(working)} kg × ${p.repMax}", "ثبّت الأداء: ${fmt(working)} كجم × ${p.repMax}"),
                tr("You reached ${p.repMax} reps but with no reps in reserve. Repeat ${fmt(working)} kg and own those reps ", "وصلت إلى ${p.repMax} تكرار لكن بدون أي تكرار في الاحتياط. كرّر ${fmt(working)} كجم وأتقن هذه التكرارات ") +
                    tr("with 1–2 in reserve before adding weight. Grinding to failure every session slows recovery.", "مع بقاء 1–2 في الاحتياط قبل زيادة الوزن. الوصول للفشل في كل جلسة يبطئ التعافي."),
                summary,
            )
        }

        if (minReps >= p.repMin) {
            val low = min(minReps + 1, p.repMax)
            val high = min(max(maxReps, low) + 1, p.repMax)
            return WeightRecommendation(
                RecommendationAction.ADD_REPS, working, low, max(low, high),
                tr("Same weight: ${fmt(working)} kg, aim for $low–${max(low, high)} reps", "نفس الوزن: ${fmt(working)} كجم، واستهدف $low–${max(low, high)} تكرار"),
                tr("Last session you were inside your ${p.repMin}–${p.repMax} range ($summary). Keep ${fmt(working)} kg and add a ", "في الجلسة السابقة كنت ضمن نطاق ${p.repMin}–${p.repMax} ($summary). حافظ على ${fmt(working)} كجم وأضف ") +
                    tr("controlled rep to your weaker sets. When every set reaches ${p.repMax} with good technique, the weight goes up.", "تكرارًا متحكَّمًا به لمجموعاتك الأضعف. عندما تصل كل مجموعة إلى ${p.repMax} بأداء جيد، يزيد الوزن."),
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
                tr("Reset: ${fmt(reduced)} kg × ${p.repMin}–${p.repMax}", "إعادة ضبط: ${fmt(reduced)} كجم × ${p.repMin}–${p.repMax}"),
                tr("Two sessions in a row fell below ${p.repMin} reps at ${fmt(working)} kg. That is a pattern rather than a bad day, ", "جلستان متتاليتان أقل من ${p.repMin} تكرار بوزن ${fmt(working)} كجم. هذا نمط وليس يومًا سيئًا، ") +
                    tr("so drop about 7.5 % and rebuild with clean reps. Check sleep, food and recovery too.", "فخفّف الوزن حوالي 7.5% وابنِ من جديد بتكرارات نظيفة. راجع أيضًا النوم والأكل والتعافي."),
                summary,
            )
        }
        return WeightRecommendation(
            RecommendationAction.HOLD_AFTER_HARD_SESSION, working, p.repMin, p.repMax,
            tr("Hold: ${fmt(working)} kg, aim for ${p.repMin}+ reps", "ثبات: ${fmt(working)} كجم، واستهدف ${p.repMin}+ تكرار"),
            tr("Last session dipped below ${p.repMin} reps ($summary). One hard session is not a plateau, so keep the weight ", "الجلسة السابقة نزلت تحت ${p.repMin} تكرار ($summary). جلسة صعبة واحدة لا تعني توقّف التقدّم، فحافظ على الوزن ") +
                tr("and aim for ${p.repMin}–${p.repMax} reps. If it happens again next time, the load will be reduced slightly.", "واستهدف ${p.repMin}–${p.repMax} تكرار. إذا تكرّر ذلك في المرة القادمة، سيُخفَّف الوزن قليلًا."),
            summary,
        )
    }

    private fun baseline(p: Prescription) = WeightRecommendation(
        RecommendationAction.ESTABLISH_BASELINE, null, p.repMax, p.repMax,
        tr("Find your starting weight", "حدّد وزن البداية"),
        tr("There is no recorded performance for this exercise yet, so no number is suggested. Warm up with an empty bar or ", "لا يوجد أداء مسجّل لهذا التمرين بعد، لذلك لا أقترح رقمًا. سخّن بالبار الفارغ أو ") +
            tr("light weight, then add load in small steps until you find a weight you can lift for ${p.repMax} clean reps with ", "بوزن خفيف، ثم زِد الوزن بخطوات صغيرة حتى تجد وزنًا ترفعه ${p.repMax} تكرارات نظيفة مع ") +
            tr("about 3 reps left in reserve. Log that set — the next recommendation will be based on it.", "بقاء حوالي 3 تكرارات في الاحتياط. سجّل هذه المجموعة — والتوصية القادمة ستُبنى عليها."),
        null,
    )

    private fun bodyweight(p: Prescription, sets: List<SetRecord>, summary: String): WeightRecommendation {
        val minReps = sets.minOf { it.reps }
        return if (sets.all { it.reps >= p.repMax }) {
            WeightRecommendation(
                RecommendationAction.PROGRESS_BODYWEIGHT, 0.0, p.repMin, p.repMax,
                tr("Make it harder", "زِد الصعوبة"),
                tr("Every set reached ${p.repMax}+ reps. Add a small external load (2.5 kg belt or dumbbell) or slow the ", "كل المجموعات وصلت إلى ${p.repMax}+ تكرار. أضف وزنًا خارجيًا صغيرًا (حزام أو دمبل 2.5 كجم) أو أبطئ ") +
                    tr("lowering phase to 3 seconds, then build back up from ${p.repMin}.", "مرحلة النزول إلى 3 ثوانٍ، ثم ابنِ من جديد بدءًا من ${p.repMin}."),
                summary,
            )
        } else {
            val low = min(minReps + 1, p.repMax)
            WeightRecommendation(
                RecommendationAction.ADD_REPS, 0.0, low, p.repMax,
                tr("Bodyweight: aim for $low–${p.repMax} reps", "وزن الجسم: استهدف $low–${p.repMax} تكرار"),
                tr("Add a rep to your weakest set while keeping full range of motion.", "أضف تكرارًا لأضعف مجموعة مع الحفاظ على المدى الكامل للحركة."),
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
        sets.joinToString(", ") { s -> if (s.weightKg > 0) tr("${fmt(s.weightKg)} kg × ${s.reps}", "${fmt(s.weightKg)} كجم × ${s.reps}") else tr("${s.reps} reps", "${s.reps} تكرار") }

    private fun same(a: Double, b: Double) = kotlin.math.abs(a - b) < 0.01
    fun roundNearest(v: Double, step: Double): Double = if (step <= 0) v else (v / step).roundToInt() * step
    fun roundDown(v: Double, step: Double): Double = if (step <= 0) v else floor(v / step + 1e-9) * step
    fun fmt(v: Double): String = if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(v).trimEnd('0').trimEnd('.')
}
