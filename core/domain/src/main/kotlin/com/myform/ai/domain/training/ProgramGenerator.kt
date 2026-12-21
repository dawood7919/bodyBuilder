package com.myform.ai.domain.training

import com.myform.ai.domain.i18n.tr
import com.myform.ai.domain.model.Experience
import com.myform.ai.domain.model.TrainingLocation
import kotlinx.serialization.Serializable

@Serializable
data class SlotTemplate(
    val exerciseId: String,
    val sets: Int,
    val repMin: Int,
    val repMax: Int,
    val restSeconds: Int,
    val targetRir: Int = 2,
)

@Serializable
data class DayTemplate(
    val name: String,
    val focus: String,
    /** ISO day of week, 1 = Monday. */
    val weekday: Int,
    val slots: List<SlotTemplate>,
)

@Serializable
data class ProgramTemplate(
    val name: String,
    val description: String,
    val splitType: String,
    val weeks: Int,
    val days: List<DayTemplate>,
)

/**
 * Builds the starting program. Exercise ids refer to the bundled public-domain catalog
 * (free-exercise-db). The default is the 4-day Upper/Lower split from the brief:
 * Upper A (Mon), Lower A (Tue), rest (Wed), Upper B (Thu), Lower B (Fri), rest/light (Sat, Sun).
 */
object ProgramGenerator {

    // Commercial gym → home dumbbell substitutions, used when the user trains at home.
    private val homeDumbbellSwap = mapOf(
        "Barbell_Bench_Press_-_Medium_Grip" to "Dumbbell_Bench_Press",
        "Seated_Cable_Rows" to "One-Arm_Dumbbell_Row",
        "Wide-Grip_Lat_Pulldown" to "Pullups",
        "Close-Grip_Front_Lat_Pulldown" to "Chin-Up",
        "Triceps_Pushdown" to "Standing_Dumbbell_Triceps_Extension",
        "Barbell_Squat" to "Goblet_Squat",
        "Leg_Press" to "Split_Squat_with_Dumbbells",
        "Lying_Leg_Curls" to "Romanian_Deadlift",
        "Seated_Leg_Curl" to "Romanian_Deadlift",
        "Leg_Extensions" to "Dumbbell_Step_Ups",
        "Cable_Crunch" to "Russian_Twist",
        "Face_Pull" to "Bent_Over_Dumbbell_Rear_Delt_Raise_With_Head_On_Bench",
        "Cable_Crossover" to "Dumbbell_Flyes",
        "Barbell_Hip_Thrust" to "Barbell_Glute_Bridge",
        "Seated_Calf_Raise" to "Standing_Calf_Raises",
    )

    fun upperLower(experience: Experience, location: TrainingLocation = TrainingLocation.COMMERCIAL_GYM): ProgramTemplate {
        // Beginners: 3 sets on compounds, 2 on isolation, 2–3 reps in reserve.
        val c = if (experience == Experience.BEGINNER) 3 else 4
        val i = if (experience == Experience.BEGINNER) 2 else 3
        val rir = if (experience == Experience.BEGINNER) 2 else 1
        val days = listOf(
            DayTemplate(
                tr("Upper Body A", "الجزء العلوي A"), tr("Chest, back, shoulders, arms – horizontal emphasis", "الصدر، الظهر، الأكتاف، الذراعان – تركيز أفقي"), 1,
                listOf(
                    SlotTemplate("Barbell_Bench_Press_-_Medium_Grip", c, 6, 10, 150, rir + 1),
                    SlotTemplate("Seated_Cable_Rows", c, 8, 12, 120, rir),
                    SlotTemplate("Dumbbell_Shoulder_Press", 3, 8, 12, 120, rir),
                    SlotTemplate("Wide-Grip_Lat_Pulldown", 3, 8, 12, 120, rir),
                    SlotTemplate("Side_Lateral_Raise", 3, 12, 15, 75, rir),
                    SlotTemplate("Barbell_Curl", i, 8, 12, 75, rir),
                    SlotTemplate("Triceps_Pushdown", i, 10, 12, 75, rir),
                ),
            ),
            DayTemplate(
                tr("Lower Body A", "الجزء السفلي A"), tr("Quad-dominant squat pattern, hamstrings, calves, core", "نمط السكوات مع تركيز على الفخذ الأمامي، الخلفيات، السمانة، والبطن"), 2,
                listOf(
                    SlotTemplate("Barbell_Squat", c, 6, 10, 180, rir + 1),
                    SlotTemplate("Romanian_Deadlift", 3, 8, 10, 150, rir + 1),
                    SlotTemplate("Leg_Press", 2, 10, 12, 120, rir),
                    SlotTemplate("Lying_Leg_Curls", 3, 10, 12, 90, rir),
                    SlotTemplate("Standing_Calf_Raises", 3, 10, 15, 75, rir),
                    SlotTemplate("Cable_Crunch", 3, 10, 15, 60, rir),
                ),
            ),
            DayTemplate(
                tr("Upper Body B", "الجزء العلوي B"), tr("Upper chest, back width, rear delts, arms – vertical emphasis", "أعلى الصدر، عرض الظهر، الكتف الخلفي، الذراعان – تركيز رأسي"), 4,
                listOf(
                    SlotTemplate("Incline_Dumbbell_Press", c, 8, 12, 120, rir),
                    SlotTemplate("Close-Grip_Front_Lat_Pulldown", c, 8, 12, 120, rir),
                    SlotTemplate("One-Arm_Dumbbell_Row", 3, 8, 12, 90, rir),
                    SlotTemplate("Cable_Crossover", 2, 12, 15, 75, rir),
                    SlotTemplate("Face_Pull", 3, 12, 15, 60, rir),
                    SlotTemplate("Side_Lateral_Raise", 2, 12, 15, 60, rir),
                    SlotTemplate("Hammer_Curls", i, 10, 12, 60, rir),
                    SlotTemplate("Standing_Dumbbell_Triceps_Extension", i, 10, 12, 60, rir),
                ),
            ),
            DayTemplate(
                tr("Lower Body B", "الجزء السفلي B"), tr("Hip-dominant hinge and glutes, single-leg work, core", "حركات الورك والمؤخرة، تمارين الرجل الواحدة، والبطن"), 5,
                listOf(
                    SlotTemplate("Barbell_Hip_Thrust", c, 8, 12, 120, rir),
                    SlotTemplate("Leg_Press", 3, 10, 12, 120, rir),
                    SlotTemplate("Dumbbell_Lunges", 2, 10, 12, 90, rir),
                    SlotTemplate("Seated_Leg_Curl", 3, 10, 12, 90, rir),
                    SlotTemplate("Leg_Extensions", 2, 12, 15, 75, rir),
                    SlotTemplate("Seated_Calf_Raise", 3, 12, 15, 60, rir),
                    SlotTemplate("Hanging_Leg_Raise", 3, 8, 12, 60, rir),
                ),
            ),
        )
        val adapted = when (location) {
            TrainingLocation.COMMERCIAL_GYM -> days
            TrainingLocation.HOME_DUMBBELLS, TrainingLocation.HOME_BODYWEIGHT -> days.map { d ->
                d.copy(slots = d.slots.map { s -> homeDumbbellSwap[s.exerciseId]?.let { s.copy(exerciseId = it) } ?: s }.distinctBy { it.exerciseId })
            }
        }
        return ProgramTemplate(
            name = tr("Upper / Lower – 4 days", "علوي / سفلي – 4 أيام"),
            description = tr("Each muscle trained twice a week with moderate volume, double progression and 1–3 reps in reserve. ", "كل عضلة تُمرَّن مرتين أسبوعيًا بحجم معتدل، وتقدّم مزدوج (تكرارات ثم وزن)، مع 1–3 تكرارات في الاحتياط. ") +
                tr("Suited to natural lifters building an athletic, proportionate physique: extra shoulder, upper-chest and ", "مناسب للرياضي الطبيعي الذي يبني جسمًا رياضيًا متناسقًا: تمارين إضافية للأكتاف وأعلى الصدر ") +
                tr("back-width work for a wider frame.", "وعرض الظهر لإطار أعرض."),
            splitType = "UPPER_LOWER",
            weeks = 12,
            days = adapted,
        )
    }

    /** All exercise ids the default templates can reference, for seeding checks. */
    fun referencedExerciseIds(): Set<String> =
        upperLower(Experience.BEGINNER).days.flatMap { d -> d.slots.map { it.exerciseId } }.toSet() + homeDumbbellSwap.values
}
