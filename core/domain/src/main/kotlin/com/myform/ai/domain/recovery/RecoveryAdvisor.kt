package com.myform.ai.domain.recovery

import com.myform.ai.domain.i18n.tr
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
    val DISCLAIMER: String get() = tr("Readiness is a coaching estimate from your own check-ins, not a medical assessment. ", "الجاهزية تقدير تدريبي من تسجيلاتك، وليست تقييمًا طبيًا. ") +
        tr("Pain, illness or unusual fatigue that persists is a reason to see a health professional.", "الألم أو المرض أو الإرهاق غير المعتاد المستمر سبب لمراجعة مختص صحي.")

    fun advise(input: RecoveryInput): RecoveryAdvice {
        val parts = mutableListOf<Pair<Double, Double>>() // value 0..1, weight
        input.sleepHours?.let { parts += ((it - 4.0) / 4.0).coerceIn(0.0, 1.0) to 0.35 }
        input.energy?.let { parts += (it - 1) / 4.0 to 0.25 }
        input.soreness?.let { parts += (5 - it) / 4.0 to 0.2 }
        input.recoveryFeeling?.let { parts += (it - 1) / 4.0 to 0.2 }
        val tips = mutableListOf<String>()
        if (parts.isEmpty()) {
            return RecoveryAdvice(null, tr("No check-in yet", "لا يوجد تسجيل بعد"), listOf(tr("Log sleep, energy and soreness to get a readiness estimate.", "سجّل النوم والطاقة وألم العضلات لتحصل على تقدير الجاهزية.")))
        }
        val score = (parts.sumOf { it.first * it.second } / parts.sumOf { it.second } * 100).roundToInt()
        input.sleepHours?.let {
            if (it < 6.0) tips += tr("Sleep was short (${"%.1f".format(it)} h). Muscle growth and strength both suffer below ~7 h; aim for an earlier night.", "نومك كان قصيرًا (${"%.1f".format(it)} ساعة). نمو العضلات والقوة يتأثران تحت ~7 ساعات؛ حاول النوم أبكر.")
            else if (it < 7.0) tips += tr("Slightly short sleep. A consistent bedtime helps recovery more than any supplement.", "نوم أقل بقليل من المطلوب. موعد نوم ثابت يساعد التعافي أكثر من أي مكمّل.")
        }
        if ((input.soreness ?: 0) >= 4) tips += tr("High soreness: warm up longer, keep reps in reserve, and train other muscle groups hard instead.", "ألم عضلي مرتفع: أطِل الإحماء، واترك تكرارات في الاحتياط، وركّز الجهد على عضلات أخرى.")
        if ((input.energy ?: 5) <= 2) tips += tr("Low energy: check you are eating your carbohydrate target and drinking enough water today.", "طاقة منخفضة: تأكّد أنك تأكل هدفك من الكربوهيدرات وتشرب ماءً كافيًا اليوم.")
        if (input.consecutiveTrainingDays >= 3) tips += tr("You have trained ${input.consecutiveTrainingDays} days in a row. A rest day lets the work turn into progress.", "تمرّنت ${input.consecutiveTrainingDays} أيام متتالية. يوم راحة يحوّل الجهد إلى تقدّم.")
        if (input.sessionsLast7Days >= 6) tips += tr("Six or more sessions in a week is a lot for natural lifters; consider an extra rest day.", "ست جلسات أو أكثر في الأسبوع كثير على الرياضي الطبيعي؛ فكّر في يوم راحة إضافي.")
        val label = when {
            score >= 75 -> tr("Ready to push", "جاهز للضغط")
            score >= 55 -> tr("Train as planned", "تمرّن كما هو مخطط")
            score >= 35 -> tr("Train lighter today", "تمرّن بشكل أخف اليوم")
            else -> tr("Prioritise recovery", "الأولوية للتعافي")
        }
        if (score < 35) tips += tr("Consider a rest day or light activity such as a 30-minute walk and mobility work.", "فكّر في يوم راحة أو نشاط خفيف مثل مشي 30 دقيقة وتمارين مرونة.")
        else if (score < 55) tips += tr("Keep the session but stop 2–3 reps before failure and skip extra sets.", "حافظ على الجلسة لكن توقّف قبل الفشل بـ2–3 تكرارات وتخطَّ المجموعات الإضافية.")
        if (tips.isEmpty()) tips += tr("Recovery looks good. Train as planned and try to beat last session.", "التعافي يبدو جيدًا. تمرّن كما هو مخطط وحاول التفوّق على الجلسة السابقة.")
        return RecoveryAdvice(score, label, tips)
    }
}
