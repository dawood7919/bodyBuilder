package com.myform.ai.domain.coach

import kotlinx.serialization.Serializable

/**
 * The structured view of the user's data that the coach may read. It is built by the app's
 * CoachContextBuilder from local data only. It deliberately contains no photos, no free-text
 * notes and no account identifiers; the user's name is included only if they allow it.
 */
@Serializable
data class CoachSnapshot(
    val epochDay: Long,
    val profile: ProfileSummary,
    val targets: TargetsSummary,
    val today: TodaySummary,
    val todayPlan: List<PlannedExercise> = emptyList(),
    val nextWorkoutName: String? = null,
    val recentSessions: List<SessionSummary> = emptyList(),
    val weight: WeightSummary = WeightSummary(),
    val calorieReview: String? = null,
    val calorieReviewSuggestedTarget: Int? = null,
    val exerciseTrends: List<ExerciseTrendSummary> = emptyList(),
    val volume: List<MuscleVolumeSummary> = emptyList(),
    val recovery: RecoverySummary? = null,
    val adherence: AdherenceSummary = AdherenceSummary(),
)

@Serializable
data class ProfileSummary(
    val name: String?,
    val sex: String,
    val ageYears: Int,
    val heightCm: Double,
    val weightKg: Double,
    val targetWeightKg: Double?,
    val experience: String,
    val goal: String,
    val trainingDaysPerWeek: Int,
    val location: String,
    val dietaryPreference: String,
)

@Serializable
data class TargetsSummary(
    val calories: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int,
    val waterMl: Int,
    val maintenanceEstimate: Int?,
    val source: String,
)

@Serializable
data class TodaySummary(
    val caloriesEaten: Int,
    val proteinEaten: Int,
    val carbsEaten: Int,
    val fatEaten: Int,
    val waterMl: Int,
    val scheduledWorkout: String?,
    val workoutCompleted: Boolean,
    val steps: Int?,
)

@Serializable
data class PlannedExercise(
    val name: String,
    val sets: Int,
    val repMin: Int,
    val repMax: Int,
    val recommendation: String,
    val explanation: String,
    val lastTime: String?,
)

@Serializable
data class SessionSummary(
    val epochDay: Long,
    val name: String,
    val durationMinutes: Int?,
    val workingSets: Int,
    val volumeKg: Double,
    val highlights: List<String> = emptyList(),
)

@Serializable
data class WeightSummary(
    val latestKg: Double? = null,
    val trendKg: Double? = null,
    val weeklyRateKg: Double? = null,
    val change28DaysKg: Double? = null,
    val waistChange28DaysCm: Double? = null,
    val weighInsLast28Days: Int = 0,
)

@Serializable
data class ExerciseTrendSummary(
    val name: String,
    val status: String,
    val changePercent: Double?,
    val explanation: String,
    val lastSession: String?,
)

@Serializable
data class MuscleVolumeSummary(val muscle: String, val hardSets: Double, val minRecommended: Int, val maxRecommended: Int)

@Serializable
data class RecoverySummary(val score: Int?, val label: String, val tips: List<String>, val sleepHours: Double?)

@Serializable
data class AdherenceSummary(
    val workoutsLast28Days: Int = 0,
    val plannedLast28Days: Int = 0,
    val nutritionLoggedDaysLast14: Int = 0,
    val proteinTargetHitDaysLast14: Int = 0,
)
