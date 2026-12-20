package com.myform.ai.domain.coach

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
enum class CoachIntent {
    TODAY_WORKOUT, WEIGHT_TODAY, CALORIES, PROTEIN, PROGRESS_REVIEW, FAT_GAIN, PLATEAU, NEW_PROGRAM,
    RECOVERY, TECHNIQUE, GREETING, UNKNOWN,
}

@Serializable
data class TechniqueInfo(
    val name: String,
    val steps: List<String>,
    val breathing: String,
    val mistakes: List<String>,
    val safety: List<String>,
)

/** Lets the offline coach look up exercise knowledge without depending on the database. */
interface ExerciseKnowledge {
    fun technique(query: String): TechniqueInfo?
    /** Best exercise-name match inside free text, or null. */
    fun findExerciseName(text: String): String?
}

@Serializable
data class CoachReply(val text: String, val intent: CoachIntent)

/**
 * Rule-based coach used when the AI backend is not configured or unreachable. Every answer is
 * computed from the user's own data through the same engines the rest of the app uses.
 */
class OfflineCoach(private val knowledge: ExerciseKnowledge) {

    fun detectIntent(q: String): CoachIntent {
        val s = q.lowercase()
        fun has(vararg words: String) = words.any { s.contains(it) }
        return when {
            has("technique", "how do i do", "how to do", "how to perform", "form for", "proper form", "explain the") -> CoachIntent.TECHNIQUE
            has("plateau", "not increasing", "stuck", "stalled", "not progressing", "why am i not") -> CoachIntent.PLATEAU
            has("weight should", "how heavy", "what weight", "how much weight", "which weight") -> CoachIntent.WEIGHT_TODAY
            has("new program", "create a", "12-week", "12 week", "new plan", "change my program", "program") -> CoachIntent.NEW_PROGRAM
            has("fat", "too much weight", "gaining too") -> CoachIntent.FAT_GAIN
            has("protein") -> CoachIntent.PROTEIN
            has("calorie", "kcal", "eat more", "eat less", "increase my food", "diet") -> CoachIntent.CALORIES
            has("analy", "progress", "last four weeks", "last 4 weeks", "how am i doing", "review") -> CoachIntent.PROGRESS_REVIEW
            has("sleep", "sore", "tired", "recover", "rest day") -> CoachIntent.RECOVERY
            has("train today", "workout today", "what should i train", "today's workout", "what's today") -> CoachIntent.TODAY_WORKOUT
            has("hello", "hi ", "hey", "salam") || s.trim() in setOf("hi", "hey") -> CoachIntent.GREETING
            else -> CoachIntent.UNKNOWN
        }
    }

    fun answer(question: String, snap: CoachSnapshot): CoachReply {
        val intent = detectIntent(question)
        val text = when (intent) {
            CoachIntent.TODAY_WORKOUT -> today(snap)
            CoachIntent.WEIGHT_TODAY -> weights(question, snap)
            CoachIntent.CALORIES -> calories(snap)
            CoachIntent.PROTEIN -> protein(snap)
            CoachIntent.PROGRESS_REVIEW -> review(snap)
            CoachIntent.FAT_GAIN -> fatGain(snap)
            CoachIntent.PLATEAU -> plateau(question, snap)
            CoachIntent.NEW_PROGRAM -> program(snap)
            CoachIntent.RECOVERY -> recovery(snap)
            CoachIntent.TECHNIQUE -> technique(question)
            CoachIntent.GREETING -> "Hi${snap.profile.name?.let { " $it" } ?: ""}! " + today(snap)
            CoachIntent.UNKNOWN -> help()
        }
        return CoachReply(text, intent)
    }

    private fun today(s: CoachSnapshot): String {
        val w = s.today.scheduledWorkout
        if (w == null) {
            val next = s.nextWorkoutName?.let { " Next up: $it." } ?: ""
            return "Today is a rest day in your plan. Light activity (a walk, mobility) helps recovery; " +
                "hit your protein target of ${s.targets.proteinG} g.$next"
        }
        if (s.today.workoutCompleted) return "You already finished $w today. Nice work — now eat and sleep well so it pays off."
        val lines = s.todayPlan.joinToString("\n") { "• ${it.name}: ${it.sets} × ${it.repMin}–${it.repMax} — ${it.recommendation}" }
        val readiness = s.recovery?.let { r -> r.score?.let { "\nReadiness ${it}/100 (${r.label})." } ?: "" } ?: ""
        return "Today: $w.\n$lines$readiness\nOpen the Workout tab to start; every set is saved as you go."
    }

    private fun weights(q: String, s: CoachSnapshot): String {
        val name = knowledge.findExerciseName(q)
        val match = name?.let { n -> s.todayPlan.firstOrNull { it.name.equals(n, true) } }
        if (match != null) return "${match.name}: ${match.recommendation}.\n${match.explanation}"
        if (s.todayPlan.isEmpty()) {
            return "There is no workout scheduled today, so I have no recommendation to give. Recommendations come from your " +
                "logged sets: the app never guesses a weight you have not lifted."
        }
        return "Based on your last sessions:\n" + s.todayPlan.joinToString("\n") { "• ${it.name}: ${it.recommendation}" } +
            "\nRule of thumb: when every set reaches the top of the rep range with 1–2 reps in reserve, add the smallest increment."
    }

    private fun calories(s: CoachSnapshot): String {
        val base = "Your target is ${s.targets.calories} kcal (${s.targets.source.lowercase()}). " +
            "Today: ${s.today.caloriesEaten} kcal eaten, ${s.targets.calories - s.today.caloriesEaten} remaining."
        val review = s.calorieReview ?: "I need a few weeks of weigh-ins and food logs before suggesting a change."
        return "$base\n$review\nCalorie targets are estimates; your weight trend over weeks is what tells us the truth."
    }

    private fun protein(s: CoachSnapshot): String {
        val left = s.targets.proteinG - s.today.proteinEaten
        val hit = s.adherence.proteinTargetHitDaysLast14
        return "Protein target: ${s.targets.proteinG} g (≈ ${(s.targets.proteinG / s.profile.weightKg * 10).roundToInt() / 10.0} g/kg). " +
            "Eaten today: ${s.today.proteinEaten} g, " + (if (left > 0) "$left g to go — spread it over 3–5 meals of 25–40 g." else "target reached.") +
            "\nYou hit it on $hit of the last 14 days."
    }

    private fun review(s: CoachSnapshot): String {
        val sb = StringBuilder("Last 4 weeks:\n")
        val a = s.adherence
        sb.append("• Workouts: ${a.workoutsLast28Days} of ${a.plannedLast28Days} planned")
        if (a.plannedLast28Days > 0) sb.append(" (${a.workoutsLast28Days * 100 / a.plannedLast28Days} %)")
        sb.append('\n')
        s.weight.change28DaysKg?.let { sb.append("• Weight trend: ${"%+.1f".format(it)} kg") }
        s.weight.weeklyRateKg?.let { sb.append(" (${"%+.2f".format(it)} kg/week)") }
        if (s.weight.change28DaysKg != null) sb.append('\n')
        s.weight.waistChange28DaysCm?.let { sb.append("• Waist: ${"%+.1f".format(it)} cm\n") }
        sb.append("• Nutrition logged on ${a.nutritionLoggedDaysLast14} of 14 days; protein target hit on ${a.proteinTargetHitDaysLast14}.\n")
        val improving = s.exerciseTrends.filter { it.status == "IMPROVING" }
        val stalled = s.exerciseTrends.filter { it.status == "STALLED" || it.status == "POSSIBLE_FATIGUE" }
        if (improving.isNotEmpty()) sb.append("• Getting stronger: ${improving.joinToString { it.name }}\n")
        if (stalled.isNotEmpty()) sb.append("• Needs attention: ${stalled.joinToString { "${it.name} (${it.status.lowercase().replace('_', ' ')})" }}\n")
        val low = s.volume.filter { it.hardSets < it.minRecommended }
        if (low.isNotEmpty()) sb.append("• Low weekly volume: ${low.joinToString { "${it.muscle} ${"%.0f".format(it.hardSets)}/${it.minRecommended} sets" }}\n")
        sb.append(
            when {
                a.plannedLast28Days > 0 && a.workoutsLast28Days * 4 < a.plannedLast28Days * 3 ->
                    "Biggest lever: consistency. Aim to complete every planned session before changing anything else."
                a.nutritionLoggedDaysLast14 < 10 -> "Biggest lever: log food on more days so calorie advice can be trusted."
                stalled.isNotEmpty() -> "Biggest lever: fix the stalled lifts — see the advice on each in Strength analytics."
                else -> "You are on track. Keep the plan and keep logging."
            },
        )
        return sb.toString()
    }

    private fun fatGain(s: CoachSnapshot): String {
        val rate = s.weight.weeklyRateKg ?: return "I need at least two weeks of weigh-ins to judge that. Weigh in every morning after the toilet, before food."
        val pct = rate / s.profile.weightKg * 100
        val waist = s.weight.waistChange28DaysCm
        val verdict = when {
            pct > 0.5 -> "You are gaining ${"%.2f".format(rate)} kg/week (${"%.1f".format(pct)} % of body weight). For a natural lifter that is faster than muscle can be built, so part of it is likely fat."
            pct > 0.0 -> "You are gaining ${"%.2f".format(rate)} kg/week (${"%.1f".format(pct)} %/week), within the lean-bulk range."
            else -> "Your weight trend is not rising (${"%+.2f".format(rate)} kg/week), so fat gain is not the issue."
        }
        val waistText = when {
            waist == null -> " Log your waist weekly — it is the best home indicator of fat gain."
            waist > 1.5 -> " Your waist grew ${"%.1f".format(waist)} cm in 4 weeks, which supports reducing calories slightly."
            else -> " Waist change over 4 weeks is ${"%+.1f".format(waist)} cm, which is reassuring."
        }
        return verdict + waistText + (s.calorieReview?.let { "\n$it" } ?: "")
    }

    private fun plateau(q: String, s: CoachSnapshot): String {
        val name = knowledge.findExerciseName(q)
        val trend = name?.let { n -> s.exerciseTrends.firstOrNull { it.name.equals(n, true) } }
        val checklist = "Common causes, in order: (1) not enough sleep or food, (2) inconsistent attendance, (3) reps not " +
            "pushed close enough to failure, (4) technique or range-of-motion changes between sessions, (5) too little or too much volume."
        if (trend != null) {
            return "${trend.name}: ${trend.status.lowercase().replace('_', ' ')}" +
                (trend.changePercent?.let { " (${"%+.1f".format(it)} % e1RM since you started)" } ?: "") + ". ${trend.explanation}\n" +
                (trend.lastSession?.let { "Last session: $it.\n" } ?: "") + checklist
        }
        val stalled = s.exerciseTrends.filter { it.status == "STALLED" }
        return if (stalled.isEmpty()) {
            "None of your lifts meet the plateau rule (no e1RM gain across 3+ sessions over 3+ weeks). One weak session is normal variation.\n$checklist"
        } else {
            "Stalled lifts: ${stalled.joinToString { it.name }}.\n$checklist"
        }
    }

    private fun program(s: CoachSnapshot): String =
        "Offline, I can rebuild your plan from the proven 4-day Upper/Lower template adapted to your experience " +
            "(${s.profile.experience.lowercase()}) and equipment. Use Workout → Programs → Generate. " +
            "With the AI coach connected I can also design a custom 12-week block around your weak points."

    private fun recovery(s: CoachSnapshot): String {
        val r = s.recovery ?: return "Log today's sleep, energy and soreness (Home → Recovery) and I'll tell you how hard to train."
        return "Readiness: ${r.score ?: "–"}/100 — ${r.label}.\n" + r.tips.joinToString("\n") { "• $it" }
    }

    private fun technique(q: String): String {
        val info = knowledge.technique(q)
            ?: return "Tell me which exercise (for example \"how do I do incline dumbbell press\") and I'll walk you through it. " +
                "Each exercise page in the library also has images, steps, mistakes and safety notes."
        return buildString {
            append("${info.name}\n")
            info.steps.forEachIndexed { i, st -> append("${i + 1}. $st\n") }
            append("Breathing: ${info.breathing}\n")
            if (info.mistakes.isNotEmpty()) append("Avoid: ${info.mistakes.joinToString("; ")}\n")
            if (info.safety.isNotEmpty()) append("Safety: ${info.safety.joinToString("; ")}")
        }.trim()
    }

    private fun help() =
        "I'm running in offline mode, so I answer from your logged data. Try: \"What should I train today?\", " +
            "\"What weight should I use?\", \"Should I increase my calories?\", \"Analyze my last four weeks\", " +
            "\"Am I gaining too much fat?\", \"Why is my bench stuck?\" or \"How do I do a Romanian deadlift?\"."
}
