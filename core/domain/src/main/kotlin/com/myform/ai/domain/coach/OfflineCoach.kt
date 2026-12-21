package com.myform.ai.domain.coach

import com.myform.ai.domain.i18n.tr
import com.myform.ai.domain.model.Experience
import com.myform.ai.domain.training.TrendStatus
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
        val s = normalizeArabic(q.lowercase())
        fun has(vararg words: String) = words.any { s.contains(normalizeArabic(it)) }
        return when {
            has("technique", "how do i do", "how to do", "how to perform", "form for", "proper form", "explain the",
                "كيف أؤدي", "كيف اؤدي", "طريقة اداء", "طريقة أداء", "كيف اسوي", "ازاي اعمل", "ازاي العب", "الاداء الصحيح", "اشرح", "شرح تمرين", "تكنيك") -> CoachIntent.TECHNIQUE
            has("plateau", "not increasing", "stuck", "stalled", "not progressing", "why am i not",
                "ما يزيد", "ما يزيد", "مش بيزيد", "مش بزيد", "متوقف", "واقف", "ثابت ما", "ليش ما", "ليه مش", "ما اتقدم", "مش بتقدم") -> CoachIntent.PLATEAU
            has("weight should", "how heavy", "what weight", "how much weight", "which weight",
                "اي وزن", "كم وزن", "كام كيلو", "كم كيلو", "وزن استخدم", "الوزن المناسب", "ايش الوزن", "وزن ارفع") -> CoachIntent.WEIGHT_TODAY
            has("new program", "create a", "12-week", "12 week", "new plan", "change my program", "program", "برنامج", "خطة تمرين", "جدول تمرين") -> CoachIntent.NEW_PROGRAM
            has("fat", "too much weight", "gaining too", "دهون", "كرش", "سمنه", "تخنت") -> CoachIntent.FAT_GAIN
            has("protein", "بروتين") -> CoachIntent.PROTEIN
            has("calorie", "kcal", "eat more", "eat less", "increase my food", "diet", "سعرات", "سعره", "كالوري", "اكل اكثر", "اكل اقل", "دايت", "رجيم") -> CoachIntent.CALORIES
            has("analy", "progress", "last four weeks", "last 4 weeks", "how am i doing", "review", "حلل", "تحليل", "تقدم", "اخر اربع", "اخر 4", "مراجعه", "مستواي") -> CoachIntent.PROGRESS_REVIEW
            has("sleep", "sore", "tired", "recover", "rest day", "نوم", "الم", "تعبان", "مرهق", "تعافي", "يوم راحه") -> CoachIntent.RECOVERY
            has("train today", "workout today", "what should i train", "today's workout", "what's today",
                "اتمرن اليوم", "تمرين اليوم", "ايش اتمرن", "وش اتمرن", "اتمرن ايه", "تمرين النهارده", "العب ايه", "ماذا اتمرن") -> CoachIntent.TODAY_WORKOUT
            has("hello", "hi ", "hey", "salam", "مرحبا", "السلام", "اهلا", "هلا") || s.trim() in setOf("hi", "hey") -> CoachIntent.GREETING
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
            CoachIntent.GREETING -> tr("Hi${snap.profile.name?.let { " $it" } ?: ""}! ", "أهلًا${snap.profile.name?.let { " $it" } ?: ""}! ") + today(snap)
            CoachIntent.UNKNOWN -> help()
        }
        return CoachReply(text, intent)
    }

    private fun trendLabel(status: String) = runCatching { TrendStatus.valueOf(status).label }.getOrElse { status.lowercase().replace('_', ' ') }

    private fun sourceLabel(source: String) = when (source) {
        "CALCULATED" -> tr("estimated", "تقديري")
        "ADAPTIVE" -> tr("adapted to your weight trend", "معدّل حسب اتجاه وزنك")
        "MANUAL" -> tr("set by you", "حددته بنفسك")
        else -> tr("not set", "غير محدد")
    }

    private fun today(s: CoachSnapshot): String {
        val w = s.today.scheduledWorkout
        if (w == null) {
            val next = s.nextWorkoutName?.let { tr(" Next up: $it.", " التمرين القادم: $it.") } ?: ""
            return tr(
                "Today is a rest day in your plan. Light activity (a walk, mobility) helps recovery; hit your protein target of ${s.targets.proteinG} g.$next",
                "اليوم يوم راحة في خطتك. نشاط خفيف (مشي، تمارين مرونة) يساعد التعافي؛ واحرص على هدف البروتين ${s.targets.proteinG} جم.$next",
            )
        }
        if (s.today.workoutCompleted) return tr(
            "You already finished $w today. Nice work — now eat and sleep well so it pays off.",
            "أنهيت $w اليوم. عمل ممتاز — الآن كُل جيدًا ونم جيدًا حتى يؤتي ثماره.",
        )
        val lines = s.todayPlan.joinToString("\n") { "• ${it.name}: ${it.sets} × ${it.repMin}–${it.repMax} — ${it.recommendation}" }
        val readiness = s.recovery?.let { r -> r.score?.let { tr("\nReadiness ${it}/100 (${r.label}).", "\nالجاهزية ${it}/100 (${r.label}).") } ?: "" } ?: ""
        return tr(
            "Today: $w.\n$lines$readiness\nOpen the Workout tab to start; every set is saved as you go.",
            "اليوم: $w.\n$lines$readiness\nافتح تبويب التمرين للبدء؛ كل مجموعة تُحفظ أولًا بأول.",
        )
    }

    private fun weights(q: String, s: CoachSnapshot): String {
        val name = knowledge.findExerciseName(q)
        val match = name?.let { n -> s.todayPlan.firstOrNull { it.name.equals(n, true) } }
        if (match != null) return "${match.name}: ${match.recommendation}.\n${match.explanation}"
        if (s.todayPlan.isEmpty()) {
            return tr(
                "There is no workout scheduled today, so I have no recommendation to give. Recommendations come from your logged sets: the app never guesses a weight you have not lifted.",
                "لا يوجد تمرين مجدول اليوم، لذلك لا توجد توصية. التوصيات تأتي من مجموعاتك المسجّلة: التطبيق لا يخمّن أبدًا وزنًا لم ترفعه.",
            )
        }
        return tr("Based on your last sessions:\n", "بناءً على جلساتك الأخيرة:\n") + s.todayPlan.joinToString("\n") { "• ${it.name}: ${it.recommendation}" } +
            tr(
                "\nRule of thumb: when every set reaches the top of the rep range with 1–2 reps in reserve, add the smallest increment.",
                "\nالقاعدة: عندما تصل كل المجموعات لأعلى نطاق التكرارات مع بقاء 1–2 تكرار في الاحتياط، أضف أصغر زيادة.",
            )
    }

    private fun calories(s: CoachSnapshot): String {
        val base = tr(
            "Your target is ${s.targets.calories} kcal (${sourceLabel(s.targets.source)}). Today: ${s.today.caloriesEaten} kcal eaten, ${s.targets.calories - s.today.caloriesEaten} remaining.",
            "هدفك ${s.targets.calories} سعرة (${sourceLabel(s.targets.source)}). اليوم: أكلت ${s.today.caloriesEaten} سعرة، والمتبقي ${s.targets.calories - s.today.caloriesEaten}.",
        )
        val review = s.calorieReview ?: tr(
            "I need a few weeks of weigh-ins and food logs before suggesting a change.",
            "أحتاج بضعة أسابيع من قراءات الوزن وتسجيل الأكل قبل أن أقترح تغييرًا.",
        )
        return base + "\n" + review + tr(
            "\nCalorie targets are estimates; your weight trend over weeks is what tells us the truth.",
            "\nأهداف السعرات تقديرية؛ اتجاه وزنك خلال الأسابيع هو ما يكشف الحقيقة.",
        )
    }

    private fun protein(s: CoachSnapshot): String {
        val left = s.targets.proteinG - s.today.proteinEaten
        val hit = s.adherence.proteinTargetHitDaysLast14
        val perKg = (s.targets.proteinG / s.profile.weightKg * 10).roundToInt() / 10.0
        return tr(
            "Protein target: ${s.targets.proteinG} g (≈ $perKg g/kg). Eaten today: ${s.today.proteinEaten} g, " +
                (if (left > 0) "$left g to go — spread it over 3–5 meals of 25–40 g." else "target reached.") +
                "\nYou hit it on $hit of the last 14 days.",
            "هدف البروتين: ${s.targets.proteinG} جم (≈ $perKg جم/كجم). أكلت اليوم: ${s.today.proteinEaten} جم، " +
                (if (left > 0) "باقي $left جم — وزّعها على 3–5 وجبات بـ25–40 جم لكل وجبة." else "وصلت للهدف.") +
                "\nحققته في $hit من آخر 14 يومًا.",
        )
    }

    private fun review(s: CoachSnapshot): String {
        val sb = StringBuilder(tr("Last 4 weeks:\n", "آخر 4 أسابيع:\n"))
        val a = s.adherence
        sb.append(tr("• Workouts: ${a.workoutsLast28Days} of ${a.plannedLast28Days} planned", "• التمارين: ${a.workoutsLast28Days} من ${a.plannedLast28Days} مخططة"))
        if (a.plannedLast28Days > 0) sb.append(" (${a.workoutsLast28Days * 100 / a.plannedLast28Days}%)")
        sb.append('\n')
        s.weight.change28DaysKg?.let { sb.append(tr("• Weight trend: ${"%+.1f".format(it)} kg", "• اتجاه الوزن: ${"%+.1f".format(it)} كجم")) }
        s.weight.weeklyRateKg?.let { sb.append(tr(" (${"%+.2f".format(it)} kg/week)", " (${"%+.2f".format(it)} كجم/أسبوع)")) }
        if (s.weight.change28DaysKg != null) sb.append('\n')
        s.weight.waistChange28DaysCm?.let { sb.append(tr("• Waist: ${"%+.1f".format(it)} cm\n", "• الخصر: ${"%+.1f".format(it)} سم\n")) }
        sb.append(tr(
            "• Nutrition logged on ${a.nutritionLoggedDaysLast14} of 14 days; protein target hit on ${a.proteinTargetHitDaysLast14}.\n",
            "• التغذية مسجّلة في ${a.nutritionLoggedDaysLast14} من 14 يومًا؛ وتحقق هدف البروتين في ${a.proteinTargetHitDaysLast14}.\n",
        ))
        val improving = s.exerciseTrends.filter { it.status == "IMPROVING" }
        val stalled = s.exerciseTrends.filter { it.status == "STALLED" || it.status == "POSSIBLE_FATIGUE" }
        if (improving.isNotEmpty()) sb.append(tr("• Getting stronger: ", "• تزداد قوة في: ") + improving.joinToString { it.name } + "\n")
        if (stalled.isNotEmpty()) sb.append(tr("• Needs attention: ", "• يحتاج انتباهًا: ") + stalled.joinToString { "${it.name} (${trendLabel(it.status)})" } + "\n")
        val low = s.volume.filter { it.hardSets < it.minRecommended }
        if (low.isNotEmpty()) sb.append(tr("• Low weekly volume: ", "• حجم أسبوعي منخفض: ") + low.joinToString { "${it.muscle} ${"%.0f".format(it.hardSets)}/${it.minRecommended}" } + "\n")
        sb.append(
            when {
                a.plannedLast28Days > 0 && a.workoutsLast28Days * 4 < a.plannedLast28Days * 3 -> tr(
                    "Biggest lever: consistency. Aim to complete every planned session before changing anything else.",
                    "أهم عامل: الانتظام. اجعل هدفك إكمال كل جلسة مخططة قبل تغيير أي شيء آخر.",
                )
                a.nutritionLoggedDaysLast14 < 10 -> tr(
                    "Biggest lever: log food on more days so calorie advice can be trusted.",
                    "أهم عامل: سجّل أكلك في أيام أكثر حتى تكون نصائح السعرات موثوقة.",
                )
                stalled.isNotEmpty() -> tr(
                    "Biggest lever: fix the stalled lifts — see the advice on each in Strength analytics.",
                    "أهم عامل: عالج التمارين المتوقفة — راجع النصيحة لكل تمرين في تحليلات القوة.",
                )
                else -> tr("You are on track. Keep the plan and keep logging.", "أنت على المسار الصحيح. حافظ على الخطة واستمر في التسجيل.")
            },
        )
        return sb.toString()
    }

    private fun fatGain(s: CoachSnapshot): String {
        val rate = s.weight.weeklyRateKg ?: return tr(
            "I need at least two weeks of weigh-ins to judge that. Weigh in every morning after the toilet, before food.",
            "أحتاج أسبوعين على الأقل من قراءات الوزن للحكم على ذلك. زِن نفسك كل صباح بعد الحمّام وقبل الأكل.",
        )
        val pct = rate / s.profile.weightKg * 100
        val waist = s.weight.waistChange28DaysCm
        val r2 = "%.2f".format(rate); val p1 = "%.1f".format(pct)
        val verdict = when {
            pct > 0.5 -> tr(
                "You are gaining $r2 kg/week ($p1 % of body weight). For a natural lifter that is faster than muscle can be built, so part of it is likely fat.",
                "وزنك يزيد $r2 كجم/أسبوع ($p1% من وزن الجسم). بالنسبة لرياضي طبيعي هذا أسرع من قدرة الجسم على بناء العضلات، فجزء منه غالبًا دهون.",
            )
            pct > 0.0 -> tr(
                "You are gaining $r2 kg/week ($p1 %/week), within the lean-bulk range.",
                "وزنك يزيد $r2 كجم/أسبوع ($p1%/أسبوع)، وهذا ضمن نطاق التضخيم النظيف.",
            )
            else -> tr(
                "Your weight trend is not rising (${"%+.2f".format(rate)} kg/week), so fat gain is not the issue.",
                "اتجاه وزنك لا يرتفع (${"%+.2f".format(rate)} كجم/أسبوع)، فزيادة الدهون ليست المشكلة.",
            )
        }
        val waistText = when {
            waist == null -> tr(
                " Log your waist weekly — it is the best home indicator of fat gain.",
                " سجّل محيط خصرك أسبوعيًا — فهو أفضل مؤشر منزلي على زيادة الدهون.",
            )
            waist > 1.5 -> tr(
                " Your waist grew ${"%.1f".format(waist)} cm in 4 weeks, which supports reducing calories slightly.",
                " خصرك زاد ${"%.1f".format(waist)} سم في 4 أسابيع، وهذا يدعم تقليل السعرات قليلًا.",
            )
            else -> tr(
                " Waist change over 4 weeks is ${"%+.1f".format(waist)} cm, which is reassuring.",
                " تغيّر الخصر خلال 4 أسابيع ${"%+.1f".format(waist)} سم، وهذا مطمئن.",
            )
        }
        return verdict + waistText + (s.calorieReview?.let { "\n$it" } ?: "")
    }

    private fun plateau(q: String, s: CoachSnapshot): String {
        val name = knowledge.findExerciseName(q)
        val trend = name?.let { n -> s.exerciseTrends.firstOrNull { it.name.equals(n, true) } }
        val checklist = tr(
            "Common causes, in order: (1) not enough sleep or food, (2) inconsistent attendance, (3) reps not pushed close enough to failure, (4) technique or range-of-motion changes between sessions, (5) too little or too much volume.",
            "الأسباب الشائعة بالترتيب: (1) نوم أو أكل غير كافٍ، (2) عدم الانتظام في الحضور، (3) عدم الاقتراب الكافي من الفشل في التكرارات، (4) تغيّر الأداء أو مدى الحركة بين الجلسات، (5) حجم تمرين قليل جدًا أو كثير جدًا.",
        )
        if (trend != null) {
            return "${trend.name}: ${trendLabel(trend.status)}" +
                (trend.changePercent?.let { tr(" (${"%+.1f".format(it)} % e1RM since you started)", " (${"%+.1f".format(it)}% في الحد الأقصى التقديري منذ البداية)") } ?: "") +
                ". ${trend.explanation}\n" +
                (trend.lastSession?.let { tr("Last session: $it.\n", "الجلسة الأخيرة: $it.\n") } ?: "") + checklist
        }
        val stalled = s.exerciseTrends.filter { it.status == "STALLED" }
        return if (stalled.isEmpty()) {
            tr(
                "None of your lifts meet the plateau rule (no e1RM gain across 3+ sessions over 3+ weeks). One weak session is normal variation.\n",
                "لا يوجد تمرين ينطبق عليه شرط التوقف (لا تحسّن في الحد الأقصى التقديري خلال 3+ جلسات على مدى 3+ أسابيع). جلسة ضعيفة واحدة تذبذب طبيعي.\n",
            ) + checklist
        } else {
            tr("Stalled lifts: ", "تمارين متوقفة: ") + stalled.joinToString { it.name } + ".\n" + checklist
        }
    }

    private fun program(s: CoachSnapshot): String {
        val exp = runCatching { Experience.valueOf(s.profile.experience).label }.getOrElse { s.profile.experience.lowercase() }
        return tr(
            "Offline, I can rebuild your plan from the proven 4-day Upper/Lower template adapted to your experience ($exp) and equipment. Use \"New program\" at the top of this chat. With the AI coach connected I can also design a custom 12-week block around your weak points.",
            "بدون اتصال، أستطيع إعادة بناء خطتك من قالب علوي/سفلي المجرّب لأربعة أيام بما يناسب خبرتك ($exp) وأدواتك. استخدم \"برنامج جديد\" أعلى هذه المحادثة. ومع ربط المدرب الذكي أستطيع أيضًا تصميم برنامج مخصص لمدة 12 أسبوعًا يركّز على نقاط ضعفك.",
        )
    }

    private fun recovery(s: CoachSnapshot): String {
        val r = s.recovery ?: return tr(
            "Log today's sleep, energy and soreness (Progress → Recovery) and I'll tell you how hard to train.",
            "سجّل نوم اليوم وطاقتك وألم العضلات (التقدّم ← التعافي) وسأخبرك بشدة التمرين المناسبة.",
        )
        return tr("Readiness: ", "الجاهزية: ") + "${r.score ?: "–"}/100 — ${r.label}.\n" + r.tips.joinToString("\n") { "• $it" }
    }

    private fun technique(q: String): String {
        val info = knowledge.technique(q) ?: return tr(
            "Tell me which exercise (for example \"how do I do incline dumbbell press\") and I'll walk you through it. Each exercise page in the library also has images, a video, steps, mistakes and safety notes.",
            "قل لي أي تمرين (مثلًا \"كيف أؤدي ضغط الدمبل على البنش المائل\") وسأشرحه لك خطوة بخطوة. وكل صفحة تمرين في المكتبة فيها صور وفيديو وخطوات وأخطاء شائعة وملاحظات سلامة.",
        )
        return buildString {
            append("${info.name}\n")
            info.steps.forEachIndexed { i, st -> append("${i + 1}. $st\n") }
            append(tr("Breathing: ", "التنفّس: ") + info.breathing + "\n")
            if (info.mistakes.isNotEmpty()) append(tr("Avoid: ", "تجنّب: ") + info.mistakes.joinToString("; ") + "\n")
            if (info.safety.isNotEmpty()) append(tr("Safety: ", "السلامة: ") + info.safety.joinToString("; "))
        }.trim()
    }

    private fun help() = tr(
        "I'm running in offline mode, so I answer from your logged data. Try: \"What should I train today?\", " +
            "\"What weight should I use?\", \"Should I increase my calories?\", \"Analyze my last four weeks\", " +
            "\"Am I gaining too much fat?\", \"Why is my bench stuck?\" or \"How do I do a Romanian deadlift?\".",
        "أعمل الآن دون اتصال، فأجيب من بياناتك المسجّلة. جرّب: \"إيش أتمرّن اليوم؟\"، \"أي وزن أستخدم؟\"، " +
            "\"هل أزيد سعراتي؟\"، \"حلّل آخر أربعة أسابيع\"، \"هل أكسب دهونًا أكثر من اللازم؟\"، " +
            "\"ليش ما يزيد وزني في البنش؟\" أو \"كيف أؤدي الرفعة الرومانية؟\".",
    )

    companion object {
        /** Lower-cased text with Arabic diacritics removed and letter variants unified, for keyword matching. */
        fun normalizeArabic(t: String): String = t
            .replace(Regex("[\u064B-\u065F\u0670\u0640]"), "")
            .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
            .replace('ة', 'ه').replace('ى', 'ي')
    }
}
