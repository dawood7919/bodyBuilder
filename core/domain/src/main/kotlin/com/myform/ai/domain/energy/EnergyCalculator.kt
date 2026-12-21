package com.myform.ai.domain.energy

import com.myform.ai.domain.i18n.tr
import com.myform.ai.domain.model.ActivityLevel
import com.myform.ai.domain.model.Experience
import com.myform.ai.domain.model.GoalType
import com.myform.ai.domain.model.Sex
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.roundToInt

/** Everything the energy calculator needs. All values come from the editable profile. */
@Serializable
data class EnergyInput(
    val sex: Sex,
    val ageYears: Int,
    val heightCm: Double,
    val weightKg: Double,
    val activityLevel: ActivityLevel,
    val trainingDaysPerWeek: Int,
    val goal: GoalType,
    val experience: Experience,
    /** Average daily steps when known (manual or Health Connect). Overrides the lifestyle factor. */
    val averageDailySteps: Int? = null,
    /** Desired weekly weight change in kg. Null = sensible default for the goal and experience. */
    val weeklyRateKg: Double? = null,
)

@Serializable
data class EnergyBreakdown(
    val bmr: Int,
    val lifestyleCalories: Int,
    val trainingCalories: Int,
    val maintenanceCalories: Int,
    val goalAdjustment: Int,
    val targetCalories: Int,
    val weeklyRateKg: Double,
    val method: String,
)

@Serializable
data class MacroTargets(
    val calories: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int,
    val fiberG: Int,
    val waterMl: Int,
)

/**
 * Initial, *estimated* energy requirements.
 *
 * BMR uses Mifflin-St Jeor (1990), the equation the Academy of Nutrition and Dietetics found the
 * most accurate for healthy adults. Lifestyle activity multiplies BMR; resistance training is added
 * per session; the goal adjustment is derived from a desired weekly rate of change using
 * ~7,700 kcal per kg of body-mass change. The adaptive engine later replaces these estimates with
 * what the user's own weight trend shows.
 */
object EnergyCalculator {

    const val KCAL_PER_KG = 7700.0

    /** Net cost of a ~60 minute hypertrophy session ≈ 2.5 MET above rest. */
    private const val SESSION_KCAL_PER_KG = 2.5

    /** Net cost of walking ≈ 0.0005 kcal per kg body mass per step. */
    private const val STEP_KCAL_PER_KG = 0.0005

    fun bmrMifflinStJeor(sex: Sex, ageYears: Int, heightCm: Double, weightKg: Double): Double {
        val base = 10.0 * weightKg + 6.25 * heightCm - 5.0 * ageYears
        return if (sex == Sex.MALE) base + 5.0 else base - 161.0
    }

    /** Default weekly rate as a fraction of body weight, conservative for natural lifters. */
    fun defaultWeeklyRateKg(goal: GoalType, experience: Experience, weightKg: Double): Double {
        val fraction = when (goal) {
            GoalType.LEAN_BULK -> when (experience) {
                Experience.BEGINNER -> 0.0030
                Experience.INTERMEDIATE -> 0.0020
                Experience.ADVANCED -> 0.0010
            }
            GoalType.RECOMP, GoalType.MAINTAIN -> 0.0
            GoalType.CUT -> -0.0050
        }
        return round2(weightKg * fraction)
    }

    fun estimate(input: EnergyInput): EnergyBreakdown {
        val bmr = bmrMifflinStJeor(input.sex, input.ageYears, input.heightCm, input.weightKg)
        val lifestyle: Double
        val method: String
        if (input.averageDailySteps != null && input.averageDailySteps > 0) {
            // Sedentary baseline (BMR × 1.2 incl. thermic effect of food) plus measured walking.
            lifestyle = bmr * 0.2 + input.averageDailySteps * STEP_KCAL_PER_KG * input.weightKg
            method = tr("Mifflin-St Jeor BMR + ${input.averageDailySteps} steps/day + training", "الأيض الأساسي (Mifflin-St Jeor) + ${input.averageDailySteps} خطوة/يوم + التمرين")
        } else {
            lifestyle = bmr * (input.activityLevel.factor - 1.0)
            method = tr("Mifflin-St Jeor BMR × lifestyle factor ${input.activityLevel.factor} + training", "الأيض الأساسي (Mifflin-St Jeor) × معامل النشاط ${input.activityLevel.factor} + التمرين")
        }
        val training = input.trainingDaysPerWeek.coerceIn(0, 7) * SESSION_KCAL_PER_KG * input.weightKg / 7.0
        val maintenance = bmr + lifestyle + training
        val rate = input.weeklyRateKg ?: defaultWeeklyRateKg(input.goal, input.experience, input.weightKg)
        val adjustment = when (input.goal) {
            // Recomposition eats at maintenance and lets training drive the change.
            GoalType.MAINTAIN, GoalType.RECOMP -> 0.0
            GoalType.LEAN_BULK, GoalType.CUT -> rate * KCAL_PER_KG / 7.0
        }
        val floor = safeFloor(input.sex, bmr)
        val target = roundTo10(maintenance + adjustment).let { if (it < floor) (kotlin.math.ceil(floor / 10.0) * 10).toInt() else it }
        return EnergyBreakdown(
            bmr = bmr.roundToInt(),
            lifestyleCalories = lifestyle.roundToInt(),
            trainingCalories = training.roundToInt(),
            maintenanceCalories = roundTo10(maintenance),
            goalAdjustment = adjustment.roundToInt(),
            targetCalories = target,
            weeklyRateKg = rate,
            method = method,
        )
    }

    /**
     * Protein 1.8–2.2 g/kg (higher when dieting), fat ≥ 25 % of energy and ≥ 0.7 g/kg,
     * carbohydrate fills the rest, fibre 14 g per 1,000 kcal, water ≈ 35 ml/kg plus training.
     */
    fun macros(calories: Int, weightKg: Double, goal: GoalType, trainingDaysPerWeek: Int): MacroTargets {
        val proteinPerKg = when (goal) {
            GoalType.CUT -> 2.2
            GoalType.RECOMP -> 2.1
            GoalType.LEAN_BULK, GoalType.MAINTAIN -> 1.9
        }
        val protein = (weightKg * proteinPerKg).roundToInt()
        val fat = max(calories * 0.25 / 9.0, weightKg * 0.7).roundToInt()
        val carbs = max(0.0, (calories - protein * 4.0 - fat * 9.0) / 4.0).roundToInt()
        val fiber = (calories / 1000.0 * 14.0).roundToInt()
        val water = roundTo(weightKg * 35.0 + 500.0 * trainingDaysPerWeek / 7.0, 50)
        return MacroTargets(calories, protein, carbs, fat, fiber, water)
    }

    /** Never recommend intake below a conservative floor without professional supervision. */
    private fun safeFloor(sex: Sex, bmr: Double): Double = max(bmr, if (sex == Sex.MALE) 1500.0 else 1200.0)

    fun roundTo10(v: Double): Int = roundTo(v, 10)
    fun roundTo(v: Double, step: Int): Int = (v / step).roundToInt() * step
    private fun round2(v: Double) = (v * 100).roundToInt() / 100.0
}
