package com.myform.ai.ui.library

import com.myform.ai.domain.i18n.tr
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.text.format.Formatter
import androidx.annotation.OptIn
import androidx.compose.animation.Crossfade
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.myform.ai.data.local.DownloadStatus
import com.myform.ai.data.local.label
import com.myform.ai.data.local.DownloadedMediaEntity
import com.myform.ai.data.local.ExerciseEntity
import com.myform.ai.data.local.ExerciseMediaEntity
import com.myform.ai.data.local.MediaType
import com.myform.ai.domain.model.Equipment
import com.myform.ai.domain.model.MuscleGroup
import com.myform.ai.media.MediaDownloadManager
import com.myform.ai.media.StorageInfo
import com.myform.ai.service.ExerciseService
import com.myform.ai.service.ProgramService
import com.myform.ai.ui.components.BaseViewModel
import com.myform.ai.ui.components.ConfirmDialog
import com.myform.ai.ui.components.EmptyState
import com.myform.ai.ui.components.FitCard
import com.myform.ai.ui.components.InfoNote
import com.myform.ai.ui.components.LoadingBox
import com.myform.ai.ui.components.MessageEffect
import com.myform.ai.ui.components.MuscleMap
import com.myform.ai.ui.components.NumberField
import com.myform.ai.ui.components.Pill
import com.myform.ai.ui.components.ScreenTopBar
import com.myform.ai.ui.components.SectionHeader
import com.myform.ai.ui.components.fmtKg
import com.myform.ai.ui.components.toDecimal
import com.myform.ai.ui.navigation.R0
import com.myform.ai.ui.navigation.returnPickedExercise
import com.myform.ai.ui.theme.Fit
import com.myform.ai.ui.workout.ExerciseThumb
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import com.myform.ai.data.remote.NetResult
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject

// ───────────────────────────── Library list ─────────────────────────────

data class LibraryFilter(val query: String = "", val muscle: MuscleGroup? = null, val equipment: Equipment? = null, val curatedOnly: Boolean = true)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val exercises: ExerciseService,
) : BaseViewModel() {
    val pickMode: Boolean = !handle.get<String>("pick").isNullOrBlank()
    val filter = MutableStateFlow(LibraryFilter(curatedOnly = !pickMode))

    val results: StateFlow<List<ExerciseEntity>?> = combine(exercises.all, filter) { all, f ->
        val q = f.query.trim().lowercase()
        all.asSequence()
            .filter { f.muscle == null || it.primaryMuscle == f.muscle }
            .filter { f.equipment == null || it.equipment == f.equipment }
            .filter { !f.curatedOnly || it.isCurated || it.isCustom || q.isNotEmpty() }
            .filter { q.isEmpty() || q.split(' ').all { w -> it.name.lowercase().contains(w) || it.id.lowercase().replace('_', ' ').contains(w) } }
            .sortedWith(compareByDescending<ExerciseEntity> { q.isNotEmpty() && it.name.lowercase().startsWith(q) }.thenByDescending { it.isCurated || it.isCustom }.thenBy { it.name })
            .toList()
    }.state(null)

    fun update(f: LibraryFilter) { filter.value = f }

    fun createCustom(name: String, muscle: MuscleGroup, equipment: Equipment, steps: String, onCreated: (String) -> Unit) = launchSafe {
        onCreated(exercises.createCustom(name, muscle, emptyList(), equipment, steps.lines()))
    }
}

private val LIBRARY_MUSCLES = listOf(
    MuscleGroup.CHEST, MuscleGroup.BACK, MuscleGroup.SHOULDERS, MuscleGroup.BICEPS, MuscleGroup.TRICEPS, MuscleGroup.QUADRICEPS,
    MuscleGroup.HAMSTRINGS, MuscleGroup.GLUTES, MuscleGroup.CALVES, MuscleGroup.ABDOMINALS, MuscleGroup.FULL_BODY,
    MuscleGroup.TRAPS, MuscleGroup.LOWER_BACK, MuscleGroup.FOREARMS,
)

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(nav: NavController, vm: LibraryViewModel = hiltViewModel()) {
    val results by vm.results.collectAsStateWithLifecycle()
    val f by vm.filter.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    var creating by remember { mutableStateOf(false) }

    val open: (ExerciseEntity) -> Unit = { e -> if (vm.pickMode) nav.returnPickedExercise(e.id) else nav.navigate(R0.exercise(e.id)) }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = {
            ScreenTopBar(if (vm.pickMode) tr("Choose exercise", "اختر تمرينًا") else tr("Exercise library", "مكتبة التمارين"), onBack = { nav.popBackStack() }) {
                if (!vm.pickMode) IconButton(onClick = { nav.navigate(R0.DOWNLOADS) }) { Icon(Icons.Default.Download, tr("Offline downloads", "التنزيلات دون إنترنت")) }
            }
        },
        floatingActionButton = { FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, tr("Custom exercise", "تمرين مخصّص")) } },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            OutlinedTextField(
                f.query, { vm.update(f.copy(query = it)) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = { if (f.query.isNotEmpty()) IconButton(onClick = { vm.update(f.copy(query = "")) }) { Icon(Icons.Default.Cancel, tr("Clear", "مسح")) } },
                placeholder = { Text(tr("Search ${if (f.curatedOnly) "essential" else "all"} exercises", "ابحث في ${if (f.curatedOnly) "التمارين الأساسية" else "كل التمارين"}")) },
                singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { FilterChip(f.muscle == null, { vm.update(f.copy(muscle = null)) }, label = { Text(tr("All", "الكل")) }) }
                items(LIBRARY_MUSCLES) { m -> FilterChip(f.muscle == m, { vm.update(f.copy(muscle = if (f.muscle == m) null else m)) }, label = { Text(m.label) }) }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { FilterChip(f.curatedOnly, { vm.update(f.copy(curatedOnly = !f.curatedOnly)) }, label = { Text(tr("Essentials", "الأساسية")) }) }
                items(Equipment.entries) { e -> FilterChip(f.equipment == e, { vm.update(f.copy(equipment = if (f.equipment == e) null else e)) }, label = { Text(e.label) }) }
            }
            val list = results
            when {
                list == null -> LoadingBox()
                list.isEmpty() -> EmptyState(tr("No exercises found", "لا توجد تمارين"), if (f.curatedOnly) tr("Turn off \"Essentials\" to search all exercises, or create a custom one.", "ألغِ فلتر \"الأساسية\" للبحث في كل التمارين، أو أنشئ تمرينًا مخصّصًا.") else tr("Try a different search or create a custom exercise.", "جرّب بحثًا آخر أو أنشئ تمرينًا مخصّصًا."))
                else -> LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 88.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Text(tr("${list.size} exercises", "${list.size} تمرين"), style = MaterialTheme.typography.labelMedium, color = Fit.colors.muted) }
                    items(list, key = { it.id }) { e -> ExerciseRow(e) { open(e) } }
                }
            }
        }
    }
    if (creating) CustomExerciseDialog(onDismiss = { creating = false }) { name, muscle, eq, steps ->
        creating = false
        vm.createCustom(name, muscle, eq, steps) { id -> if (vm.pickMode) nav.returnPickedExercise(id) else nav.navigate(R0.exercise(id)) }
    }
}

@Composable
private fun ExerciseRow(e: ExerciseEntity, onClick: () -> Unit) {
    FitCard(onClick = onClick, padding = PaddingValues(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ExerciseThumb(e.id, Modifier.size(64.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.name, style = MaterialTheme.typography.titleSmall)
                Text("${e.primaryMuscle.label} · ${e.equipment.label} · ${e.level}", style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
            }
            if (e.isCustom) Pill(tr("Custom", "مخصّص"), Fit.colors.protein)
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomExerciseDialog(onDismiss: () -> Unit, onCreate: (String, MuscleGroup, Equipment, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var muscle by remember { mutableStateOf(MuscleGroup.CHEST) }
    var eq by remember { mutableStateOf(Equipment.MACHINE) }
    var steps by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Custom exercise", "تمرين مخصّص")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(60) }, label = { Text(tr("Name", "الاسم")) }, singleLine = true)
                Text(tr("Main muscle", "العضلة الرئيسية"), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    LIBRARY_MUSCLES.forEach { m -> FilterChip(muscle == m, { muscle = m }, label = { Text(m.label) }) }
                }
                Text(tr("Equipment", "الأداة"), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Equipment.entries.forEach { e -> FilterChip(eq == e, { eq = e }, label = { Text(e.label) }) }
                }
                OutlinedTextField(steps, { steps = it.take(1500) }, label = { Text(tr("Steps (one per line, optional)", "الخطوات (كل خطوة في سطر، اختياري)")) }, minLines = 3)
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onCreate(name, muscle, eq, steps) }) { Text(tr("Create", "إنشاء")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "إلغاء")) } },
    )
}

// ───────────────────────────── Exercise detail ─────────────────────────────

enum class VideoSearchState { IDLE, SEARCHING, NOTHING_NEW, NOT_CONFIGURED, FAILED }

data class ExerciseDetail(
    val exercise: ExerciseEntity,
    val media: List<ExerciseMediaEntity>,
    val offline: Map<String, java.io.File>,
    val alternatives: List<ExerciseEntity>,
)

@kotlin.OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ExerciseDetailViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val exercises: ExerciseService,
    private val downloads: MediaDownloadManager,
    private val programs: ProgramService,
) : BaseViewModel() {
    val id: String = Uri.decode(checkNotNull(handle.get<String>("exerciseId")))

    val detail: StateFlow<ExerciseDetail?> = exercises.exercise(id).filterNotNull().flatMapLatest { e ->
        combine(exercises.media(id), downloads.offlineFiles, flow { emit(exercises.alternatives(e)) }) { m, off, alts ->
            ExerciseDetail(e, m, off, alts)
        }
    }.state(null)

    val missing: StateFlow<Boolean> = exercises.exercise(id).flatMapLatest { flowOf(it == null) }.state(false)

    private val _videoSearch = MutableStateFlow(VideoSearchState.IDLE)
    val videoSearch: StateFlow<VideoSearchState> = _videoSearch
    private var autoSearched = false

    /** Searches once on its own when the exercise has no YouTube video yet and the backend is set up. */
    fun autoFindVideos(hasYoutube: Boolean) {
        if (autoSearched || hasYoutube) return
        autoSearched = true
        findVideos(quiet = true)
    }

    fun findVideos(quiet: Boolean = false) = launchSafe {
        if (_videoSearch.value == VideoSearchState.SEARCHING) return@launchSafe
        if (!exercises.canSearchVideos()) { _videoSearch.value = VideoSearchState.NOT_CONFIGURED; return@launchSafe }
        val e = detail.value?.exercise ?: exercises.exercise(id).filterNotNull().first()
        _videoSearch.value = VideoSearchState.SEARCHING
        _videoSearch.value = when (val r = exercises.findVideos(e)) {
            is NetResult.Ok -> {
                if (!quiet) say(if (r.value == 0) tr("No new videos found", "لم يُعثر على فيديوهات جديدة") else tr("Added ${r.value} video(s)", "أُضيف ${r.value} فيديو"))
                if (r.value == 0) VideoSearchState.NOTHING_NEW else VideoSearchState.IDLE
            }
            is NetResult.NotConfigured -> VideoSearchState.NOT_CONFIGURED
            is NetResult.Offline -> { if (!quiet) say(tr("No internet connection", "لا يوجد اتصال بالإنترنت")); VideoSearchState.FAILED }
            is NetResult.HttpError -> { if (!quiet) say(r.message); if (r.code == 503) VideoSearchState.NOT_CONFIGURED else VideoSearchState.FAILED }
        }
    }

    fun addLink(url: String, title: String, source: String, license: String, allowDownload: Boolean) = launchSafe {
        val m = exercises.addUserMedia(id, url, title, source, license, allowDownload)
        say(
            when (m.type) {
                MediaType.VIDEO -> tr("Video added; it plays in the app", "أُضيف الفيديو، ويُشغَّل داخل التطبيق")
                MediaType.YOUTUBE -> tr("YouTube video added; it plays at the top of this page", "أُضيف فيديو يوتيوب، ويُشغَّل أعلى هذه الصفحة")
                MediaType.IMAGE -> tr("Image added", "أُضيفت الصورة")
                MediaType.WEB_LINK -> tr("Link added; it opens in your browser", "أُضيف الرابط، ويُفتح في المتصفح")
            },
        )
    }

    fun deleteLink(m: ExerciseMediaEntity) = launchSafe { exercises.deleteUserMedia(m.id) }

    fun download() = launchSafe {
        val media = detail.value?.media.orEmpty().filter { downloads.canDownload(it) }
        val n = downloads.enqueue(media)
        downloads.start()
        say(if (n == 0) tr("Everything downloadable is already saved offline", "كل ما يمكن تنزيله محفوظ مسبقًا") else tr("Downloading $n file(s) for offline use", "جارٍ تنزيل $n ملف للاستخدام دون إنترنت"))
    }

    fun setIncrement(kg: Double?) = launchSafe { exercises.setIncrement(id, kg); say(tr("Load step saved", "حُفظت خطوة الزيادة")) }

    fun deleteCustom(onDone: () -> Unit) = launchSafe { exercises.deleteCustom(id); onDone() }

    suspend fun activeDays() = programs.activeProgram.first()?.let { programs.days(it.id).first() }.orEmpty()
    fun addToDay(dayId: String) = launchSafe { programs.addExercise(dayId, id); say(tr("Added to your program", "أُضيف إلى برنامجك")) }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExerciseDetailScreen(nav: NavController, vm: ExerciseDetailViewModel = hiltViewModel()) {
    val detail by vm.detail.collectAsStateWithLifecycle()
    val missing by vm.missing.collectAsStateWithLifecycle()
    val videoSearch by vm.videoSearch.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    val context = LocalContext.current
    var addingLink by remember { mutableStateOf(false) }
    var editingStep by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var addToProgram by remember { mutableStateOf<List<com.myform.ai.data.local.WorkoutDayEntity>?>(null) }
    val scope = rememberCoroutineScope()

    fun openExternal(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = {
            ScreenTopBar(detail?.exercise?.name ?: tr("Exercise", "التمرين"), onBack = { nav.popBackStack() }) {
                if (detail?.exercise?.isCustom == true) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, tr("Delete", "حذف")) }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        if (missing) { EmptyState(tr("Exercise not found", "التمرين غير موجود"), tr("It may have been deleted.", "ربما تم حذفه."), Modifier.padding(pad)); return@Scaffold }
        val d = detail ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        val e = d.exercise
        val images = d.media.filter { it.type == MediaType.IMAGE }
        val youtube = d.media.filter { it.type == MediaType.YOUTUBE && ExerciseService.youtubeId(it.url) != null }
        val videos = d.media.filter { it.type != MediaType.IMAGE && it !in youtube }
        LaunchedEffect(e.id) { vm.autoFindVideos(youtube.isNotEmpty()) }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                ExerciseVideos(
                    youtube = youtube,
                    search = videoSearch,
                    onFindMore = { vm.findVideos() },
                    onOpenYouTube = ::openExternal,
                    onDelete = { vm.deleteLink(it) },
                    youtubeSearchUrl = "https://www.youtube.com/results?search_query=" + Uri.encode(ExerciseService.searchName(e) + " exercise form"),
                )
            }
            item { PositionViewer(images, d.offline) }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(e.primaryMuscle.label)
                    e.secondaryMuscles.forEach { Pill(it.label, Fit.colors.muted) }
                    Pill(e.equipment.label, Fit.colors.protein)
                    Pill(e.level.replaceFirstChar { it.uppercase() }, Fit.colors.carbs)
                }
            }
            item {
                FitCard {
                    Text(tr("Recommended", "المُوصى به"), style = MaterialTheme.typography.titleSmall)
                    Text(
                        tr("${e.defaultSets} sets × ${e.defaultRepMin}–${e.defaultRepMax} reps · rest ${e.defaultRestSeconds}s · stop 1–3 reps before failure", "${e.defaultSets} مجموعات × ${e.defaultRepMin}–${e.defaultRepMax} تكرار · راحة ${e.defaultRestSeconds} ث · توقّف قبل الفشل بـ1–3 تكرارات"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Load step: ${e.incrementKg?.let { "${fmtKg(it)} kg" } ?: "reps only"}", "خطوة الزيادة: ${e.incrementKg?.let { "${fmtKg(it)} كجم" } ?: "بالتكرارات فقط"}"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted, modifier = Modifier.weight(1f))
                        TextButton(onClick = { editingStep = true }) { Text(tr("Change", "تغيير")) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { nav.navigate(R0.strengthExercise(e.id)) }) { Text(tr("My history", "سجلّي")) }
                        OutlinedButton(onClick = { scope.launch { addToProgram = vm.activeDays() } }) { Text(tr("Add to program", "أضف للبرنامج")) }
                    }
                }
            }
            item {
                FitCard {
                    Text(tr("Target muscles", "العضلات المستهدفة"), style = MaterialTheme.typography.titleSmall)
                    MuscleMap(e.primaryMuscle, e.secondaryMuscles, Modifier.padding(top = 8.dp))
                }
            }
            e.startPosition?.let { item { TextSection(tr("Starting position", "وضعية البداية"), listOf(it), numbered = false) } }
            if (e.instructions.isNotEmpty()) item { TextSection(tr("How to do it", "طريقة الأداء"), e.instructions, numbered = true) }
            item { TextSection(tr("Breathing", "التنفّس"), listOf(e.breathing), numbered = false) }
            if (e.commonMistakes.isNotEmpty()) item { TextSection(tr("Common mistakes", "أخطاء شائعة"), e.commonMistakes, numbered = false, color = Fit.colors.warn) }
            if (e.correctVsIncorrect.isNotEmpty()) item { TextSection(tr("Correct vs incorrect", "الصحيح مقابل الخطأ"), e.correctVsIncorrect, numbered = false) }
            if (e.safetyTips.isNotEmpty()) item { TextSection(tr("Safety", "السلامة"), e.safetyTips, numbered = false, color = Fit.colors.bad) }

            item {
                SectionHeader(tr("Videos & guides", "الفيديوهات والشروحات"), action = tr("Add link", "أضف رابطًا"), onAction = { addingLink = true })
            }
            if (videos.isEmpty()) {
                item {
                    InfoNote(tr("Add your own links here: YouTube links and direct video files play inside the app, web pages open in the browser.", "أضف روابطك هنا: روابط يوتيوب وملفات الفيديو المباشرة تُشغَّل داخل التطبيق، وصفحات الويب تُفتح في المتصفح."))
                }
            }
            items(videos, key = { it.id }) { m ->
                MediaLinkRow(m, offline = d.offline[m.id] != null, onOpen = {
                    when (m.type) {
                        MediaType.VIDEO -> nav.navigate(R0.video(d.offline[m.id]?.toURI()?.toString() ?: m.url, m.title, "${m.sourceName} · ${m.license}"))
                        else -> openExternal(m.url)
                    }
                }, onDelete = if (m.isUserAdded) ({ vm.deleteLink(m) }) else null)
            }
            item {
                FitCard {
                    Text(tr("Find a demonstration", "ابحث عن شرح"), style = MaterialTheme.typography.titleSmall)
                    Text(tr("Opens a web search limited to that source.", "يفتح بحثًا على الويب داخل هذا المصدر فقط."), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                    fun site(domain: String) = "https://www.google.com/search?q=" + Uri.encode("site:$domain ${e.name}")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { openExternal(site("musclewiki.com")) }) { Text("MuscleWiki") }
                        TextButton(onClick = { openExternal(site("muscleandstrength.com")) }) { Text("Muscle & Strength") }
                        TextButton(onClick = { openExternal(site("acefitness.org")) }) { Text("ACE Fitness") }
                        TextButton(onClick = { openExternal(site("exrx.net")) }) { Text("ExRx") }
                        TextButton(onClick = { openExternal("https://www.youtube.com/results?search_query=" + Uri.encode(ExerciseService.searchName(e) + " exercise technique")) }) { Text("YouTube") }
                    }
                }
            }
            if (d.alternatives.isNotEmpty()) {
                item { SectionHeader(tr("Alternatives", "بدائل")) }
                items(d.alternatives, key = { "alt:" + it.id }) { a -> ExerciseRow(a) { nav.navigate(R0.exercise(a.id)) } }
            }
            item {
                FitCard {
                    Text(tr("Offline", "دون إنترنت"), style = MaterialTheme.typography.titleSmall)
                    val downloadable = d.media.count { it.downloadAllowed && (it.type == MediaType.IMAGE || it.type == MediaType.VIDEO) }
                    val saved = d.media.count { d.offline.containsKey(it.id) }
                    Text(tr("$saved of $downloadable downloadable files saved on this phone.", "$saved من $downloadable ملفات قابلة للتنزيل محفوظة على الجوال."), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                    if (downloadable > saved) OutlinedButton(onClick = vm::download, modifier = Modifier.padding(top = 6.dp)) { Text(tr("Save for offline", "احفظ للاستخدام دون إنترنت")) }
                }
            }
            item {
                Text(
                    tr("Source: ${e.sourceName} (${e.sourceLicense})", "المصدر: ${e.sourceName} (${e.sourceLicense})") + (e.sourceUrl?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted,
                    modifier = Modifier.clickable(enabled = e.sourceUrl != null) { e.sourceUrl?.let(::openExternal) },
                )
            }
        }
    }

    if (addingLink) AddLinkDialog(onDismiss = { addingLink = false }) { url, title, source, license, allow ->
        addingLink = false; vm.addLink(url, title, source, license, allow)
    }
    if (editingStep) {
        var v by remember { mutableStateOf(detail?.exercise?.incrementKg?.let { fmtKg(it) } ?: "") }
        AlertDialog(
            onDismissRequest = { editingStep = false },
            title = { Text(tr("Smallest load step", "أصغر زيادة في الوزن")) },
            text = {
                Column {
                    Text(tr("The coach never suggests a jump bigger than this. Set it to the smallest increase your gym allows (e.g. 1 kg dumbbells, 2.5 kg plates). Leave empty for rep-only progress.", "المدرب لا يقترح أبدًا زيادة أكبر من هذه. اضبطها على أصغر زيادة متاحة في ناديك (مثلًا دمبل 1 كجم، أو أقراص 2.5 كجم). اتركها فارغة للتقدّم بالتكرارات فقط."), style = MaterialTheme.typography.bodySmall)
                    NumberField(v, { v = it }, tr("Step", "الخطوة"), suffix = tr("kg", "كجم"), modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = { TextButton(onClick = { vm.setIncrement(v.toDecimal()); editingStep = false }) { Text(tr("Save", "حفظ")) } },
            dismissButton = { TextButton(onClick = { editingStep = false }) { Text(tr("Cancel", "إلغاء")) } },
        )
    }
    if (confirmDelete) ConfirmDialog(tr("Delete custom exercise?", "حذف التمرين المخصّص؟"), tr("Past workouts keep their sets under this name.", "التمارين السابقة تحتفظ بمجموعاتها بهذا الاسم."), tr("Delete", "حذف"), { vm.deleteCustom { nav.popBackStack() } }, { confirmDelete = false }, destructive = true)
    addToProgram?.let { days ->
        AlertDialog(
            onDismissRequest = { addToProgram = null },
            title = { Text(tr("Add to which day?", "أضف إلى أي يوم؟")) },
            text = {
                if (days.isEmpty()) Text(tr("You have no active program yet.", "لا يوجد لديك برنامج نشط بعد."))
                else Column { days.forEach { day -> TextButton(onClick = { vm.addToDay(day.id); addToProgram = null }) { Text(day.name) } } }
            },
            confirmButton = { TextButton(onClick = { addToProgram = null }) { Text(tr("Close", "إغلاق")) } },
        )
    }
}

/** Starting / end position images; tap to flip, which also shows the direction of movement. */
@Composable
private fun PositionViewer(images: List<ExerciseMediaEntity>, offline: Map<String, java.io.File>) {
    if (images.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(160.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Text(tr("No images for this exercise", "لا توجد صور لهذا التمرين"), color = Fit.colors.muted)
        }
        return
    }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val m = images[index.coerceIn(0, images.lastIndex)]
    Column {
        Box(
            Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(MaterialTheme.shapes.medium).background(Color.White)
                .clickable { index = (index + 1) % images.size },
        ) {
            Crossfade(m, label = "position") { item ->
                AsyncImage(model = offline[item.id] ?: item.url, contentDescription = item.title, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            Pill("${index + 1}/${images.size} · ${m.title}", Fit.colors.accent, Modifier.align(Alignment.BottomStart).padding(8.dp))
        }
        Text(
            if (images.size > 1) tr("Tap to switch between start and end position · Image: ${m.sourceName}, ${m.license}", "اضغط للتبديل بين وضعية البداية والنهاية · الصورة: ${m.sourceName}، ${m.license}") else tr("Image: ${m.sourceName}, ${m.license}", "الصورة: ${m.sourceName}، ${m.license}"),
            style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted, modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun TextSection(title: String, lines: List<String>, numbered: Boolean, color: Color = Fit.colors.accent) {
    FitCard {
        Text(title, style = MaterialTheme.typography.titleSmall, color = color)
        lines.forEachIndexed { i, l ->
            Row(Modifier.padding(top = 6.dp)) {
                Text(if (numbered) "${i + 1}." else "•", modifier = Modifier.width(22.dp), fontWeight = FontWeight.Bold)
                Text(l, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun MediaLinkRow(m: ExerciseMediaEntity, offline: Boolean, onOpen: () -> Unit, onDelete: (() -> Unit)?) {
    FitCard(onClick = onOpen, padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (m.type == MediaType.VIDEO) Icons.Default.PlayCircle else Icons.AutoMirrored.Filled.OpenInNew, null,
                tint = Fit.colors.accent, modifier = Modifier.size(32.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(m.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    when (m.type) { MediaType.VIDEO -> tr("Plays in app", "يُشغَّل داخل التطبيق"); MediaType.YOUTUBE -> tr("Plays in app (YouTube)", "يُشغَّل داخل التطبيق (يوتيوب)"); else -> tr("Opens in browser", "يُفتح في المتصفح") } +
                        " · ${m.sourceName} · ${m.license}" + if (offline) tr(" · offline", " · محفوظ") else "",
                    style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                )
                if (m.description.isNotBlank()) Text(m.description, style = MaterialTheme.typography.bodySmall)
            }
            onDelete?.let { IconButton(onClick = it) { Icon(Icons.Default.Delete, tr("Remove link", "إزالة الرابط")) } }
        }
    }
}

@Composable
private fun AddLinkDialog(onDismiss: () -> Unit, onAdd: (String, String, String, String, Boolean) -> Unit) {
    var url by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("") }
    var license by remember { mutableStateOf("") }
    var allow by remember { mutableStateOf(false) }
    val type = ExerciseService.classify(url.trim())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Add video or guide", "أضف فيديو أو شرحًا")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(url, { url = it.trim() }, label = { Text(tr("Link (https://…)", "الرابط (https://…)")) }, singleLine = true)
                if (url.isNotBlank()) Text(
                    when (type) {
                        MediaType.VIDEO -> tr("Direct video file: plays in the app", "ملف فيديو مباشر: يُشغَّل داخل التطبيق")
                        MediaType.YOUTUBE -> tr("YouTube: plays in the app with the official YouTube player (never downloaded)", "يوتيوب: يُشغَّل داخل التطبيق بمشغّل يوتيوب الرسمي (لا يُنزَّل أبدًا)")
                        MediaType.IMAGE -> tr("Image", "صورة")
                        MediaType.WEB_LINK -> tr("Web page: opens in your browser", "صفحة ويب: تُفتح في المتصفح")
                    },
                    style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted,
                )
                OutlinedTextField(title, { title = it.take(80) }, label = { Text(tr("Title", "العنوان")) }, singleLine = true)
                OutlinedTextField(source, { source = it.take(60) }, label = { Text(tr("Source (e.g. ACE Fitness)", "المصدر (مثلًا ACE Fitness)")) }, singleLine = true)
                OutlinedTextField(license, { license = it.take(80) }, label = { Text(tr("License / terms (optional)", "الترخيص / الشروط (اختياري)")) }, singleLine = true)
                if (type == MediaType.VIDEO || type == MediaType.IMAGE) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(allow, { allow = it })
                        Text(tr("The source explicitly allows downloading this file for personal offline use", "المصدر يسمح صراحةً بتنزيل هذا الملف للاستخدام الشخصي دون إنترنت"), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = url.startsWith("https://"), onClick = { onAdd(url, title, source, license, allow) }) { Text(tr("Add", "إضافة")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "إلغاء")) } },
    )
}

// ───────────────────────────── Video player ─────────────────────────────

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(nav: NavController) {
    val entry = nav.currentBackStackEntry
    val url = entry?.arguments?.getString("url").orEmpty()
    val title = entry?.arguments?.getString("title").orEmpty()
    val source = entry?.arguments?.getString("source").orEmpty()
    val context = LocalContext.current
    val activity = context as? Activity
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlayerError(e: androidx.media3.common.PlaybackException) {
                error = tr("Can't play this video (${e.errorCodeName}). Check your connection or the link.", "تعذّر تشغيل الفيديو (${e.errorCodeName}). تحقّق من الاتصال أو الرابط.")
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener); player.release() }
    }
    DisposableEffect(fullscreen) {
        val window = activity?.window
        if (window != null) {
            val ctl = WindowCompat.getInsetsController(window, window.decorView)
            if (fullscreen) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                ctl.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                ctl.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { WindowCompat.getInsetsController(it, it.decorView).show(WindowInsetsCompat.Type.systemBars()) }
        }
    }

    Scaffold(
        topBar = { if (!fullscreen) ScreenTopBar(title.ifBlank { tr("Video", "فيديو") }, onBack = { nav.popBackStack() }) },
        containerColor = Color.Black,
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        this.player = player
                        setShowNextButton(false); setShowPreviousButton(false)
                        setFullscreenButtonClickListener { fullscreen = it }
                    }
                },
                modifier = if (fullscreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            )
            if (!fullscreen) {
                Column(Modifier.padding(16.dp)) {
                    error?.let { Text(it, color = Fit.colors.bad) }
                    Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    if (source.isNotBlank()) Text(tr("Source: $source", "المصدر: $source"), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f))
                }
            }
        }
    }
}

// ───────────────────────────── Downloads ─────────────────────────────

data class DownloadRow(val download: DownloadedMediaEntity, val media: ExerciseMediaEntity?)

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val downloads: MediaDownloadManager,
    private val programs: ProgramService,
) : BaseViewModel() {
    val list: StateFlow<List<DownloadedMediaEntity>?> = downloads.downloads.state(null)
    private val _storage = MutableStateFlow<StorageInfo?>(null)
    val storage: StateFlow<StorageInfo?> = _storage
    val wifiOnly = MutableStateFlow(true)

    fun refreshStorage() { _storage.value = downloads.storage() }

    fun downloadProgram() = launchSafe {
        val program = programs.activeProgram.first() ?: run { say(tr("No active program", "لا يوجد برنامج نشط")); return@launchSafe }
        val ids = programs.days(program.id).first().flatMap { programs.plannedNow(it.id).map { r -> r.exercise.id } }.distinct()
        val n = downloads.enqueueForExercises(ids)
        downloads.start(wifiOnly.value)
        say(if (n == 0) tr("Your program's media is already saved", "وسائط برنامجك محفوظة مسبقًا") else tr("Queued $n files for your program's exercises", "أُضيف $n ملف لقائمة التنزيل لتمارين برنامجك"))
    }

    fun downloadAll() = launchSafe {
        val n = downloads.enqueueAll()
        downloads.start(wifiOnly.value)
        say(if (n == 0) tr("Everything is already saved", "كل شيء محفوظ مسبقًا") else tr("Queued $n files", "أُضيف $n ملف لقائمة التنزيل"))
    }

    fun retry() = launchSafe { downloads.start(wifiOnly.value) }
    fun delete(d: DownloadedMediaEntity) = launchSafe { downloads.delete(d); refreshStorage() }
    fun deleteAll() = launchSafe { downloads.deleteAll(); refreshStorage(); say(tr("Offline media deleted", "حُذفت الوسائط المحفوظة")) }
}

@Composable
fun DownloadsScreen(nav: NavController, vm: DownloadsViewModel = hiltViewModel()) {
    val list by vm.list.collectAsStateWithLifecycle()
    val storage by vm.storage.collectAsStateWithLifecycle()
    val wifiOnly by vm.wifiOnly.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    val context = LocalContext.current
    var confirmAll by remember { mutableStateOf(false) }
    LaunchedEffect(list?.count { it.status == DownloadStatus.DONE }) { vm.refreshStorage() }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = { ScreenTopBar(tr("Offline media", "الوسائط دون إنترنت"), onBack = { nav.popBackStack() }) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                FitCard {
                    val s = storage
                    Text(tr("Storage", "التخزين"), style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (s == null) "…" else tr("${Formatter.formatShortFileSize(context, s.usedByMediaBytes)} used by exercise media · ${Formatter.formatShortFileSize(context, s.freeBytes)} free", "${Formatter.formatShortFileSize(context, s.usedByMediaBytes)} مستخدمة لوسائط التمارين · ${Formatter.formatShortFileSize(context, s.freeBytes)} متاحة"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    val l = list.orEmpty()
                    Text(tr("${l.count { it.status == DownloadStatus.DONE }} saved · ${l.count { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING }} pending · ${l.count { it.status == DownloadStatus.FAILED }} failed", "${l.count { it.status == DownloadStatus.DONE }} محفوظ · ${l.count { it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING }} قيد الانتظار · ${l.count { it.status == DownloadStatus.FAILED }} فشل"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                        Text(tr("Download on Wi-Fi only", "التنزيل عبر Wi-Fi فقط"), modifier = Modifier.weight(1f))
                        Switch(wifiOnly, { vm.wifiOnly.value = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = vm::downloadProgram) { Text(tr("My program", "برنامجي")) }
                        OutlinedButton(onClick = vm::downloadAll) { Text(tr("All images", "كل الصور")) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = vm::retry) { Text(tr("Resume / retry", "استئناف / إعادة المحاولة")) }
                        TextButton(onClick = { confirmAll = true }) { Text(tr("Delete all", "حذف الكل"), color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            item { InfoNote(tr("Only files whose source allows a local copy can be saved (the bundled public-domain exercise images, and videos you marked as downloadable). YouTube and web pages are always streamed from their source.", "لا يُحفظ إلا ما يسمح مصدره بنسخة محلية (صور التمارين المرفقة من الملكية العامة، والفيديوهات التي حدّدتها قابلة للتنزيل). فيديوهات يوتيوب وصفحات الويب تُعرض دائمًا من مصدرها.")) }
            val l = list
            if (l == null) item { LoadingBox() }
            else if (l.isEmpty()) item { EmptyState(tr("Nothing saved yet", "لا شيء محفوظ بعد"), tr("Save your program's exercise images to use the library without internet.", "احفظ صور تمارين برنامجك لتستخدم المكتبة بدون إنترنت.")) }
            else items(l, key = { it.id }) { d ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    when (d.status) {
                        DownloadStatus.DONE -> Icon(Icons.Default.CheckCircle, tr("Saved", "محفوظ"), tint = Fit.colors.good)
                        DownloadStatus.FAILED -> Icon(Icons.Default.Cancel, tr("Failed", "فشل"), tint = Fit.colors.bad)
                        else -> Icon(Icons.Default.Download, tr("Pending", "قيد الانتظار"), tint = Fit.colors.muted)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.url.substringAfter("/exercises/").substringAfterLast("://"), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        Text(
                            d.status.label + (if (d.sizeBytes > 0) " · ${Formatter.formatShortFileSize(context, d.sizeBytes)}" else "") + (d.error?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted,
                        )
                        if (d.status == DownloadStatus.DOWNLOADING) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 2.dp))
                    }
                    IconButton(onClick = { vm.delete(d) }) { Icon(Icons.Default.Delete, tr("Delete", "حذف")) }
                }
                HorizontalDivider()
            }
        }
    }
    if (confirmAll) ConfirmDialog(tr("Delete all offline media?", "حذف كل الوسائط المحفوظة؟"), tr("Images and videos will stream again when you're online. Your workouts are not affected.", "ستُعرض الصور والفيديوهات من الإنترنت مجددًا عند الاتصال. تمارينك المسجّلة لن تتأثر."), tr("Delete", "حذف"), vm::deleteAll, { confirmAll = false }, destructive = true)
}
