package com.myform.ai.ui.onboarding

import com.myform.ai.domain.i18n.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.myform.ai.data.local.BodyMeasurementEntity
import com.myform.ai.domain.energy.EnergyCalculator
import com.myform.ai.domain.energy.EnergyInput
import com.myform.ai.domain.model.ActivityLevel
import com.myform.ai.domain.model.DietaryPreference
import com.myform.ai.domain.model.Experience
import com.myform.ai.domain.model.GoalType
import com.myform.ai.domain.model.Sex
import com.myform.ai.domain.model.TrainingLocation
import com.myform.ai.service.OnboardingInput
import com.myform.ai.service.ProfileService
import com.myform.ai.service.ProgramService
import com.myform.ai.ui.components.BaseViewModel
import com.myform.ai.ui.components.FitCard
import com.myform.ai.ui.components.InfoNote
import com.myform.ai.ui.components.MessageEffect
import com.myform.ai.ui.components.NumberField
import com.myform.ai.ui.components.StatValue
import com.myform.ai.ui.components.toDecimal
import com.myform.ai.ui.navigation.R0
import com.myform.ai.ui.theme.Fit
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/** Form state. Defaults are the owner's starting profile; every value is editable. */
data class OnboardingForm(
    val name: String = "",
    val sex: Sex? = null,
    val age: String = "28",
    val height: String = "167",
    val weight: String = "67.5",
    val experience: Experience = Experience.BEGINNER,
    val days: Int = 4,
    val location: TrainingLocation = TrainingLocation.COMMERCIAL_GYM,
    val goal: GoalType = GoalType.LEAN_BULK,
    val targetWeight: String = "",
    val activity: ActivityLevel = ActivityLevel.LIGHT,
    val steps: String = "",
    val diet: DietaryPreference = DietaryPreference.NONE,
    val waist: String = "", val chest: String = "", val shoulders: String = "", val armR: String = "", val armL: String = "",
    val thighR: String = "", val thighL: String = "", val neck: String = "", val hip: String = "",
) {
    fun basicsValid() = sex != null && age.toIntOrNull() in 14..90 && (height.toDecimal() ?: 0.0) in 120.0..230.0 && (weight.toDecimal() ?: 0.0) in 30.0..250.0

    fun energyInput(): EnergyInput? = if (!basicsValid()) null else EnergyInput(
        sex!!, age.toInt(), height.toDecimal()!!, weight.toDecimal()!!, activity, days, goal, experience, steps.toIntOrNull(),
    )
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val profiles: ProfileService,
    private val programs: ProgramService,
) : BaseViewModel() {
    private val _form = MutableStateFlow(OnboardingForm())
    val form: StateFlow<OnboardingForm> = _form.asStateFlow()

    fun update(f: (OnboardingForm) -> OnboardingForm) { _form.value = f(_form.value) }

    fun finish(onDone: () -> Unit) = launchSafe(showBusy = true) {
        val f = _form.value
        val input = f.energyInput() ?: error(tr("Please complete your basic details", "من فضلك أكمل بياناتك الأساسية"))
        val m = BodyMeasurementEntity(
            profileId = "", epochDay = 0,
            waistCm = f.waist.toDecimal(), chestCm = f.chest.toDecimal(), shouldersCm = f.shoulders.toDecimal(),
            armRightCm = f.armR.toDecimal(), armLeftCm = f.armL.toDecimal(), thighRightCm = f.thighR.toDecimal(),
            thighLeftCm = f.thighL.toDecimal(), neckCm = f.neck.toDecimal(), hipCm = f.hip.toDecimal(),
        )
        val anyMeasurement = listOf(m.waistCm, m.chestCm, m.shouldersCm, m.armRightCm, m.armLeftCm, m.thighRightCm, m.thighLeftCm, m.neckCm, m.hipCm).any { it != null }
        profiles.createFromOnboarding(
            OnboardingInput(
                name = f.name, sex = input.sex, ageYears = input.ageYears, heightCm = input.heightCm, weightKg = input.weightKg,
                experience = f.experience, trainingDaysPerWeek = f.days, location = f.location, goal = f.goal,
                targetWeightKg = f.targetWeight.toDecimal(), dietaryPreference = f.diet, activityLevel = f.activity,
                averageDailySteps = f.steps.toIntOrNull(), measurements = if (anyMeasurement) m else null,
            ),
        )
        programs.createDefaultProgram()
        onDone()
    }
}

private const val STEPS = 7

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(nav: NavController, vm: OnboardingViewModel = hiltViewModel()) {
    val f by vm.form.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var step by remember { mutableIntStateOf(0) }
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)

    val canNext = when (step) {
        1 -> f.basicsValid()
        else -> true
    }

    Scaffold(snackbarHost = { SnackbarHost(host) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            LinearProgressIndicator(progress = { (step + 1f) / STEPS }, modifier = Modifier.fillMaxWidth())
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp)) {
                AnimatedContent(step, label = "step") { s ->
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when (s) {
                            0 -> Welcome(f, vm)
                            1 -> Basics(f, vm)
                            2 -> Training(f, vm)
                            3 -> Goal(f, vm)
                            4 -> Lifestyle(f, vm)
                            5 -> Measurements(f, vm)
                            else -> Review(f)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (step > 0) OutlinedButton(onClick = { step-- }) { Text(tr("Back", "رجوع")) }
                Spacer(Modifier.weight(1f))
                if (step == 5) TextButton(onClick = { step++ }) { Text(tr("Skip", "تخطي")) }
                if (step < STEPS - 1) {
                    Button(onClick = { step++ }, enabled = canNext) { Text(tr("Next", "التالي")) }
                } else {
                    Button(
                        onClick = { vm.finish { nav.navigate(R0.HOME) { popUpTo(R0.ONBOARDING) { inclusive = true } } } },
                        enabled = !busy && f.basicsValid(),
                    ) { Text(if (busy) tr("Setting up…", "جارٍ الإعداد…") else tr("Create my plan", "أنشئ خطتي")) }
                }
            }
        }
    }
}

@Composable
private fun Title(t: String, sub: String) {
    Text(t, style = MaterialTheme.typography.headlineMedium)
    Text(sub, style = MaterialTheme.typography.bodyMedium, color = Fit.colors.muted)
    Spacer(Modifier.height(4.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) }) }
    }
}

@Composable
private fun Welcome(f: OnboardingForm, vm: OnboardingViewModel) {
    Text("MyForm AI", style = MaterialTheme.typography.displayMedium, color = Fit.colors.accent)
    Title(tr("Your personal coach", "مدربك الشخصي"), tr("A few questions build your training plan, calorie targets and tracking. Everything stays editable later, and optional questions can be skipped.", "بضعة أسئلة لبناء خطة تمرينك وأهداف السعرات والمتابعة. كل شيء قابل للتعديل لاحقًا، والأسئلة الاختيارية يمكن تخطيها."))
    OutlinedTextField(f.name, { v -> vm.update { it.copy(name = v.take(40)) } }, label = { Text(tr("Name or nickname (optional)", "الاسم أو اللقب (اختياري)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    InfoNote(tr("Your data is stored on this phone. Nothing is uploaded unless you turn on cloud backup or the AI coach, each with its own consent.", "بياناتك محفوظة على هذا الجوال. لا يُرفع أي شيء إلا إذا فعّلت النسخ السحابي أو المدرب الذكي، ولكل منهما موافقة مستقلة."))
}

@Composable
private fun Basics(f: OnboardingForm, vm: OnboardingViewModel) {
    Title(tr("About you", "عنك"), tr("Used by the Mifflin-St Jeor equation to estimate your energy needs.", "تُستخدم في معادلة Mifflin-St Jeor لتقدير احتياجك من الطاقة."))
    Text(tr("Sex (for the metabolic equation)", "الجنس (لمعادلة الحرق)"), style = MaterialTheme.typography.labelLarge)
    Choices(Sex.entries, f.sex, { if (it == Sex.MALE) tr("Male", "ذكر") else tr("Female", "أنثى") }) { s -> vm.update { it.copy(sex = s) } }
    NumberField(f.age, { v -> vm.update { it.copy(age = v) } }, tr("Age", "العمر"), suffix = tr("years", "سنة"), decimal = false, modifier = Modifier.fillMaxWidth())
    NumberField(f.height, { v -> vm.update { it.copy(height = v) } }, tr("Height", "الطول"), suffix = tr("cm", "سم"), modifier = Modifier.fillMaxWidth())
    NumberField(f.weight, { v -> vm.update { it.copy(weight = v) } }, tr("Current weight", "الوزن الحالي"), suffix = tr("kg", "كجم"), modifier = Modifier.fillMaxWidth())
    if (!f.basicsValid()) Text(tr("Choose your sex and enter age, height and weight to continue.", "اختر الجنس وأدخل العمر والطول والوزن للمتابعة."), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
}

@Composable
private fun Training(f: OnboardingForm, vm: OnboardingViewModel) {
    Title(tr("Training", "التمرين"), tr("Your program and weight recommendations adapt to this.", "برنامجك وتوصيات الأوزان تتكيف على هذا."))
    Text(tr("Experience", "الخبرة"), style = MaterialTheme.typography.labelLarge)
    Choices(Experience.entries, f.experience, { it.label }) { e -> vm.update { it.copy(experience = e) } }
    Text(tr("Training days per week", "أيام التمرين في الأسبوع"), style = MaterialTheme.typography.labelLarge)
    Choices((2..6).toList(), f.days, { "$it" }) { d -> vm.update { it.copy(days = d) } }
    Text(tr("Where do you train?", "وين تتمرن؟"), style = MaterialTheme.typography.labelLarge)
    Choices(TrainingLocation.entries, f.location, {
        it.label
    }) { l -> vm.update { it.copy(location = l) } }
    InfoNote(tr("You'll start with a 4-day Upper/Lower split (Mon, Tue, Thu, Fri). Change days and exercises any time under Workout.", "ستبدأ بنظام علوي/سفلي 4 أيام (الإثنين، الثلاثاء، الخميس، الجمعة). غيّر الأيام والتمارين في أي وقت من قسم التمرين."))
}

@Composable
private fun Goal(f: OnboardingForm, vm: OnboardingViewModel) {
    Title(tr("Goal", "الهدف"), tr("Natural, sustainable progress: build muscle while limiting fat gain.", "تقدم طبيعي ومستدام: بناء العضل مع الحد من زيادة الدهون."))
    Choices(GoalType.entries, f.goal, { it.label }) { g -> vm.update { it.copy(goal = g) } }
    NumberField(f.targetWeight, { v -> vm.update { it.copy(targetWeight = v) } }, tr("Target weight (optional)", "الوزن المستهدف (اختياري)"), suffix = tr("kg", "كجم"), modifier = Modifier.fillMaxWidth())
    InfoNote(
        when (f.goal) {
            GoalType.LEAN_BULK -> tr("A small surplus aimed at ~0.25–0.5 % of body weight per month for beginners gains muscle while keeping fat gain low.", "فائض بسيط يستهدف زيادة ~0.25–0.5٪ من وزن الجسم شهريًا للمبتدئين، يبني العضل مع إبقاء زيادة الدهون منخفضة.")
            GoalType.RECOMP -> tr("Eating near maintenance with high protein lets beginners build muscle and lose fat slowly.", "الأكل قريبًا من سعرات الثبات مع بروتين عالٍ يسمح للمبتدئ ببناء العضل وخسارة الدهون ببطء.")
            GoalType.MAINTAIN -> tr("Calories at maintenance; training keeps driving strength.", "سعرات عند الثبات، والتمرين يستمر في رفع القوة.")
            GoalType.CUT -> tr("A moderate deficit (~0.5 % body weight per week) with high protein to keep muscle.", "عجز معتدل (~0.5٪ من وزن الجسم أسبوعيًا) مع بروتين عالٍ للحفاظ على العضل.")
        },
    )
}

@Composable
private fun Lifestyle(f: OnboardingForm, vm: OnboardingViewModel) {
    Title(tr("Lifestyle & diet", "نمط الحياة والأكل"), tr("Daily movement outside the gym matters as much as training for calorie needs.", "الحركة اليومية خارج النادي مهمة لاحتياج السعرات بقدر أهمية التمرين."))
    Text(tr("Activity outside training", "النشاط خارج التمرين"), style = MaterialTheme.typography.labelLarge)
    Choices(ActivityLevel.entries, f.activity, { it.label }) { a -> vm.update { it.copy(activity = a) } }
    NumberField(f.steps, { v -> vm.update { it.copy(steps = v) } }, tr("Average daily steps (optional)", "متوسط الخطوات اليومية (اختياري)"), decimal = false, modifier = Modifier.fillMaxWidth())
    Text(tr("Dietary preference", "تفضيل غذائي"), style = MaterialTheme.typography.labelLarge)
    Choices(DietaryPreference.entries, f.diet, { it.label }) { d -> vm.update { it.copy(diet = d) } }
}

@Composable
private fun Measurements(f: OnboardingForm, vm: OnboardingViewModel) {
    Title(tr("Starting measurements", "القياسات الأولية"), tr("Optional. Measure relaxed, tape level and snug, not tight.", "اختياري. قِس وأنت مرتاح، والشريط مستوٍ وملامس بدون شد."))
    @Composable
    fun row(a: String, av: String, sa: (String) -> Unit, b: String, bv: String, sb: (String) -> Unit) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(av, sa, a, suffix = tr("cm", "سم"), modifier = Modifier.weight(1f))
            NumberField(bv, sb, b, suffix = tr("cm", "سم"), modifier = Modifier.weight(1f))
        }
    }
    row(tr("Waist (navel)", "الخصر (عند السرة)"), f.waist, { v -> vm.update { it.copy(waist = v) } }, tr("Chest", "الصدر"), f.chest, { v -> vm.update { it.copy(chest = v) } })
    row(tr("Shoulders", "الأكتاف"), f.shoulders, { v -> vm.update { it.copy(shoulders = v) } }, tr("Neck", "الرقبة"), f.neck, { v -> vm.update { it.copy(neck = v) } })
    row(tr("Right arm", "الذراع اليمنى"), f.armR, { v -> vm.update { it.copy(armR = v) } }, tr("Left arm", "الذراع اليسرى"), f.armL, { v -> vm.update { it.copy(armL = v) } })
    row(tr("Right thigh", "الفخذ الأيمن"), f.thighR, { v -> vm.update { it.copy(thighR = v) } }, tr("Left thigh", "الفخذ الأيسر"), f.thighL, { v -> vm.update { it.copy(thighL = v) } })
    NumberField(f.hip, { v -> vm.update { it.copy(hip = v) } }, tr("Hips", "الورك"), suffix = tr("cm", "سم"), modifier = Modifier.fillMaxWidth())
}

@Composable
private fun Review(f: OnboardingForm) {
    Title(tr("Your starting plan", "خطتك المبدئية"), tr("Calculated from your answers.", "محسوبة من إجاباتك."))
    val input = f.energyInput()
    if (input == null) {
        Text(tr("Go back and complete your basic details.", "ارجع وأكمل بياناتك الأساسية."))
        return
    }
    val e = EnergyCalculator.estimate(input)
    val m = EnergyCalculator.macros(e.targetCalories, input.weightKg, input.goal, input.trainingDaysPerWeek)
    FitCard {
        Row(Modifier.fillMaxWidth()) {
            StatValue("${m.calories}", tr("Daily calories", "السعرات اليومية"), Modifier.weight(1f), color = Fit.colors.accent, unit = tr("kcal", "سعرة"))
            StatValue("${e.maintenanceCalories}", tr("Est. maintenance", "سعرات الثبات التقديرية"), Modifier.weight(1f), unit = tr("kcal", "سعرة"))
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            StatValue("${m.proteinG}", tr("Protein", "بروتين"), Modifier.weight(1f), color = Fit.colors.protein, unit = "g")
            StatValue("${m.carbsG}", tr("Carbs", "كربوهيدرات"), Modifier.weight(1f), color = Fit.colors.carbs, unit = "g")
            StatValue("${m.fatG}", tr("Fat", "دهون"), Modifier.weight(1f), color = Fit.colors.fat, unit = "g")
        }
        Spacer(Modifier.height(12.dp))
        Text(tr("Water ${m.waterMl} ml · Fibre ${m.fiberG} g", "الماء ${m.waterMl} مل · الألياف ${m.fiberG} جم"), style = MaterialTheme.typography.bodyMedium)
        Text(
            tr("BMR ${e.bmr} + lifestyle ${e.lifestyleCalories} + training ${e.trainingCalories} kcal; goal ${"%+d".format(e.goalAdjustment)} kcal (${"%+.2f".format(e.weeklyRateKg)} kg/week).", "الحرق الأساسي ${e.bmr} + النشاط اليومي ${e.lifestyleCalories} + التمرين ${e.trainingCalories} سعرة؛ تعديل الهدف ${"%+d".format(e.goalAdjustment)} سعرة (${"%+.2f".format(e.weeklyRateKg)} كجم/أسبوع)."),
            style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted, modifier = Modifier.padding(top = 4.dp),
        )
    }
    FitCard {
        Text(tr("What happens next", "إيش يصير بعد كذا"), fontWeight = FontWeight.SemiBold)
        Text(tr("• A 4-day Upper/Lower program is created for you.\n• Your first session of each exercise is a baseline: pick a weight you can lift for the target reps with 2–3 reps left. From then on the app recommends your weights.\n• Weekly reminders for weigh-in, measurements and photos are switched on (change them in Settings).\n• After 2–3 weeks of weigh-ins and food logs, calories adapt to your real trend.", "• يُنشأ لك برنامج علوي/سفلي 4 أيام.\n• أول جلسة لكل تمرين هي نقطة البداية: اختر وزنًا تقدر ترفعه للتكرارات المطلوبة ويتبقى عندك 2–3 تكرارات. بعدها التطبيق يقترح أوزانك.\n• تُفعَّل تذكيرات أسبوعية للوزن والقياسات والصور (غيّرها من الإعدادات).\n• بعد 2–3 أسابيع من تسجيل الوزن والأكل، تتكيف السعرات مع اتجاهك الحقيقي."), style = MaterialTheme.typography.bodyMedium)
    }
    InfoNote(tr("Calories, macros and body-composition numbers are estimates. Your weekly weight trend shows what is really happening, and the plan adjusts to it — never to a single weigh-in.", "أرقام السعرات والمغذيات وتكوين الجسم تقديرية. اتجاه وزنك الأسبوعي يوضح ما يحدث فعلًا، والخطة تتعدل بناءً عليه — وليس على وزنة واحدة."))
}
