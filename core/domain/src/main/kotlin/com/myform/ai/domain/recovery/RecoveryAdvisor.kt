package com.myform.ai.domain.recovery

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
data class RecoveryInput(
    val sleepHours: Double?,
    /** 1 = exhausted … 5 = full of energy. */
    val energy: Int?,
    /** 1 = no soreness … 5 = very sore. */
    val soreness: Int?,
    /** 1 = poorly recovered … 5 = fully recovered. */
    val recoveryFeeling: Int?,
    val sessionsLast7Days: Int,
    val consecutiveTrainingDays: Int,
)

@Serializable
data class RecoveryAdvice(val score: Int?, val label: String, val recommendations: List<String>)

/**
 * Turns subjective check-ins into a 0–100 readiness score and plain advice. This is coaching
 * guidance, not a medical assessment: persistent pain, illness or unusual fatigue → see a professional.
 */
object RecoveryAdvisor {
    const val DISCLAIMER = "Readiness is a coaching estimate from your own check-ins, not a medical assessment. " +
        "Pain, illness or unusual fatigue that persists is a reason to see a health professional."

    fun advise(input: RecoveryInput): RecoveryAdvice {
        val parts = mutableListOf<Pair<Double, Double>>() // value 0..1, weight
        input.sleepHours?.let { parts += ((it - 4.0) / 4.0).coerceIn(0.0, 1.0) to 0.35 }
        input.energy?.let { parts += (it - 1) / 4.0 to 0.25 }
        input.soreness?.let { parts += (5 - it) / 4.0 to 0.2 }
        input.recoveryFeeling?.let { parts += (it - 1) / 4.0 to 0.2 }
        val tips = mutableListOf<String>()
        if (parts.isEmpty()) {
            return RecoveryAdvice(null, "No check-in yet", listOf("Log sleep, energy and soreness to get a readiness estimate."))
        }
        val score = (parts.sumOf { it.first * it.second } / parts.sumOf { it.second } * 100).roundToInt()
        input.sleepHours?.let {
            if (it < 6.0) tips += "Sleep was short (${"%.1f".format(it)} h). Muscle growth and strength both suffer below ~7 h; aim for an earlier night."
            else if (it < 7.0) tips += "Slightly short sleep. A consistent bedtime helps recovery more than any supplement."
        }
        if ((input.soreness ?: 0) >= 4) tips += "High soreness: warm up longer, keep reps in reserve, and train other muscle groups hard instead."
        if ((input.energy ?: 5) <= 2) tips += "Low energy: check you are eating your carbohydrate target and drinking enough water today."
        if (input.consecutiveTrainingDays >= 3) tips += "You have trained ${input.consecutiveTrainingDays} days in a row. A rest day lets the work turn into progress."
        if (input.sessionsLast7Days >= 6) tips += "Six or more sessions in a week is a lot for natural lifters; consider an extra rest day."
        val label = when {
            score >= 75 -> "Ready to push"
            score >= 55 -> "Train as planned"
            score >= 35 -> "Train lighter today"
            else -> "Prioritise recovery"
        }
        if (score < 35) tips += "Consider a rest day or light activity such as a 30-minute walk and mobility work."
        else if (score < 55) tips += "Keep the session but stop 2–3 reps before failure and skip extra sets."
        if (tips.isEmpty()) tips += "Recovery looks good. Train as planned and try to beat last session."
        return RecoveryAdvice(score, label, tips)
    }
}
