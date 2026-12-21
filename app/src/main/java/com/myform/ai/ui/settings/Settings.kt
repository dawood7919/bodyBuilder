package com.myform.ai.ui.settings

import com.myform.ai.domain.i18n.tr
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
import com.myform.ai.data.local.label
import com.myform.ai.data.prefs.LocaleStore
import com.myform.ai.domain.i18n.AppLanguage
import com.myform.ai.domain.i18n.I18n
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
    Scaffold(topBar = { ScreenTopBar(tr("Settings", "الإعدادات"), onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { NavRow(tr("Personal profile", "الملف الشخصي"), tr("Age, height, activity, training days", "العمر، الطول، النشاط، أيام التمرين"), Icons.Default.Person) { nav.navigate(R0.SET_PROFILE) } }
            item { NavRow(tr("Goal & nutrition targets", "الهدف وأهداف التغذية"), tr("Goal, target weight, calories and macros", "الهدف، الوزن المستهدف، السعرات والمغذيات"), Icons.Default.Flag) { nav.navigate(R0.SET_GOALS) } }
            item { NavRow(tr("Reminders", "التذكيرات"), tr("Workouts, meals, water, weekly check-ins", "التمارين، الوجبات، الماء، التسجيلات الأسبوعية"), Icons.Default.Notifications) { nav.navigate(R0.SET_NOTIFICATIONS) } }
            item { NavRow(tr("Backup & restore", "النسخ الاحتياطي والاسترجاع"), tr("Google Drive, OneDrive, file export", "Google Drive، OneDrive، تصدير ملف"), Icons.Default.Backup) { nav.navigate(R0.SET_BACKUP) } }
            item { NavRow(tr("AI coach", "المدرب الذكي"), tr("Backend connection and what is shared", "الاتصال بالخادم وما تتم مشاركته"), Icons.Default.SmartToy) { nav.navigate(R0.SET_AI) } }
            item { NavRow("Health Connect", tr("Steps, sleep and weight import", "استيراد الخطوات والنوم والوزن"), Icons.Default.Favorite) { nav.navigate(R0.SET_HEALTH) } }
            item { NavRow(tr("Offline exercise media", "وسائط التمارين دون إنترنت"), tr("Download images and permitted videos", "تنزيل الصور والفيديوهات المسموح بها"), Icons.Default.Download) { nav.navigate(R0.DOWNLOADS) } }
            item { NavRow(tr("Privacy & data", "الخصوصية والبيانات"), tr("What is stored, export, delete everything", "ما يُحفظ، التصدير، حذف كل شيء"), Icons.Default.PrivacyTip) { nav.navigate(R0.SET_PRIVACY) } }
            item {
                val activity = androidx.activity.compose.LocalActivity.current
                FitCard {
                    Text(tr("Language", "اللغة"), style = MaterialTheme.typography.titleSmall)
                    Text(tr("The app restarts to apply the new language.", "يُعاد تشغيل التطبيق لتطبيق اللغة الجديدة."), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        AppLanguage.entries.forEachIndexed { i, l ->
                            SegmentedButton(I18n.language == l, { if (I18n.language != l && activity != null) LocaleStore.change(activity, l) }, SegmentedButtonDefaults.itemShape(i, AppLanguage.entries.size)) { Text(l.label) }
                        }
                    }
                }
            }
            item {
                FitCard {
                    Text(tr("Theme", "المظهر"), style = MaterialTheme.typography.titleSmall)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        ThemeMode.entries.forEachIndexed { i, m ->
                            SegmentedButton(s?.themeMode == m, { vm.setTheme(m) }, SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size)) { Text(m.label) }
                        }
                    }
                }
            }
            item {
                Text(
                    tr("MyForm AI ${BuildConfig.VERSION_NAME}\nExercise data and images: free-exercise-db (Unlicense, public domain). Food reference values derived from USDA FoodData Central (public domain). Barcode data: Open Food Facts (ODbL). Calorie, body-fat and readiness numbers are estimates, not medical advice.", "MyForm AI ${BuildConfig.VERSION_NAME}\nبيانات التمارين وصورها: free-exercise-db (Unlicense، ملكية عامة). القيم الغذائية مأخوذة من USDA FoodData Central (ملكية عامة). بيانات الباركود: Open Food Facts (ODbL). فيديوهات التمارين من يوتيوب وتُعرض بمشغّل يوتيوب الرسمي. أرقام السعرات والدهون والجاهزية تقديرية وليست استشارة طبية."),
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
    Scaffold(snackbarHost = { SnackbarHost(host) }, topBar = { ScreenTopBar(tr("Personal profile", "الملف الشخصي"), onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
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
            OutlinedTextField(name, { name = it.take(40) }, label = { Text(tr("Name or nickname", "الاسم أو اللقب")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Label(tr("Sex (used by the Mifflin-St Jeor equation)", "الجنس (تستخدمه معادلة Mifflin-St Jeor)"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Sex.entries.forEach { s -> FilterChip(sex == s, { sex = s }, label = { Text(s.label) }) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(age, { age = it }, tr("Age", "العمر"), decimal = false, modifier = Modifier.weight(1f))
                NumberField(height, { height = it }, tr("Height", "الطول"), suffix = tr("cm", "سم"), modifier = Modifier.weight(1f))
            }
            Text(tr("Body weight comes from your weigh-ins (Progress tab), so it stays current.", "وزن الجسم يُؤخذ من تسجيلات وزنك (تبويب التقدّم)، فيبقى محدّثًا دائمًا."), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
            Label(tr("Daily activity outside training", "النشاط اليومي خارج التمرين"))
            ActivityLevel.entries.forEach { l ->
                Row(Modifier.fillMaxWidth().clickable { activity = l }, verticalAlignment = Alignment.CenterVertically) { RadioButton(activity == l, { activity = l }); Text(l.label, style = MaterialTheme.typography.bodyMedium) }
            }
            NumberField(steps, { steps = it }, tr("Average daily steps (optional)", "متوسط الخطوات اليومية (اختياري)"), decimal = false, modifier = Modifier.fillMaxWidth())
            Label(tr("Training experience", "الخبرة في التمرين"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Experience.entries.forEach { e -> FilterChip(experience == e, { experience = e }, label = { Text(e.label) }) } }
            Label(tr("Training days per week", "أيام التمرين في الأسبوع"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { (2..6).forEach { d -> FilterChip(days == d, { days = d }, label = { Text("$d") }) } }
            Label(tr("Where you train", "مكان التمرين"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { TrainingLocation.entries.forEach { l -> FilterChip(location == l, { location = l }, label = { Text(l.label) }) } }
            Label(tr("Dietary preference", "التفضيل الغذائي"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { DietaryPreference.entries.forEach { d -> FilterChip(diet == d, { diet = d }, label = { Text(d.label) }) } }
            InfoNote(tr("Saving recalculates your estimated calorie and macro targets from these details. Your current program is not changed; create a new one from the AI Coach if your schedule changed.", "الحفظ يعيد حساب أهداف السعرات والمغذيات التقديرية من هذه البيانات. برنامجك الحالي لا يتغيّر؛ أنشئ برنامجًا جديدًا من المدرب الذكي إذا تغيّر جدولك."))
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
            ) { Text(tr("Save", "حفظ")) }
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
        say(tr("Goal saved and targets re-estimated", "حُفظ الهدف وأُعيد تقدير الأهداف"))
    }
    fun recalc() = launchSafe { profiles.recalculateTargets(profiles.requireProfileId(), tr("Recalculated on request", "أُعيد الحساب بطلبك")); say(tr("Targets re-estimated", "أُعيد تقدير الأهداف")) }
    fun manual(c: Int, p: Int, carbs: Int, f: Int, w: Int) = launchSafe { profiles.setManualTargets(c, p, carbs, f, w); say(tr("Manual targets saved", "حُفظت الأهداف اليدوية")) }
    fun runReview() = launchSafe(showBusy = true) { review.value = profiles.adaptiveReview() ?: CalorieAdjustment.InsufficientData(tr("No profile or target yet.", "لا يوجد ملف شخصي أو هدف بعد."), emptyList()) }
    fun apply(c: CalorieAdjustment.Change) = launchSafe { profiles.applyAdjustment(c); review.value = null; say(tr("New target applied", "طُبّق الهدف الجديد")) }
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

    Scaffold(snackbarHost = { SnackbarHost(host) }, topBar = { ScreenTopBar(tr("Goal & targets", "الهدف والأهداف اليومية"), onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                FitCard {
                    Text(tr("Goal", "الهدف"), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { GoalType.entries.forEach { g -> FilterChip(type == g, { type = g }, label = { Text(g.label) }) } }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        NumberField(tw, { tw = it }, tr("Target weight", "الوزن المستهدف"), suffix = tr("kg", "كجم"), modifier = Modifier.weight(1f))
                        NumberField(rate, { rate = it.replace("-", "") }, tr("Weekly change", "التغيّر الأسبوعي"), suffix = tr("kg", "كجم"), modifier = Modifier.weight(1f), supporting = tr("Empty = recommended", "فارغ = المُوصى به"))
                    }
                    Text(tr("For a lean bulk, beginners typically aim for about 0.25–0.5 % of body weight per week. Faster gain is mostly fat.", "للتضخيم النظيف، يستهدف المبتدئون عادةً زيادة 0.25–0.5% من وزن الجسم أسبوعيًا. الزيادة الأسرع غالبًا دهون."), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                    Button(onClick = {
                        val r = rate.toDecimal()?.let { if (type == GoalType.CUT) -it else it }
                        vm.saveGoal(type, tw.toDecimal(), r)
                    }, modifier = Modifier.padding(top = 6.dp)) { Text(tr("Save goal", "احفظ الهدف")) }
                }
            }
            item {
                FitCard {
                    Text(tr("Current daily targets", "الأهداف اليومية الحالية"), style = MaterialTheme.typography.titleSmall)
                    val t = target
                    if (t == null) Text(tr("No target yet.", "لا يوجد هدف بعد."), color = Fit.colors.muted)
                    else {
                        Text(tr("${t.calories} kcal · protein ${t.proteinG} g · carbs ${t.carbsG} g · fat ${t.fatG} g · fiber ${t.fiberG} g · water ${t.waterMl / 1000.0} L", "${t.calories} سعرة · بروتين ${t.proteinG} جم · كربوهيدرات ${t.carbsG} جم · دهون ${t.fatG} جم · ألياف ${t.fiberG} جم · ماء ${t.waterMl / 1000.0} لتر"), style = MaterialTheme.typography.bodyMedium)
                        Pill(t.source.label, Fit.colors.protein, Modifier.padding(top = 4.dp))
                        Text(t.rationale, style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted, modifier = Modifier.padding(top = 4.dp))
                        t.maintenanceEstimate?.let { Text(tr("Estimated maintenance: $it kcal", "سعرات الثبات التقديرية: $it سعرة"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        OutlinedButton(onClick = vm::recalc) { Text(tr("Re-estimate", "أعد التقدير")) }
                        OutlinedButton(onClick = { manualOpen = true }) { Text(tr("Set manually", "اضبط يدويًا")) }
                    }
                }
            }
            item {
                FitCard {
                    Text(tr("Adaptive check", "الفحص التكيّفي"), style = MaterialTheme.typography.titleSmall)
                    Text(
                        tr("Compares your logged intake with your smoothed weight trend over the last 3 weeks to estimate what you really burn. It never changes on a single weigh-in and never applies changes without you.", "يقارن ما سجّلته من أكل باتجاه وزنك المُنعَّم في آخر 3 أسابيع ليقدّر ما تحرقه فعلًا. لا يتغيّر بناءً على قراءة وزن واحدة، ولا يطبّق أي تغيير بدون موافقتك."),
                        style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                    )
                    Button(onClick = vm::runReview, enabled = !busy, modifier = Modifier.padding(top = 6.dp)) { Text(tr("Run check", "شغّل الفحص")) }
                    when (val r = review) {
                        is CalorieAdjustment.Change -> {
                            Text(r.explanation, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                            Button(onClick = { vm.apply(r) }, modifier = Modifier.padding(top = 6.dp)) { Text(tr("Apply ${r.newCalories} kcal (${if (r.delta > 0) "+" else ""}${r.delta})", "طبّق ${r.newCalories} سعرة (${if (r.delta > 0) "+" else ""}${r.delta})")) }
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
        title = { Text(tr("Manual targets", "أهداف يدوية")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NumberField(c, { c = it }, tr("Calories", "السعرات"), suffix = tr("kcal", "سعرة"), decimal = false)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumberField(p, { p = it }, tr("Protein", "بروتين"), suffix = "g", decimal = false, modifier = Modifier.weight(1f))
                    NumberField(cb, { cb = it }, tr("Carbs", "كربوهيدرات"), suffix = "g", decimal = false, modifier = Modifier.weight(1f))
                    NumberField(f, { f = it }, tr("Fat", "دهون"), suffix = "g", decimal = false, modifier = Modifier.weight(1f))
                }
                NumberField(w, { w = it }, tr("Water", "الماء"), suffix = tr("ml", "مل"), decimal = false)
                Text(tr("Macros add up to $macroKcal kcal.", "مجموع المغذيات $macroKcal سعرة."), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onSave(vals[0]!!, vals[1]!!, vals[2]!!, vals[3]!!, vals[4]!!) }) { Text(tr("Save", "حفظ")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "إلغاء")) } },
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

    Scaffold(topBar = { ScreenTopBar(tr("Reminders", "التذكيرات"), onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val l = list ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!canPost) item {
                FitCard {
                    Text(tr("Notifications are off for MyForm AI", "الإشعارات متوقفة لتطبيق MyForm AI"), style = MaterialTheme.typography.titleSmall)
                    Button(onClick = {
                        if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else context.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }) { Text(tr("Allow notifications", "السماح بالإشعارات")) }
                }
            }
            item { InfoNote(tr("Reminders skip themselves when there's nothing to do: no meal reminder after you've logged three meals, no water reminder once you hit your target, no weigh-in reminder after you've weighed in.", "التذكيرات تتخطّى نفسها إذا لم يكن هناك ما تفعله: لا تذكير بالوجبات بعد تسجيل ثلاث وجبات، ولا تذكير بالماء بعد بلوغ هدفك، ولا تذكير بالوزن بعد أن تزن نفسك.")) }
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
            confirmButton = { TextButton(onClick = { vm.save(r.copy(hour = state.hour, minute = state.minute)); editingTime = null }) { Text(tr("Save", "حفظ")) } },
            dismissButton = { TextButton(onClick = { editingTime = null }) { Text(tr("Cancel", "إلغاء")) } },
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
        say(if (ok) tr("Google Drive connected", "تم ربط Google Drive") else tr("Google Drive access was not granted", "لم يُمنح الوصول إلى Google Drive"))
        if (ok) settings.setBackupProvider(CloudProviderType.GOOGLE_DRIVE)
        refresh()
    }
    fun googleAlreadyAuthorized() = launchSafe { settings.setBackupProvider(CloudProviderType.GOOGLE_DRIVE); say(tr("Google Drive connected", "تم ربط Google Drive")); refresh() }
    fun oneDriveIntent(): Intent = backups.oneDrive.authorizationIntent()
    fun oneDriveResult(data: Intent?) = launchSafe {
        if (data == null) { say(tr("OneDrive sign-in cancelled", "أُلغي تسجيل الدخول إلى OneDrive")); return@launchSafe }
        val ok = backups.oneDrive.completeAuthorization(data)
        say(if (ok) tr("OneDrive connected", "تم ربط OneDrive") else tr("OneDrive sign-in failed", "فشل تسجيل الدخول إلى OneDrive"))
        if (ok) settings.setBackupProvider(CloudProviderType.ONEDRIVE)
        refresh()
    }
    fun disconnect(type: CloudProviderType) = launchSafe {
        backups.provider(type).disconnect()
        if (app.value?.backupProvider == type) { settings.setBackupProvider(null); settings.setAutoBackup(false, app.value?.autoBackupDays ?: 1); backups.schedule(false, 1, true) }
        say(tr("${type.label} disconnected. Backups already in your cloud storage are not deleted.", "فُصل ${type.label}. النسخ الموجودة في تخزينك السحابي لم تُحذف."))
        refresh()
    }

    fun backupNow(type: CloudProviderType) = job(tr("Backing up to ${type.label}…", "جارٍ النسخ الاحتياطي إلى ${type.label}…")) {
        when (val r = backups.backupNow(type)) {
            is BackupOutcome.Verified -> say(tr("Backup verified on ${type.label}: ${r.record.rows} records, ${r.record.photos} photos", "تم التحقق من النسخة على ${type.label}: ${r.record.rows} سجل، ${r.record.photos} صورة"))
            is BackupOutcome.Failed -> { say(tr("Backup failed: ${r.message}", "فشل النسخ الاحتياطي: ${r.message}")); if (r.needsReconnect) refresh() }
        }
    }

    fun setPrimary(type: CloudProviderType) = launchSafe { settings.setBackupProvider(type) }

    fun setAuto(enabled: Boolean, days: Int, wifi: Boolean) = launchSafe {
        settings.setAutoBackup(enabled, days); settings.setBackupWifiOnly(wifi)
        backups.schedule(enabled && app.value?.backupProvider != null, days, wifi)
    }

    fun setIncludePhotos(v: Boolean) = launchSafe { settings.setBackupIncludePhotos(v) }

    fun listRemote(type: CloudProviderType) = job(tr("Looking for backups on ${type.label}…", "جارٍ البحث عن نسخ احتياطية في ${type.label}…")) {
        remote.value = type to backups.listRemote(type)
    }

    fun previewRemote(type: CloudProviderType, f: RemoteFile) = job(tr("Downloading backup…", "جارٍ تنزيل النسخة…")) {
        preview.value = RestoreSource.Cloud(type, f) to backups.previewRemote(type, f)
        remote.value = null
    }

    fun previewFile(uri: Uri) = job(tr("Reading backup file…", "جارٍ قراءة ملف النسخة…")) { preview.value = RestoreSource.Local(uri) to backups.previewFile(uri) }

    fun restore(mode: RestoreMode) = job(tr("Restoring…", "جارٍ الاسترجاع…")) {
        val (src, p) = preview.value ?: return@job
        report.value = backups.restore(p, mode, (src as? RestoreSource.Cloud)?.type ?: CloudProviderType.LOCAL_FILE)
        preview.value = null
    }

    fun export(uri: Uri) = job(tr("Exporting…", "جارٍ التصدير…")) {
        val rec = backups.exportTo(uri, app.value?.backupIncludePhotos == true)
        say(if (rec.status == BackupStatus.VERIFIED) tr("Export written and verified (${rec.rows} records, ${rec.photos} photos)", "كُتب ملف التصدير وتم التحقق منه (${rec.rows} سجل، ${rec.photos} صورة)") else tr("Export could not be verified: ${rec.message}", "تعذّر التحقق من ملف التصدير: ${rec.message}"))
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
        if (r.resultCode == Activity.RESULT_OK) vm.googleResult(r.data) else vm.say(tr("Google sign-in cancelled", "أُلغي تسجيل الدخول إلى Google"))
    }
    val oneDriveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> vm.oneDriveResult(r.data) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> uri?.let(vm::export) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::previewFile) }

    fun connectGoogle() = scope.launch {
        runCatching { vm.googleIntent() }
            .onSuccess { pi -> if (pi == null) vm.googleAlreadyAuthorized() else googleLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build()) }
            .onFailure { vm.say(tr("Google sign-in unavailable: ${it.message}. See docs/API_SETUP.md for the OAuth client setup.", "تسجيل الدخول إلى Google غير متاح: ${it.message}. راجع docs/API_SETUP.md لإعداد OAuth.")) }
    }

    Scaffold(snackbarHost = { SnackbarHost(host) }, topBar = { ScreenTopBar(tr("Backup & restore", "النسخ الاحتياطي والاسترجاع"), onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val s = app ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            working?.let { w -> item { FitCard { Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.CircularProgressIndicator(Modifier.padding(end = 12.dp)); Text(w) } } } }
            item {
                InfoNote(tr("Backups go to a private app folder in your own cloud account that other apps can't see. A backup is only marked successful after the provider confirms the upload and the downloaded copy matches its checksum.", "تُحفظ النسخ في مجلد خاص بالتطبيق داخل حسابك السحابي لا تراه التطبيقات الأخرى. لا تُعتبر النسخة ناجحة إلا بعد أن يؤكد المزوّد الرفع وتطابق النسخة المنزّلة بصمتها."))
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
                    onConnect = { runCatching { oneDriveLauncher.launch(vm.oneDriveIntent()) }.onFailure { vm.say(it.message ?: tr("OneDrive unavailable", "OneDrive غير متاح")) } },
                    onDisconnect = { vm.disconnect(CloudProviderType.ONEDRIVE) },
                    onBackup = { vm.backupNow(CloudProviderType.ONEDRIVE) }, onRestore = { vm.listRemote(CloudProviderType.ONEDRIVE) },
                    onPrimary = { vm.setPrimary(CloudProviderType.ONEDRIVE) },
                )
            }
            item {
                FitCard {
                    Text(tr("Automatic backup", "النسخ التلقائي"), style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (s.backupProvider == null) tr("Connect a provider first", "اربط مزوّدًا أولًا") else tr("To ${s.backupProvider.label}", "إلى ${s.backupProvider.label}"), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                        Switch(s.autoBackup, { vm.setAuto(it, s.autoBackupDays, s.backupWifiOnly) }, enabled = s.backupProvider != null)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1 to tr("Daily", "يوميًا"), 3 to tr("Every 3 days", "كل 3 أيام"), 7 to tr("Weekly", "أسبوعيًا")).forEach { (d, l) -> FilterChip(s.autoBackupDays == d, { vm.setAuto(s.autoBackup, d, s.backupWifiOnly) }, label = { Text(l) }) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Only on Wi-Fi", "عبر Wi-Fi فقط"), modifier = Modifier.weight(1f))
                        Switch(s.backupWifiOnly, { vm.setAuto(s.autoBackup, s.autoBackupDays, it) })
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("Include progress photos", "تضمين صور التقدّم"))
                            Text(tr("Off by default. Photos are uploaded once and reused by later backups.", "متوقف افتراضيًا. الصور تُرفع مرة واحدة وتُعاد استخدامها في النسخ اللاحقة."), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                        }
                        Switch(s.backupIncludePhotos, { if (it) photoConsent = true else vm.setIncludePhotos(false) })
                    }
                }
            }
            item {
                FitCard {
                    Text(tr("Backup file", "ملف النسخة الاحتياطية"), style = MaterialTheme.typography.titleSmall)
                    Text(tr("Save a complete backup to your phone, a USB drive or any storage app, and restore from one.", "احفظ نسخة كاملة على جوالك أو ذاكرة USB أو أي تطبيق تخزين، واسترجع منها."), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        OutlinedButton(onClick = { exportLauncher.launch("myform-backup-${System.currentTimeMillis()}.zip") }, enabled = working == null) { Text(tr("Export", "تصدير")) }
                        OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = working == null) { Text(tr("Import", "استيراد")) }
                    }
                }
            }
            if (history.isNotEmpty()) {
                item { SectionHeader(tr("History", "السجل")) }
                items(history.take(20), key = { it.id }) { r ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${r.provider.label} · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.createdAt))}", style = MaterialTheme.typography.bodyMedium)
                            Text(tr("${r.rows} records · ${r.photos} photos · ${Formatter.formatShortFileSize(context, r.sizeBytes)}", "${r.rows} سجل · ${r.photos} صورة · ${Formatter.formatShortFileSize(context, r.sizeBytes)}") + (r.message?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                        }
                        Pill(r.status.label, when (r.status) { BackupStatus.VERIFIED -> Fit.colors.good; BackupStatus.FAILED -> Fit.colors.bad; else -> Fit.colors.warn })
                    }
                }
            }
        }
    }

    if (photoConsent) {
        AlertDialog(
            onDismissRequest = { photoConsent = false },
            title = { Text(tr("Upload progress photos?", "رفع صور التقدّم؟")) },
            text = { Text(tr("Your body photos will be copied to your own ${app?.backupProvider?.label ?: "cloud"} storage with each backup. They are not shared with anyone else, and you can turn this off at any time (photos already uploaded stay until you delete those backups).", "ستُنسخ صور جسمك إلى تخزينك الخاص في ${app?.backupProvider?.label ?: "السحابة"} مع كل نسخة احتياطية. لا تُشارك مع أي أحد، ويمكنك إيقاف ذلك في أي وقت (الصور المرفوعة تبقى حتى تحذف تلك النسخ).")) },
            confirmButton = { TextButton(onClick = { vm.setIncludePhotos(true); photoConsent = false }) { Text(tr("Allow", "السماح")) } },
            dismissButton = { TextButton(onClick = { photoConsent = false }) { Text(tr("Keep photos local", "إبقاء الصور على الجوال")) } },
        )
    }
    remote?.let { (type, files) ->
        AlertDialog(
            onDismissRequest = { vm.remote.value = null },
            title = { Text(tr("Backups on ${type.label}", "النسخ على ${type.label}")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (files.isEmpty()) Text(tr("No backups found.", "لا توجد نسخ احتياطية."))
                    files.forEach { f ->
                        TextButton(onClick = { vm.previewRemote(type, f) }) {
                            Text("${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(f.createdAt))} · ${Formatter.formatShortFileSize(context, f.size)}")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.remote.value = null }) { Text(tr("Close", "إغلاق")) } },
        )
    }
    preview?.let { (_, p) -> RestoreDialog(p, onDismiss = { vm.preview.value = null }, onRestore = vm::restore) }
    report?.let { r ->
        AlertDialog(
            onDismissRequest = { vm.report.value = null },
            title = { Text(tr("Restore finished", "اكتمل الاسترجاع")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(r.summary)
                    if (r.photosMissing > 0) Text(tr("${r.photosMissing} photo(s) could not be restored (not in the backup or checksum mismatch).", "تعذّر استرجاع ${r.photosMissing} صورة (غير موجودة في النسخة أو بصمتها غير مطابقة)."), color = Fit.colors.warn)
                    r.safetyCopy?.let { Text(tr("A safety copy of your previous data was saved on this phone before replacing.", "حُفظت نسخة أمان من بياناتك السابقة على هذا الجوال قبل الاستبدال."), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted) }
                }
            },
            confirmButton = { TextButton(onClick = { vm.report.value = null }) { Text(tr("OK", "حسنًا")) } },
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
                !configured -> Pill(tr("Not set up in this build", "غير مُعدّ في هذه النسخة"), Fit.colors.muted)
                connected -> Pill(if (primary) tr("Connected · automatic", "متصل · تلقائي") else tr("Connected", "متصل"), Fit.colors.good)
                else -> Pill(tr("Not connected", "غير متصل"), Fit.colors.muted)
            }
        }
        if (!configured) {
            Text(tr("This build has no OneDrive client ID. See docs/API_SETUP.md to register one.", "هذه النسخة بدون معرّف عميل OneDrive. راجع docs/API_SETUP.md لتسجيله."), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
            return@FitCard
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            if (!connected) Button(onClick = onConnect, enabled = !busy) { Text(tr("Connect", "ربط")) }
            else {
                Button(onClick = onBackup, enabled = !busy) { Text(tr("Back up now", "انسخ الآن")) }
                OutlinedButton(onClick = onRestore, enabled = !busy) { Text(tr("Restore", "استرجاع")) }
            }
        }
        if (connected) Row {
            if (!primary) TextButton(onClick = onPrimary) { Text(tr("Use for automatic backup", "استخدمه للنسخ التلقائي")) }
            TextButton(onClick = onDisconnect) { Icon(Icons.Default.CloudOff, null); Text(tr(" Disconnect", " فصل")) }
        }
    }
}

@Composable
private fun RestoreDialog(p: BackupPreview, onDismiss: () -> Unit, onRestore: (RestoreMode) -> Unit) {
    var mode by remember { mutableStateOf(RestoreMode.MERGE) }
    var confirmReplace by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Restore this backup?", "استرجاع هذه النسخة؟")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tr("Created ${DateFormat.getDateTimeInstance().format(Date(p.manifest.createdAt))} on ${p.manifest.device} (app ${p.manifest.appVersion}, format ${p.manifest.formatVersion})", "أُنشئت ${DateFormat.getDateTimeInstance().format(Date(p.manifest.createdAt))} على ${p.manifest.device} (التطبيق ${p.manifest.appVersion}، الصيغة ${p.manifest.formatVersion})"), style = MaterialTheme.typography.bodySmall)
                Text(tr("${p.manifest.totalRows} records · ${p.manifest.blobs.size} photos", "${p.manifest.totalRows} سجل · ${p.manifest.blobs.size} صورة") + if (!p.photosEmbedded && p.manifest.blobs.isNotEmpty()) tr(" (downloaded from the cloud)", " (منزّلة من السحابة)") else "", style = MaterialTheme.typography.bodySmall)
                p.tables.filter { it.incoming > 0 || it.local > 0 }.forEach { t ->
                    Text(tr("${t.name.replace('_', ' ')}: ${t.incoming} in backup · ${t.local} on phone", "${t.name.replace('_', ' ')}: ${t.incoming} في النسخة · ${t.local} على الجوال"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                }
                Row(Modifier.clickable { mode = RestoreMode.MERGE }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(mode == RestoreMode.MERGE, { mode = RestoreMode.MERGE })
                    Column { Text(tr("Merge (recommended)", "دمج (مُوصى به)")); Text(tr("Adds missing records; where both have a record, the newer version wins. Nothing on this phone is deleted.", "يضيف السجلات الناقصة، وعند وجود السجل في الطرفين تُعتمد النسخة الأحدث. لا يُحذف شيء من هذا الجوال."), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted) }
                }
                Row(Modifier.clickable { mode = RestoreMode.REPLACE }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(mode == RestoreMode.REPLACE, { mode = RestoreMode.REPLACE })
                    Column { Text(tr("Replace", "استبدال")); Text(tr("Makes this phone match the backup. Records not in the backup are removed. A safety copy is saved first.", "يجعل هذا الجوال مطابقًا للنسخة. السجلات غير الموجودة فيها تُحذف. تُحفظ نسخة أمان أولًا."), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (mode == RestoreMode.REPLACE) confirmReplace = true else onRestore(mode) }) { Text(tr("Restore", "استرجاع")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "إلغاء")) } },
    )
    if (confirmReplace) {
        ConfirmDialog(
            tr("Replace data on this phone?", "استبدال البيانات على هذا الجوال؟"),
            tr("Workouts, meals, measurements and photos that are on this phone but not in the backup will be removed. A safety copy is kept on this phone.", "التمارين والوجبات والقياسات والصور الموجودة على الجوال وغير الموجودة في النسخة ستُحذف. تبقى نسخة أمان على هذا الجوال."),
            tr("Replace", "استبدال"), { onRestore(RestoreMode.REPLACE) }, { confirmReplace = false }, destructive = true,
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
        require(u.isEmpty() || u.startsWith("https://") || u.startsWith("http://10.0.2.2") || u.startsWith("http://localhost")) { tr("Use an https:// address", "استخدم عنوانًا يبدأ بـ https://") }
        settings.setAiBackendUrl(u)
        if (token.isNotBlank()) secure.put(SecureStore.AI_DEVICE_TOKEN, token.trim())
        hasToken.value = secure.has(SecureStore.AI_DEVICE_TOKEN)
        test()
    }
    fun clearToken() { secure.put(SecureStore.AI_DEVICE_TOKEN, null); hasToken.value = false; status.value = null }
    fun test() = launchSafe(showBusy = true) {
        status.value = when (val r = backend.health()) {
            is NetResult.Ok -> tr("Connected: backend is reachable", "متصل: الخادم يستجيب") + if (!hasToken.value) tr(", but no device token is saved", "، لكن لا يوجد رمز جهاز محفوظ") else ""
            is NetResult.Offline -> tr("Can't reach the backend: ${r.cause}", "تعذّر الوصول إلى الخادم: ${r.cause}")
            is NetResult.HttpError -> r.message
            is NetResult.NotConfigured -> tr("Not configured", "غير مُعدّ")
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
    Scaffold(snackbarHost = { SnackbarHost(host) }, topBar = { ScreenTopBar(tr("AI coach", "المدرب الذكي"), onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val s = app ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        var url by rememberSaveable { mutableStateOf(s.aiBackendUrl) }
        var token by rememberSaveable { mutableStateOf("") }
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FitCard {
                Text(tr("Backend connection", "الاتصال بالخادم"), style = MaterialTheme.typography.titleSmall)
                Text(tr("The app never holds an AI API key. It talks to your own MyForm backend (see backend/README), which keeps the key on the server. The device token only lets this phone use that backend.", "التطبيق لا يحمل أي مفتاح API للذكاء الاصطناعي. يتصل بخادم MyForm الخاص بك (راجع backend/README) الذي يحفظ المفتاح على الخادم. رمز الجهاز يسمح لهذا الجوال فقط باستخدام ذلك الخادم."), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                OutlinedTextField(url, { url = it }, label = { Text(tr("Backend URL (https://…)", "عنوان الخادم (https://…)")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                OutlinedTextField(
                    token, { token = it }, label = { Text(if (hasToken) tr("Device token (saved; enter to replace)", "رمز الجهاز (محفوظ؛ أدخل رمزًا جديدًا للاستبدال)") else tr("Device token", "رمز الجهاز")) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Button(onClick = { vm.saveConnection(url, token); token = "" }, enabled = !busy) { Text(tr("Save & test", "احفظ واختبر")) }
                    if (hasToken) OutlinedButton(onClick = vm::clearToken) { Text(tr("Remove token", "إزالة الرمز")) }
                }
                status?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
            }
            FitCard {
                Text(tr("What the AI may see", "ما يمكن للذكاء الاصطناعي رؤيته"), style = MaterialTheme.typography.titleSmall)
                Toggle(tr("Share my fitness summary", "شارك ملخص لياقتي"), tr("Profile numbers, goal, targets, weight trend, recent workouts and nutrition totals, so answers are personal. Without it, only your question is sent.", "أرقام ملفك، الهدف، الأهداف اليومية، اتجاه الوزن، آخر التمارين، وإجماليات التغذية، لتكون الإجابات مخصّصة لك. بدونه يُرسل سؤالك فقط."), s.aiShareData, vm::setShareData)
                Toggle(tr("Include my name", "تضمين اسمي"), tr("Otherwise the summary is anonymous.", "وإلا يكون الملخص بدون اسم."), s.aiIncludeName, vm::setIncludeName, enabled = s.aiShareData)
                Toggle(tr("Allow meal photos for estimates", "السماح بصور الوجبات للتقدير"), tr("Only the meal photo you choose is sent, when you tap Estimate. Progress (body) photos are never sent to AI.", "تُرسل فقط صورة الوجبة التي تختارها عند الضغط على \"تقدير\". صور التقدّم (الجسم) لا تُرسل للذكاء الاصطناعي أبدًا."), s.aiSharePhotos, { if (it) photoConsent = true else vm.setSharePhotos(false) })
            }
            InfoNote(tr("Without a backend, the coach still works offline: it answers common questions from your own data and explains its reasoning.", "بدون خادم، يعمل المدرب دون اتصال: يجيب عن الأسئلة الشائعة من بياناتك ويشرح أسبابه."))
        }
    }
    if (photoConsent) ConfirmDialog(
        tr("Send meal photos to the AI service?", "إرسال صور الوجبات لخدمة الذكاء الاصطناعي؟"), tr("Meal photos you choose for an estimate are sent to your backend and processed by the AI provider. They are not stored by the app.", "صور الوجبات التي تختارها للتقدير تُرسل لخادمك ويعالجها مزوّد الذكاء الاصطناعي. التطبيق لا يحفظها."),
        tr("Allow", "السماح"), { vm.setSharePhotos(true) }, { photoConsent = false },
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
        say(tr("Imported: steps for ${r.stepsDays} days, sleep for ${r.sleepDays} days, ${r.weights} weigh-ins", "تم الاستيراد: الخطوات لـ${r.stepsDays} يوم، النوم لـ${r.sleepDays} يوم، ${r.weights} قراءة وزن"))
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
            InfoNote(tr("Optional. Imports steps, sleep and body weight from Health Connect. Anything you enter by hand always wins. Nothing is written back.", "اختياري. يستورد الخطوات والنوم ووزن الجسم من Health Connect. ما تُدخله يدويًا له الأولوية دائمًا. لا يُكتب شيء في Health Connect."))
            when (vm.availability) {
                HealthAvailability.UNAVAILABLE -> FitCard { Text(tr("Health Connect isn't available on this device. You can enter steps and sleep manually in Recovery.", "Health Connect غير متاح على هذا الجهاز. يمكنك إدخال الخطوات والنوم يدويًا في قسم التعافي.")) }
                HealthAvailability.NEEDS_UPDATE -> FitCard {
                    Text(tr("Health Connect needs to be installed or updated.", "يجب تثبيت Health Connect أو تحديثه."))
                    Button(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata"))) }
                    }) { Text(tr("Open Play Store", "افتح متجر Play")) }
                }
                HealthAvailability.AVAILABLE -> FitCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Use Health Connect", "استخدم Health Connect"), modifier = Modifier.weight(1f))
                        Switch(app?.healthConnectEnabled == true, vm::setEnabled)
                    }
                    Text(if (granted) tr("Permissions granted", "الأذونات ممنوحة") else tr("Permissions not granted yet", "الأذونات لم تُمنح بعد"), style = MaterialTheme.typography.bodySmall, color = if (granted) Fit.colors.good else Fit.colors.muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        if (!granted) Button(onClick = { request.launch(vm.permissions) }) { Text(tr("Grant access", "امنح الوصول")) }
                        else Button(onClick = vm::sync, enabled = !busy && app?.healthConnectEnabled == true) { Text(tr("Import last 14 days", "استورد آخر 14 يومًا")) }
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
        if (r.cloudErrors.isNotEmpty()) say(tr("Local data deleted. Cloud: ${r.cloudErrors.joinToString()}", "حُذفت البيانات المحلية. السحابة: ${r.cloudErrors.joinToString()}"))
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
    Scaffold(snackbarHost = { SnackbarHost(host) }, topBar = { ScreenTopBar(tr("Privacy & data", "الخصوصية والبيانات"), onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                FitCard {
                    Text(tr("Where your data lives", "أين تُحفظ بياناتك"), style = MaterialTheme.typography.titleSmall)
                    listOf(
                        tr("Everything (workouts, nutrition, measurements, photos, chats) is stored on this phone, in app-private storage.", "كل شيء (التمارين، التغذية، القياسات، الصور، المحادثات) محفوظ على هذا الجوال في تخزين خاص بالتطبيق."),
                        tr("Progress photos never leave the phone unless you turn on photo backup.", "صور التقدّم لا تغادر الجوال أبدًا ما لم تفعّل نسخ الصور احتياطيًا."),
                        tr("Cloud backups go only to your own Google Drive or OneDrive app folder, when you connect one.", "النسخ السحابية تذهب فقط إلى مجلد التطبيق في Google Drive أو OneDrive الخاص بك، عند ربط أحدهما."),
                        tr("The AI coach receives only your question, plus your fitness summary or a meal photo if you allowed those in AI settings.", "المدرب الذكي يستلم سؤالك فقط، بالإضافة لملخص لياقتك أو صورة وجبة إن سمحت بذلك في الإعدادات."),
                        tr("Sign-in tokens are encrypted with a key held in the Android Keystore.", "رموز تسجيل الدخول مشفّرة بمفتاح محفوظ في Android Keystore."),
                        tr("Android's own device backup is disabled for this app's data, so nothing is copied without you choosing a backup here.", "النسخ الاحتياطي التلقائي لنظام أندرويد معطّل لبيانات هذا التطبيق، فلا يُنسخ شيء إلا إذا اخترت نسخة احتياطية من هنا."),
                    ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
            item {
                FitCard {
                    Text(tr("Your data, your copy", "بياناتك، نسختك"), style = MaterialTheme.typography.titleSmall)
                    Text(tr("Export a complete backup file (JSON records plus photos) at any time.", "صدّر ملف نسخة احتياطية كاملًا (سجلات JSON مع الصور) في أي وقت."), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                    OutlinedButton(onClick = { nav.navigate(R0.SET_BACKUP) }, modifier = Modifier.padding(top = 6.dp)) { Text(tr("Export or back up", "صدّر أو انسخ احتياطيًا")) }
                }
            }
            item {
                FitCard {
                    Text(tr("Delete everything", "حذف كل شيء"), style = MaterialTheme.typography.titleSmall, color = Fit.colors.bad)
                    Text(tr("Removes your profile, all records, photos, downloads, chats, tokens and settings from this phone. Export a backup first if you might want it later.", "يحذف ملفك وكل السجلات والصور والتنزيلات والمحادثات والرموز والإعدادات من هذا الجوال. صدّر نسخة احتياطية أولًا إن كنت قد تحتاجها."), style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { wiping = true }, enabled = !busy, modifier = Modifier.padding(top = 6.dp)) { Text(tr("Delete all my data…", "حذف كل بياناتي…")) }
                }
            }
        }
    }
    if (wiping) {
        var typed by remember { mutableStateOf("") }
        var cloud by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { wiping = false },
            title = { Text(tr("Delete all data?", "حذف كل البيانات؟")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("This can't be undone. Type DELETE to confirm.", "لا يمكن التراجع عن هذا. اكتب DELETE للتأكيد."))
                    OutlinedTextField(typed, { typed = it }, singleLine = true)
                    if (connected.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(cloud, { cloud = it })
                        Text(tr("Also delete this app's backups from ${connected.joinToString { it.label }}", "احذف أيضًا نسخ هذا التطبيق من ${connected.joinToString { it.label }}"), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = typed.trim() == "DELETE", onClick = {
                    wiping = false
                    vm.wipe(cloud) { nav.navigate(R0.ONBOARDING) { popUpTo(0) { inclusive = true } } }
                }) { Text(tr("Delete", "حذف"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { wiping = false }) { Text(tr("Cancel", "إلغاء")) } },
        )
    }
}
