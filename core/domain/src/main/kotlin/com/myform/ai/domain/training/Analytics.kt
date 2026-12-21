package com.myform.ai.domain.training

import com.myform.ai.domain.i18n.tr
import com.myform.ai.domain.model.Experience
import com.myform.ai.domain.model.MuscleGroup
import com.myform.ai.domain.model.SessionPerformance
import kotlinx.serialization.Serializable

@Serializable
enum class TrendStatus(private val en: String, private val ar: String) {
    NOT_ENOUGH_DATA("Not enough data", "بيانات غير كافية"),
    IMPROVING("Improving", "في تحسّن"),
    STEADY("Steady", "ثابت"),
    STALLED("Stalled", "متوقف"),
    POSSIBLE_FATIGUE("Possible fatigue", "إرهاق محتمل"),
    ;

    val label: String get() = tr(en, ar)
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
            return ExerciseTrend(TrendStatus.NOT_ENOUGH_DATA, tr("Needs at least 4 sessions across 3 weeks.", "يحتاج 4 جلسات على الأقل خلال 3 أسابيع."), null)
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
                tr("Your last two sessions were more than 3–5 % below your recent level. Look at sleep, food and total training ", "آخر جلستين كانتا أقل من مستواك الأخير بأكثر من 3–5%. راجع النوم والأكل وإجمالي ضغط ") +
                    tr("stress before changing the program; a lighter week often fixes this.", "التمرين قبل تغيير البرنامج؛ أسبوع أخف غالبًا يحل المشكلة."),
                change,
            )
            recent.max() <= bestBefore * 1.01 -> ExerciseTrend(
                TrendStatus.STALLED,
                tr("Your estimated 1RM has not improved for 3 sessions. Options: add a set, change the rep range, check technique ", "الحد الأقصى التقديري (1RM) لم يتحسّن منذ 3 جلسات. الخيارات: أضف مجموعة، غيّر نطاق التكرارات، راجع الأداء ") +
                    tr("and rest times, or swap to a close variation for 4–6 weeks.", "وأوقات الراحة، أو بدّل لتمرين مشابه لمدة 4–6 أسابيع."),
                change,
            )
            recent.last() > recent.first() && recent.last() > bestBefore -> ExerciseTrend(
                TrendStatus.IMPROVING, tr("Estimated 1RM is rising — keep doing what you are doing.", "الحد الأقصى التقديري في ارتفاع — استمر على ما تفعله."), change,
            )
            else -> ExerciseTrend(TrendStatus.STEADY, tr("Holding steady with small fluctuations.", "مستقر مع تذبذبات بسيطة."), change)
        }
    }
}

@Serializable
data class MuscleVolume(val muscle: MuscleGroup, val hardSets: Double, val minRecommended: Int, val maxRecommended: Int) {
    val status: String
        get() = when {
            hardSets < minRecommended -> tr("Below target", "أقل من الهدف")
            hardSets > maxRecommended -> tr("Above target", "أعلى من الهدف")
            else -> tr("On target", "ضمن الهدف")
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
