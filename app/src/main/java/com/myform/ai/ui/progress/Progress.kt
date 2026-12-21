package com.myform.ai.ui.progress

import com.myform.ai.domain.i18n.tr
import com.myform.ai.ui.components.CM
import com.myform.ai.ui.components.KG
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.myform.ai.data.local.BodyMeasurementEntity
import com.myform.ai.data.local.DailyActivityEntity
import com.myform.ai.data.local.MilestoneEntity
import com.myform.ai.data.local.PersonalRecordEntity
import com.myform.ai.data.local.RecoveryLogEntity
import com.myform.ai.data.local.UserProfileEntity
import com.myform.ai.data.health.HealthAvailability
import com.myform.ai.di.Clock
import com.myform.ai.domain.model.Experience
import com.myform.ai.domain.progress.MilestoneType
import com.myform.ai.domain.recovery.RecoveryAdvice
import com.myform.ai.domain.recovery.RecoveryAdvisor
import com.myform.ai.domain.training.MuscleVolume
import com.myform.ai.domain.training.TrendStatus
import com.myform.ai.service.AnalyticsService
import com.myform.ai.service.BodyService
import com.myform.ai.service.DailyService
import com.myform.ai.service.ExerciseHistory
import com.myform.ai.service.ExerciseTrendRow
import com.myform.ai.service.NutritionService
import com.myform.ai.service.PhotoSet
import com.myform.ai.service.ProfileService
import com.myform.ai.service.WeekCount
import com.myform.ai.service.WeightSeries
import com.myform.ai.ui.components.BarChart
import com.myform.ai.ui.components.BarValue
import com.myform.ai.ui.components.BaseViewModel
import com.myform.ai.ui.components.ChartPoint
import com.myform.ai.ui.components.ChartSeries
import com.myform.ai.ui.components.ConfirmDialog
import com.myform.ai.ui.components.EmptyState
import com.myform.ai.ui.components.FitCard
import com.myform.ai.ui.components.InfoNote
import com.myform.ai.ui.components.LineChart
import com.myform.ai.ui.components.LoadingBox
import com.myform.ai.ui.components.MessageEffect
import com.myform.ai.ui.components.NumberField
import com.myform.ai.ui.components.Pill
import com.myform.ai.ui.components.ScaleSelector
import com.myform.ai.ui.components.ScreenTopBar
import com.myform.ai.ui.components.SectionHeader
import com.myform.ai.ui.components.StatValue
import com.myform.ai.ui.components.fmtDay
import com.myform.ai.ui.components.fmtKg
import com.myform.ai.ui.components.toDecimal
import com.myform.ai.ui.navigation.R0
import com.myform.ai.ui.theme.Fit
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlin.math.abs

// ───────────────────────────── Measurement fields ─────────────────────────────

enum class MeasureField(private val en: String, private val ar: String, private val isKg: Boolean, val get: (BodyMeasurementEntity) -> Double?) {
    WEIGHT("Weight", "الوزن", true, { it.weightKg }),
    WAIST("Waist", "الخصر", false, { it.waistCm }),
    CHEST("Chest", "الصدر", false, { it.chestCm }),
    SHOULDERS("Shoulders", "الأكتاف", false, { it.shouldersCm }),
    ARM_R("Right arm", "الذراع اليمنى", false, { it.armRightCm }),
    ARM_L("Left arm", "الذراع اليسرى", false, { it.armLeftCm }),
    THIGH_R("Right thigh", "الفخذ الأيمن", false, { it.thighRightCm }),
    THIGH_L("Left thigh", "الفخذ الأيسر", false, { it.thighLeftCm }),
    NECK("Neck", "الرقبة", false, { it.neckCm }),
    HIP("Hip", "الورك", false, { it.hipCm }),
    ;

    val label: String get() = tr(en, ar)
    val unit: String get() = if (isKg) KG else CM
}

private fun signed(v: Double) = (if (v > 0) "+" else "") + fmtKg(v)

// ───────────────────────────── Progress hub ─────────────────────────────

data class AdherenceDay(val epochDay: Long, val logged: Boolean, val onCalories: Boolean, val onProtein: Boolean)

@HiltViewModel
class ProgressViewModel @Inject constructor(
    private val body: BodyService,
    private val analytics: AnalyticsService,
    private val nutrition: NutritionService,
    private val profiles: ProfileService,
    clock: Clock,
) : BaseViewModel() {
    val today = clock.today()
    val weights: StateFlow<WeightSeries?> = body.weights.state(null)
    val measurements: StateFlow<List<BodyMeasurementEntity>> = body.measurements.state(emptyList())
    val photoSets: StateFlow<List<PhotoSet>> = body.photoSets.state(emptyList())
    val profile: StateFlow<UserProfileEntity?> = profiles.activeProfile.state(null)
    val targetWeight: StateFlow<Double?> = profiles.activeGoal.map { it?.targetWeightKg }.state(null)
    val bodyFat: StateFlow<Double?> = body.bodyFatEstimate.state(null)
    val consistency = MutableStateFlow<List<WeekCount>>(emptyList())
    val strengthTrend = MutableStateFlow<List<ExerciseTrendRow>>(emptyList())

    val adherence: StateFlow<List<AdherenceDay>> = combine(nutrition.totalsBetween(today - 27, today), profiles.observeTarget(today)) { list, t ->
        val byDay = list.associateBy { it.epochDay }
        (today - 27..today).map { d ->
            val tot = byDay[d]
            AdherenceDay(
                d, tot != null,
                tot != null && t != null && abs(tot.calories - t.calories) <= t.calories * 0.1,
                tot != null && t != null && tot.proteinG >= t.proteinG * 0.9,
            )
        }
    }.state(emptyList())

    fun refresh() = launchSafe {
        consistency.value = analytics.weeklyConsistency(8)
        strengthTrend.value = analytics.trends(6)
    }

    fun logWeight(kg: Double) = launchSafe { body.logWeight(kg); say(tr("Weight saved", "حُفظ الوزن")) }
}

@Composable
fun ProgressScreen(nav: NavController, vm: ProgressViewModel = hiltViewModel()) {
    val weights by vm.weights.collectAsStateWithLifecycle()
    val measurements by vm.measurements.collectAsStateWithLifecycle()
    val sets by vm.photoSets.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val bodyFat by vm.bodyFat.collectAsStateWithLifecycle()
    val targetWeight by vm.targetWeight.collectAsStateWithLifecycle()
    val consistency by vm.consistency.collectAsStateWithLifecycle()
    val trends by vm.strengthTrend.collectAsStateWithLifecycle()
    val adherence by vm.adherence.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    LaunchedEffect(Unit) { vm.refresh() }
    var loggingWeight by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = { ScreenTopBar(tr("Progress", "التقدّم")) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { WeightCard(weights, targetWeight, bodyFat) { loggingWeight = true } }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HubTile(tr("Measure", "القياسات"), Icons.Default.Straighten, Modifier.weight(1f)) { nav.navigate(R0.MEASUREMENTS) }
                    HubTile(tr("Photos", "الصور"), Icons.Default.PhotoCamera, Modifier.weight(1f)) { nav.navigate(R0.PHOTOS) }
                    HubTile(tr("Compare", "مقارنة"), Icons.Default.CompareArrows, Modifier.weight(1f)) { nav.navigate(R0.compare()) }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HubTile(tr("Strength", "القوة"), Icons.Default.FitnessCenter, Modifier.weight(1f)) { nav.navigate(R0.STRENGTH) }
                    HubTile(tr("Timeline", "الرحلة"), Icons.Default.Timeline, Modifier.weight(1f)) { nav.navigate(R0.TIMELINE) }
                    HubTile(tr("Recovery", "التعافي"), Icons.Default.Bedtime, Modifier.weight(1f)) { nav.navigate(R0.RECOVERY) }
                }
            }
            item {
                val last = sets.firstOrNull()
                FitCard(onClick = { nav.navigate(R0.PHOTOS) }) {
                    Text(tr("Progress photos", "صور التقدّم"), style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (last == null) tr("No photos yet. Weekly front, side and back photos show changes the scale can't.", "لا توجد صور بعد. الصور الأسبوعية من الأمام والجانب والخلف تُظهر تغييرات لا يُظهرها الميزان.")
                        else tr("${sets.size} check-ins · last ${fmtDay(last.epochDay)}", "${sets.size} تسجيل · آخرها ${fmtDay(last.epochDay)}") + if (vm.today - last.epochDay >= 7) tr(" · this week's photos are due", " · حان موعد صور هذا الأسبوع") else "",
                        style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                    )
                }
            }
            if (measurements.size >= 1) {
                item {
                    FitCard(onClick = { nav.navigate(R0.MEASUREMENTS) }) {
                        Text(tr("Body measurements", "قياسات الجسم"), style = MaterialTheme.typography.titleSmall)
                        val first = measurements.last(); val latest = measurements.first()
                        FlowRow3(listOf(MeasureField.WAIST, MeasureField.CHEST, MeasureField.SHOULDERS, MeasureField.ARM_R).mapNotNull { f ->
                            f.get(latest)?.let { v -> Triple(f.label, "${fmtKg(v)} ${f.unit}", f.get(first)?.takeIf { first.id != latest.id }?.let { signed(v - it) }) }
                        })
                        val waist = measurements.mapNotNull { m -> m.waistCm?.let { ChartPoint(m.epochDay, it) } }.sortedBy { it.x }
                        if (waist.size >= 2) {
                            Text(tr("Waist", "الخصر"), style = MaterialTheme.typography.labelMedium, color = Fit.colors.muted, modifier = Modifier.padding(top = 8.dp))
                            LineChart(listOf(ChartSeries(waist, Fit.colors.carbs)), height = 120.dp)
                        }
                    }
                }
            }
            item {
                FitCard {
                    Text(tr("Training consistency", "انتظام التمرين"), style = MaterialTheme.typography.titleSmall)
                    Text(tr("Workouts per week, last 8 weeks", "التمارين في الأسبوع، آخر 8 أسابيع"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                    BarChart(
                        consistency.map { BarValue(LocalDate.ofEpochDay(it.weekStartDay).format(DateTimeFormatter.ofPattern("d/M")), it.sessions.toDouble()) },
                        target = profile?.trainingDaysPerWeek?.toDouble(), height = 120.dp, modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            item {
                FitCard {
                    val logged = adherence.count { it.logged }
                    Text(tr("Nutrition adherence · 28 days", "الالتزام الغذائي · 28 يومًا"), style = MaterialTheme.typography.titleSmall)
                    Text(
                        tr("$logged days logged · calories within 10 % on ${adherence.count { it.onCalories }} · protein hit on ${adherence.count { it.onProtein }}", "$logged يوم مسجّل · السعرات ضمن 10% في ${adherence.count { it.onCalories }} · تحقّق البروتين في ${adherence.count { it.onProtein }}"),
                        style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                    )
                    AdherenceGrid(adherence)
                }
            }
            if (trends.isNotEmpty()) {
                item { SectionHeader(tr("Strength", "القوة"), action = tr("All", "الكل"), onAction = { nav.navigate(R0.STRENGTH) }) }
                items(trends, key = { it.exerciseId }) { t -> TrendRow(t) { nav.navigate(R0.strengthExercise(t.exerciseId)) } }
            }
        }
    }
    if (loggingWeight) WeightDialog(weights?.latest, onDismiss = { loggingWeight = false }) { vm.logWeight(it); loggingWeight = false }
}

@Composable
private fun HubTile(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    FitCard(modifier = modifier, onClick = onClick, padding = PaddingValues(vertical = 14.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = Fit.colors.accent)
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRow3(items: List<Triple<String, String, String?>>) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (label, value, delta) ->
            Column {
                Text(value, style = MaterialTheme.typography.titleMedium)
                Text(label + (delta?.let { " ($it)" } ?: ""), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
            }
        }
    }
}

@Composable
fun WeightCard(w: WeightSeries?, target: Double?, bodyFat: Double?, onLog: () -> Unit) {
    FitCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Body weight", "وزن الجسم"), style = MaterialTheme.typography.titleSmall)
                Text(
                    w?.latestTrend?.let { tr("Trend ${fmtKg(it)} kg", "الاتجاه ${fmtKg(it)} كجم") + (w.weeklyRateKg?.let { r -> tr(" · ${signed(r)} kg/week", " · ${signed(r)} كجم/أسبوع") } ?: "") } ?: tr("Log weigh-ins to see your trend", "سجّل وزنك لترى الاتجاه"),
                    style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                )
            }
            Button(onClick = onLog) { Icon(Icons.Default.Add, null); Text(tr(" Weigh-in", " تسجيل الوزن")) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            StatValue(w?.latest?.let(::fmtKg) ?: "–", tr("Latest", "الأحدث"), unit = tr("kg", "كجم"))
            StatValue(target?.let(::fmtKg) ?: "–", tr("Target", "الهدف"), unit = tr("kg", "كجم"))
            StatValue(bodyFat?.let { "%.1f".format(it) } ?: "–", tr("Body fat est.", "الدهون التقديرية"), unit = "%")
        }
        val raw = w?.raw.orEmpty().map { ChartPoint(it.epochDay, it.weightKg) }
        val trend = w?.trend.orEmpty().map { ChartPoint(it.epochDay, it.trendKg) }
        if (raw.isNotEmpty()) {
            LineChart(
                listOf(ChartSeries(raw.takeLast(90), Fit.colors.muted, showDots = true, width = 1.dp), ChartSeries(trend.takeLast(90), Fit.colors.accent, showDots = false, fill = true)),
                height = 160.dp, modifier = Modifier.padding(top = 8.dp),
            )
            Text(tr("Dots are daily weigh-ins; the line is the smoothed trend that targets adjust from.", "النقاط هي أوزانك اليومية، والخط هو الاتجاه المُنعَّم الذي تُعدَّل الأهداف بناءً عليه."), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
        }
        if (bodyFat != null) Text(tr("Body fat uses the US Navy tape formula from your neck, waist (and hip) measurements: an estimate, typically ±3–4 %.", "نسبة الدهون محسوبة بمعادلة البحرية الأمريكية من قياسات الرقبة والخصر (والورك): قيمة تقديرية، بهامش خطأ ±3–4% عادةً."), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
    }
}

@Composable
fun WeightDialog(current: Double?, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    var v by remember { mutableStateOf(current?.let(::fmtKg) ?: "") }
    val d = v.toDecimal()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Today's weight", "وزن اليوم")) },
        text = {
            Column {
                NumberField(v, { v = it }, tr("Weight", "الوزن"), suffix = tr("kg", "كجم"), isError = d != null && d !in 30.0..300.0)
                Text(tr("Weigh in the morning after the toilet, before eating, for the most comparable numbers.", "زِن نفسك صباحًا بعد دخول الحمّام وقبل الأكل لتحصل على أرقام قابلة للمقارنة."), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = { TextButton(enabled = d != null && d in 30.0..300.0, onClick = { onSave(d!!) }) { Text(tr("Save", "حفظ")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "إلغاء")) } },
    )
}

@Composable
private fun AdherenceGrid(days: List<AdherenceDay>) {
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        days.chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { d ->
                    val c = when {
                        !d.logged -> MaterialTheme.colorScheme.surfaceContainerHighest
                        d.onCalories && d.onProtein -> Fit.colors.good
                        d.onCalories || d.onProtein -> Fit.colors.warn
                        else -> Fit.colors.bad.copy(alpha = 0.6f)
                    }
                    Box(Modifier.size(28.dp).clip(MaterialTheme.shapes.extraSmall).background(c))
                }
            }
        }
        Text(tr("Green: calories and protein on target · amber: one of them · grey: not logged", "أخضر: السعرات والبروتين ضمن الهدف · برتقالي: أحدهما فقط · رمادي: غير مسجّل"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
    }
}


@Composable
private fun TrendRow(t: ExerciseTrendRow, onClick: () -> Unit) {
    val color = when (t.trend.status) {
        TrendStatus.IMPROVING -> Fit.colors.good
        TrendStatus.STALLED -> Fit.colors.warn
        TrendStatus.POSSIBLE_FATIGUE -> Fit.colors.bad
        else -> Fit.colors.muted
    }
    FitCard(onClick = onClick, padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.name, style = MaterialTheme.typography.titleSmall)
                Text(tr("${t.sessions} sessions", "${t.sessions} جلسة") + (t.lastSummary?.let { tr(" · last: $it", " · الأخيرة: $it") } ?: ""), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
            }
            Pill(t.trend.status.label + (t.trend.changePercent?.let { " ${signed(it)}%" } ?: ""), color)
        }
    }
}

// ───────────────────────────── Measurements ─────────────────────────────

@HiltViewModel
class MeasurementsViewModel @Inject constructor(body: BodyService) : BaseViewModel() {
    val list: StateFlow<List<BodyMeasurementEntity>?> = body.measurements.state(null)
    val bodyFat: StateFlow<Double?> = body.bodyFatEstimate.state(null)
    val field = MutableStateFlow(MeasureField.WAIST)
}

@Composable
fun MeasurementsScreen(nav: NavController, vm: MeasurementsViewModel = hiltViewModel()) {
    val list by vm.list.collectAsStateWithLifecycle()
    val field by vm.field.collectAsStateWithLifecycle()
    val bodyFat by vm.bodyFat.collectAsStateWithLifecycle()
    Scaffold(
        topBar = { ScreenTopBar(tr("Body measurements", "قياسات الجسم"), onBack = { nav.popBackStack() }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { nav.navigate(R0.measurementEdit()) }, icon = { Icon(Icons.Default.Add, null) }, text = { Text(tr("New check-in", "تسجيل جديد")) }) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        val l = list ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        if (l.isEmpty()) {
            EmptyState(tr("No measurements yet", "لا توجد قياسات بعد"), tr("Measure once a week, same time of day, relaxed, tape level and snug but not tight.", "قِس مرة أسبوعيًا في نفس الوقت، وأنت مسترخٍ، والشريط مستوٍ وملاصق دون شدّ."), Modifier.padding(pad)) {
                Button(onClick = { nav.navigate(R0.measurementEdit()) }) { Text(tr("Add first check-in", "أضف أول تسجيل")) }
            }
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(MeasureField.entries) { f -> FilterChip(field == f, { vm.field.value = f }, label = { Text(f.label) }) }
                }
            }
            item {
                val pts = l.mapNotNull { m -> field.get(m)?.let { ChartPoint(m.epochDay, it) } }.sortedBy { it.x }
                FitCard {
                    Text(field.label, style = MaterialTheme.typography.titleSmall)
                    if (pts.isNotEmpty()) {
                        val change = pts.last().y - pts.first().y
                        Text(tr("${fmtKg(pts.last().y)} ${field.unit} · ${signed(change)} ${field.unit} since ${fmtDay(pts.first().x)}", "${fmtKg(pts.last().y)} ${field.unit} · ${signed(change)} ${field.unit} منذ ${fmtDay(pts.first().x)}"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                    }
                    LineChart(listOf(ChartSeries(pts, Fit.colors.accent, fill = true)), height = 170.dp, modifier = Modifier.padding(top = 8.dp))
                }
            }
            bodyFat?.let { bf ->
                item { InfoNote(tr("Estimated body fat ${"%.1f".format(bf)} % (US Navy tape method). Use it for the trend, not as an exact number.", "نسبة الدهون التقديرية ${"%.1f".format(bf)}% (طريقة البحرية الأمريكية). استخدمها لمتابعة الاتجاه، لا كرقم دقيق.")) }
            }
            item { SectionHeader(tr("Check-ins", "التسجيلات")) }
            items(l, key = { it.id }) { m ->
                FitCard(onClick = { nav.navigate(R0.measurementEdit(m.id)) }) {
                    Text(fmtDay(m.epochDay, "EEE d MMM yyyy"), style = MaterialTheme.typography.titleSmall)
                    Text(
                        MeasureField.entries.mapNotNull { f -> f.get(m)?.let { "${f.label} ${fmtKg(it)}" } }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                    )
                    if (m.notes.isNotBlank()) Text(m.notes, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@HiltViewModel
class MeasurementEditViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val body: BodyService,
    private val profiles: ProfileService,
    clock: Clock,
) : BaseViewModel() {
    val today = clock.today()
    val id: String? = handle.get<String>("id")?.takeIf { it.isNotBlank() }
    val loaded = MutableStateFlow<BodyMeasurementEntity?>(null)
    val previous = MutableStateFlow<BodyMeasurementEntity?>(null)

    init {
        launchSafe {
            loaded.value = id?.let { body.measurement(it) }
            previous.value = body.measurements.first().firstOrNull { it.id != id }
        }
    }

    fun save(m: BodyMeasurementEntity, onDone: () -> Unit) = launchSafe {
        val pid = profiles.requireProfileId()
        body.saveMeasurement(m.copy(profileId = pid))
        onDone()
    }

    fun delete(onDone: () -> Unit) = launchSafe { id?.let { body.deleteMeasurement(it) }; onDone() }
}

@Composable
fun MeasurementEditScreen(nav: NavController, vm: MeasurementEditViewModel = hiltViewModel()) {
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val previous by vm.previous.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    val values = remember { mutableStateOf(MeasureField.entries.associateWith { "" }) }
    var day by rememberSaveable { mutableStateOf(vm.today) }
    var notes by rememberSaveable { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(loaded) {
        loaded?.let { m ->
            values.value = MeasureField.entries.associateWith { f -> f.get(m)?.let(::fmtKg) ?: "" }
            day = m.epochDay; notes = m.notes
        }
    }
    val parsed = values.value.mapValues { it.value.toDecimal() }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = {
            ScreenTopBar(if (vm.id == null) tr("New check-in", "تسجيل جديد") else tr("Edit check-in", "تعديل التسجيل"), onBack = { nav.popBackStack() }) {
                if (vm.id != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, tr("Delete", "حذف")) }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { day-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, tr("Earlier", "الأقدم")) }
                Text(fmtDay(day, "EEEE d MMM yyyy"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { day++ }, enabled = day < vm.today) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, tr("Later", "الأحدث")) }
            }
            InfoNote(tr("Fill in what you measured; everything is optional. Measure arms flexed at the widest point, waist at the navel, chest and shoulders at the widest point with arms relaxed.", "املأ ما قِسته فقط، فكل الحقول اختيارية. قِس الذراع وهي مشدودة عند أعرض نقطة، والخصر عند السرّة، والصدر والأكتاف عند أعرض نقطة والذراعان مسترخيتان."))
            MeasureField.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { f ->
                        val prev = previous?.let { f.get(it) }
                        NumberField(
                            values.value[f].orEmpty(), { v -> values.value = values.value + (f to v) }, f.label, suffix = f.unit,
                            supporting = prev?.let { tr("Last: ${fmtKg(it)}", "السابق: ${fmtKg(it)}") }, modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            OutlinedTextField(notes, { notes = it.take(300) }, label = { Text(tr("Notes", "ملاحظات")) }, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = {
                    val base = loaded ?: BodyMeasurementEntity(profileId = "", epochDay = day)
                    vm.save(
                        base.copy(
                            epochDay = day, weightKg = parsed[MeasureField.WEIGHT], waistCm = parsed[MeasureField.WAIST], chestCm = parsed[MeasureField.CHEST],
                            shouldersCm = parsed[MeasureField.SHOULDERS], armRightCm = parsed[MeasureField.ARM_R], armLeftCm = parsed[MeasureField.ARM_L],
                            thighRightCm = parsed[MeasureField.THIGH_R], thighLeftCm = parsed[MeasureField.THIGH_L], neckCm = parsed[MeasureField.NECK],
                            hipCm = parsed[MeasureField.HIP], notes = notes.trim(),
                        ),
                    ) { nav.popBackStack() }
                },
                enabled = parsed.values.any { it != null },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(tr("Save", "حفظ")) }
        }
    }
    if (confirmDelete) ConfirmDialog(tr("Delete this check-in?", "حذف هذا التسجيل؟"), tr("Weight entries already logged from it stay in your weight history.", "قيود الوزن المسجّلة منه تبقى في سجلّ وزنك."), tr("Delete", "حذف"), { vm.delete { nav.popBackStack() } }, { confirmDelete = false }, destructive = true)
}

// ───────────────────────────── Strength ─────────────────────────────

@HiltViewModel
class StrengthViewModel @Inject constructor(
    private val analytics: AnalyticsService,
    private val profiles: ProfileService,
) : BaseViewModel() {
    val trends = MutableStateFlow<List<ExerciseTrendRow>?>(null)
    val volume = MutableStateFlow<List<MuscleVolume>>(emptyList())
    val records: StateFlow<List<PersonalRecordEntity>> = analytics.records.state(emptyList())

    init {
        launchSafe {
            trends.value = analytics.trends(40)
            val exp = profiles.activeProfile.first()?.experience ?: Experience.BEGINNER
            volume.value = analytics.weeklyVolume(exp)
        }
    }
}

@Composable
fun StrengthScreen(nav: NavController, vm: StrengthViewModel = hiltViewModel()) {
    val trends by vm.trends.collectAsStateWithLifecycle()
    val volume by vm.volume.collectAsStateWithLifecycle()
    val records by vm.records.collectAsStateWithLifecycle()
    Scaffold(topBar = { ScreenTopBar(tr("Strength analytics", "تحليلات القوة"), onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val t = trends ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (t.isEmpty()) item { EmptyState(tr("No strength data yet", "لا توجد بيانات قوة بعد"), tr("Finish a workout and your lifts, estimated 1RMs and records appear here.", "أنهِ تمرينًا وستظهر هنا أوزانك، والحد الأقصى التقديري (1RM)، وأرقامك القياسية.")) }
            if (volume.isNotEmpty()) {
                item {
                    FitCard {
                        Text(tr("Weekly hard sets per muscle (last 7 days)", "المجموعات الفعّالة أسبوعيًا لكل عضلة (آخر 7 أيام)"), style = MaterialTheme.typography.titleSmall)
                        Text(tr("Secondary muscles count as half a set. Ranges are evidence-based starting points for your level.", "العضلات الثانوية تُحسب نصف مجموعة. النطاقات نقاط بداية مبنية على الأدلة لمستواك."), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                        volume.forEach { v ->
                            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(v.muscle.label, Modifier.width(96.dp), style = MaterialTheme.typography.bodySmall)
                                val frac = (v.hardSets / v.maxRecommended.coerceAtLeast(1)).toFloat().coerceIn(0f, 1.2f) / 1.2f
                                val color = when (v.status) { tr("On target", "ضمن الهدف") -> Fit.colors.good; tr("Below target", "أقل من الهدف") -> Fit.colors.warn; else -> Fit.colors.carbs }
                                Box(Modifier.weight(1f).height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                                    Box(Modifier.fillMaxWidth(frac).height(10.dp).clip(CircleShape).background(color))
                                }
                                Text(" ${"%.1f".format(v.hardSets)} / ${v.minRecommended}–${v.maxRecommended}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
            if (t.isNotEmpty()) {
                item { SectionHeader(tr("Exercises", "التمارين")) }
                item { InfoNote(tr("A plateau is only flagged after at least four sessions over three weeks without progress. One bad day is never treated as a stall.", "لا يُعتبر التمرين متوقّفًا إلا بعد أربع جلسات على الأقل خلال ثلاثة أسابيع دون تقدّم. يوم سيئ واحد لا يُعدّ ثباتًا أبدًا.")) }
                items(t, key = { it.exerciseId }) { row -> TrendRow(row) { nav.navigate(R0.strengthExercise(row.exerciseId)) } }
            }
            if (records.isNotEmpty()) {
                item { SectionHeader(tr("Recent personal records", "أحدث الأرقام القياسية")) }
                items(records.take(15), key = { it.id }) { r -> RecordRow(r) }
            }
        }
    }
}

@Composable
private fun RecordRow(r: PersonalRecordEntity) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.EmojiEvents, null, tint = Fit.colors.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(r.exerciseNameSnapshot, style = MaterialTheme.typography.bodyMedium)
            Text(tr("${r.type.label}: ${fmtKg(r.value)} (${fmtKg(r.weightKg)} kg × ${r.reps})", "${r.type.label}: ${fmtKg(r.value)} (${fmtKg(r.weightKg)} كجم × ${r.reps})"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
        }
        Text(fmtDay(r.epochDay, "d MMM"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
    }
}

@HiltViewModel
class ExerciseStrengthViewModel @Inject constructor(
    handle: SavedStateHandle,
    analytics: AnalyticsService,
    exercises: com.myform.ai.service.ExerciseService,
) : BaseViewModel() {
    val id: String = Uri.decode(checkNotNull(handle.get<String>("exerciseId")))
    val history: StateFlow<ExerciseHistory?> = analytics.exerciseHistory(id).state(null)
    val name: StateFlow<String?> = exercises.exercise(id).map { it?.name }.state(null)
    val records: StateFlow<List<PersonalRecordEntity>> = analytics.records.map { l -> l.filter { it.exerciseId == id } }.state(emptyList())
}

@Composable
fun ExerciseStrengthScreen(nav: NavController, vm: ExerciseStrengthViewModel = hiltViewModel()) {
    val h by vm.history.collectAsStateWithLifecycle()
    val name by vm.name.collectAsStateWithLifecycle()
    val records by vm.records.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            ScreenTopBar(name ?: records.firstOrNull()?.exerciseNameSnapshot ?: tr("Exercise", "التمرين"), onBack = { nav.popBackStack() }) {
                if (name != null) TextButton(onClick = { nav.navigate(R0.exercise(vm.id)) }) { Text(tr("Technique", "الأداء")) }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        val hist = h ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        if (hist.points.isEmpty()) { EmptyState(tr("No sessions yet", "لا توجد جلسات بعد"), tr("Log this exercise in a workout to see its progress.", "سجّل هذا التمرين في جلسة لترى تقدّمه."), Modifier.padding(pad)); return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                FitCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatValue(fmtKg(hist.bestE1rm), tr("Best est. 1RM", "أفضل 1RM تقديري"), unit = tr("kg", "كجم"))
                        StatValue(fmtKg(hist.heaviest), tr("Heaviest", "الأثقل"), unit = tr("kg", "كجم"))
                        StatValue("${hist.maxReps}", tr("Max reps", "أقصى تكرارات"))
                    }
                    Text(
                        "${hist.trend.status.label}: ${hist.trend.explanation}",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(tr("Total volume ${fmtKg(hist.totalVolume)} kg over ${hist.points.size} sessions", "إجمالي الحجم ${fmtKg(hist.totalVolume)} كجم خلال ${hist.points.size} جلسة"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                }
            }
            item {
                FitCard {
                    Text(tr("Estimated 1RM", "1RM التقديري"), style = MaterialTheme.typography.titleSmall)
                    LineChart(listOf(ChartSeries(hist.points.map { ChartPoint(it.epochDay, it.bestE1rm) }, Fit.colors.accent, fill = true)), height = 170.dp)
                    Text(tr("Estimated from your best set each session (Epley/Brzycki, adjusted for reps in reserve). You never need to test a true max.", "يُقدَّر من أفضل مجموعة في كل جلسة (Epley/Brzycki، مع احتساب التكرارات المتبقية). لا تحتاج أبدًا لاختبار حدّك الأقصى الفعلي."), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                }
            }
            item {
                FitCard {
                    Text(tr("Session volume (sets × reps × kg)", "حجم الجلسة (مجموعات × تكرارات × كجم)"), style = MaterialTheme.typography.titleSmall)
                    BarChart(hist.points.takeLast(12).map { BarValue(fmtDay(it.epochDay, "d/M"), it.volumeKg) }, height = 130.dp)
                }
            }
            if (records.isNotEmpty()) {
                item { SectionHeader(tr("Personal records", "الأرقام القياسية")) }
                items(records, key = { it.id }) { RecordRow(it) }
            }
            item { SectionHeader(tr("Sessions", "الجلسات")) }
            items(hist.points.reversed(), key = { it.epochDay.toString() + it.volumeKg }) { p ->
                FitCard(padding = PaddingValues(12.dp)) {
                    Text(fmtDay(p.epochDay, "EEE d MMM yyyy"), style = MaterialTheme.typography.titleSmall)
                    Text(p.sets.joinToString(", ") { "${fmtKg(it.weightKg)}×${it.reps}" + (it.rir?.let { r -> " @$r" } ?: "") }, style = MaterialTheme.typography.bodySmall)
                    Text(tr("Best e1RM ${fmtKg(p.bestE1rm)} kg · volume ${fmtKg(p.volumeKg)} kg", "أفضل 1RM ${fmtKg(p.bestE1rm)} كجم · الحجم ${fmtKg(p.volumeKg)} كجم"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                }
            }
        }
    }
}

// ───────────────────────────── Timeline ─────────────────────────────

sealed interface TimelineItem {
    val epochDay: Long
    data class Milestone(val m: MilestoneEntity) : TimelineItem { override val epochDay get() = m.epochDay }
    data class Photos(val set: PhotoSet) : TimelineItem { override val epochDay get() = set.epochDay }
    data class Measure(val m: BodyMeasurementEntity) : TimelineItem { override val epochDay get() = m.epochDay }
}

@HiltViewModel
class TimelineViewModel @Inject constructor(body: BodyService, analytics: AnalyticsService) : BaseViewModel() {
    val items: StateFlow<List<TimelineItem>?> = combine(body.milestones, body.photoSets, body.measurements) { ms, ps, meas ->
        (ms.map { TimelineItem.Milestone(it) } + ps.map { TimelineItem.Photos(it) } + meas.map { TimelineItem.Measure(it) }).sortedByDescending { it.epochDay }
    }.state(null)
    val achieved: StateFlow<Set<MilestoneType>> = body.milestones.map { l -> l.map { it.type }.toSet() }.state(emptySet())
    init { launchSafe { analytics.refreshMilestones() } }
}

@Composable
fun TimelineScreen(nav: NavController, vm: TimelineViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    val achieved by vm.achieved.collectAsStateWithLifecycle()
    Scaffold(topBar = { ScreenTopBar(tr("Transformation timeline", "رحلة التحوّل"), onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val list = items ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val upcoming = MilestoneType.entries.filter { it !in achieved }
            if (upcoming.isNotEmpty()) {
                item { SectionHeader(tr("Next milestones", "الإنجازات القادمة")) }
                item {
                    FitCard {
                        upcoming.take(3).forEach { m ->
                            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Lock, null, tint = Fit.colors.muted, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(m.title, style = MaterialTheme.typography.bodyMedium)
                                    Text(m.description, style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                                }
                            }
                        }
                    }
                }
            }
            item { SectionHeader(tr("Your journey", "رحلتك")) }
            if (list.isEmpty()) item { EmptyState(tr("Your timeline starts with your first workout", "تبدأ رحلتك مع أول تمرين"), tr("Milestones, photo check-ins and measurements will appear here.", "ستظهر هنا الإنجازات وتسجيلات الصور والقياسات.")) }
            items(list, key = { it::class.simpleName + it.epochDay + it.hashCode() }) { it ->
                Row {
                    Column(Modifier.width(64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(fmtDay(it.epochDay, "d MMM"), style = MaterialTheme.typography.labelMedium)
                        Text(fmtDay(it.epochDay, "yyyy"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                    }
                    when (it) {
                        is TimelineItem.Milestone -> FitCard(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.EmojiEvents, null, tint = Fit.colors.accent)
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(it.m.type.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(it.m.type.description, style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                                }
                            }
                        }
                        is TimelineItem.Photos -> FitCard(Modifier.weight(1f), onClick = { nav.navigate(R0.compare(b = it.set.epochDay)) }) {
                            Text(tr("Photo check-in", "تسجيل صور"), style = MaterialTheme.typography.titleSmall)
                            Text(it.set.photos.keys.joinToString { p -> p.label } + (it.set.weightKg?.let { w -> tr(" · ${fmtKg(w)} kg", " · ${fmtKg(w)} كجم") } ?: ""), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                        }
                        is TimelineItem.Measure -> FitCard(Modifier.weight(1f), onClick = { nav.navigate(R0.measurementEdit(it.m.id)) }) {
                            Text(tr("Measurements", "القياسات"), style = MaterialTheme.typography.titleSmall)
                            Text(MeasureField.entries.mapNotNull { f -> f.get(it.m)?.let { v -> "${f.label} ${fmtKg(v)}" } }.take(4).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Recovery ─────────────────────────────

data class RecoveryState(
    val today: RecoveryLogEntity?,
    val advice: RecoveryAdvice,
    val history: List<RecoveryLogEntity>,
    val activity: DailyActivityEntity?,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RecoveryViewModel @Inject constructor(
    private val daily: DailyService,
    clock: Clock,
) : BaseViewModel() {
    val today = clock.today()
    val state: StateFlow<RecoveryState?> = combine(
        daily.recovery(today), daily.readiness(today), daily.recoveryBetween(today - 27, today), daily.activity(today),
    ) { r, a, h, act -> RecoveryState(r, a, h, act) }.state(null)

    val healthAvailable = daily.healthAvailability() == HealthAvailability.AVAILABLE

    fun save(sleep: Double?, energy: Int?, soreness: Int?, feeling: Int?, notes: String) = launchSafe {
        daily.saveRecovery(today, sleep, energy, soreness, feeling, notes); say(tr("Check-in saved", "حُفظ التسجيل"))
    }
    fun setSteps(steps: Int?) = launchSafe { daily.setSteps(today, steps); say(tr("Steps saved", "حُفظت الخطوات")) }
    fun sync() = launchSafe(showBusy = true) {
        val r = daily.syncHealth(7)
        say(if (r.days == 0 && r.stepsDays == 0 && r.sleepDays == 0) tr("Nothing imported. Check Health Connect settings.", "لم يُستورد شيء. راجع إعدادات Health Connect.") else tr("Imported steps for ${r.stepsDays} days, sleep for ${r.sleepDays}, ${r.weights} weigh-ins", "استُوردت الخطوات لـ${r.stepsDays} يوم، والنوم لـ${r.sleepDays}، و${r.weights} قراءة وزن"))
    }
}

@Composable
fun RecoveryScreen(nav: NavController, vm: RecoveryViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    var sleep by rememberSaveable { mutableStateOf("") }
    var energy by rememberSaveable { mutableStateOf<Int?>(null) }
    var soreness by rememberSaveable { mutableStateOf<Int?>(null) }
    var feeling by rememberSaveable { mutableStateOf<Int?>(null) }
    var notes by rememberSaveable { mutableStateOf("") }
    var steps by rememberSaveable { mutableStateOf("") }
    var initialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(s) {
        val st = s ?: return@LaunchedEffect
        if (!initialized) {
            st.today?.let { r -> sleep = r.sleepHours?.let { "%.1f".format(it) } ?: ""; energy = r.energy; soreness = r.soreness; feeling = r.recoveryFeeling; notes = r.notes }
            steps = st.activity?.steps?.toString() ?: ""
            initialized = true
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = { ScreenTopBar(tr("Recovery", "التعافي"), onBack = { nav.popBackStack() }) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        val st = s ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                FitCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatValue(st.advice.score?.toString() ?: "–", tr("Readiness", "الجاهزية"), color = Fit.colors.accent)
                        Spacer(Modifier.width(16.dp))
                        Text(st.advice.label, style = MaterialTheme.typography.titleMedium)
                    }
                    st.advice.recommendations.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
                    Text(RecoveryAdvisor.DISCLAIMER, style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted, modifier = Modifier.padding(top = 8.dp))
                }
            }
            item {
                FitCard {
                    Text(tr("Today's check-in", "تسجيل اليوم"), style = MaterialTheme.typography.titleSmall)
                    NumberField(sleep, { sleep = it }, tr("Sleep last night", "نوم الليلة الماضية"), suffix = "h", modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    Text(tr("Energy", "الطاقة"), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                    ScaleSelector(energy, { energy = it }, tr("Exhausted", "منهك") to tr("Full of energy", "مليء بالطاقة"))
                    Text(tr("Muscle soreness", "ألم العضلات"), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                    ScaleSelector(soreness, { soreness = it }, tr("None", "لا يوجد") to tr("Very sore", "ألم شديد"))
                    Text(tr("How recovered do you feel?", "إلى أي مدى تشعر بالتعافي؟"), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                    ScaleSelector(feeling, { feeling = it }, tr("Not at all", "إطلاقًا") to tr("Fully", "تمامًا"))
                    OutlinedTextField(notes, { notes = it.take(300) }, label = { Text(tr("Notes", "ملاحظات")) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    Button(
                        onClick = { vm.save(sleep.toDecimal()?.coerceIn(0.0, 16.0), energy, soreness, feeling, notes.trim()) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) { Text(tr("Save check-in", "احفظ التسجيل")) }
                }
            }
            item {
                FitCard {
                    Text(tr("Daily steps", "الخطوات اليومية"), style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField(steps, { steps = it }, tr("Steps today", "خطوات اليوم"), decimal = false, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { vm.setSteps(steps.toIntOrNull()) }) { Text(tr("Save", "حفظ")) }
                    }
                    st.activity?.let { Text(tr("Source: ${if (it.source == "health_connect") "Health Connect" else "manual"}", "المصدر: ${if (it.source == "health_connect") "Health Connect" else "يدوي"}"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted) }
                    if (vm.healthAvailable) {
                        TextButton(onClick = vm::sync, enabled = !busy) { Text(tr("Import from Health Connect", "استيراد من Health Connect")) }
                    } else {
                        TextButton(onClick = { nav.navigate(R0.SET_HEALTH) }) { Text(tr("Health Connect setup", "إعداد Health Connect")) }
                    }
                }
            }
            val sleepPts = st.history.mapNotNull { r -> r.sleepHours?.let { ChartPoint(r.epochDay, it) } }.sortedBy { it.x }
            item {
                FitCard {
                    Text(tr("Sleep · 4 weeks", "النوم · 4 أسابيع"), style = MaterialTheme.typography.titleSmall)
                    LineChart(listOf(ChartSeries(sleepPts, Fit.colors.water, fill = true)), height = 140.dp, yFormat = { "%.1f h".format(it) })
                    if (sleepPts.isNotEmpty()) Text(tr("Average ${"%.1f".format(sleepPts.map { it.y }.average())} h. 7–9 h supports muscle recovery.", "المتوسط ${"%.1f".format(sleepPts.map { it.y }.average())} ساعة. النوم 7–9 ساعات يدعم تعافي العضلات."), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                }
            }
        }
    }
}
