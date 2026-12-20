package com.myform.ai.ui.settings

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.myform.ai.BuildConfig
import com.myform.ai.backup.BackupOutcome
import com.myform.ai.backup.BackupPreview
import com.myform.ai.backup.BackupService
import com.myform.ai.backup.RemoteFile
import com.myform.ai.backup.RestoreMode
import com.myform.ai.backup.RestoreReport
import com.myform.ai.data.health.HealthAvailability
import com.myform.ai.data.local.BackupStatus
import com.myform.ai.data.local.CloudBackupRecordEntity
import com.myform.ai.data.local.CloudProviderType
import com.myform.ai.data.local.FitnessGoalEntity
import com.myform.ai.data.local.NutritionTargetEntity
import com.myform.ai.data.local.ReminderEntity
import com.myform.ai.data.local.SystemDao
import com.myform.ai.data.local.UserProfileEntity
import com.myform.ai.data.prefs.AppSettings
import com.myform.ai.data.prefs.SecureStore
import com.myform.ai.data.prefs.SettingsRepository
import com.myform.ai.data.prefs.ThemeMode
import com.myform.ai.data.remote.CoachBackendClient
import com.myform.ai.data.remote.NetResult
import com.myform.ai.di.Clock
import com.myform.ai.domain.energy.CalorieAdjustment
import com.myform.ai.domain.model.ActivityLevel
import com.myform.ai.domain.model.DietaryPreference
import com.myform.ai.domain.model.Experience
import com.myform.ai.domain.model.GoalType
import com.myform.ai.domain.model.Sex
import com.myform.ai.domain.model.TrainingLocation
import com.myform.ai.notifications.Channels
import com.myform.ai.notifications.ReminderScheduler
import com.myform.ai.service.DailyService
import com.myform.ai.service.PrivacyService
import com.myform.ai.service.ProfileService
import com.myform.ai.ui.components.BaseViewModel
import com.myform.ai.ui.components.ConfirmDialog
import com.myform.ai.ui.components.FitCard
import com.myform.ai.ui.components.InfoNote
import com.myform.ai.ui.components.LoadingBox
import com.myform.ai.ui.components.MessageEffect
import com.myform.ai.ui.components.NumberField
import com.myform.ai.ui.components.Pill
import com.myform.ai.ui.components.ScreenTopBar
import com.myform.ai.ui.components.SectionHeader
import com.myform.ai.ui.components.fmtKg
import com.myform.ai.ui.components.toDecimal
import com.myform.ai.ui.navigation.R0
import com.myform.ai.ui.theme.Fit
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale
import javax.inject.Inject

private fun String.title() = lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }

// ───────────────────────────── Settings hub ─────────────────────────────

@HiltViewModel
class SettingsViewModel @Inject constructor(private val settings: SettingsRepository) : BaseViewModel() {
    val state: StateFlow<AppSettings?> = settings.settings.state(null)
    fun setTheme(m: ThemeMode) = launchSafe { settings.setTheme(m) }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(nav: NavController, vm: SettingsViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    Scaffold(topBar = { ScreenTopBar("Settings", onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { NavRow("Personal profile", "Age, height, activity, training days", Icons.Default.Person) { nav.navigate(R0.SET_PROFILE) } }
            item { NavRow("Goal & nutrition targets", "Goal, target weight, calories and macros", Icons.Default.Flag) { nav.navigate(R0.SET_GOALS) } }
            item { NavRow("Reminders", "Workouts, meals, water, weekly check-ins", Icons.Default.Notifications) { nav.navigate(R0.SET_NOTIFICATIONS) } }
            item { NavRow("Backup & restore", "Google Drive, OneDrive, file export", Icons.Default.Backup) { nav.navigate(R0.SET_BACKUP) } }
            item { NavRow("AI coach", "Backend connection and what is shared", Icons.Default.SmartToy) { nav.navigate(R0.SET_AI) } }
            item { NavRow("Health Connect", "Steps, sleep and weight import", Icons.Default.Favorite) { nav.navigate(R0.SET_HEALTH) } }
            item { NavRow("Offline exercise media", "Download images and permitted videos", Icons.Default.Download) { nav.navigate(R0.DOWNLOADS) } }
            item { NavRow("Privacy & data", "What is stored, export, delete everything", Icons.Default.PrivacyTip) { nav.navigate(R0.SET_PRIVACY) } }
            item {
                FitCard {
                    Text("Theme", style = MaterialTheme.typography.titleSmall)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        ThemeMode.entries.forEachIndexed { i, m ->
                            SegmentedButton(s?.themeMode == m, { vm.setTheme(m) }, SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size)) { Text(m.name.title()) }
                        }
                    }
                }
            }
            item {
                Text(
                    "MyForm AI ${BuildConfig.VERSION_NAME}\nExercise data and images: free-exercise-db (Unlicense, public domain). Food reference values derived from USDA FoodData Central (public domain). Barcode data: Open Food Facts (ODbL). Calorie, body-fat and readiness numbers are estimates, not medical advice.",
                    style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted, modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun NavRow(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    FitCard(onClick = onClick, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Fit.colors.accent)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Fit.colors.muted)
        }
    }
}

// ───────────────────────────── Profile ─────────────────────────────

@HiltViewModel
class ProfileSettingsViewModel @Inject constructor(private val profiles: ProfileService) : BaseViewModel() {
    val profile: StateFlow<UserProfileEntity?> = profiles.activeProfile.state(null)
    fun age(p: UserProfileEntity) = profiles.currentAge(p)
    fun save(p: UserProfileEntity, onDone: () -> Unit) = launchSafe { profiles.updateProfile(p); onDone() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileSettingsScreen(nav: NavController, vm: ProfileSettingsViewModel = hiltViewModel()) {
    val p by vm.profile.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    Scaffold(snackbarHost = { SnackbarHost(host) }, topBar = { ScreenTopBar("Personal profile", onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val profile = p ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        var name by rememberSaveable { mutableStateOf(profile.name) }
        var sex by rememberSaveable { mutableStateOf(profile.sex) }
        var age by rememberSaveable { mutableStateOf(vm.age(profile).toString()) }
        var height by rememberSaveable { mutableStateOf(fmtKg(profile.heightCm)) }
        var activity by rememberSaveable { mutableStateOf(profile.activityLevel) }
        var experience by rememberSaveable { mutableStateOf(profile.experience) }
        var days by rememberSaveable { mutableStateOf(profile.trainingDaysPerWeek) }
        var location by rememberSaveable { mutableStateOf(profile.location) }
        var diet by rememberSaveable { mutableStateOf(profile.dietaryPreference) }
        var steps by rememberSaveable { mutableStateOf(profile.averageDailySteps?.toString() ?: "") }
        val a = age.toIntOrNull(); val h = height.toDecimal()
        val valid = a != null && a in 14..90 && h != null && h in 120.0..230.0

        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name or nickname") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Label("Sex (used by the Mifflin-St Jeor equation)")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Sex.entries.forEach { s -> FilterChip(sex == s, { sex = s }, label = { Text(s.name.title()) }) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(age, { age = it }, "Age", decimal = false, modifier = Modifier.weight(1f))
                NumberField(height, { height = it }, "Height", suffix = "cm", modifier = Modifier.weight(1f))
            }
            Text("Body weight comes from your weigh-ins (Progress tab), so it stays current.", style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
            Label("Daily activity outside training")
            ActivityLevel.entries.forEach { l ->
                Row(Modifier.fillMaxWidth().clickable { activity = l }, verticalAlignment = Alignment.CenterVertically) { RadioButton(activity == l, { activity = l }); Text(l.label, style = MaterialTheme.typography.bodyMedium) }
            }
            NumberField(steps, { steps = it }, "Average daily steps (optional)", decimal = false, modifier = Modifier.fillMaxWidth())
            Label("Training experience")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Experience.entries.forEach { e -> FilterChip(experience == e, { experience = e }, label = { Text(e.label) }) } }
            Label("Training days per week")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { (2..6).forEach { d -> FilterChip(days == d, { days = d }, label = { Text("$d") }) } }
            Label("Where you train")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { TrainingLocation.entries.forEach { l -> FilterChip(location == l, { location = l }, label = { Text(l.name.title()) }) } }
            Label("Dietary preference")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { DietaryPreference.entries.forEach { d -> FilterChip(diet == d, { diet = d }, label = { Text(d.name.title()) }) } }
            InfoNote("Saving recalculates your estimated calorie and macro targets from these details. Your current program is not changed; create a new one from the AI Coach if your schedule changed.")
            Button(
                enabled = valid,
                onClick = {
                    vm.save(
                        profile.copy(
                            name = name.trim().ifBlank { profile.name }, sex = sex, ageYears = a!!, ageSetEpochDay = java.time.LocalDate.now().toEpochDay(),
                            heightCm = h!!, activityLevel = activity, experience = experience, trainingDaysPerWeek = days, location = location,
                            dietaryPreference = diet, averageDailySteps = steps.toIntOrNull(),
                        ),
                    ) { nav.popBackStack() }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Save") }
        }
    }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))

// ───────────────────────────── Goals & targets ─────────────────────────────

@HiltViewModel
class GoalsViewModel @Inject constructor(private val profiles: ProfileService, clock: Clock) : BaseViewModel() {
    val goal: StateFlow<FitnessGoalEntity?> = profiles.activeGoal.state(null)
    val target: StateFlow<NutritionTargetEntity?> = profiles.observeTarget(clock.today()).state(null)
    val review = MutableStateFlow<CalorieAdjustment?>(null)

    fun saveGoal(type: GoalType, targetWeight: Double?, rate: Double?) = launchSafe {
        profiles.updateGoal(type, targetWeight, rate)
        say("Goal saved and targets re-estimated")
    }
    fun recalc() = launchSafe { profiles.recalculateTargets(profiles.requireProfileId(), "Recalculated on request"); say("Targets re-estimated") }
    fun manual(c: Int, p: Int, carbs: Int, f: Int, w: Int) = launchSafe { profiles.setManualTargets(c, p, carbs, f, w); say("Manual targets saved") }
    fun runReview() = launchSafe(showBusy = true) { review.value = profiles.adaptiveReview() ?: CalorieAdjustment.InsufficientData("No profile or target yet.", emptyList()) }
    fun apply(c: CalorieAdjustment.Change) = launchSafe { profiles.applyAdjustment(c); review.value = null; say("New target applied") }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoalsSettingsScreen(nav: NavController, vm: GoalsViewModel = hiltViewModel()) {
    val goal by vm.goal.collectAsStateWithLifecycle()
    val target by vm.target.collectAsStateWithLifecycle()
    val review by vm.review.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    var type by rememberSaveable(goal?.id) { mutableStateOf(goal?.goalType ?: GoalType.LEAN_BULK) }
    var tw by rememberSaveable(goal?.id) { mutableStateOf(goal?.targetWeightKg?.let(::fmtKg) ?: "") }
    var rate by rememberSaveable(goal?.id) { mutableStateOf(goal?.weeklyRateKg?.let { "%.2f".format(kotlin.math.abs(it)) } ?: "") }
    var manualOpen by remember { mutableStateOf(false) }

    Scaffold(snackbarHost = { SnackbarHost(host) }, topBar = { ScreenTopBar("Goal & targets", onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                FitCard {
                    Text("Goal", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { GoalType.entries.forEach { g -> FilterChip(type == g, { type = g }, label = { Text(g.label) }) } }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        NumberField(tw, { tw = it }, "Target weight", suffix = "kg", modifier = Modifier.weight(1f))
                        NumberField(rate, { rate = it.replace("-", "") }, "Weekly change", suffix = "kg", modifier = Modifier.weight(1f), supporting = "Empty = recommended")
                    }
                    Text("For a lean bulk, beginners typically aim for about 0.25–0.5 % of body weight per week. Faster gain is mostly fat.", style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                    Button(onClick = {
                        val r = rate.toDecimal()?.let { if (type == GoalType.CUT) -it else it }
                        vm.saveGoal(type, tw.toDecimal(), r)
                    }, modifier = Modifier.padding(top = 6.dp)) { Text("Save goal") }
                }
            }
            item {
                FitCard {
                    Text("Current daily targets", style = MaterialTheme.typography.titleSmall)
                    val t = target
                    if (t == null) Text("No target yet.", color = Fit.colors.muted)
                    else {
                        Text("${t.calories} kcal · protein ${t.proteinG} g · carbs ${t.carbsG} g · fat ${t.fatG} g · fiber ${t.fiberG} g · water ${t.waterMl / 1000.0} L", style = MaterialTheme.typography.bodyMedium)
                        Pill(t.source.name.title(), Fit.colors.protein, Modifier.padding(top = 4.dp))
                        Text(t.rationale, style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted, modifier = Modifier.padding(top = 4.dp))
                        t.maintenanceEstimate?.let { Text("Estimated maintenance: $it kcal", style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        OutlinedButton(onClick = vm::recalc) { Text("Re-estimate") }
                        OutlinedButton(onClick = { manualOpen = true }) { Text("Set manually") }
                    }
                }
            }
            item {
                FitCard {
                    Text("Adaptive check", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Compares your logged intake with your smoothed weight trend over the last 3 weeks to estimate what you really burn. It never changes on a single weigh-in and never applies changes without you.",
                        style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                    )
                    Button(onClick = vm::runReview, enabled = !busy, modifier = Modifier.padding(top = 6.dp)) { Text("Run check") }
                    when (val r = review) {
                        is CalorieAdjustment.Change -> {
                            Text(r.explanation, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                            Button(onClick = { vm.apply(r) }, modifier = Modifier.padding(top = 6.dp)) { Text("Apply ${r.newCalories} kcal (${if (r.delta > 0) "+" else ""}${r.delta})") }
                        }
                        is CalorieAdjustment.Keep -> Text(r.explanation, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                        is CalorieAdjustment.InsufficientData -> {
                            Text(r.explanation, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                            r.missing.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                        }
                        null -> {}
                    }
                }
            }
        }
    }
    if (manualOpen) ManualTargetDialog(target, onDismiss = { manualOpen = false }) { c, p, cb, f, w -> vm.manual(c, p, cb, f, w); manualOpen = false }
}

@Composable
private fun ManualTargetDialog(t: NutritionTargetEntity?, onDismiss: () -> Unit, onSave: (Int, Int, Int, Int, Int) -> Unit) {
    var c by remember { mutableStateOf(t?.calories?.toString() ?: "") }
    var p by remember { mutableStateOf(t?.proteinG?.toString() ?: "") }
    var cb by remember { mutableStateOf(t?.carbsG?.toString() ?: "") }
    var f by remember { mutableStateOf(t?.fatG?.toString() ?: "") }
    var w by remember { mutableStateOf(t?.waterMl?.toString() ?: "2500") }
    val vals = listOf(c, p, cb, f, w).map { it.toIntOrNull() }
    val macroKcal = (vals[1] ?: 0) * 4 + (vals[2] ?: 0) * 4 + (vals[3] ?: 0) * 9
    val valid = vals.all { it != null } && vals[0]!! in 1200..6000 && vals[4]!! in 500..8000
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manual targets") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NumberField(c, { c = it }, "Calories", suffix = "kcal", decimal = false)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumberField(p, { p = it }, "Protein", suffix = "g", decimal = false, modifier = Modifier.weight(1f))
                    NumberField(cb, { cb = it }, "Carbs", suffix = "g", decimal = false, modifier = Modifier.weight(1f))
                    NumberField(f, { f = it }, "Fat", suffix = "g", decimal = false, modifier = Modifier.weight(1f))
                }
                NumberField(w, { w = it }, "Water", suffix = "ml", decimal = false)
                Text("Macros add up to $macroKcal kcal.", style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onSave(vals[0]!!, vals[1]!!, vals[2]!!, vals[3]!!, vals[4]!!) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ───────────────────────────── Reminders ─────────────────────────────

@HiltViewModel
class NotificationSettingsViewModel @Inject constructor(
    private val dao: SystemDao,
    private val scheduler: ReminderScheduler,
) : BaseViewModel() {
    val reminders: StateFlow<List<ReminderEntity>?> = dao.observeReminders().state(null)
    fun save(r: ReminderEntity) = launchSafe {
        val updated = r.copy(updatedAt = System.currentTimeMillis())
        dao.upsertReminders(listOf(updated))
        scheduler.schedule(updated)
    }
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun NotificationSettingsScreen(nav: NavController, vm: NotificationSettingsViewModel = hiltViewModel()) {
    val list by vm.reminders.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var canPost by remember { mutableStateOf(Channels.canPost(context)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { canPost = Channels.canPost(context) }
    var editingTime by remember { mutableStateOf<ReminderEntity?>(null) }

    Scaffold(topBar = { ScreenTopBar("Reminders", onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val l = list ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!canPost) item {
                FitCard {
                    Text("Notifications are off for MyForm AI", style = MaterialTheme.typography.titleSmall)
                    Button(onClick = {
                        if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else context.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }) { Text("Allow notifications") }
                }
            }
            item { InfoNote("Reminders skip themselves when there's nothing to do: no meal reminder after you've logged three meals, no water reminder once you hit your target, no weigh-in reminder after you've weighed in.") }
            items(l, key = { it.id }) { r ->
                FitCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.type.label, style = MaterialTheme.typography.titleSmall)
                            TextButton(onClick = { editingTime = r }, contentPadding = PaddingValues(0.dp)) { Text("%02d:%02d".format(r.hour, r.minute)) }
                        }
                        Switch(r.enabled, { vm.save(r.copy(enabled = it)) })
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DayOfWeek.entries.forEach { d ->
                            val bit = 1 shl (d.value - 1)
                            FilterChip(
                                r.daysMask and bit != 0,
                                { vm.save(r.copy(daysMask = (r.daysMask xor bit).takeIf { it != 0 } ?: r.daysMask)) },
                                label = { Text(d.getDisplayName(TextStyle.NARROW, Locale.getDefault())) },
                                enabled = r.enabled,
                            )
                        }
                    }
                }
            }
        }
    }
    editingTime?.let { r ->
        val state = rememberTimePickerState(r.hour, r.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { editingTime = null },
            title = { Text(r.type.label) },
            text = { TimePicker(state) },
            confirmButton = { TextButton(onClick = { vm.save(r.copy(hour = state.hour, minute = state.minute)); editingTime = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editingTime = null }) { Text("Cancel") } },
        )
    }
}

// ───────────────────────────── Backup & restore ─────────────────────────────

sealed interface RestoreSource {
    data class Cloud(val type: CloudProviderType, val file: RemoteFile) : RestoreSource
    data class Local(val uri: Uri) : RestoreSource
}

data class ProviderState(val googleConnected: Boolean, val oneDriveConfigured: Boolean, val oneDriveConnected: Boolean)

@HiltViewModel
class BackupViewModel @Inject constructor(
    private val backups: BackupService,
    private val settings: SettingsRepository,
) : BaseViewModel() {
    val app: StateFlow<AppSettings?> = settings.settings.state(null)
    val history: StateFlow<List<CloudBackupRecordEntity>> = backups.history.state(emptyList())
    val providers = MutableStateFlow(ProviderState(false, backups.oneDrive.isConfigured, false))
    val remote = MutableStateFlow<Pair<CloudProviderType, List<RemoteFile>>?>(null)
    val preview = MutableStateFlow<Pair<RestoreSource, BackupPreview>?>(null)
    val report = MutableStateFlow<RestoreReport?>(null)
    val working = MutableStateFlow<String?>(null)

    init { refresh() }

    fun refresh() = launchSafe {
        providers.value = ProviderState(backups.google.isConnected(), backups.oneDrive.isConfigured, backups.oneDrive.isConfigured && backups.oneDrive.isConnected())
    }

    private fun job(label: String, block: suspend () -> Unit) = launchSafe {
        working.value = label
        try { block() } finally { working.value = null }
    }

    suspend fun googleIntent() = backups.google.authorizationIntent()
    fun googleResult(data: Intent?) = launchSafe {
        val ok = backups.google.completeAuthorization(data)
        say(if (ok) "Google Drive connected" else "Google Drive access was not granted")
        if (ok) settings.setBackupProvider(CloudProviderType.GOOGLE_DRIVE)
        refresh()
    }
    fun googleAlreadyAuthorized() = launchSafe { settings.setBackupProvider(CloudProviderType.GOOGLE_DRIVE); say("Google Drive connected"); refresh() }
    fun oneDriveIntent(): Intent = backups.oneDrive.authorizationIntent()
    fun oneDriveResult(data: Intent?) = launchSafe {
        if (data == null) { say("OneDrive sign-in cancelled"); return@launchSafe }
        val ok = backups.oneDrive.completeAuthorization(data)
        say(if (ok) "OneDrive connected" else "OneDrive sign-in failed")
        if (ok) settings.setBackupProvider(CloudProviderType.ONEDRIVE)
        refresh()
    }
    fun disconnect(type: CloudProviderType) = launchSafe {
        backups.provider(type).disconnect()
        if (app.value?.backupProvider == type) { settings.setBackupProvider(null); settings.setAutoBackup(false, app.value?.autoBackupDays ?: 1); backups.schedule(false, 1, true) }
        say("${type.label} disconnected. Backups already in your cloud storage are not deleted.")
        refresh()
    }

    fun backupNow(type: CloudProviderType) = job("Backing up to ${type.label}…") {
        when (val r = backups.backupNow(type)) {
            is BackupOutcome.Verified -> say("Backup verified on ${type.label}: ${r.record.rows} records, ${r.record.photos} photos")
            is BackupOutcome.Failed -> { say("Backup failed: ${r.message}"); if (r.needsReconnect) refresh() }
        }
    }

    fun setPrimary(type: CloudProviderType) = launchSafe { settings.setBackupProvider(type) }

    fun setAuto(enabled: Boolean, days: Int, wifi: Boolean) = launchSafe {
        settings.setAutoBackup(enabled, days); settings.setBackupWifiOnly(wifi)
        backups.schedule(enabled && app.value?.backupProvider != null, days, wifi)
    }

    fun setIncludePhotos(v: Boolean) = launchSafe { settings.setBackupIncludePhotos(v) }

    fun listRemote(type: CloudProviderType) = job("Looking for backups on ${type.label}…") {
        remote.value = type to backups.listRemote(type)
    }

    fun previewRemote(type: CloudProviderType, f: RemoteFile) = job("Downloading backup…") {
        preview.value = RestoreSource.Cloud(type, f) to backups.previewRemote(type, f)
        remote.value = null
    }

    fun previewFile(uri: Uri) = job("Reading backup file…") { preview.value = RestoreSource.Local(uri) to backups.previewFile(uri) }

    fun restore(mode: RestoreMode) = job("Restoring…") {
        val (src, p) = preview.value ?: return@job
        report.value = backups.restore(p, mode, (src as? RestoreSource.Cloud)?.type ?: CloudProviderType.LOCAL_FILE)
        preview.value = null
    }

    fun export(uri: Uri) = job("Exporting…") {
        val rec = backups.exportTo(uri, app.value?.backupIncludePhotos == true)
        say(if (rec.status == BackupStatus.VERIFIED) "Export written and verified (${rec.rows} records, ${rec.photos} photos)" else "Export could not be verified: ${rec.message}")
    }
}

@Composable
fun BackupSettingsScreen(nav: NavController, vm: BackupViewModel = hiltViewModel()) {
    val app by vm.app.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val providers by vm.providers.collectAsStateWithLifecycle()
    val remote by vm.remote.collectAsStateWithLifecycle()
    val preview by vm.preview.collectAsStateWithLifecycle()
    val report by vm.report.collectAsStateWithLifecycle()
    val working by vm.working.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var photoConsent by remember { mutableStateOf(false) }

    val googleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) vm.googleResult(r.data) else vm.say("Google sign-in cancelled")
    }
    val oneDriveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> vm.oneDriveResult(r.data) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> uri?.let(vm::export) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::previewFile) }

    fun connectGoogle() = scope.launch {
        runCatching { vm.googleIntent() }
            .onSuccess { pi -> if (pi == null) vm.googleAlreadyAuthorized() else googleLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build()) }
            .onFailure { vm.say("Google sign-in unavailable: ${it.message}. See docs/API_SETUP.md for the OAuth client setup.") }
    }

    Scaffold(snackbarHost = { SnackbarHost(host) }, topBar = { ScreenTopBar("Backup & restore", onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val s = app ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            working?.let { w -> item { FitCard { Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.CircularProgressIndicator(Modifier.padding(end = 12.dp)); Text(w) } } } }
            item {
                InfoNote("Backups go to a private app folder in your own cloud account that other apps can't see. A backup is only marked successful after the provider confirms the upload and the downloaded copy matches its checksum.")
            }
            item {
                ProviderCard(
                    CloudProviderType.GOOGLE_DRIVE, providers.googleConnected, configured = true, primary = s.backupProvider == CloudProviderType.GOOGLE_DRIVE, busy = working != null,
                    onConnect = { connectGoogle() }, onDisconnect = { vm.disconnect(CloudProviderType.GOOGLE_DRIVE) },
                    onBackup = { vm.backupNow(CloudProviderType.GOOGLE_DRIVE) }, onRestore = { vm.listRemote(CloudProviderType.GOOGLE_DRIVE) },
                    onPrimary = { vm.setPrimary(CloudProviderType.GOOGLE_DRIVE) },
                )
            }
            item {
                ProviderCard(
                    CloudProviderType.ONEDRIVE, providers.oneDriveConnected, configured = providers.oneDriveConfigured, primary = s.backupProvider == CloudProviderType.ONEDRIVE, busy = working != null,
                    onConnect = { runCatching { oneDriveLauncher.launch(vm.oneDriveIntent()) }.onFailure { vm.say(it.message ?: "OneDrive unavailable") } },
                    onDisconnect = { vm.disconnect(CloudProviderType.ONEDRIVE) },
                    onBackup = { vm.backupNow(CloudProviderType.ONEDRIVE) }, onRestore = { vm.listRemote(CloudProviderType.ONEDRIVE) },
                    onPrimary = { vm.setPrimary(CloudProviderType.ONEDRIVE) },
                )
            }
            item {
                FitCard {
                    Text("Automatic backup", style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (s.backupProvider == null) "Connect a provider first" else "To ${s.backupProvider.label}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                        Switch(s.autoBackup, { vm.setAuto(it, s.autoBackupDays, s.backupWifiOnly) }, enabled = s.backupProvider != null)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1 to "Daily", 3 to "Every 3 days", 7 to "Weekly").forEach { (d, l) -> FilterChip(s.autoBackupDays == d, { vm.setAuto(s.autoBackup, d, s.backupWifiOnly) }, label = { Text(l) }) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Only on Wi-Fi", modifier = Modifier.weight(1f))
                        Switch(s.backupWifiOnly, { vm.setAuto(s.autoBackup, s.autoBackupDays, it) })
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Include progress photos")
                            Text("Off by default. Photos are uploaded once and reused by later backups.", style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                        }
                        Switch(s.backupIncludePhotos, { if (it) photoConsent = true else vm.setIncludePhotos(false) })
                    }
                }
            }
            item {
                FitCard {
                    Text("Backup file", style = MaterialTheme.typography.titleSmall)
                    Text("Save a complete backup to your phone, a USB drive or any storage app, and restore from one.", style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        OutlinedButton(onClick = { exportLauncher.launch("myform-backup-${System.currentTimeMillis()}.zip") }, enabled = working == null) { Text("Export") }
                        OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = working == null) { Text("Import") }
                    }
                }
            }
            if (history.isNotEmpty()) {
                item { SectionHeader("History") }
                items(history.take(20), key = { it.id }) { r ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${r.provider.label} · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.createdAt))}", style = MaterialTheme.typography.bodyMedium)
                            Text("${r.rows} records · ${r.photos} photos · ${Formatter.formatShortFileSize(context, r.sizeBytes)}" + (r.message?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                        }
                        Pill(r.status.name.title(), when (r.status) { BackupStatus.VERIFIED -> Fit.colors.good; BackupStatus.FAILED -> Fit.colors.bad; else -> Fit.colors.warn })
                    }
                }
            }
        }
    }

    if (photoConsent) {
        AlertDialog(
            onDismissRequest = { photoConsent = false },
            title = { Text("Upload progress photos?") },
            text = { Text("Your body photos will be copied to your own ${app?.backupProvider?.label ?: "cloud"} storage with each backup. They are not shared with anyone else, and you can turn this off at any time (photos already uploaded stay until you delete those backups).") },
            confirmButton = { TextButton(onClick = { vm.setIncludePhotos(true); photoConsent = false }) { Text("Allow") } },
            dismissButton = { TextButton(onClick = { photoConsent = false }) { Text("Keep photos local") } },
        )
    }
    remote?.let { (type, files) ->
        AlertDialog(
            onDismissRequest = { vm.remote.value = null },
            title = { Text("Backups on ${type.label}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (files.isEmpty()) Text("No backups found.")
                    files.forEach { f ->
                        TextButton(onClick = { vm.previewRemote(type, f) }) {
                            Text("${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(f.createdAt))} · ${Formatter.formatShortFileSize(context, f.size)}")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.remote.value = null }) { Text("Close") } },
        )
    }
    preview?.let { (_, p) -> RestoreDialog(p, onDismiss = { vm.preview.value = null }, onRestore = vm::restore) }
    report?.let { r ->
        AlertDialog(
            onDismissRequest = { vm.report.value = null },
            title = { Text("Restore finished") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(r.summary)
                    if (r.photosMissing > 0) Text("${r.photosMissing} photo(s) could not be restored (not in the backup or checksum mismatch).", color = Fit.colors.warn)
                    r.safetyCopy?.let { Text("A safety copy of your previous data was saved on this phone before replacing.", style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted) }
                }
            },
            confirmButton = { TextButton(onClick = { vm.report.value = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun ProviderCard(
    type: CloudProviderType, connected: Boolean, configured: Boolean, primary: Boolean, busy: Boolean,
    onConnect: () -> Unit, onDisconnect: () -> Unit, onBackup: () -> Unit, onRestore: () -> Unit, onPrimary: () -> Unit,
) {
    FitCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(type.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            when {
                !configured -> Pill("Not set up in this build", Fit.colors.muted)
                connected -> Pill(if (primary) "Connected · automatic" else "Connected", Fit.colors.good)
                else -> Pill("Not connected", Fit.colors.muted)
            }
        }
        if (!configured) {
            Text("This build has no OneDrive client ID. See docs/API_SETUP.md to register one.", style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
            return@FitCard
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            if (!connected) Button(onClick = onConnect, enabled = !busy) { Text("Connect") }
            else {
                Button(onClick = onBackup, enabled = !busy) { Text("Back up now") }
                OutlinedButton(onClick = onRestore, enabled = !busy) { Text("Restore") }
            }
        }
        if (connected) Row {
            if (!primary) TextButton(onClick = onPrimary) { Text("Use for automatic backup") }
            TextButton(onClick = onDisconnect) { Icon(Icons.Default.CloudOff, null); Text(" Disconnect") }
        }
    }
}

@Composable
private fun RestoreDialog(p: BackupPreview, onDismiss: () -> Unit, onRestore: (RestoreMode) -> Unit) {
    var mode by remember { mutableStateOf(RestoreMode.MERGE) }
    var confirmReplace by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restore this backup?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Created ${DateFormat.getDateTimeInstance().format(Date(p.manifest.createdAt))} on ${p.manifest.device} (app ${p.manifest.appVersion}, format ${p.manifest.formatVersion})", style = MaterialTheme.typography.bodySmall)
                Text("${p.manifest.totalRows} records · ${p.manifest.blobs.size} photos" + if (!p.photosEmbedded && p.manifest.blobs.isNotEmpty()) " (downloaded from the cloud)" else "", style = MaterialTheme.typography.bodySmall)
                p.tables.filter { it.incoming > 0 || it.local > 0 }.forEach { t ->
                    Text("${t.name.replace('_', ' ')}: ${t.incoming} in backup · ${t.local} on phone", style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                }
                Row(Modifier.clickable { mode = RestoreMode.MERGE }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(mode == RestoreMode.MERGE, { mode = RestoreMode.MERGE })
                    Column { Text("Merge (recommended)"); Text("Adds missing records; where both have a record, the newer version wins. Nothing on this phone is deleted.", style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted) }
                }
                Row(Modifier.clickable { mode = RestoreMode.REPLACE }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(mode == RestoreMode.REPLACE, { mode = RestoreMode.REPLACE })
                    Column { Text("Replace"); Text("Makes this phone match the backup. Records not in the backup are removed. A safety copy is saved first.", style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (mode == RestoreMode.REPLACE) confirmReplace = true else onRestore(mode) }) { Text("Restore") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (confirmReplace) {
        ConfirmDialog(
            "Replace data on this phone?",
            "Workouts, meals, measurements and photos that are on this phone but not in the backup will be removed. A safety copy is kept on this phone.",
            "Replace", { onRestore(RestoreMode.REPLACE) }, { confirmReplace = false }, destructive = true,
        )
    }
}

// ───────────────────────────── AI settings ─────────────────────────────

@HiltViewModel
class AiSettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val secure: SecureStore,
    private val backend: CoachBackendClient,
) : BaseViewModel() {
    val app: StateFlow<AppSettings?> = settings.settings.state(null)
    val hasToken = MutableStateFlow(secure.has(SecureStore.AI_DEVICE_TOKEN))
    val status = MutableStateFlow<String?>(null)

    fun saveConnection(url: String, token: String) = launchSafe {
        val u = url.trim()
        require(u.isEmpty() || u.startsWith("https://") || u.startsWith("http://10.0.2.2") || u.startsWith("http://localhost")) { "Use an https:// address" }
        settings.setAiBackendUrl(u)
        if (token.isNotBlank()) secure.put(SecureStore.AI_DEVICE_TOKEN, token.trim())
        hasToken.value = secure.has(SecureStore.AI_DEVICE_TOKEN)
        test()
    }
    fun clearToken() { secure.put(SecureStore.AI_DEVICE_TOKEN, null); hasToken.value = false; status.value = null }
    fun test() = launchSafe(showBusy = true) {
        status.value = when (val r = backend.health()) {
            is NetResult.Ok -> "Connected: backend is reachable" + if (!hasToken.value) ", but no device token is saved" else ""
            is NetResult.Offline -> "Can't reach the backend: ${r.cause}"
            is NetResult.HttpError -> r.message
            is NetResult.NotConfigured -> "Not configured"
        }
    }
    fun setShareData(v: Boolean) = launchSafe { settings.setAiShareData(v) }
    fun setIncludeName(v: Boolean) = launchSafe { settings.setAiIncludeName(v) }
    fun setSharePhotos(v: Boolean) = launchSafe { settings.setAiSharePhotos(v) }
}

@Composable
fun AiSettingsScreen(nav: NavController, vm: AiSettingsViewModel = hiltViewModel()) {
    val app by vm.app.collectAsStateWithLifecycle()
    val hasToken by vm.hasToken.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    var photoConsent by remember { mutableStateOf(false) }
    Scaffold(snackbarHost = { SnackbarHost(host) }, topBar = { ScreenTopBar("AI coach", onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val s = app ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        var url by rememberSaveable { mutableStateOf(s.aiBackendUrl) }
        var token by rememberSaveable { mutableStateOf("") }
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FitCard {
                Text("Backend connection", style = MaterialTheme.typography.titleSmall)
                Text("The app never holds an AI API key. It talks to your own MyForm backend (see backend/README), which keeps the key on the server. The device token only lets this phone use that backend.", style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                OutlinedTextField(url, { url = it }, label = { Text("Backend URL (https://…)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                OutlinedTextField(
                    token, { token = it }, label = { Text(if (hasToken) "Device token (saved; enter to replace)" else "Device token") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Button(onClick = { vm.saveConnection(url, token); token = "" }, enabled = !busy) { Text("Save & test") }
                    if (hasToken) OutlinedButton(onClick = vm::clearToken) { Text("Remove token") }
                }
                status?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
            }
            FitCard {
                Text("What the AI may see", style = MaterialTheme.typography.titleSmall)
                Toggle("Share my fitness summary", "Profile numbers, goal, targets, weight trend, recent workouts and nutrition totals, so answers are personal. Without it, only your question is sent.", s.aiShareData, vm::setShareData)
                Toggle("Include my name", "Otherwise the summary is anonymous.", s.aiIncludeName, vm::setIncludeName, enabled = s.aiShareData)
                Toggle("Allow meal photos for estimates", "Only the meal photo you choose is sent, when you tap Estimate. Progress (body) photos are never sent to AI.", s.aiSharePhotos, { if (it) photoConsent = true else vm.setSharePhotos(false) })
            }
            InfoNote("Without a backend, the coach still works offline: it answers common questions from your own data and explains its reasoning.")
        }
    }
    if (photoConsent) ConfirmDialog(
        "Send meal photos to the AI service?", "Meal photos you choose for an estimate are sent to your backend and processed by the AI provider. They are not stored by the app.",
        "Allow", { vm.setSharePhotos(true) }, { photoConsent = false },
    )
}

@Composable
private fun Toggle(title: String, body: String, value: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(body, style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
        }
        Switch(value, onChange, enabled = enabled)
    }
}

// ───────────────────────────── Health Connect ─────────────────────────────

@HiltViewModel
class HealthSettingsViewModel @Inject constructor(
    private val daily: DailyService,
    private val settings: SettingsRepository,
) : BaseViewModel() {
    val app: StateFlow<AppSettings?> = settings.settings.state(null)
    val availability = daily.healthAvailability()
    val permissions = daily.healthPermissions
    val granted = MutableStateFlow(false)
    init { refresh() }
    fun refresh() = launchSafe { granted.value = availability == HealthAvailability.AVAILABLE && daily.healthGranted() }
    fun setEnabled(v: Boolean) = launchSafe { settings.setHealthConnectEnabled(v) }
    fun sync() = launchSafe(showBusy = true) {
        val r = daily.syncHealth(14)
        say("Imported: steps for ${r.stepsDays} days, sleep for ${r.sleepDays} days, ${r.weights} weigh-ins")
    }
}

@Composable
fun HealthSettingsScreen(nav: NavController, vm: HealthSettingsViewModel = hiltViewModel()) {
    val app by vm.app.collectAsStateWithLifecycle()
    val granted by vm.granted.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    val context = LocalContext.current
    val request = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { vm.refresh() }
    Scaffold(snackbarHost = { SnackbarHost(host) }, topBar = { ScreenTopBar("Health Connect", onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoNote("Optional. Imports steps, sleep and body weight from Health Connect. Anything you enter by hand always wins. Nothing is written back.")
            when (vm.availability) {
                HealthAvailability.UNAVAILABLE -> FitCard { Text("Health Connect isn't available on this device. You can enter steps and sleep manually in Recovery.") }
                HealthAvailability.NEEDS_UPDATE -> FitCard {
                    Text("Health Connect needs to be installed or updated.")
                    Button(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata"))) }
                    }) { Text("Open Play Store") }
                }
                HealthAvailability.AVAILABLE -> FitCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Use Health Connect", modifier = Modifier.weight(1f))
                        Switch(app?.healthConnectEnabled == true, vm::setEnabled)
                    }
                    Text(if (granted) "Permissions granted" else "Permissions not granted yet", style = MaterialTheme.typography.bodySmall, color = if (granted) Fit.colors.good else Fit.colors.muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        if (!granted) Button(onClick = { request.launch(vm.permissions) }) { Text("Grant access") }
                        else Button(onClick = vm::sync, enabled = !busy && app?.healthConnectEnabled == true) { Text("Import last 14 days") }
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Privacy ─────────────────────────────

@HiltViewModel
class PrivacyViewModel @Inject constructor(private val privacy: PrivacyService) : BaseViewModel() {
    val connected = MutableStateFlow<List<CloudProviderType>>(emptyList())
    init { launchSafe { connected.value = privacy.connectedProviders() } }
    fun wipe(alsoCloud: Boolean, onDone: () -> Unit) = launchSafe(showBusy = true) {
        val r = privacy.deleteEverything(alsoCloud)
        if (r.cloudErrors.isNotEmpty()) say("Local data deleted. Cloud: ${r.cloudErrors.joinToString()}")
        onDone()
    }
}

@Composable
fun PrivacyScreen(nav: NavController, vm: PrivacyViewModel = hiltViewModel()) {
    val connected by vm.connected.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    var wiping by remember { mutableStateOf(false) }
    Scaffold(snackbarHost = { SnackbarHost(host) }, topBar = { ScreenTopBar("Privacy & data", onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                FitCard {
                    Text("Where your data lives", style = MaterialTheme.typography.titleSmall)
                    listOf(
                        "Everything (workouts, nutrition, measurements, photos, chats) is stored on this phone, in app-private storage.",
                        "Progress photos never leave the phone unless you turn on photo backup.",
                        "Cloud backups go only to your own Google Drive or OneDrive app folder, when you connect one.",
                        "The AI coach receives only your question, plus your fitness summary or a meal photo if you allowed those in AI settings.",
                        "Sign-in tokens are encrypted with a key held in the Android Keystore.",
                        "Android's own device backup is disabled for this app's data, so nothing is copied without you choosing a backup here.",
                    ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
            item {
                FitCard {
                    Text("Your data, your copy", style = MaterialTheme.typography.titleSmall)
                    Text("Export a complete backup file (JSON records plus photos) at any time.", style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                    OutlinedButton(onClick = { nav.navigate(R0.SET_BACKUP) }, modifier = Modifier.padding(top = 6.dp)) { Text("Export or back up") }
                }
            }
            item {
                FitCard {
                    Text("Delete everything", style = MaterialTheme.typography.titleSmall, color = Fit.colors.bad)
                    Text("Removes your profile, all records, photos, downloads, chats, tokens and settings from this phone. Export a backup first if you might want it later.", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { wiping = true }, enabled = !busy, modifier = Modifier.padding(top = 6.dp)) { Text("Delete all my data…") }
                }
            }
        }
    }
    if (wiping) {
        var typed by remember { mutableStateOf("") }
        var cloud by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { wiping = false },
            title = { Text("Delete all data?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This can't be undone. Type DELETE to confirm.")
                    OutlinedTextField(typed, { typed = it }, singleLine = true)
                    if (connected.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(cloud, { cloud = it })
                        Text("Also delete this app's backups from ${connected.joinToString { it.label }}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = typed.trim() == "DELETE", onClick = {
                    wiping = false
                    vm.wipe(cloud) { nav.navigate(R0.ONBOARDING) { popUpTo(0) { inclusive = true } } }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { wiping = false }) { Text("Cancel") } },
        )
    }
}
