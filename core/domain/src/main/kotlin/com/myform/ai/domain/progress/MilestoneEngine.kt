package com.myform.ai.domain.progress

import com.myform.ai.domain.i18n.tr
import kotlinx.serialization.Serializable

@Serializable
enum class MilestoneType(private val en: Array<String>, private val ar: Array<String>) {
    FIRST_WORKOUT(arrayOf("First workout", "You completed your first logged workout. The hardest one is done."), arrayOf("أول تمرين", "أكملت أول تمرين مسجّل. أصعب خطوة انتهت.")),
    FIRST_OVERLOAD(arrayOf("First progressive overload", "You lifted more weight or more reps than last time on an exercise."), arrayOf("أول زيادة تدريجية", "رفعت وزنًا أكثر أو تكرارات أكثر من المرة السابقة في تمرين.")),
    FIRST_PERSONAL_RECORD(arrayOf("First personal record", "A new best on an exercise."), arrayOf("أول رقم قياسي شخصي", "أفضل أداء جديد في تمرين.")),
    TEN_WORKOUTS(arrayOf("10 workouts", "Ten completed sessions — consistency is building."), arrayOf("10 تمارين", "عشر جلسات مكتملة — الانتظام يتشكّل.")),
    FIRST_MONTH(arrayOf("First month completed", "30 days since your first workout with steady training."), arrayOf("اكتمل الشهر الأول", "30 يومًا منذ أول تمرين مع تمرين منتظم.")),
    STRENGTH_5_PERCENT(arrayOf("5 % stronger", "An exercise's estimated 1RM rose 5 % above your starting level."), arrayOf("أقوى بنسبة 5%", "ارتفع الحد الأقصى التقديري لأحد التمارين 5% فوق مستوى بدايتك.")),
    FIFTY_WORKOUTS(arrayOf("50 workouts", "Fifty completed sessions."), arrayOf("50 تمرينًا", "خمسون جلسة مكتملة.")),
    THREE_MONTHS(arrayOf("3 months completed", "Three months of training. Visible change usually shows around here."), arrayOf("اكتملت 3 أشهر", "ثلاثة أشهر من التمرين. التغيير الواضح يظهر عادةً في هذه المرحلة.")),
    SIX_MONTHS(arrayOf("6-month transformation", "Half a year of consistent work."), arrayOf("تحوّل 6 أشهر", "نصف سنة من العمل المنتظم.")),
    ONE_YEAR(arrayOf("1-year transformation", "One full year. Compare your first and latest photos."), arrayOf("تحوّل سنة كاملة", "سنة كاملة. قارن أول صورك بأحدثها.")),
    ;

    val title: String get() = tr(en[0], ar[0])
    val description: String get() = tr(en[1], ar[1])
}

@Serializable
data class MilestoneFacts(
    val completedWorkoutDays: List<Long>,
    val firstOverloadDay: Long?,
    val firstRecordDay: Long?,
    /** Day on which some exercise first reached ≥ 105 % of its first recorded e1RM. */
    val firstFivePercentDay: Long?,
)

@Serializable
data class AchievedMilestone(val type: MilestoneType, val epochDay: Long)

/**
 * Celebrates consistency and performance, not body weight. Time milestones require that the user is
 * still training (at least one workout in the final 30 days of the period).
 */
object MilestoneEngine {
    fun evaluate(facts: MilestoneFacts): List<AchievedMilestone> {
        val days = facts.completedWorkoutDays.distinct().sorted()
        if (days.isEmpty()) return emptyList()
        val out = mutableListOf<AchievedMilestone>()
        val first = days.first()
        out += AchievedMilestone(MilestoneType.FIRST_WORKOUT, first)
        facts.firstOverloadDay?.let { out += AchievedMilestone(MilestoneType.FIRST_OVERLOAD, it) }
        facts.firstRecordDay?.let { out += AchievedMilestone(MilestoneType.FIRST_PERSONAL_RECORD, it) }
        facts.firstFivePercentDay?.let { out += AchievedMilestone(MilestoneType.STRENGTH_5_PERCENT, it) }
        days.getOrNull(9)?.let { out += AchievedMilestone(MilestoneType.TEN_WORKOUTS, it) }
        days.getOrNull(49)?.let { out += AchievedMilestone(MilestoneType.FIFTY_WORKOUTS, it) }
        fun period(type: MilestoneType, length: Long) {
            val end = first + length
            val active = days.any { it in (end - 30)..end } || days.any { it > end }
            if (days.last() >= end && active) out += AchievedMilestone(type, days.first { it >= end })
        }
        period(MilestoneType.FIRST_MONTH, 30)
        period(MilestoneType.THREE_MONTHS, 91)
        period(MilestoneType.SIX_MONTHS, 182)
        period(MilestoneType.ONE_YEAR, 365)
        return out.sortedBy { it.epochDay }
    }
}
