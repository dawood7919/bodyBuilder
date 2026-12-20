package com.myform.ai.ui.onboarding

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
        val input = f.energyInput() ?: error("Please complete your basic details")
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
                if (step > 0) OutlinedButton(onClick = { step-- }) { Text("Back") }
                Spacer(Modifier.weight(1f))
                if (step == 5) TextButton(onClick = { step++ }) { Text("Skip") }
                if (step < STEPS - 1) {
                    Button(onClick = { step++ }, enabled = canNext) { Text("Next") }
                } else {
                    Button(
                        onClick = { vm.finish { nav.navigate(R0.HOME) { popUpTo(R0.ONBOARDING) { inclusive = true } } } },
                        enabled = !busy && f.basicsValid(),
                    ) { Text(if (busy) "Setting up…" else "Create my plan") }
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
    Title("Your personal coach", "A few questions build your training plan, calorie targets and tracking. Everything stays editable later, and optional questions can be skipped.")
    OutlinedTextField(f.name, { v -> vm.update { it.copy(name = v.take(40)) } }, label = { Text("Name or nickname (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    InfoNote("Your data is stored on this phone. Nothing is uploaded unless you turn on cloud backup or the AI coach, each with its own consent.")
}

@Composable
private fun Basics(f: OnboardingForm, vm: OnboardingViewModel) {
    Title("About you", "Used by the Mifflin-St Jeor equation to estimate your energy needs.")
    Text("Sex (for the metabolic equation)", style = MaterialTheme.typography.labelLarge)
    Choices(Sex.entries, f.sex, { if (it == Sex.MALE) "Male" else "Female" }) { s -> vm.update { it.copy(sex = s) } }
    NumberField(f.age, { v -> vm.update { it.copy(age = v) } }, "Age", suffix = "years", decimal = false, modifier = Modifier.fillMaxWidth())
    NumberField(f.height, { v -> vm.update { it.copy(height = v) } }, "Height", suffix = "cm", modifier = Modifier.fillMaxWidth())
    NumberField(f.weight, { v -> vm.update { it.copy(weight = v) } }, "Current weight", suffix = "kg", modifier = Modifier.fillMaxWidth())
    if (!f.basicsValid()) Text("Choose your sex and enter age, height and weight to continue.", style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
}

@Composable
private fun Training(f: OnboardingForm, vm: OnboardingViewModel) {
    Title("Training", "Your program and weight recommendations adapt to this.")
    Text("Experience", style = MaterialTheme.typography.labelLarge)
    Choices(Experience.entries, f.experience, { it.label }) { e -> vm.update { it.copy(experience = e) } }
    Text("Training days per week", style = MaterialTheme.typography.labelLarge)
    Choices((2..6).toList(), f.days, { "$it" }) { d -> vm.update { it.copy(days = d) } }
    Text("Where do you train?", style = MaterialTheme.typography.labelLarge)
    Choices(TrainingLocation.entries, f.location, {
        when (it) { TrainingLocation.COMMERCIAL_GYM -> "Commercial gym"; TrainingLocation.HOME_DUMBBELLS -> "Home – dumbbells"; TrainingLocation.HOME_BODYWEIGHT -> "Home – bodyweight" }
    }) { l -> vm.update { it.copy(location = l) } }
    InfoNote("You'll start with a 4-day Upper/Lower split (Mon, Tue, Thu, Fri). Change days and exercises any time under Workout.")
}

@Composable
private fun Goal(f: OnboardingForm, vm: OnboardingViewModel) {
    Title("Goal", "Natural, sustainable progress: build muscle while limiting fat gain.")
    Choices(GoalType.entries, f.goal, { it.label }) { g -> vm.update { it.copy(goal = g) } }
    NumberField(f.targetWeight, { v -> vm.update { it.copy(targetWeight = v) } }, "Target weight (optional)", suffix = "kg", modifier = Modifier.fillMaxWidth())
    InfoNote(
        when (f.goal) {
            GoalType.LEAN_BULK -> "A small surplus aimed at ~0.25–0.5 % of body weight per month for beginners gains muscle while keeping fat gain low."
            GoalType.RECOMP -> "Eating near maintenance with high protein lets beginners build muscle and lose fat slowly."
            GoalType.MAINTAIN -> "Calories at maintenance; training keeps driving strength."
            GoalType.CUT -> "A moderate deficit (~0.5 % body weight per week) with high protein to keep muscle."
        },
    )
}

@Composable
private fun Lifestyle(f: OnboardingForm, vm: OnboardingViewModel) {
    Title("Lifestyle & diet", "Daily movement outside the gym matters as much as training for calorie needs.")
    Text("Activity outside training", style = MaterialTheme.typography.labelLarge)
    Choices(ActivityLevel.entries, f.activity, { it.label }) { a -> vm.update { it.copy(activity = a) } }
    NumberField(f.steps, { v -> vm.update { it.copy(steps = v) } }, "Average daily steps (optional)", decimal = false, modifier = Modifier.fillMaxWidth())
    Text("Dietary preference", style = MaterialTheme.typography.labelLarge)
    Choices(DietaryPreference.entries, f.diet, { it.name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase) }) { d -> vm.update { it.copy(diet = d) } }
}

@Composable
private fun Measurements(f: OnboardingForm, vm: OnboardingViewModel) {
    Title("Starting measurements", "Optional. Measure relaxed, tape level and snug, not tight.")
    @Composable
    fun row(a: String, av: String, sa: (String) -> Unit, b: String, bv: String, sb: (String) -> Unit) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(av, sa, a, suffix = "cm", modifier = Modifier.weight(1f))
            NumberField(bv, sb, b, suffix = "cm", modifier = Modifier.weight(1f))
        }
    }
    row("Waist (navel)", f.waist, { v -> vm.update { it.copy(waist = v) } }, "Chest", f.chest, { v -> vm.update { it.copy(chest = v) } })
    row("Shoulders", f.shoulders, { v -> vm.update { it.copy(shoulders = v) } }, "Neck", f.neck, { v -> vm.update { it.copy(neck = v) } })
    row("Right arm", f.armR, { v -> vm.update { it.copy(armR = v) } }, "Left arm", f.armL, { v -> vm.update { it.copy(armL = v) } })
    row("Right thigh", f.thighR, { v -> vm.update { it.copy(thighR = v) } }, "Left thigh", f.thighL, { v -> vm.update { it.copy(thighL = v) } })
    NumberField(f.hip, { v -> vm.update { it.copy(hip = v) } }, "Hips", suffix = "cm", modifier = Modifier.fillMaxWidth())
}

@Composable
private fun Review(f: OnboardingForm) {
    Title("Your starting plan", "Calculated from your answers.")
    val input = f.energyInput()
    if (input == null) {
        Text("Go back and complete your basic details.")
        return
    }
    val e = EnergyCalculator.estimate(input)
    val m = EnergyCalculator.macros(e.targetCalories, input.weightKg, input.goal, input.trainingDaysPerWeek)
    FitCard {
        Row(Modifier.fillMaxWidth()) {
            StatValue("${m.calories}", "Daily calories", Modifier.weight(1f), color = Fit.colors.accent, unit = "kcal")
            StatValue("${e.maintenanceCalories}", "Est. maintenance", Modifier.weight(1f), unit = "kcal")
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            StatValue("${m.proteinG}", "Protein", Modifier.weight(1f), color = Fit.colors.protein, unit = "g")
            StatValue("${m.carbsG}", "Carbs", Modifier.weight(1f), color = Fit.colors.carbs, unit = "g")
            StatValue("${m.fatG}", "Fat", Modifier.weight(1f), color = Fit.colors.fat, unit = "g")
        }
        Spacer(Modifier.height(12.dp))
        Text("Water ${m.waterMl} ml · Fibre ${m.fiberG} g", style = MaterialTheme.typography.bodyMedium)
        Text(
            "BMR ${e.bmr} + lifestyle ${e.lifestyleCalories} + training ${e.trainingCalories} kcal; goal ${"%+d".format(e.goalAdjustment)} kcal (${"%+.2f".format(e.weeklyRateKg)} kg/week).",
            style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted, modifier = Modifier.padding(top = 4.dp),
        )
    }
    FitCard {
        Text("What happens next", fontWeight = FontWeight.SemiBold)
        Text("• A 4-day Upper/Lower program is created for you.\n• Your first session of each exercise is a baseline: pick a weight you can lift for the target reps with 2–3 reps left. From then on the app recommends your weights.\n• Weekly reminders for weigh-in, measurements and photos are switched on (change them in Settings).\n• After 2–3 weeks of weigh-ins and food logs, calories adapt to your real trend.", style = MaterialTheme.typography.bodyMedium)
    }
    InfoNote("Calories, macros and body-composition numbers are estimates. Your weekly weight trend shows what is really happening, and the plan adjusts to it — never to a single weigh-in.")
}
