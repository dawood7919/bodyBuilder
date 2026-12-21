package com.myform.ai.ui.workout

import com.myform.ai.domain.i18n.tr
import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.myform.ai.data.local.ExerciseSetEntity
import com.myform.ai.data.local.PersonalRecordEntity
import com.myform.ai.data.local.SessionExerciseEntity
import com.myform.ai.data.local.SessionExerciseStatus
import com.myform.ai.data.local.SessionStatus
import com.myform.ai.data.local.WorkoutSessionEntity
import com.myform.ai.di.Clock
import com.myform.ai.domain.model.SessionPerformance
import com.myform.ai.domain.training.StrengthMath
import com.myform.ai.service.WorkoutService
import com.myform.ai.ui.components.BaseViewModel
import com.myform.ai.ui.components.ConfirmDialog
import com.myform.ai.ui.components.EmptyState
import com.myform.ai.ui.components.FitCard
import com.myform.ai.ui.components.InfoNote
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

data class LiveExercise(
    val se: SessionExerciseEntity,
    val sets: List<ExerciseSetEntity>,
    val previous: SessionPerformance?,
) {
    val working get() = sets.filter { it.completed && !it.isWarmup }
}

fun setText(w: Double, reps: Int, rir: Int?) = "${fmtKg(w)} × $reps" + (rir?.let { " @$it" } ?: "")

fun SessionPerformance.summary() = workingSets.joinToString(", ") { setText(it.weightKg, it.reps, null) }

// ───────────────────────────── Live workout ─────────────────────────────

@HiltViewModel
class LiveWorkoutViewModel @Inject constructor(
    private val handle: SavedStateHandle,
    private val workouts: WorkoutService,
    private val clock: Clock,
) : BaseViewModel() {
    val sessionId: String = checkNotNull(handle["sessionId"])
    val session: StateFlow<WorkoutSessionEntity?> = workouts.session(sessionId).state(null)

    private val previous = MutableStateFlow<Map<String, SessionPerformance?>>(emptyMap())

    val exercises: StateFlow<List<LiveExercise>?> = combine(
        workouts.sessionExercises(sessionId), workouts.sets(sessionId), previous,
    ) { list, sets, prev ->
        val missing = list.mapNotNull { it.exerciseId }.filter { it !in prev }
        if (missing.isNotEmpty()) loadPrevious(missing)
        list.map { se -> LiveExercise(se, sets.filter { it.sessionExerciseId == se.id }, se.exerciseId?.let { prev[it] }) }
    }.state(null)

    private var loading = emptySet<String>()
    private fun loadPrevious(ids: List<String>) {
        val todo = ids.filter { it !in loading }
        if (todo.isEmpty()) return
        loading = loading + todo
        launchSafe {
            val loaded = todo.associateWith { workouts.previousPerformance(it, sessionId) }
            previous.value = previous.value + loaded
        }
    }

    /** Rest timer end, as wall-clock millis; kept in SavedStateHandle so it survives rotation and process death. */
    val restEndsAt: StateFlow<Long> = handle.getStateFlow("restEndsAt", 0L)
    val restTotal: StateFlow<Long> = handle.getStateFlow("restTotal", 0L)

    fun startRest(seconds: Int) {
        handle["restTotal"] = seconds * 1000L
        handle["restEndsAt"] = clock.now() + seconds * 1000L
    }
    fun adjustRest(deltaSec: Int) {
        val end = restEndsAt.value
        if (end <= clock.now()) return
        handle["restEndsAt"] = end + deltaSec * 1000L
        handle["restTotal"] = (restTotal.value + deltaSec * 1000L).coerceAtLeast(1000L)
    }
    fun stopRest() { handle["restEndsAt"] = 0L }
    fun now() = clock.now()

    fun logSet(se: SessionExerciseEntity, weight: Double, reps: Int, rir: Int?, warmup: Boolean) = launchSafe {
        if (reps <= 0) { say(tr("Enter the reps you completed", "أدخل عدد التكرارات التي أكملتها")); return@launchSafe }
        workouts.logSet(se.id, weight, reps, rir, warmup)
        if (!warmup) startRest(se.restSeconds)
    }

    fun updateSet(set: ExerciseSetEntity) = launchSafe { workouts.updateSet(set) }
    fun deleteSet(set: ExerciseSetEntity) = launchSafe { workouts.deleteSet(set) }
    fun setStatus(se: SessionExerciseEntity, status: SessionExerciseStatus) = launchSafe { workouts.setExerciseStatus(se.id, status) }
    fun addSet(se: SessionExerciseEntity) = launchSafe { workouts.updateExerciseMeta(se.id, targetSets = se.targetSets + 1) }
    fun saveNotes(se: SessionExerciseEntity, notes: String) = launchSafe { workouts.updateExerciseMeta(se.id, notes = notes) }
    fun setDifficulty(se: SessionExerciseEntity, d: Int?) = launchSafe { workouts.updateExerciseMeta(se.id, difficulty = d) }

    /** What the library pick will do: "add" or "replace:<sessionExerciseId>". Saved so it survives process death. */
    fun setPending(action: String) { handle["pending"] = action }

    fun onPicked(exerciseId: String) = launchSafe {
        val action = handle.get<String>("pending") ?: return@launchSafe
        handle["pending"] = null
        if (action == "add") {
            workouts.addExercise(sessionId, exerciseId)
        } else if (action.startsWith("replace:")) {
            val ok = workouts.replaceExercise(action.removePrefix("replace:"), exerciseId)
            if (!ok) say(tr("Exercises with logged sets can't be replaced. Skip it and add the new exercise instead.", "لا يمكن استبدال تمرين له مجموعات مسجلة. تخطَّه وأضف التمرين الجديد بدلًا منه."))
        }
    }

    fun finish(difficulty: Int?, notes: String, onDone: (String) -> Unit) = launchSafe(showBusy = true) {
        stopRest()
        val s = workouts.finish(sessionId, difficulty, notes)
        onDone(s.sessionId)
    }

    fun discard(onDone: () -> Unit) = launchSafe { stopRest(); workouts.discard(sessionId); onDone() }
}

@Composable
fun LiveWorkoutScreen(nav: NavController, vm: LiveWorkoutViewModel = hiltViewModel()) {
    val session by vm.session.collectAsStateWithLifecycle()
    val exercises by vm.exercises.collectAsStateWithLifecycle()
    val restEnd by vm.restEndsAt.collectAsStateWithLifecycle()
    val restTotal by vm.restTotal.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    val context = LocalContext.current

    var now by remember { mutableLongStateOf(vm.now()) }
    LaunchedEffect(Unit) { while (true) { now = vm.now(); delay(500) } }
    LaunchedEffect(restEnd) {
        if (restEnd > vm.now()) {
            delay(restEnd - vm.now())
            vibrate(context)
            vm.stopRest()
        }
    }

    val picked = nav.currentBackStackEntry?.savedStateHandle?.getStateFlow<String?>(R0.PICKED_EXERCISE, null)?.collectAsStateWithLifecycle()
    LaunchedEffect(picked?.value) {
        picked?.value?.let { vm.onPicked(it); nav.currentBackStackEntry?.savedStateHandle?.set(R0.PICKED_EXERCISE, null) }
    }

    var finishing by remember { mutableStateOf(false) }
    var discarding by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }

    val s = session
    if (s != null && s.status != SessionStatus.IN_PROGRESS) {
        LaunchedEffect(s.status) { nav.navigate(R0.session(s.id)) { popUpTo(R0.live(s.id)) { inclusive = true } } }
        return
    }

    val list = exercises.orEmpty()
    val current = expanded ?: list.firstOrNull { it.se.status == SessionExerciseStatus.PENDING }?.se?.id

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = {
            ScreenTopBar(s?.nameSnapshot ?: tr("Workout", "التمرين"), onBack = { nav.popBackStack() }) {
                TextButton(onClick = { finishing = true }, enabled = !busy) { Text(tr("Finish", "إنهاء")) }
                var menu by remember { mutableStateOf(false) }
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, tr("More", "المزيد")) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(tr("Add exercise", "إضافة تمرين")) }, onClick = { menu = false; vm.setPending("add"); nav.navigate(R0.library("pick")) })
                    DropdownMenuItem(text = { Text(tr("Discard workout", "إلغاء التمرين")) }, onClick = { menu = false; discarding = true })
                }
            }
        },
        bottomBar = {
            if (restEnd > now) RestBar(restEnd - now, restTotal, onAdjust = vm::adjustRest, onSkip = vm::stopRest)
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        if (exercises == null || s == null) { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                val elapsed = ((now - s.startedAt) / 1000).coerceAtLeast(0)
                val done = list.count { it.se.status != SessionExerciseStatus.PENDING }
                FitCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatValue("%d:%02d".format(elapsed / 60, elapsed % 60), tr("Elapsed", "المدة"))
                        StatValue("${s.totalSets}", tr("Working sets", "المجموعات الأساسية"))
                        StatValue(fmtKg(s.totalVolumeKg), tr("Volume", "الحجم"), unit = tr("kg", "كجم"))
                    }
                    if (list.isNotEmpty()) {
                        LinearProgressIndicator(progress = { done / list.size.toFloat() }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), color = Fit.colors.accent)
                        Text(tr("$done of ${list.size} exercises done · progress saves automatically", "اكتمل $done من ${list.size} تمارين · التقدم يُحفظ تلقائيًا"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            if (list.isEmpty()) {
                item {
                    EmptyState(tr("No exercises yet", "لا توجد تمارين بعد"), tr("Add exercises from the library to build this workout.", "أضف تمارين من المكتبة لبناء هذا التمرين.")) {
                        Button(onClick = { vm.setPending("add"); nav.navigate(R0.library("pick")) }) { Text(tr("Add exercise", "إضافة تمرين")) }
                    }
                }
            }
            items(list, key = { it.se.id }) { ex ->
                LiveExerciseCard(
                    ex = ex,
                    expanded = ex.se.id == current,
                    onToggle = { expanded = if (current == ex.se.id) "" else ex.se.id },
                    vm = vm,
                    onOpenExercise = { ex.se.exerciseId?.let { nav.navigate(R0.exercise(it)) } },
                    onReplace = { vm.setPending("replace:${ex.se.id}"); nav.navigate(R0.library("pick")) },
                )
            }
            item {
                OutlinedButton(onClick = { vm.setPending("add"); nav.navigate(R0.library("pick")) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, null); Text(tr(" Add exercise", " إضافة تمرين"))
                }
            }
        }
    }

    if (finishing) FinishDialog(list, onDismiss = { finishing = false }) { d, notes ->
        finishing = false
        vm.finish(d, notes) { id -> nav.navigate(R0.summary(id)) { popUpTo(R0.live(id)) { inclusive = true } } }
    }
    if (discarding) {
        ConfirmDialog(
            tr("Discard workout?", "إلغاء التمرين؟"),
            tr("If you logged sets, they stay in history marked as abandoned and won't count toward progress. An empty workout is removed.", "إذا سجلت مجموعات فستبقى في السجل كتمرين متروك ولن تُحسب في التقدم. التمرين الفارغ يُحذف."),
            tr("Discard", "إلغاء"), { vm.discard { nav.popBackStack() } }, { discarding = false }, destructive = true,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveExerciseCard(
    ex: LiveExercise,
    expanded: Boolean,
    onToggle: () -> Unit,
    vm: LiveWorkoutViewModel,
    onOpenExercise: () -> Unit,
    onReplace: () -> Unit,
) {
    val se = ex.se
    var editing by remember { mutableStateOf<ExerciseSetEntity?>(null) }
    var notesOpen by remember { mutableStateOf(false) }
    val statusColor = when (se.status) {
        SessionExerciseStatus.DONE -> Fit.colors.good
        SessionExerciseStatus.SKIPPED -> Fit.colors.muted
        SessionExerciseStatus.PENDING -> Fit.colors.accent
    }
    FitCard {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(onClick = onToggle)) {
            Column(Modifier.weight(1f)) {
                Text(se.exerciseNameSnapshot, style = MaterialTheme.typography.titleMedium, modifier = Modifier.clickable(onClick = onOpenExercise))
                Text(
                    tr("${ex.working.size}/${se.targetSets} sets · ${se.repMin}–${se.repMax} reps · RIR ${se.targetRir}", "${ex.working.size}/${se.targetSets} مجموعات · ${se.repMin}–${se.repMax} تكرار · RIR ${se.targetRir}") + (se.replacedFromName?.let { tr(" · replaces $it", " · بدلًا من $it") } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                )
            }
            when (se.status) {
                SessionExerciseStatus.DONE -> Icon(Icons.Default.CheckCircle, tr("Done", "تم"), tint = statusColor)
                SessionExerciseStatus.SKIPPED -> Pill(tr("Skipped", "تم التخطي"), statusColor)
                else -> {}
            }
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(se.recommendationHeadline, color = Fit.colors.accent, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                Text(se.recommendationText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Comparison(ex)
                if (ex.sets.isNotEmpty()) HorizontalDivider()
                ex.sets.forEach { set ->
                    Row(Modifier.fillMaxWidth().clickable { editing = set }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (set.isWarmup) "W" else "${set.setNumber}", modifier = Modifier.width(28.dp), color = Fit.colors.muted)
                        Text(setText(set.weightKg, set.reps, null), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        set.rir?.let { Text("RIR $it", style = MaterialTheme.typography.labelMedium, color = Fit.colors.muted) }
                    }
                }
                if (se.status != SessionExerciseStatus.SKIPPED) SetEntry(ex) { w, r, rir, warm -> vm.logSet(se, w, r, rir, warm) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { vm.addSet(se) }) { Text(tr("+ Set", "+ مجموعة")) }
                    if (se.status == SessionExerciseStatus.PENDING) {
                        TextButton(onClick = { vm.setStatus(se, SessionExerciseStatus.DONE) }, enabled = ex.sets.isNotEmpty()) { Text(tr("Mark done", "تحديد كمكتمل")) }
                        TextButton(onClick = { vm.setStatus(se, SessionExerciseStatus.SKIPPED) }) { Text(tr("Skip", "تخطي")) }
                    } else {
                        TextButton(onClick = { vm.setStatus(se, SessionExerciseStatus.PENDING) }) { Text(tr("Reopen", "إعادة فتح")) }
                    }
                    if (ex.sets.isEmpty()) TextButton(onClick = onReplace) { Text(tr("Replace", "استبدال")) }
                    TextButton(onClick = { notesOpen = true }) { Text(if (se.notes.isBlank()) tr("Notes", "ملاحظات") else tr("Edit notes", "تعديل الملاحظات")) }
                }
                Text(tr("How hard was this exercise?", "قد إيش كان التمرين صعب؟"), style = MaterialTheme.typography.labelMedium)
                ScaleSelector(se.difficulty, { vm.setDifficulty(se, it) }, tr("Easy", "سهل") to tr("Very hard", "صعب جدًا"))
                if (se.notes.isNotBlank()) Text(tr("Notes: ${se.notes}", "ملاحظات: ${se.notes}"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
            }
        }
    }
    editing?.let { set ->
        EditSetDialog(set, onDismiss = { editing = null }, onDelete = { vm.deleteSet(set); editing = null }) { vm.updateSet(it); editing = null }
    }
    if (notesOpen) {
        var text by remember { mutableStateOf(se.notes) }
        AlertDialog(
            onDismissRequest = { notesOpen = false },
            title = { Text(tr("Notes", "ملاحظات")) },
            text = { OutlinedTextField(text, { text = it.take(500) }, minLines = 3, placeholder = { Text(tr("Seat height, grip, how it felt…", "ارتفاع المقعد، القبضة، الإحساس…")) }) },
            confirmButton = { TextButton(onClick = { vm.saveNotes(se, text.trim()); notesOpen = false }) { Text(tr("Save", "حفظ")) } },
            dismissButton = { TextButton(onClick = { notesOpen = false }) { Text(tr("Cancel", "إلغاء")) } },
        )
    }
}

@Composable
private fun Comparison(ex: LiveExercise) {
    val prev = ex.previous
    if (prev == null) {
        Text(tr("First time logging this exercise: pick a weight you can lift for the full rep range with 2–3 reps to spare.", "أول مرة تسجل هذا التمرين: اختر وزنًا تقدر ترفعه لكامل نطاق التكرارات ويتبقى عندك 2–3 تكرارات."), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
        return
    }
    Text(tr("Last (${fmtDay(prev.epochDay)}): ${prev.summary()}", "السابق (${fmtDay(prev.epochDay)}): ${prev.summary()}"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
    if (ex.working.isNotEmpty()) {
        val todayVol = ex.working.sumOf { it.weightKg * it.reps }
        val prevVol = prev.workingSets.take(ex.working.size).sumOf { it.weightKg * it.reps }
        val todayBest = ex.working.maxOf { StrengthMath.e1rm(it.weightKg, it.reps, it.rir) }
        val prevBest = StrengthMath.bestE1rm(prev)
        val volDelta = todayVol - prevVol
        val color = when { volDelta > 0.5 -> Fit.colors.good; volDelta < -0.5 -> Fit.colors.warn; else -> Fit.colors.muted }
        Text(
            tr("Same sets vs last time: ${if (volDelta >= 0) "+" else ""}${fmtKg(volDelta)} kg volume · est. 1RM ${fmtKg(todayBest)} (last ${fmtKg(prevBest)})", "مقارنة بنفس المجموعات المرة السابقة: ${if (volDelta >= 0) "+" else ""}${fmtKg(volDelta)} كجم حجم · أقصى تكرار تقديري ${fmtKg(todayBest)} (السابق ${fmtKg(prevBest)})"),
            style = MaterialTheme.typography.labelMedium, color = color,
        )
    }
}

@Composable
private fun SetEntry(ex: LiveExercise, onLog: (Double, Int, Int?, Boolean) -> Unit) {
    val last = ex.sets.lastOrNull()
    val defaultWeight = last?.weightKg ?: ex.se.recommendedWeightKg
    var weight by remember(ex.se.id, ex.sets.size) { mutableStateOf(defaultWeight?.let { fmtKg(it) } ?: "") }
    var reps by remember(ex.se.id, ex.sets.size) { mutableStateOf("") }
    var rir by remember(ex.se.id, ex.sets.size) { mutableStateOf<Int?>(null) }
    var warmup by remember(ex.se.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            NumberField(weight, { weight = it }, tr("Weight", "الوزن"), suffix = tr("kg", "كجم"), modifier = Modifier.weight(1f))
            NumberField(reps, { reps = it }, tr("Reps", "التكرارات"), decimal = false, modifier = Modifier.weight(1f))
        }
        Text(tr("Reps in reserve (how many more you could have done)", "التكرارات المتبقية RIR (كم تكرار كنت تقدر تزيد)"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (0..4).forEach { v -> FilterChip(rir == v, { rir = if (rir == v) null else v }, label = { Text(if (v == 4) "4+" else "$v") }) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(warmup, { warmup = it })
            Text(tr("Warm-up set", "مجموعة إحماء"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Button(
                onClick = { onLog(weight.toDecimal() ?: 0.0, reps.toIntOrNull() ?: 0, rir, warmup) },
                enabled = (reps.toIntOrNull() ?: 0) > 0,
            ) { Text(tr("Log set", "سجّل المجموعة")) }
        }
    }
}

@Composable
private fun EditSetDialog(set: ExerciseSetEntity, onDismiss: () -> Unit, onDelete: () -> Unit, onSave: (ExerciseSetEntity) -> Unit) {
    var weight by remember { mutableStateOf(fmtKg(set.weightKg)) }
    var reps by remember { mutableStateOf(set.reps.toString()) }
    var rir by remember { mutableStateOf(set.rir?.toString() ?: "") }
    var warmup by remember { mutableStateOf(set.isWarmup) }
    val r = reps.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Edit set ${set.setNumber}", "تعديل المجموعة ${set.setNumber}")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(weight, { weight = it }, tr("Weight", "الوزن"), suffix = tr("kg", "كجم"))
                NumberField(reps, { reps = it }, tr("Reps", "التكرارات"), decimal = false)
                NumberField(rir, { rir = it }, tr("RIR (optional)", "RIR (اختياري)"), decimal = false)
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(warmup, { warmup = it }); Text(tr("Warm-up set", "مجموعة إحماء")) }
                TextButton(onClick = onDelete) { Icon(Icons.Default.Delete, null); Text(tr(" Delete set", " حذف المجموعة"), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = r != null && r > 0, onClick = {
                onSave(set.copy(weightKg = weight.toDecimal() ?: 0.0, reps = r!!, rir = rir.toIntOrNull()?.coerceIn(0, 10), isWarmup = warmup))
            }) { Text(tr("Save", "حفظ")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "إلغاء")) } },
    )
}

@Composable
private fun RestBar(remainingMs: Long, totalMs: Long, onAdjust: (Int) -> Unit, onSkip: () -> Unit) {
    val sec = (remainingMs / 1000 + 1).coerceAtLeast(0)
    BottomAppBar(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            LinearProgressIndicator(progress = { (remainingMs.toFloat() / totalMs.coerceAtLeast(1)).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = Fit.colors.accent)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Text(tr("Rest  %d:%02d", "راحة  %d:%02d").format(sec / 60, sec % 60), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { onAdjust(-15) }) { Text("−15s") }
                TextButton(onClick = { onAdjust(15) }) { Text("+15s") }
                TextButton(onClick = onSkip) { Text(tr("Skip", "تخطي")) }
            }
        }
    }
}

@Composable
private fun FinishDialog(list: List<LiveExercise>, onDismiss: () -> Unit, onFinish: (Int?, String) -> Unit) {
    var difficulty by remember { mutableStateOf<Int?>(null) }
    var notes by remember { mutableStateOf("") }
    val pending = list.count { it.se.status == SessionExerciseStatus.PENDING && it.sets.isEmpty() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Finish workout", "إنهاء التمرين")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (pending > 0) InfoNote(tr("$pending exercise(s) have no sets and will be marked as skipped.", "$pending تمرين بدون مجموعات وسيُعتبر متخطى."))
                Text(tr("Overall difficulty", "الصعوبة العامة"), style = MaterialTheme.typography.labelLarge)
                ScaleSelector(difficulty, { difficulty = it }, tr("Easy", "سهل") to tr("Very hard", "صعب جدًا"))
                OutlinedTextField(notes, { notes = it.take(500) }, label = { Text(tr("Session notes (optional)", "ملاحظات الجلسة (اختياري)")) }, minLines = 2)
            }
        },
        confirmButton = { TextButton(onClick = { onFinish(difficulty, notes.trim()) }) { Text(tr("Finish", "إنهاء")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Keep training", "أكمل التمرين")) } },
    )
}

private fun vibrate(context: Context) {
    runCatching {
        val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 150, 250), -1))
    }
}

// ───────────────────────────── Session detail / summary ─────────────────────────────

data class SessionDetail(
    val session: WorkoutSessionEntity,
    val exercises: List<Pair<SessionExerciseEntity, List<ExerciseSetEntity>>>,
)

@HiltViewModel
class SessionDetailViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val workouts: WorkoutService,
) : BaseViewModel() {
    val sessionId: String = checkNotNull(handle["sessionId"])
    val detail: StateFlow<SessionDetail?> = combine(
        workouts.session(sessionId), workouts.sessionExercises(sessionId), workouts.sets(sessionId),
    ) { s, ex, sets ->
        s?.let { SessionDetail(it, ex.map { e -> e to sets.filter { set -> set.sessionExerciseId == e.id } }) }
    }.state(null)

    private val _records = MutableStateFlow<List<PersonalRecordEntity>>(emptyList())
    val records: StateFlow<List<PersonalRecordEntity>> = _records

    init { launchSafe { _records.value = workouts.records(sessionId) } }

    fun delete(onDone: () -> Unit) = launchSafe { workouts.deleteCompleted(sessionId); onDone() }
}

@Composable
fun WorkoutSummaryScreen(nav: NavController, vm: SessionDetailViewModel = hiltViewModel()) =
    SessionDetailContent(nav, vm, celebrate = true)

@Composable
fun SessionDetailScreen(nav: NavController, vm: SessionDetailViewModel = hiltViewModel()) =
    SessionDetailContent(nav, vm, celebrate = false)

@Composable
private fun SessionDetailContent(nav: NavController, vm: SessionDetailViewModel, celebrate: Boolean) {
    val detail by vm.detail.collectAsStateWithLifecycle()
    val records by vm.records.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = {
            ScreenTopBar(if (celebrate) tr("Workout complete", "اكتمل التمرين") else detail?.session?.nameSnapshot ?: tr("Workout", "التمرين"), onBack = { nav.popBackStack() }) {
                if (!celebrate) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, tr("Delete workout", "حذف التمرين")) }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        val d = detail ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        val s = d.session
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                FitCard {
                    if (celebrate) {
                        Text(tr("Nice work. Consistency is what builds the physique.", "شغل ممتاز. الاستمرارية هي اللي تبني الجسم."), style = MaterialTheme.typography.titleMedium, color = Fit.colors.accent)
                        Spacer(Modifier.height(8.dp))
                    }
                    Text("${s.nameSnapshot} · ${fmtDay(s.epochDay, "EEEE d MMM yyyy")}", style = MaterialTheme.typography.bodyMedium, color = Fit.colors.muted)
                    if (s.status == SessionStatus.ABANDONED) Pill(tr("Abandoned", "متروك"), Fit.colors.warn, Modifier.padding(top = 4.dp))
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        val mins = s.endedAt?.let { ((it - s.startedAt) / 60000).toInt() }
                        StatValue(mins?.toString() ?: "–", tr("Minutes", "دقائق"))
                        StatValue("${s.totalSets}", tr("Working sets", "المجموعات الأساسية"))
                        StatValue(fmtKg(s.totalVolumeKg), tr("Volume", "الحجم"), unit = tr("kg", "كجم"))
                        StatValue(s.perceivedDifficulty?.let { "$it/5" } ?: "–", tr("Difficulty", "الصعوبة"))
                    }
                    if (s.notes.isNotBlank()) Text(s.notes, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
            }
            if (records.isNotEmpty()) {
                item { SectionHeader(tr("Personal records", "أرقام قياسية شخصية")) }
                items(records, key = { it.id }) { r ->
                    FitCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.EmojiEvents, null, tint = Fit.colors.accent)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(r.exerciseNameSnapshot, style = MaterialTheme.typography.titleSmall)
                                Text(tr("${r.type.label}: ${fmtKg(r.value)} · set ${setText(r.weightKg, r.reps, null)}", "${r.type.label}: ${fmtKg(r.value)} · المجموعة ${setText(r.weightKg, r.reps, null)}"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                            }
                        }
                    }
                }
            }
            item { SectionHeader(tr("Exercises", "التمارين")) }
            items(d.exercises, key = { it.first.id }) { (se, sets) ->
                FitCard(onClick = se.exerciseId?.let { id -> { nav.navigate(R0.strengthExercise(id)) } }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(se.exerciseNameSnapshot, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        if (se.status == SessionExerciseStatus.SKIPPED) Pill(tr("Skipped", "تم التخطي"), Fit.colors.muted)
                    }
                    sets.forEach { set ->
                        Text(
                            (if (set.isWarmup) "W  " else "${set.setNumber}.  ") + setText(set.weightKg, set.reps, set.rir),
                            style = MaterialTheme.typography.bodyMedium, color = if (set.isWarmup) Fit.colors.muted else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    se.difficulty?.let { Text(tr("Difficulty $it/5", "الصعوبة $it/5"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted) }
                    if (se.notes.isNotBlank()) Text(se.notes, style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                }
            }
            if (celebrate) {
                item {
                    Button(onClick = { nav.navigate(R0.HOME) { popUpTo(R0.HOME) { inclusive = true } } }, modifier = Modifier.fillMaxWidth()) { Text(tr("Done", "تم")) }
                }
            }
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            tr("Delete this workout?", "حذف هذا التمرين؟"),
            tr("Its sets and any personal records it set are removed from history, charts and progression. This can't be undone unless you restore a backup.", "ستُحذف مجموعاته وأي أرقام قياسية حققها من السجل والرسوم والتقدم. لا يمكن التراجع إلا باسترجاع نسخة احتياطية."),
            tr("Delete", "حذف"), { vm.delete { nav.popBackStack() } }, { confirmDelete = false }, destructive = true,
        )
    }
}

// ───────────────────────────── History ─────────────────────────────

@HiltViewModel
class WorkoutHistoryViewModel @Inject constructor(workouts: WorkoutService, clock: Clock) : BaseViewModel() {
    val today = clock.today()
    val sessions: StateFlow<List<WorkoutSessionEntity>?> = workouts.completedSessions.state(null)
}

@Composable
fun WorkoutHistoryScreen(nav: NavController, vm: WorkoutHistoryViewModel = hiltViewModel()) {
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    Scaffold(topBar = { ScreenTopBar(tr("Workout history", "سجل التمارين"), onBack = { nav.popBackStack() }) }, containerColor = MaterialTheme.colorScheme.background) { pad ->
        val list = sessions ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        if (list.isEmpty()) {
            EmptyState(tr("No workouts yet", "لا توجد تمارين بعد"), tr("Finished workouts appear here with every set you logged.", "التمارين المكتملة تظهر هنا مع كل مجموعة سجلتها."), Modifier.padding(pad))
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(tr("${list.size} workouts · ${fmtKg(list.sumOf { it.totalVolumeKg })} kg total volume", "${list.size} تمرين · إجمالي الحجم ${fmtKg(list.sumOf { it.totalVolumeKg })} كجم"), style = MaterialTheme.typography.bodyMedium, color = Fit.colors.muted)
            }
            items(list, key = { it.id }) { s ->
                FitCard(onClick = { nav.navigate(R0.session(s.id)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.nameSnapshot, style = MaterialTheme.typography.titleSmall)
                            Text(fmtDay(s.epochDay, "EEE d MMM yyyy"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(tr("${s.totalSets} sets", "${s.totalSets} مجموعات"), style = MaterialTheme.typography.bodyMedium)
                            Text(tr("${fmtKg(s.totalVolumeKg)} kg", "${fmtKg(s.totalVolumeKg)} كجم"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                        }
                    }
                }
            }
        }
    }
}
