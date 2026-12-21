package com.myform.ai.domain.model

import com.myform.ai.domain.i18n.tr
import kotlinx.serialization.Serializable

@Serializable
enum class Sex(private val en: String, private val ar: String) {
    MALE("Male", "ذكر"), FEMALE("Female", "أنثى");

    val label: String get() = tr(en, ar)
}

/**
 * Lifestyle activity outside planned workouts. The factor multiplies BMR and already
 * includes the thermic effect of food. Planned training is added separately so the
 * same person is not counted twice when they log 4 gym days.
 */
@Serializable
enum class ActivityLevel(val factor: Double, private val en: String, private val ar: String) {
    SEDENTARY(1.25, "Sedentary – desk job, < 5,000 steps", "قليل الحركة – عمل مكتبي، أقل من 5,000 خطوة"),
    LIGHT(1.35, "Lightly active – 5,000–7,500 steps", "نشاط خفيف – 5,000 إلى 7,500 خطوة"),
    MODERATE(1.45, "Moderately active – 7,500–10,000 steps", "نشاط متوسط – 7,500 إلى 10,000 خطوة"),
    ACTIVE(1.55, "Active – 10,000–12,500 steps or physical job", "نشيط – 10,000 إلى 12,500 خطوة أو عمل بدني"),
    VERY_ACTIVE(1.7, "Very active – > 12,500 steps or heavy labour", "نشيط جدًا – أكثر من 12,500 خطوة أو عمل بدني شاق"),
    ;

    val label: String get() = tr(en, ar)
}

@Serializable
enum class Experience(private val en: String, private val ar: String) {
    BEGINNER("Beginner (< 1 year)", "مبتدئ (أقل من سنة)"),
    INTERMEDIATE("Intermediate (1–3 years)", "متوسط (1–3 سنوات)"),
    ADVANCED("Advanced (3+ years)", "متقدم (أكثر من 3 سنوات)"),
    ;

    val label: String get() = tr(en, ar)
}

@Serializable
enum class GoalType(private val en: String, private val ar: String) {
    LEAN_BULK("Build muscle (lean bulk)", "بناء عضل (تضخيم نظيف)"),
    RECOMP("Recomposition", "إعادة تشكيل الجسم"),
    MAINTAIN("Maintain", "المحافظة"),
    CUT("Lose fat", "خسارة دهون"),
    ;

    val label: String get() = tr(en, ar)
}

@Serializable
enum class TrainingLocation(private val en: String, private val ar: String) {
    COMMERCIAL_GYM("Commercial gym", "نادي رياضي"),
    HOME_DUMBBELLS("Home with dumbbells", "المنزل مع دمبلز"),
    HOME_BODYWEIGHT("Home, bodyweight", "المنزل بوزن الجسم"),
    ;

    val label: String get() = tr(en, ar)
}

@Serializable
enum class DietaryPreference(private val en: String, private val ar: String) {
    NONE("No preference", "بدون تفضيل"),
    VEGETARIAN("Vegetarian", "نباتي"),
    VEGAN("Vegan", "نباتي صرف"),
    PESCATARIAN("Pescatarian", "نباتي مع سمك"),
    HALAL("Halal", "حلال"),
    LACTOSE_FREE("Lactose-free", "بدون لاكتوز"),
    GLUTEN_FREE("Gluten-free", "بدون جلوتين"),
    ;

    val label: String get() = tr(en, ar)
}

@Serializable
enum class MuscleGroup(private val en: String, private val ar: String) {
    CHEST("Chest", "الصدر"),
    BACK("Back", "الظهر"),
    SHOULDERS("Shoulders", "الأكتاف"),
    BICEPS("Biceps", "البايسبس"),
    TRICEPS("Triceps", "الترايسبس"),
    FOREARMS("Forearms", "الساعد"),
    QUADRICEPS("Quadriceps", "الفخذ الأمامي"),
    HAMSTRINGS("Hamstrings", "الفخذ الخلفي"),
    GLUTES("Glutes", "المؤخرة (الألوية)"),
    CALVES("Calves", "السمانة"),
    ABDOMINALS("Abdominals", "البطن"),
    TRAPS("Traps", "الترابيس"),
    LOWER_BACK("Lower back", "أسفل الظهر"),
    FULL_BODY("Full body", "الجسم كامل"),
    ;

    val label: String get() = tr(en, ar)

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
enum class Equipment(private val en: String, private val ar: String, val defaultIncrementKg: Double) {
    BARBELL("Barbell", "بار حديد", 2.5),
    DUMBBELL("Dumbbells", "دمبلز", 2.0),
    CABLE("Cable", "كيبل", 2.5),
    MACHINE("Machine", "جهاز", 2.5),
    EZ_BAR("EZ bar", "بار EZ", 2.5),
    KETTLEBELL("Kettlebell", "كيتل بيل", 4.0),
    BODYWEIGHT("Bodyweight", "وزن الجسم", 0.0),
    BANDS("Bands", "أحبال مطاطية", 0.0),
    OTHER("Other", "أخرى", 2.5),
    ;

    val label: String get() = tr(en, ar)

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
enum class MealType(private val en: String, private val ar: String) {
    BREAKFAST("Breakfast", "الفطور"), LUNCH("Lunch", "الغداء"), DINNER("Dinner", "العشاء"), SNACK("Snacks", "وجبات خفيفة");

    val label: String get() = tr(en, ar)
}

@Serializable
enum class PhotoPose(private val en: String, private val ar: String) {
    FRONT("Front", "أمامي"), SIDE("Side", "جانبي"), BACK("Back", "خلفي");

    val label: String get() = tr(en, ar)
}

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
