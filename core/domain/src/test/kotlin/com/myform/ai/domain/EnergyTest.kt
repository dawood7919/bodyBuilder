package com.myform.ai.domain

import com.myform.ai.domain.energy.AdaptiveTdeeEngine
import com.myform.ai.domain.energy.CalorieAdjustment
import com.myform.ai.domain.energy.DailyIntake
import com.myform.ai.domain.energy.EnergyCalculator
import com.myform.ai.domain.energy.EnergyInput
import com.myform.ai.domain.energy.WeightPoint
import com.myform.ai.domain.energy.WeightTrend
import com.myform.ai.domain.model.ActivityLevel
import com.myform.ai.domain.model.Experience
import com.myform.ai.domain.model.GoalType
import com.myform.ai.domain.model.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EnergyTest {

    private val owner = EnergyInput(
        sex = Sex.MALE, ageYears = 28, heightCm = 167.0, weightKg = 67.5,
        activityLevel = ActivityLevel.MODERATE, trainingDaysPerWeek = 4,
        goal = GoalType.LEAN_BULK, experience = Experience.BEGINNER,
    )

    @Test
    fun mifflinStJeorMatchesHandCalculation() {
        // 10×67.5 + 6.25×167 − 5×28 + 5 = 1583.75
        assertEquals(1583.75, EnergyCalculator.bmrMifflinStJeor(Sex.MALE, 28, 167.0, 67.5), 0.001)
        // Female: same body − 161 instead of + 5.
        assertEquals(1417.75, EnergyCalculator.bmrMifflinStJeor(Sex.FEMALE, 28, 167.0, 67.5), 0.001)
    }

    @Test
    fun leanBulkAddsAModestSurplus() {
        val e = EnergyCalculator.estimate(owner)
        assertEquals(1584, e.bmr)
        // Beginner lean bulk: 0.3 % BW/week ≈ 0.2 kg → ≈ 220 kcal/day surplus.
        assertEquals(0.2, e.weeklyRateKg, 0.001)
        assertTrue(e.goalAdjustment in 200..240)
        assertTrue("target ${e.targetCalories}", e.targetCalories in 2450..2650)
        assertEquals(0, e.targetCalories % 10)
    }

    @Test
    fun stepsReplaceTheLifestyleFactor() {
        val few = EnergyCalculator.estimate(owner.copy(averageDailySteps = 3000))
        val many = EnergyCalculator.estimate(owner.copy(averageDailySteps = 12000))
        assertTrue(many.maintenanceCalories - few.maintenanceCalories in 280..330)
    }

    @Test
    fun cutNeverGoesBelowSafeFloor() {
        val e = EnergyCalculator.estimate(owner.copy(goal = GoalType.CUT, weeklyRateKg = -2.0, activityLevel = ActivityLevel.SEDENTARY, trainingDaysPerWeek = 0))
        assertTrue(e.targetCalories >= 1584)
    }

    @Test
    fun macrosAddUpToCalories() {
        val m = EnergyCalculator.macros(2550, 67.5, GoalType.LEAN_BULK, 4)
        assertEquals(128, m.proteinG) // 1.9 g/kg
        val kcal = m.proteinG * 4 + m.carbsG * 4 + m.fatG * 9
        assertTrue("macro kcal $kcal", kotlin.math.abs(kcal - 2550) <= 10)
        assertTrue(m.fatG * 9 >= 2550 * 0.24)
        assertEquals(0, m.waterMl % 50)
    }

    @Test
    fun trendIgnoresASingleSpike() {
        val pts = (0L until 14L).map { WeightPoint(it, 67.5) } + WeightPoint(14, 69.5)
        val trend = WeightTrend.smooth(pts).last().trendKg
        assertTrue("trend $trend", trend < 67.8)
    }

    @Test
    fun slopeRecoversLinearGain() {
        val pts = (0L until 21L).map { WeightPoint(it, 67.0 + it * 0.03) }
        assertEquals(0.21, WeightTrend.weeklyRateKg(pts, 20)!!, 0.001)
    }

    @Test
    fun adaptiveEngineRefusesWithTooLittleData() {
        val r = AdaptiveTdeeEngine.review(
            today = 30, currentTarget = 2550, goal = GoalType.LEAN_BULK, desiredWeeklyRateKg = 0.2,
            weights = listOf(WeightPoint(29, 67.0), WeightPoint(30, 70.0)),
            intake = (10L..30L).map { DailyIntake(it, 2550, true) },
        )
        assertTrue(r is CalorieAdjustment.InsufficientData)
    }

    @Test
    fun adaptiveEngineLowersTargetWhenGainingTooFast() {
        // Gaining 0.5 kg/week at 2,800 kcal while the goal is 0.2 kg/week.
        val weights = (10L..30L).map { WeightPoint(it, 67.0 + (it - 10) * 0.5 / 7.0) }
        val r = AdaptiveTdeeEngine.review(30, 2800, GoalType.LEAN_BULK, 0.2, weights, (10L..30L).map { DailyIntake(it, 2800, true) })
        assertTrue(r is CalorieAdjustment.Change)
        r as CalorieAdjustment.Change
        assertEquals(-150, r.delta) // capped
        assertEquals(2650, r.newCalories)
        // Observed maintenance ≈ 2800 − 0.0714×7700 ≈ 2250.
        assertTrue(r.estimatedTdee in 2200..2300)
    }

    @Test
    fun adaptiveEngineKeepsTargetWhenOnTrack() {
        val weights = (10L..30L).map { WeightPoint(it, 67.0 + (it - 10) * 0.2 / 7.0) }
        val r = AdaptiveTdeeEngine.review(30, 2550, GoalType.LEAN_BULK, 0.2, weights, (10L..30L).map { DailyIntake(it, 2550, true) })
        assertTrue(r is CalorieAdjustment.Keep)
    }
}
