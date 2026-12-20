package com.myform.ai.ui.workout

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.myform.ai.data.local.ExerciseDao
import com.myform.ai.data.local.PlannedExerciseRow
import com.myform.ai.data.local.ProgramExerciseEntity
import com.myform.ai.data.local.WorkoutDayEntity
import com.myform.ai.data.local.WorkoutProgramEntity
import com.myform.ai.data.local.WorkoutSessionEntity
import com.myform.ai.di.Clock
import com.myform.ai.domain.training.WeightRecommendation
import com.myform.ai.service.ProgramService
import com.myform.ai.service.WorkoutService
import com.myform.ai.ui.components.BaseViewModel
import com.myform.ai.ui.components.ConfirmDialog
import com.myform.ai.ui.components.EmptyState
import com.myform.ai.ui.components.FitCard
import com.myform.ai.ui.components.InfoNote
import com.myform.ai.ui.components.MessageEffect
import com.myform.ai.ui.components.NumberField
import com.myform.ai.ui.components.Pill
import com.myform.ai.ui.components.ScreenTopBar
import com.myform.ai.ui.components.SectionHeader
import com.myform.ai.ui.components.fmtDay
import com.myform.ai.ui.navigation.R0
import com.myform.ai.ui.theme.Fit
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

private val WEEKDAYS = DayOfWeek.entries

fun weekdayName(d: Int?, style: TextStyle = TextStyle.SHORT): String =
    d?.let { DayOfWeek.of(it).getDisplayName(style, Locale.getDefault()) } ?: "Unscheduled"

// ───────────────────────────── Workout home ─────────────────────────────

data class DaySummary(val day: WorkoutDayEntity, val exercises: Int)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class WorkoutHomeViewModel @Inject constructor(
    private val programs: ProgramService,
    private val workouts: WorkoutService,
    clock: Clock,
) : BaseViewModel() {
    val today = clock.today()
    val program: StateFlow<WorkoutProgramEntity?> = programs.activeProgram.state(null)
    val allPrograms: StateFlow<List<WorkoutProgramEntity>> = programs.programs.state(emptyList())
    val inProgress: StateFlow<WorkoutSessionEntity?> = workouts.inProgress.state(null)
    val recent: StateFlow<List<WorkoutSessionEntity>> = workouts.completedSessions.state(emptyList())

    val days: StateFlow<List<DaySummary>> = programs.activeProgram.flatMapLatest { p ->
        if (p == null) flowOf(emptyList()) else programs.days(p.id).flatMapLatest { days ->
            flow { emit(days.map { DaySummary(it, programs.plannedNow(it.id).size) }) }
        }
    }.state(emptyList())

    fun activate(id: String) = launchSafe { programs.activate(id); say("Program activated") }
    fun createDefault() = launchSafe { programs.createDefaultProgram(); say("New Upper/Lower program created") }
    fun startEmpty(onStarted: (String) -> Unit) = launchSafe { onStarted(workouts.startEmpty("Custom workout")) }
}

@Composable
fun WorkoutHomeScreen(nav: NavController, vm: WorkoutHomeViewModel = hiltViewModel()) {
    val program by vm.program.collectAsStateWithLifecycle()
    val programs by vm.allPrograms.collectAsStateWithLifecycle()
    val days by vm.days.collectAsStateWithLifecycle()
    val inProgress by vm.inProgress.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    val todayWeekday = LocalDate.ofEpochDay(vm.today).dayOfWeek.value

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = {
            ScreenTopBar("Workout") {
                IconButton(onClick = { nav.navigate(R0.library()) }) { Icon(Icons.Default.LibraryBooks, "Exercise library") }
                IconButton(onClick = { nav.navigate(R0.HISTORY) }) { Icon(Icons.Default.History, "History") }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            inProgress?.let { s ->
                item {
                    FitCard(onClick = { nav.navigate(R0.live(s.id)) }) {
                        Pill("Unfinished workout")
                        Text(s.nameSnapshot, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
                        Button(onClick = { nav.navigate(R0.live(s.id)) }, modifier = Modifier.padding(top = 8.dp)) { Text("Resume") }
                    }
                }
            }
            val p = program
            if (p == null) {
                item {
                    EmptyState("No active program", "Create the recommended 4-day Upper/Lower program or activate one of yours.") {
                        Button(onClick = vm::createDefault) { Text("Create Upper/Lower program") }
                    }
                }
            } else {
                item {
                    FitCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleLarge)
                                Text(p.description, style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { nav.navigate(R0.program(p.id)) }) { Icon(Icons.Default.Edit, "Edit program") }
                        }
                    }
                }
                item { SectionHeader("This week") }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        WEEKDAYS.forEach { wd ->
                            val d = days.firstOrNull { it.day.weekday == wd.value }
                            val isToday = wd.value == todayWeekday
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(wd.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall, color = if (isToday) Fit.colors.accent else Fit.colors.muted)
                                Box(
                                    Modifier.padding(top = 4.dp).size(40.dp).clip(CircleShape)
                                        .background(if (d != null) Fit.colors.accent.copy(alpha = if (isToday) 1f else 0.25f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .clickable(enabled = d != null) { d?.let { nav.navigate(R0.day(it.day.id)) } },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(d?.day?.name?.take(1) ?: "–", color = if (d != null && isToday) Color.Black else MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                items(days, key = { it.day.id }) { d ->
                    FitCard(onClick = { nav.navigate(R0.day(d.day.id)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(d.day.name, style = MaterialTheme.typography.titleMedium)
                                Text("${weekdayName(d.day.weekday, TextStyle.FULL)} · ${d.exercises} exercises · ${d.day.focus}", style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                            }
                            if (d.day.weekday == todayWeekday) Pill("Today")
                        }
                    }
                }
                item { InfoNote("Days without a workout are rest days. Light walking or mobility on rest days helps recovery.") }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.startEmpty { nav.navigate(R0.live(it)) } }, modifier = Modifier.weight(1f)) { Text("Empty workout") }
                    OutlinedButton(onClick = { nav.navigate(R0.HISTORY) }, modifier = Modifier.weight(1f)) { Text("History (${recent.size})") }
                }
            }
            val others = programs.filter { it.id != p?.id }
            if (others.isNotEmpty()) {
                item { SectionHeader("Other programs") }
                items(others, key = { it.id }) { o ->
                    FitCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(o.name, style = MaterialTheme.typography.titleSmall)
                                Text("${o.origin.name.lowercase()} · created ${fmtDay(o.startEpochDay)}", style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                            }
                            TextButton(onClick = { vm.activate(o.id) }) { Text("Activate") }
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Day detail ─────────────────────────────

data class PlannedWithRec(val row: PlannedExerciseRow, val rec: WeightRecommendation)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DayDetailViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val programs: ProgramService,
    private val workouts: WorkoutService,
) : BaseViewModel() {
    private val dayId: String = checkNotNull(handle["dayId"])
    val day: StateFlow<WorkoutDayEntity?> = programs.day(dayId).state(null)
    val items: StateFlow<List<PlannedWithRec>?> = programs.planned(dayId).flatMapLatest { rows ->
        flow { emit(rows.map { PlannedWithRec(it, workouts.recommend(it.exercise, it.planned.repMin, it.planned.repMax, it.planned.sets, it.planned.targetRir)) }) }
    }.state(null)
    val inProgress = workouts.inProgress.state(null)

    fun start(onStarted: (String) -> Unit) = launchSafe(showBusy = true) { onStarted(workouts.startFromDay(dayId)) }
}

@Composable
fun DayDetailScreen(nav: NavController, vm: DayDetailViewModel = hiltViewModel()) {
    val day by vm.day.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val inProgress by vm.inProgress.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    val list = items.orEmpty()
    val minutes = list.sumOf { it.row.planned.sets * (it.row.planned.restSeconds + 45) } / 60 + 8

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = {
            ScreenTopBar(day?.name ?: "Workout", onBack = { nav.popBackStack() }) {
                day?.let { d -> IconButton(onClick = { nav.navigate(R0.program(d.programId)) }) { Icon(Icons.Default.Edit, "Edit") } }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { if (!busy) vm.start { nav.navigate(R0.live(it)) } },
                icon = { Icon(Icons.Default.PlayArrow, null) },
                text = { Text(if (inProgress != null) "Resume workout" else "Start workout") },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("${day?.focus ?: ""} · ${list.size} exercises · ~$minutes min", style = MaterialTheme.typography.bodyMedium, color = Fit.colors.muted)
                if (inProgress != null && inProgress?.dayId != day?.id) {
                    InfoNote("Another workout is still in progress (${inProgress?.nameSnapshot}). Starting will resume that one; finish or discard it first to start this day.")
                }
            }
            if (items == null) item { Text("Calculating recommendations…", color = Fit.colors.muted) }
            items(list, key = { it.row.planned.id }) { (row, rec) ->
                FitCard(onClick = { nav.navigate(R0.exercise(row.exercise.id)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ExerciseThumb(row.exercise.id, Modifier.size(56.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(row.exercise.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${row.planned.sets} × ${row.planned.repMin}–${row.planned.repMax} · rest ${row.planned.restSeconds}s · RIR ${row.planned.targetRir} · ${row.exercise.equipment.label}",
                                style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                            )
                            Text(
                                "${row.exercise.primaryMuscle.label}" + row.exercise.secondaryMuscles.takeIf { it.isNotEmpty() }?.let { " + ${it.joinToString { m -> m.label }}" }.orEmpty(),
                                style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(rec.headline, style = MaterialTheme.typography.bodyMedium, color = Fit.colors.accent, fontWeight = FontWeight.SemiBold)
                    Text(rec.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    rec.lastSessionSummary?.let { Text("Last time: $it", style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted, modifier = Modifier.padding(top = 2.dp)) }
                }
            }
        }
    }
}

/** First catalog image of an exercise (cached by Coil, offline copy when downloaded). */
@Composable
fun ExerciseThumb(exerciseId: String, modifier: Modifier = Modifier) {
    val vm: ThumbViewModel = hiltViewModel()
    var url by remember(exerciseId) { mutableStateOf<String?>(null) }
    LaunchedEffect(exerciseId) { url = vm.thumb(exerciseId) }
    Box(modifier.clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        if (url != null) AsyncImage(model = url, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        else Icon(Icons.Default.PlayArrow, null, tint = Fit.colors.muted)
    }
}

@HiltViewModel
class ThumbViewModel @Inject constructor(private val dao: ExerciseDao, private val downloads: com.myform.ai.media.MediaDownloadManager) : BaseViewModel() {
    private val cache = HashMap<String, String?>()
    suspend fun thumb(id: String): String? = cache.getOrPut(id) {
        val m = dao.observeMedia(id).first().firstOrNull { it.type == com.myform.ai.data.local.MediaType.IMAGE } ?: return@getOrPut null
        val local = downloads.offlineFiles.first()[m.id]
        local?.path ?: m.url
    }
}

// ───────────────────────────── Program editor ─────────────────────────────

sealed interface PickAction {
    data class Add(val dayId: String) : PickAction
    data class Replace(val planned: ProgramExerciseEntity) : PickAction
}

data class EditorDay(val day: WorkoutDayEntity, val rows: List<PlannedExerciseRow>)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProgramEditorViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val programs: ProgramService,
) : BaseViewModel() {
    val programId: String = checkNotNull(handle["programId"])
    val program: StateFlow<WorkoutProgramEntity?> = programs.program(programId).state(null)
    val days: StateFlow<List<EditorDay>> = programs.days(programId).flatMapLatest { days ->
        if (days.isEmpty()) flowOf(emptyList())
        else combine(days.map { d -> programs.planned(d.id).let { f: Flow<List<PlannedExerciseRow>> -> f } }) { arr ->
            days.mapIndexed { i, d -> EditorDay(d, arr[i]) }
        }
    }.state(emptyList())

    private val _pending = MutableStateFlow<PickAction?>(null)
    fun setPending(a: PickAction) { _pending.value = a }

    fun onPicked(exerciseId: String) = launchSafe {
        when (val a = _pending.value) {
            is PickAction.Add -> programs.addExercise(a.dayId, exerciseId)
            is PickAction.Replace -> programs.replacePlanned(a.planned, exerciseId)
            null -> Unit
        }
        _pending.value = null
    }

    fun update(item: ProgramExerciseEntity) = launchSafe { programs.updatePlanned(item) }
    fun remove(id: String) = launchSafe { programs.removePlanned(id) }
    fun move(dayId: String, id: String, delta: Int) = launchSafe { programs.move(dayId, id, delta) }
    fun updateDay(d: WorkoutDayEntity) = launchSafe {
        val clash = days.value.firstOrNull { it.day.id != d.id && d.weekday != null && it.day.weekday == d.weekday }
        programs.updateDay(d)
        if (clash != null) say("${clash.day.name} is also on ${weekdayName(d.weekday, TextStyle.FULL)}; only one shows as that day's workout.")
    }
    fun addDay() = launchSafe { programs.addDay(programId, "New day", "Custom", null) }
    fun deleteDay(id: String) = launchSafe { programs.deleteDay(id); say("Day removed. Past workouts are kept in history.") }
    fun rename(name: String) = launchSafe { programs.rename(programId, name) }
    fun archive(onDone: () -> Unit) = launchSafe { programs.archive(programId); onDone() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProgramEditorScreen(nav: NavController, vm: ProgramEditorViewModel = hiltViewModel()) {
    val program by vm.program.collectAsStateWithLifecycle()
    val days by vm.days.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    var editing by remember { mutableStateOf<ProgramExerciseEntity?>(null) }
    var editingDay by remember { mutableStateOf<WorkoutDayEntity?>(null) }
    var confirmDelete by remember { mutableStateOf<WorkoutDayEntity?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var confirmArchive by remember { mutableStateOf(false) }

    val picked = nav.currentBackStackEntry?.savedStateHandle?.getStateFlow<String?>(R0.PICKED_EXERCISE, null)?.collectAsStateWithLifecycle()
    LaunchedEffect(picked?.value) {
        picked?.value?.let { vm.onPicked(it); nav.currentBackStackEntry?.savedStateHandle?.set(R0.PICKED_EXERCISE, null) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = {
            ScreenTopBar(program?.name ?: "Program", onBack = { nav.popBackStack() }) {
                IconButton(onClick = { renaming = true }) { Icon(Icons.Default.Edit, "Rename") }
                IconButton(onClick = { confirmArchive = true }) { Icon(Icons.Default.Delete, "Archive program") }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { InfoNote("Changes apply to future workouts. Completed workouts and their sets are never changed or deleted.") }
            items(days, key = { it.day.id }) { ed ->
                FitCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { editingDay = ed.day }) {
                            Text(ed.day.name, style = MaterialTheme.typography.titleMedium)
                            Text("${weekdayName(ed.day.weekday, TextStyle.FULL)} · ${ed.day.focus}", style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                        }
                        IconButton(onClick = { editingDay = ed.day }) { Icon(Icons.Default.Edit, "Edit day") }
                        IconButton(onClick = { confirmDelete = ed.day }) { Icon(Icons.Default.Delete, "Delete day") }
                    }
                    ed.rows.forEachIndexed { i, row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clickable { editing = row.planned }) {
                                Text("${i + 1}. ${row.exercise.name}", style = MaterialTheme.typography.bodyMedium)
                                Text("${row.planned.sets} × ${row.planned.repMin}–${row.planned.repMax} · ${row.planned.restSeconds}s · RIR ${row.planned.targetRir}", style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                            }
                            IconButton(onClick = { vm.move(ed.day.id, row.planned.id, -1) }, enabled = i > 0) { Icon(Icons.Default.ArrowUpward, "Move up") }
                            IconButton(onClick = { vm.move(ed.day.id, row.planned.id, 1) }, enabled = i < ed.rows.lastIndex) { Icon(Icons.Default.ArrowDownward, "Move down") }
                            IconButton(onClick = { vm.setPending(PickAction.Replace(row.planned)); nav.navigate(R0.library("pick")) }) { Icon(Icons.Default.SwapHoriz, "Replace") }
                        }
                    }
                    TextButton(onClick = { vm.setPending(PickAction.Add(ed.day.id)); nav.navigate(R0.library("pick")) }) {
                        Icon(Icons.Default.Add, null); Text(" Add exercise")
                    }
                }
            }
            item { OutlinedButton(onClick = vm::addDay, modifier = Modifier.fillMaxWidth()) { Text("Add training day") } }
        }
    }

    editing?.let { item ->
        PlannedEditDialog(item, onDismiss = { editing = null }, onRemove = { vm.remove(item.id); editing = null }) { vm.update(it); editing = null }
    }
    editingDay?.let { d ->
        DayEditDialog(d, onDismiss = { editingDay = null }) { vm.updateDay(it); editingDay = null }
    }
    confirmDelete?.let { d ->
        ConfirmDialog("Delete ${d.name}?", "The day and its planned exercises are removed from this program. Workouts you already did stay in history.", "Delete", { vm.deleteDay(d.id) }, { confirmDelete = null }, destructive = true)
    }
    if (confirmArchive) {
        ConfirmDialog("Archive program?", "It disappears from your program list. All workouts done with it stay in history.", "Archive", { vm.archive { nav.popBackStack() } }, { confirmArchive = false }, destructive = true)
    }
    if (renaming) {
        var name by remember { mutableStateOf(program?.name ?: "") }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Program name") },
            text = { OutlinedTextField(name, { name = it.take(60) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.rename(name); renaming = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PlannedEditDialog(item: ProgramExerciseEntity, onDismiss: () -> Unit, onRemove: () -> Unit, onSave: (ProgramExerciseEntity) -> Unit) {
    var sets by remember { mutableStateOf(item.sets.toString()) }
    var min by remember { mutableStateOf(item.repMin.toString()) }
    var max by remember { mutableStateOf(item.repMax.toString()) }
    var rest by remember { mutableStateOf(item.restSeconds.toString()) }
    var rir by remember { mutableStateOf(item.targetRir.toString()) }
    val s = sets.toIntOrNull(); val a = min.toIntOrNull(); val b = max.toIntOrNull(); val r = rest.toIntOrNull(); val ri = rir.toIntOrNull()
    val valid = s in 1..10 && a in 1..50 && b in 1..50 && a!! <= b!! && r in 15..600 && ri in 0..5
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sets & reps") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(sets, { sets = it }, "Sets", decimal = false)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(min, { min = it }, "Min reps", decimal = false, modifier = Modifier.weight(1f))
                    NumberField(max, { max = it }, "Max reps", decimal = false, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(rest, { rest = it }, "Rest", suffix = "s", decimal = false, modifier = Modifier.weight(1f))
                    NumberField(rir, { rir = it }, "Target RIR", decimal = false, modifier = Modifier.weight(1f))
                }
                TextButton(onClick = onRemove) { Text("Remove from day", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onSave(item.copy(sets = s!!, repMin = a!!, repMax = b!!, restSeconds = r!!, targetRir = ri!!)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayEditDialog(day: WorkoutDayEntity, onDismiss: () -> Unit, onSave: (WorkoutDayEntity) -> Unit) {
    var name by remember { mutableStateOf(day.name) }
    var focus by remember { mutableStateOf(day.focus) }
    var weekday by remember { mutableStateOf(day.weekday) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Training day") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(focus, { focus = it.take(60) }, label = { Text("Focus") }, singleLine = true)
                Text("Day of week", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WEEKDAYS.forEach { wd -> FilterChip(weekday == wd.value, { weekday = wd.value }, label = { Text(wd.getDisplayName(TextStyle.SHORT, Locale.getDefault())) }) }
                    FilterChip(weekday == null, { weekday = null }, label = { Text("Flexible") })
                }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(day.copy(name = name.trim(), focus = focus.trim(), weekday = weekday)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
