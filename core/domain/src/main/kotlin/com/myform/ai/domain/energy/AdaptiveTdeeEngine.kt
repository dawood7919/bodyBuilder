package com.myform.ai.domain.energy

import com.myform.ai.domain.i18n.tr
import com.myform.ai.domain.model.GoalType
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

@Serializable
data class DailyIntake(
    val epochDay: Long,
    val calories: Int,
    /** The user marked the day as fully logged (or it has entries in at least 3 meals). */
    val complete: Boolean,
)

@Serializable
sealed interface CalorieAdjustment {
    val explanation: String

    @Serializable
    data class InsufficientData(override val explanation: String, val missing: List<String>) : CalorieAdjustment

    @Serializable
    data class Keep(
        override val explanation: String,
        val observedWeeklyRateKg: Double,
        val estimatedTdee: Int,
    ) : CalorieAdjustment

    @Serializable
    data class Change(
        override val explanation: String,
        val newCalories: Int,
        val delta: Int,
        val observedWeeklyRateKg: Double,
        val estimatedTdee: Int,
    ) : CalorieAdjustment
}

/**
 * Adjusts the calorie target from what actually happened, never from a single weigh-in.
 *
 * Requirements before any change: at least [MIN_SPAN_DAYS] days between first and last weigh-in in the
 * window, at least [MIN_WEIGH_INS] weigh-ins, and at least [MIN_LOGGED_FRACTION] of days fully logged.
 * Observed maintenance = average logged intake − (trend slope × 7,700 kcal/kg). Changes are limited to
 * [MAX_STEP] kcal per review and ignored when smaller than [MIN_STEP].
 */
object AdaptiveTdeeEngine {
    const val WINDOW_DAYS = 21
    const val MIN_SPAN_DAYS = 14
    const val MIN_WEIGH_INS = 8
    const val MIN_LOGGED_FRACTION = 0.7
    const val MAX_STEP = 150
    const val MIN_STEP = 50

    fun review(
        today: Long,
        currentTarget: Int,
        goal: GoalType,
        desiredWeeklyRateKg: Double,
        weights: List<WeightPoint>,
        intake: List<DailyIntake>,
    ): CalorieAdjustment {
        val start = today - WINDOW_DAYS + 1
        val windowWeights = WeightTrend.dailyAverages(weights.filter { it.epochDay in start..today })
        val windowIntake = intake.filter { it.epochDay in start..today && it.complete && it.calories > 0 }

        val missing = mutableListOf<String>()
        val span = if (windowWeights.size >= 2) windowWeights.last().epochDay - windowWeights.first().epochDay else 0
        if (span < MIN_SPAN_DAYS) missing += tr("at least $MIN_SPAN_DAYS days of weigh-ins (have $span)", "قراءات وزن تغطي $MIN_SPAN_DAYS يومًا على الأقل (المتوفر $span)")
        if (windowWeights.size < MIN_WEIGH_INS) missing += tr("at least $MIN_WEIGH_INS weigh-ins (have ${windowWeights.size})", "$MIN_WEIGH_INS قراءات وزن على الأقل (المتوفر ${windowWeights.size})")
        val loggedDaysNeeded = (WINDOW_DAYS * MIN_LOGGED_FRACTION).roundToInt()
        if (windowIntake.size < loggedDaysNeeded) missing += tr("$loggedDaysNeeded fully logged days (have ${windowIntake.size})", "$loggedDaysNeeded أيام مسجّلة بالكامل (المتوفر ${windowIntake.size})")
        if (missing.isNotEmpty()) {
            return CalorieAdjustment.InsufficientData(
                tr("Your target stays at $currentTarget kcal. A fair adjustment needs a few weeks of data: ", "هدفك يبقى $currentTarget سعرة. التعديل العادل يحتاج بيانات بضعة أسابيع: ") +
                    missing.joinToString("; ") + tr(". Until then the target is the initial estimate.", ". حتى ذلك الحين يبقى الهدف هو التقدير الأولي."),
                missing,
            )
        }

        val slope = WeightTrend.slopeKgPerDay(windowWeights) ?: 0.0
        val weeklyRate = slope * 7.0
        val avgIntake = windowIntake.map { it.calories }.average()
        val tdee = (avgIntake - slope * EnergyCalculator.KCAL_PER_KG).roundToInt()
        val desiredDaily = desiredWeeklyRateKg * EnergyCalculator.KCAL_PER_KG / 7.0
        val ideal = tdee + desiredDaily
        val rawDelta = (ideal - currentTarget).roundToInt()
        val delta = rawDelta.coerceIn(-MAX_STEP, MAX_STEP)
        val rateText = tr("%+.2f kg/week", "%+.2f كجم/أسبوع").format(weeklyRate)
        val goalText = tr("%+.2f kg/week", "%+.2f كجم/أسبوع").format(desiredWeeklyRateKg)

        // Tolerance band: within ±0.1 kg/week of the goal rate there is nothing to fix.
        if (abs(weeklyRate - desiredWeeklyRateKg) <= 0.1 || abs(rawDelta) < MIN_STEP) {
            return CalorieAdjustment.Keep(
                tr("Over the last ${windowWeights.last().epochDay - windowWeights.first().epochDay} days your weight trend ", "خلال آخر ${windowWeights.last().epochDay - windowWeights.first().epochDay} يومًا تحرّك اتجاه وزنك ") +
                    tr("moved $rateText against a goal of $goalText, eating about ${avgIntake.roundToInt()} kcal on logged days. ", "$rateText مقابل هدف $goalText، مع أكل حوالي ${avgIntake.roundToInt()} سعرة في الأيام المسجّلة. ") +
                    tr("That is on track, so keep $currentTarget kcal. Estimated maintenance from your own data: $tdee kcal.", "هذا ضمن المسار، فحافظ على $currentTarget سعرة. سعرات الثبات التقديرية من بياناتك: $tdee سعرة."),
                weeklyRate, tdee,
            )
        }
        val newTarget = EnergyCalculator.roundTo10((currentTarget + delta).toDouble())
        val direction = if (delta > 0) tr("raise", "ترفع") else tr("lower", "تخفض")
        val why = when {
            goal == GoalType.LEAN_BULK && weeklyRate > desiredWeeklyRateKg ->
                tr("You are gaining faster than needed for muscle growth, which mostly adds fat.", "وزنك يزيد أسرع مما يحتاجه بناء العضلات، والزيادة الإضافية غالبًا دهون.")
            goal == GoalType.LEAN_BULK && weeklyRate < desiredWeeklyRateKg ->
                tr("You are gaining slower than the lean-bulk target, so muscle growth may be limited by energy.", "وزنك يزيد أبطأ من هدف التضخيم النظيف، فقد يكون نمو العضلات محدودًا بنقص الطاقة.")
            goal == GoalType.CUT && weeklyRate < desiredWeeklyRateKg ->
                tr("You are losing faster than planned, which risks muscle and performance.", "وزنك ينزل أسرع من المخطط، وهذا يعرّض العضلات والأداء للخطر.")
            goal == GoalType.CUT -> tr("Fat loss is slower than planned.", "خسارة الدهون أبطأ من المخطط.")
            else -> tr("Your weight is drifting away from maintenance.", "وزنك يبتعد عن الثبات.")
        }
        return CalorieAdjustment.Change(
            tr("$why Trend: $rateText (goal $goalText) at about ${avgIntake.roundToInt()} kcal/day. ", "$why الاتجاه: $rateText (الهدف $goalText) مع حوالي ${avgIntake.roundToInt()} سعرة/يوم. ") +
                tr("Estimated maintenance from your data: $tdee kcal. I suggest you $direction your target by ${abs(delta)} kcal ", "سعرات الثبات التقديرية من بياناتك: $tdee سعرة. أقترح أن $direction هدفك بمقدار ${abs(delta)} سعرة ") +
                tr("to $newTarget kcal and review again in two weeks. Changes are capped at $MAX_STEP kcal per review.", "إلى $newTarget سعرة، ونراجع مرة أخرى بعد أسبوعين. التغيير لا يتجاوز $MAX_STEP سعرة في كل مراجعة."),
            newTarget, delta, weeklyRate, tdee,
        )
    }
}
