package com.myform.ai.ui.home

import com.myform.ai.domain.i18n.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.myform.ai.data.local.DailyNutritionTotals
import com.myform.ai.data.local.FitnessGoalEntity
import com.myform.ai.data.local.MilestoneEntity
import com.myform.ai.data.local.NutritionTargetEntity
import com.myform.ai.data.local.UserProfileEntity
import com.myform.ai.data.local.WorkoutDayEntity
import com.myform.ai.data.local.WorkoutSessionEntity
import com.myform.ai.di.Clock
import com.myform.ai.domain.progress.MilestoneType
import com.myform.ai.domain.recovery.RecoveryAdvice
import com.myform.ai.service.AnalyticsService
import com.myform.ai.service.BodyService
import com.myform.ai.service.DailyService
import com.myform.ai.service.NutritionService
import com.myform.ai.service.ProfileService
import com.myform.ai.service.ProgramService
import com.myform.ai.service.WeekCount
import com.myform.ai.service.WeightSeries
import com.myform.ai.service.WorkoutService
import com.myform.ai.ui.components.BarChart
import com.myform.ai.ui.components.BarValue
import com.myform.ai.ui.components.BaseViewModel
import com.myform.ai.ui.components.ChartPoint
import com.myform.ai.ui.components.ChartSeries
import com.myform.ai.ui.components.FitCard
import com.myform.ai.ui.components.LineChart
import com.myform.ai.ui.components.MacroBar
import com.myform.ai.ui.components.MessageEffect
import com.myform.ai.ui.components.Pill
import com.myform.ai.ui.components.ProgressRing
import com.myform.ai.ui.components.SectionHeader
import com.myform.ai.ui.components.StatValue
import com.myform.ai.ui.components.fmtDay
import com.myform.ai.ui.components.fmtKg
import com.myform.ai.ui.navigation.R0
import com.myform.ai.ui.navigation.goTab
import com.myform.ai.ui.theme.Fit
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.roundToInt

data class TodayWorkout(val day: WorkoutDayEntity?, val exercises: Int, val estMinutes: Int, val done: Boolean, val nextName: String?, val nextDay: Long?)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    profiles: ProfileService,
    private val programs: ProgramService,
    workouts: WorkoutService,
    nutrition: NutritionService,
    private val daily: DailyService,
    body: BodyService,
    private val analytics: AnalyticsService,
    private val clock: Clock,
) : BaseViewModel() {
    val today = clock.today()
    val profile: StateFlow<UserProfileEntity?> = profiles.activeProfile.state(null)
    val goal: StateFlow<FitnessGoalEntity?> = profiles.activeGoal.state(null)
    val target: StateFlow<NutritionTargetEntity?> = profiles.observeTarget(today).state(null)
    val totals: StateFlow<DailyNutritionTotals?> = nutrition.totals(today).state(null)
    val water: StateFlow<Int> = daily.water(today).state(0)
    val steps: StateFlow<Int?> = daily.activity(today).map { it?.steps }.state(null)
    val inProgress: StateFlow<WorkoutSessionEntity?> = workouts.inProgress.state(null)
    val weights: StateFlow<WeightSeries?> = body.weights.state(null)
    val bodyFat: StateFlow<Double?> = body.bodyFatEstimate.state(null)
    val milestones: StateFlow<List<MilestoneEntity>> = body.milestones.state(emptyList())
    val readiness: StateFlow<RecoveryAdvice?> = daily.readiness(today).state(null)
    val lastSession: StateFlow<WorkoutSessionEntity?> = workouts.completedSessions.map { it.firstOrNull() }.state(null)

    /** Re-evaluated whenever the program or the completed sessions change. */
    val todayWorkout: StateFlow<TodayWorkout?> = combine(programs.activeProgram, workouts.completedSessions) { p, s -> p to s }
        .flatMapLatest { (_, sessions) ->
            flow {
                val day = programs.dayFor(today)
                val planned = day?.let { programs.plannedNow(it.id) }.orEmpty()
                val minutes = planned.sumOf { it.planned.sets * (it.planned.restSeconds + 45) } / 60 + if (planned.isNotEmpty()) 8 else 0
                val next = programs.nextScheduled(today)
                emit(TodayWorkout(day, planned.size, minutes, sessions.any { it.epochDay == today }, next?.day?.name, next?.epochDay))
            }
        }.state(null)

    val consistency: StateFlow<List<WeekCount>> = workouts.completedSessions.flatMapLatest { flow { emit(analytics.weeklyConsistency(6)) } }.state(emptyList())
    val plannedPerWeek: StateFlow<Int> = programs.activeProgram.flatMapLatest { flow { emit(programs.plannedDaysPerWeek()) } }.state(0)

    /** Days in the last 7 with at least two meals logged, and days that hit ≥ 90 % of protein. */
    val adherence: StateFlow<Pair<Int, Int>> = combine(nutrition.totalsBetween(today - 6, today), target) { list, t ->
        list.count { it.mealsLogged >= 2 } to (t?.let { tt -> list.count { it.proteinG >= tt.proteinG * 0.9 } } ?: 0)
    }.state(0 to 0)

    fun addWater(ml: Int) = launchSafe { daily.addWater(ml) }
    fun undoWater() = launchSafe { daily.undoWater() }
}

@Composable
fun HomeScreen(nav: NavController, vm: HomeViewModel = hiltViewModel()) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val goal by vm.goal.collectAsStateWithLifecycle()
    val target by vm.target.collectAsStateWithLifecycle()
    val totals by vm.totals.collectAsStateWithLifecycle()
    val water by vm.water.collectAsStateWithLifecycle()
    val steps by vm.steps.collectAsStateWithLifecycle()
    val inProgress by vm.inProgress.collectAsStateWithLifecycle()
    val weights by vm.weights.collectAsStateWithLifecycle()
    val bodyFat by vm.bodyFat.collectAsStateWithLifecycle()
    val milestones by vm.milestones.collectAsStateWithLifecycle()
    val readiness by vm.readiness.collectAsStateWithLifecycle()
    val today by vm.todayWorkout.collectAsStateWithLifecycle()
    val last by vm.lastSession.collectAsStateWithLifecycle()
    val consistency by vm.consistency.collectAsStateWithLifecycle()
    val planned by vm.plannedPerWeek.collectAsStateWithLifecycle()
    val adherence by vm.adherence.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)

    Scaffold(snackbarHost = { SnackbarHost(host) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(fmtDay(vm.today, "EEEE d MMMM"), style = MaterialTheme.typography.labelLarge, color = Fit.colors.muted)
                        Text(tr("Hi ${profile?.name ?: ""}", "أهلًا ${profile?.name ?: ""}").trim(), style = MaterialTheme.typography.headlineMedium)
                    }
                    IconButton(onClick = { nav.navigate(R0.SETTINGS) }) { Icon(Icons.Default.Settings, tr("Settings", "الإعدادات")) }
                }
            }

            inProgress?.let { s ->
                item {
                    FitCard(onClick = { nav.navigate(R0.live(s.id)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Pill(tr("In progress", "تمرين جارٍ"))
                                Text(s.nameSnapshot, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
                                Text(tr("Your sets are saved. Pick up where you left off.", "مجموعاتك محفوظة. كمّل من حيث توقفت."), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                            }
                            Button(onClick = { nav.navigate(R0.live(s.id)) }) { Text(tr("Resume", "استئناف")) }
                        }
                    }
                }
            }

            // Overview
            item {
                FitCard(onClick = { nav.goTab(R0.PROGRESS) }) {
                    Row {
                        StatValue(fmtKg(weights?.latestTrend ?: weights?.latest), tr("Weight (trend)", "الوزن (الاتجاه)"), Modifier.weight(1f), unit = tr("kg", "كجم"))
                        StatValue(fmtKg(goal?.targetWeightKg), tr("Target", "الهدف"), Modifier.weight(1f), unit = tr("kg", "كجم"))
                        StatValue(profile?.heightCm?.roundToInt()?.toString() ?: "—", tr("Height", "الطول"), Modifier.weight(1f), unit = tr("cm", "سم"))
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        goal?.let { Pill(it.phaseName) }
                        bodyFat?.let { Pill(tr("~${"%.1f".format(it)} % body fat (est.)", "نسبة دهون تقديرية ~${"%.1f".format(it)}٪"), Fit.colors.protein) }
                        weights?.weeklyRateKg?.let { r -> Pill(tr("${"%+.2f".format(r)} kg/week", "${"%+.2f".format(r)} كجم/أسبوع"), if (kotlin.math.abs(r) < 0.6) Fit.colors.good else Fit.colors.warn) }
                    }
                }
            }

            // Today's nutrition
            item {
                val t = target
                FitCard(onClick = { nav.goTab(R0.NUTRITION) }) {
                    Text(tr("Today's nutrition", "تغذية اليوم"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    if (t == null) {
                        Text(tr("Targets not set yet.", "لم تُحدَّد الأهداف بعد."), color = Fit.colors.muted)
                    } else {
                        val eaten = totals?.calories ?: 0.0
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProgressRing((eaten / t.calories).toFloat(), size = 120.dp) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    val left = t.calories - eaten.roundToInt()
                                    Text("${kotlin.math.abs(left)}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                    Text(if (left >= 0) tr("kcal left", "سعرة متبقية") else tr("kcal over", "سعرة زيادة"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                                }
                            }
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                MacroBar(tr("Protein", "بروتين"), totals?.proteinG ?: 0.0, t.proteinG, Fit.colors.protein)
                                MacroBar(tr("Carbs", "كربوهيدرات"), totals?.carbsG ?: 0.0, t.carbsG, Fit.colors.carbs)
                                MacroBar(tr("Fat", "دهون"), totals?.fatG ?: 0.0, t.fatG, Fit.colors.fat)
                            }
                        }
                        Text(tr("${eaten.roundToInt()} of ${t.calories} kcal eaten", "أكلت ${eaten.roundToInt()} من ${t.calories} سعرة"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }

            // Water + activity + readiness
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FitCard(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.WaterDrop, null, tint = Fit.colors.water)
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Water", "الماء"), style = MaterialTheme.typography.titleSmall)
                        }
                        Text(tr("$water ml", "$water مل"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(tr("of ${target?.waterMl ?: "—"} ml", "من ${target?.waterMl ?: "—"} مل"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                            FilledTonalIconButton(onClick = { vm.undoWater() }) { Icon(Icons.Default.Remove, tr("Undo last", "تراجع عن الأخير")) }
                            FilledTonalIconButton(onClick = { vm.addWater(250) }) { Icon(Icons.Default.Add, tr("Add 250 ml", "أضف 250 مل")) }
                        }
                    }
                    FitCard(Modifier.weight(1f), onClick = { nav.navigate(R0.RECOVERY) }) {
                        Text(tr("Readiness", "الجاهزية"), style = MaterialTheme.typography.titleSmall)
                        Text(readiness?.score?.toString() ?: "—", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(readiness?.label ?: tr("Log a check-in", "سجّل حالتك"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                        Spacer(Modifier.height(6.dp))
                        Text(tr("Steps: ${steps?.let { "%,d".format(it) } ?: "—"}", "الخطوات: ${steps?.let { "%,d".format(it) } ?: "—"}"), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            // Workout
            item {
                val tw = today
                FitCard {
                    Text(tr("Today's workout", "تمرين اليوم"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    when {
                        tw == null -> Text("…", color = Fit.colors.muted)
                        tw.day != null -> {
                            Text(tw.day.name, style = MaterialTheme.typography.headlineSmall)
                            Text(tr("${tw.exercises} exercises · ~${tw.estMinutes} min · ${tw.day.focus}", "${tw.exercises} تمارين · ~${tw.estMinutes} دقيقة · ${tw.day.focus}"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                            Spacer(Modifier.height(10.dp))
                            if (tw.done) Pill(tr("Completed today ✓", "اكتمل اليوم ✓"), Fit.colors.good) else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { nav.navigate(R0.day(tw.day.id)) }) { Icon(Icons.Default.PlayArrow, null); Text(tr(" Open", " فتح")) }
                            }
                        }
                        else -> {
                            Text(tr("Rest & recovery day", "يوم راحة واستشفاء"), style = MaterialTheme.typography.headlineSmall)
                            Text(
                                tw.nextName?.let { tr("Next: $it on ${fmtDay(tw.nextDay!!, "EEEE")}", "التالي: $it يوم ${fmtDay(tw.nextDay!!, "EEEE")}") } ?: tr("No training days scheduled.", "لا توجد أيام تمرين مجدولة."),
                                style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                            )
                            OutlinedButton(onClick = { nav.goTab(R0.WORKOUT) }, modifier = Modifier.padding(top = 8.dp)) { Text(tr("See schedule", "عرض الجدول")) }
                        }
                    }
                    last?.let { s ->
                        Spacer(Modifier.height(10.dp))
                        Text(
                            tr("Last: ${s.nameSnapshot}, ${fmtDay(s.epochDay)} — ${s.totalSets} sets, ${"%,d".format(s.totalVolumeKg.roundToInt())} kg volume", "آخر تمرين: ${s.nameSnapshot}، ${fmtDay(s.epochDay)} — ${s.totalSets} مجموعات، حجم ${"%,d".format(s.totalVolumeKg.roundToInt())} كجم"),
                            style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                        )
                    }
                }
            }

            // Trends
            item {
                FitCard(onClick = { nav.goTab(R0.PROGRESS) }) {
                    Text(tr("Weight trend", "اتجاه الوزن"), style = MaterialTheme.typography.titleMedium)
                    val w = weights
                    if (w != null) {
                        LineChart(
                            listOf(
                                ChartSeries(w.raw.takeLast(60).map { ChartPoint(it.epochDay, it.weightKg) }, Fit.colors.muted.copy(alpha = 0.6f), showDots = true, width = 1.dp),
                                ChartSeries(w.trend.takeLast(60).map { ChartPoint(it.epochDay, it.trendKg) }, Fit.colors.accent, showDots = false, fill = true),
                            ),
                            height = 140.dp,
                        )
                    }
                }
            }
            item {
                FitCard(onClick = { nav.navigate(R0.HISTORY) }) {
                    Text(tr("Training consistency", "الالتزام بالتمرين"), style = MaterialTheme.typography.titleMedium)
                    Text(tr("Workouts per week (dashed line = plan)", "عدد التمارين أسبوعيًا (الخط المتقطع = الخطة)"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                    Spacer(Modifier.height(8.dp))
                    BarChart(
                        consistency.map { BarValue(LocalDate.ofEpochDay(it.weekStartDay).let { d -> "${d.dayOfMonth}/${d.monthValue}" }, it.sessions.toDouble()) },
                        target = planned.toDouble().takeIf { it > 0 },
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(tr("Nutrition: ${adherence.first}/7 days logged · protein target hit ${adherence.second}/7", "التغذية: سُجّل ${adherence.first}/7 أيام · تحقق هدف البروتين ${adherence.second}/7"), style = MaterialTheme.typography.bodySmall)
                }
            }

            // Milestones
            item {
                val earned = milestones.map { it.type }.toSet()
                val next = MilestoneType.entries.firstOrNull { it !in earned }
                FitCard(onClick = { nav.navigate(R0.TIMELINE) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.EmojiEvents, null, tint = Fit.colors.accent)
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Milestones ${earned.size}/${MilestoneType.entries.size}", "الإنجازات ${earned.size}/${MilestoneType.entries.size}"), style = MaterialTheme.typography.titleMedium)
                    }
                    milestones.lastOrNull()?.let { Text(tr("Latest: ${it.type.title} (${fmtDay(it.epochDay)})", "الأحدث: ${it.type.title} (${fmtDay(it.epochDay)})"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
                    next?.let { Text(tr("Up next: ${it.title} — ${it.description}", "القادم: ${it.title} — ${it.description}"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted) }
                }
            }
            item { SectionHeader(tr("Quick actions", "إجراءات سريعة")) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { nav.navigate(R0.MEASUREMENTS) }, modifier = Modifier.weight(1f)) { Text(tr("Weigh-in", "تسجيل الوزن")) }
                    OutlinedButton(onClick = { nav.navigate(R0.PHOTOS) }, modifier = Modifier.weight(1f)) { Text(tr("Photos", "الصور")) }
                    OutlinedButton(onClick = { nav.navigate(R0.library()) }, modifier = Modifier.weight(1f)) { Text(tr("Exercises", "التمارين")) }
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

