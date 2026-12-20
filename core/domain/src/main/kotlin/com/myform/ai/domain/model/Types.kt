package com.myform.ai.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class Sex { MALE, FEMALE }

/**
 * Lifestyle activity outside planned workouts. The factor multiplies BMR and already
 * includes the thermic effect of food. Planned training is added separately so the
 * same person is not counted twice when they log 4 gym days.
 */
@Serializable
enum class ActivityLevel(val factor: Double, val label: String) {
    SEDENTARY(1.25, "Sedentary – desk job, < 5,000 steps"),
    LIGHT(1.35, "Lightly active – 5,000–7,500 steps"),
    MODERATE(1.45, "Moderately active – 7,500–10,000 steps"),
    ACTIVE(1.55, "Active – 10,000–12,500 steps or physical job"),
    VERY_ACTIVE(1.7, "Very active – > 12,500 steps or heavy labour"),
}

@Serializable
enum class Experience(val label: String) {
    BEGINNER("Beginner (< 1 year)"),
    INTERMEDIATE("Intermediate (1–3 years)"),
    ADVANCED("Advanced (3+ years)"),
}

@Serializable
enum class GoalType(val label: String) {
    LEAN_BULK("Build muscle (lean bulk)"),
    RECOMP("Recomposition"),
    MAINTAIN("Maintain"),
    CUT("Lose fat"),
}

@Serializable
enum class TrainingLocation { COMMERCIAL_GYM, HOME_DUMBBELLS, HOME_BODYWEIGHT }

@Serializable
enum class DietaryPreference { NONE, VEGETARIAN, VEGAN, PESCATARIAN, HALAL, LACTOSE_FREE, GLUTEN_FREE }

@Serializable
enum class MuscleGroup(val label: String) {
    CHEST("Chest"),
    BACK("Back"),
    SHOULDERS("Shoulders"),
    BICEPS("Biceps"),
    TRICEPS("Triceps"),
    FOREARMS("Forearms"),
    QUADRICEPS("Quadriceps"),
    HAMSTRINGS("Hamstrings"),
    GLUTES("Glutes"),
    CALVES("Calves"),
    ABDOMINALS("Abdominals"),
    TRAPS("Traps"),
    LOWER_BACK("Lower back"),
    FULL_BODY("Full body"),
    ;

    companion object {
        /** Maps the vocabulary of the bundled exercise dataset onto app muscle groups. */
        fun fromDataset(name: String): MuscleGroup = when (name.lowercase().trim()) {
            "chest" -> CHEST
            "lats", "middle back" -> BACK
            "lower back" -> LOWER_BACK
            "shoulders" -> SHOULDERS
            "biceps" -> BICEPS
            "triceps" -> TRICEPS
            "forearms" -> FOREARMS
            "quadriceps" -> QUADRICEPS
            "hamstrings" -> HAMSTRINGS
            "glutes", "abductors", "adductors" -> GLUTES
            "calves" -> CALVES
            "abdominals" -> ABDOMINALS
            "traps", "neck" -> TRAPS
            else -> FULL_BODY
        }
    }
}

@Serializable
enum class Equipment(val label: String, val defaultIncrementKg: Double) {
    BARBELL("Barbell", 2.5),
    DUMBBELL("Dumbbells", 2.0),
    CABLE("Cable", 2.5),
    MACHINE("Machine", 2.5),
    EZ_BAR("EZ bar", 2.5),
    KETTLEBELL("Kettlebell", 4.0),
    BODYWEIGHT("Bodyweight", 0.0),
    BANDS("Bands", 0.0),
    OTHER("Other", 2.5),
    ;

    companion object {
        fun fromDataset(name: String?): Equipment = when (name?.lowercase()?.trim()) {
            "barbell" -> BARBELL
            "dumbbell" -> DUMBBELL
            "cable" -> CABLE
            "machine" -> MACHINE
            "e-z curl bar" -> EZ_BAR
            "kettlebells" -> KETTLEBELL
            "body only", null -> BODYWEIGHT
            "bands" -> BANDS
            else -> OTHER
        }
    }
}

@Serializable
enum class MealType(val label: String) { BREAKFAST("Breakfast"), LUNCH("Lunch"), DINNER("Dinner"), SNACK("Snacks") }

@Serializable
enum class PhotoPose(val label: String) { FRONT("Front"), SIDE("Side"), BACK("Back") }

/** One performed set as the engines see it. Weight is total external load in kg (0 for bodyweight). */
@Serializable
data class SetRecord(
    val weightKg: Double,
    val reps: Int,
    val rir: Int? = null,
    val isWarmup: Boolean = false,
    val completed: Boolean = true,
)

/** All working sets one exercise received in one session. */
@Serializable
data class SessionPerformance(
    val epochDay: Long,
    val sets: List<SetRecord>,
) {
    val workingSets: List<SetRecord> get() = sets.filter { it.completed && !it.isWarmup && it.reps > 0 }
}
