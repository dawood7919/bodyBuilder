package com.myform.ai.ui.progress

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.myform.ai.data.local.ProgressPhotoEntity
import com.myform.ai.data.prefs.SettingsRepository
import com.myform.ai.di.Clock
import com.myform.ai.domain.model.PhotoPose
import com.myform.ai.service.BodyService
import com.myform.ai.service.PhotoSet
import com.myform.ai.ui.components.BaseViewModel
import com.myform.ai.ui.components.ConfirmDialog
import com.myform.ai.ui.components.EmptyState
import com.myform.ai.ui.components.FitCard
import com.myform.ai.ui.components.InfoNote
import com.myform.ai.ui.components.LoadingBox
import com.myform.ai.ui.components.MessageEffect
import com.myform.ai.ui.components.ScreenTopBar
import com.myform.ai.ui.components.SectionHeader
import com.myform.ai.ui.components.fmtDay
import com.myform.ai.ui.components.fmtKg
import com.myform.ai.ui.navigation.R0
import com.myform.ai.ui.theme.Fit
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import kotlin.math.roundToInt

// ───────────────────────────── Gallery ─────────────────────────────

@HiltViewModel
class PhotosViewModel @Inject constructor(
    private val body: BodyService,
    settings: SettingsRepository,
    clock: Clock,
) : BaseViewModel() {
    val today = clock.today()
    val sets: StateFlow<List<PhotoSet>?> = body.photoSets.state(null)
    val backupPhotos: StateFlow<Boolean> = settings.settings.map { it.backupIncludePhotos }.state(false)

    fun file(p: ProgressPhotoEntity): File = body.photoFile(p)
    fun import(uri: Uri, pose: PhotoPose, day: Long) = launchSafe(showBusy = true) { body.addPhoto(uri, pose, day); say("${pose.label} photo saved") }
    fun saveNotes(p: ProgressPhotoEntity, notes: String) = launchSafe { body.updatePhotoNotes(p.id, notes) }
    fun delete(p: ProgressPhotoEntity) = launchSafe { body.deletePhoto(p.id); say("Photo deleted") }
}

@Composable
fun PhotosScreen(nav: NavController, vm: PhotosViewModel = hiltViewModel()) {
    val sets by vm.sets.collectAsStateWithLifecycle()
    val backupPhotos by vm.backupPhotos.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    var importPose by rememberSaveable { mutableStateOf<PhotoPose?>(null) }
    var viewing by remember { mutableStateOf<ProgressPhotoEntity?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val pose = importPose
        if (uri != null && pose != null) vm.import(uri, pose, vm.today)
        importPose = null
    }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = {
            ScreenTopBar("Progress photos", onBack = { nav.popBackStack() }) {
                TextButton(onClick = { nav.navigate(R0.compare()) }) { Text("Compare") }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        val list = sets ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        val todaySet = list.firstOrNull { it.epochDay == vm.today }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                FitCard {
                    Text("Today's check-in", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Same place, same light, same time of day (morning, before eating), relaxed posture. The camera shows guides and your last photo as a ghost to match framing.",
                        style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                    )
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PhotoPose.entries.forEach { pose ->
                            val done = todaySet?.photos?.get(pose)
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .clickable { nav.navigate(R0.capture(pose.name, vm.today)) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (done != null) AsyncImage(vm.file(done), pose.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                    else Icon(Icons.Default.AddAPhoto, "Capture ${pose.label}", tint = Fit.colors.muted)
                                }
                                Text(pose.label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
                                TextButton(onClick = { importPose = pose; picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                                    Icon(Icons.Default.PhotoLibrary, null, Modifier.size(16.dp)); Text(" Import", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, null, tint = Fit.colors.muted, modifier = Modifier.size(16.dp))
                    Text(
                        " Stored only on this phone, exactly as taken. " + if (backupPhotos) "Included in your cloud backups (you turned this on)." else "Not uploaded anywhere unless you turn on photo backup.",
                        style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted,
                    )
                }
            }
            if (list.isEmpty()) item { EmptyState("No photos yet", "Take your first front, side and back photos. In a few weeks they'll show changes the mirror hides.") }
            else item { SectionHeader("History") }
            items(list, key = { it.epochDay }) { s ->
                FitCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(fmtDay(s.epochDay, "EEE d MMM yyyy"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        s.weightKg?.let { Text("${fmtKg(it)} kg", style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted) }
                    }
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PhotoPose.entries.forEach { pose ->
                            val p = s.photos[pose]
                            Box(Modifier.weight(1f).aspectRatio(3f / 4f).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(enabled = p != null) { viewing = p }, contentAlignment = Alignment.Center) {
                                if (p != null) AsyncImage(vm.file(p), pose.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                else Text(pose.label, style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                            }
                        }
                    }
                    TextButton(onClick = { nav.navigate(R0.compare(b = s.epochDay)) }) { Text("Compare with earlier") }
                }
            }
        }
    }
    viewing?.let { p -> PhotoViewer(p, vm.file(p), onDismiss = { viewing = null }, onSaveNotes = { vm.saveNotes(p, it) }, onDelete = { vm.delete(p); viewing = null }) }
}

@Composable
private fun PhotoViewer(p: ProgressPhotoEntity, file: File, onDismiss: () -> Unit, onSaveNotes: (String) -> Unit, onDelete: () -> Unit) {
    var notes by remember { mutableStateOf(p.notes) }
    var confirm by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${p.pose.label} · ${fmtDay(p.epochDay)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AsyncImage(file, p.pose.label, Modifier.fillMaxWidth().aspectRatio(p.width.toFloat() / p.height.coerceAtLeast(1)), contentScale = ContentScale.Fit)
                Text("${p.width}×${p.height} · ${(p.sizeBytes / 1024)} KB" + (p.weightKgAtCapture?.let { " · ${fmtKg(it)} kg" } ?: ""), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                OutlinedTextField(notes, { notes = it.take(300) }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { confirm = true }) { Icon(Icons.Default.Delete, null); Text(" Delete photo", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { onSaveNotes(notes.trim()); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
    if (confirm) ConfirmDialog("Delete this photo?", "It is removed from this phone. Copies already in a cloud backup stay there until that backup is deleted.", "Delete", onDelete, { confirm = false }, destructive = true)
}

// ───────────────────────────── Capture ─────────────────────────────

@HiltViewModel
class PhotoCaptureViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val body: BodyService,
) : BaseViewModel() {
    val pose: PhotoPose = runCatching { PhotoPose.valueOf(handle.get<String>("pose").orEmpty()) }.getOrDefault(PhotoPose.FRONT)
    val day: Long = checkNotNull(handle.get<String>("day")).toLong()
    val ghost = MutableStateFlow<File?>(null)

    init {
        launchSafe {
            val last = body.photos.first().filter { it.pose == pose }.maxByOrNull { it.capturedAt }
            ghost.value = last?.let { body.photoFile(it) }
        }
    }

    fun saved(file: File, onDone: () -> Unit) = launchSafe(showBusy = true) {
        body.addCapturedPhoto(file, pose, day)
        onDone()
    }
}

@Composable
fun PhotoCaptureScreen(nav: NavController, vm: PhotoCaptureViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val ghost by vm.ghost.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }

    var front by rememberSaveable { mutableStateOf(false) }
    var showGhost by rememberSaveable { mutableStateOf(true) }
    var timer by rememberSaveable { mutableIntStateOf(10) }
    var countdown by remember { mutableIntStateOf(0) }

    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
        }
    }
    DisposableEffect(granted, lifecycle) {
        if (granted) controller.bindToLifecycle(lifecycle)
        onDispose { controller.unbind() }
    }
    LaunchedEffect(front) { controller.cameraSelector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA }

    fun shoot() {
        scope.launch {
            for (i in timer downTo 1) { countdown = i; delay(1000) }
            countdown = 0
            val dir = File(context.cacheDir, "capture").apply { mkdirs() }
            val file = File(dir, "progress-${System.currentTimeMillis()}.jpg")
            controller.takePicture(
                ImageCapture.OutputFileOptions.Builder(file).build(),
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(output: ImageCapture.OutputFileResults) { vm.saved(file) { nav.popBackStack() } }
                    override fun onError(e: ImageCaptureException) { vm.say("Couldn't take the photo: ${e.message}") }
                },
            )
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = { ScreenTopBar("${vm.pose.label} photo", onBack = { nav.popBackStack() }) },
        containerColor = Color.Black,
    ) { pad ->
        if (!granted) {
            EmptyState("Camera permission needed", "Allow camera access to take progress photos here, or import photos from your gallery instead.", Modifier.padding(pad)) {
                Button(onClick = { permission.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
            }
            return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(pad)) {
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                AndroidView(factory = { PreviewView(it).apply { this.controller = controller; scaleType = PreviewView.ScaleType.FIT_CENTER } }, modifier = Modifier.fillMaxSize())
                if (showGhost && ghost != null) {
                    AsyncImage(ghost, null, Modifier.fillMaxSize().alpha(0.28f), contentScale = ContentScale.Fit)
                }
                AlignmentGuides(Modifier.fillMaxSize())
                if (countdown > 0) Text("$countdown", fontSize = 96.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.align(Alignment.Center))
            }
            Column(Modifier.fillMaxWidth().background(Color.Black).padding(12.dp)) {
                Text(
                    when (vm.pose) {
                        PhotoPose.FRONT -> "Face the camera, feet hip-width, arms relaxed slightly away from the body."
                        PhotoPose.SIDE -> "Turn 90° (same side every time), arms relaxed, stand tall."
                        PhotoPose.BACK -> "Back to the camera, feet hip-width, arms relaxed."
                    } + " Head on the top line, feet on the bottom line.",
                    color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall,
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Icon(Icons.Default.Timer, null, tint = Color.White)
                    listOf(0, 3, 10).forEach { t -> FilterChip(timer == t, { timer = t }, label = { Text(if (t == 0) "Off" else "${t}s") }, modifier = Modifier.padding(start = 6.dp)) }
                    Spacer(Modifier.weight(1f))
                    Text("Ghost", color = Color.White, style = MaterialTheme.typography.labelMedium)
                    Switch(showGhost, { showGhost = it }, enabled = ghost != null, modifier = Modifier.padding(start = 6.dp))
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { front = !front }) { Icon(Icons.Default.Cameraswitch, "Switch camera", tint = Color.White) }
                    FilledIconButton(onClick = ::shoot, enabled = !busy && countdown == 0, modifier = Modifier.size(72.dp)) { Box(Modifier.size(56.dp).clip(CircleShape).background(Color.White)) }
                    Spacer(Modifier.size(48.dp))
                }
            }
        }
    }
}

/** Head, shoulder, hip and feet lines plus a centre line, so every week's photo is framed the same way. */
@Composable
private fun AlignmentGuides(modifier: Modifier) {
    Canvas(modifier) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(16f, 12f))
        val c = Color.White.copy(alpha = 0.55f)
        drawLine(c, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2f, pathEffect = dash)
        listOf(0.08f to 3f, 0.26f to 1.5f, 0.52f to 1.5f, 0.94f to 3f).forEach { (y, w) ->
            drawLine(c, Offset(size.width * 0.15f, size.height * y), Offset(size.width * 0.85f, size.height * y), w, pathEffect = dash)
        }
    }
}

// ───────────────────────────── Compare ─────────────────────────────

@HiltViewModel
class CompareViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val body: BodyService,
) : BaseViewModel() {
    val sets: StateFlow<List<PhotoSet>?> = body.photoSets.state(null)
    val a = MutableStateFlow(handle.get<Long>("a") ?: -1L)
    val b = MutableStateFlow(handle.get<Long>("b") ?: -1L)

    fun file(p: ProgressPhotoEntity) = body.photoFile(p)

    /** Picks the set nearest to [daysBefore] days before the "after" photo. */
    fun preset(daysBefore: Long) = launchSafe {
        val list = sets.value.orEmpty()
        val after = list.firstOrNull { it.epochDay == b.value } ?: list.firstOrNull() ?: return@launchSafe
        b.value = after.epochDay
        val target = body.setNearest(after.epochDay - daysBefore)
        if (target == null || target.epochDay == after.epochDay) say("No photos from that far back yet") else a.value = target.epochDay
    }
}

@Composable
fun CompareScreen(nav: NavController, vm: CompareViewModel = hiltViewModel()) {
    val sets by vm.sets.collectAsStateWithLifecycle()
    val aDay by vm.a.collectAsStateWithLifecycle()
    val bDay by vm.b.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    var pose by rememberSaveable { mutableStateOf(PhotoPose.FRONT) }
    var slider by rememberSaveable { mutableStateOf(true) }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = { ScreenTopBar("Before & after", onBack = { nav.popBackStack() }) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        val list = sets ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        if (list.size < 2) {
            EmptyState("Need two check-ins", "Take photos on two different days to compare them.", Modifier.padding(pad)) {
                Button(onClick = { nav.navigate(R0.PHOTOS) }) { Text("Go to photos") }
            }
            return@Scaffold
        }
        val after = list.firstOrNull { it.epochDay == bDay } ?: list.first()
        val before = list.firstOrNull { it.epochDay == aDay && it.epochDay != after.epochDay } ?: list.last().takeIf { it.epochDay != after.epochDay } ?: list[1]
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    PhotoPose.entries.forEachIndexed { i, p -> SegmentedButton(pose == p, { pose = p }, SegmentedButtonDefaults.itemShape(i, PhotoPose.entries.size)) { Text(p.label) } }
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterChip(false, { vm.preset(28) }, label = { Text("1 month") }) }
                    item { FilterChip(false, { vm.preset(91) }, label = { Text("3 months") }) }
                    item { FilterChip(false, { vm.preset(182) }, label = { Text("6 months") }) }
                    item { FilterChip(false, { vm.preset(365) }, label = { Text("1 year") }) }
                    item { FilterChip(false, { vm.a.value = list.last().epochDay; vm.b.value = list.first().epochDay }, label = { Text("First vs latest") }) }
                }
            }
            item {
                val pa = before.photos[pose]; val pb = after.photos[pose]
                if (pa == null || pb == null) {
                    InfoNote("No ${pose.label.lowercase()} photo on ${if (pa == null) fmtDay(before.epochDay) else fmtDay(after.epochDay)}. Pick another date or pose.")
                } else if (slider) {
                    SliderCompare(vm.file(pa), vm.file(pb), pa.width.toFloat() / pa.height.coerceAtLeast(1))
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AsyncImage(vm.file(pa), "Before", Modifier.weight(1f).aspectRatio(pa.width.toFloat() / pa.height.coerceAtLeast(1)), contentScale = ContentScale.Fit)
                        AsyncImage(vm.file(pb), "After", Modifier.weight(1f).aspectRatio(pb.width.toFloat() / pb.height.coerceAtLeast(1)), contentScale = ContentScale.Fit)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { slider = true }, enabled = !slider) { Text("Slider") }
                    OutlinedButton(onClick = { slider = false }, enabled = slider) { Text("Side by side") }
                }
            }
            item {
                FitCard {
                    val days = after.epochDay - before.epochDay
                    Text("${days / 7} weeks ${days % 7} days apart", style = MaterialTheme.typography.titleSmall)
                    val wa = before.weightKg; val wb = after.weightKg
                    Text(
                        "Before: ${fmtDay(before.epochDay, "d MMM yyyy")}${wa?.let { " · ${fmtKg(it)} kg" } ?: ""}\nAfter: ${fmtDay(after.epochDay, "d MMM yyyy")}${wb?.let { " · ${fmtKg(it)} kg" } ?: ""}" +
                            if (wa != null && wb != null) "\nChange: ${if (wb - wa >= 0) "+" else ""}${fmtKg(wb - wa)} kg" else "",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text("Photos are shown exactly as taken: no filters, retouching or reshaping.", style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted, modifier = Modifier.padding(top = 4.dp))
                }
            }
            item { DatePickRow("Before", list, before.epochDay, after.epochDay) { vm.a.value = it } }
            item { DatePickRow("After", list, after.epochDay, before.epochDay) { vm.b.value = it } }
        }
    }
}

@Composable
private fun DatePickRow(label: String, sets: List<PhotoSet>, selected: Long, other: Long, onPick: (Long) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
            items(sets.filter { it.epochDay != other }, key = { it.epochDay }) { s ->
                FilterChip(s.epochDay == selected, { onPick(s.epochDay) }, label = { Text(fmtDay(s.epochDay, "d MMM yy")) })
            }
        }
    }
}

/** Drag the divider to reveal before (left) vs after (right). Both images keep their original pixels. */
@Composable
private fun SliderCompare(before: File, after: File, aspect: Float) {
    var fraction by remember { mutableFloatStateOf(0.5f) }
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(aspect.coerceIn(0.4f, 2f)).clip(MaterialTheme.shapes.medium).background(Color.Black)) {
        val widthPx = constraints.maxWidth.toFloat()
        val density = LocalDensity.current
        Box(
            Modifier.fillMaxSize()
                .pointerInput(widthPx) { detectDragGestures { change, drag -> change.consume(); fraction = (fraction + drag.x / widthPx).coerceIn(0f, 1f) } }
                .pointerInput(widthPx) { detectTapGestures { fraction = (it.x / widthPx).coerceIn(0f, 1f) } },
        ) {
            AsyncImage(after, "After", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            Box(Modifier.fillMaxHeight().width(with(density) { (widthPx * fraction).toDp() }).clipToBounds()) {
                AsyncImage(before, "Before", Modifier.width(with(density) { widthPx.toDp() }).fillMaxHeight(), contentScale = ContentScale.Fit)
            }
            Box(Modifier.offset { IntOffset((widthPx * fraction).roundToInt() - 2, 0) }.width(4.dp).fillMaxHeight().background(Fit.colors.accent))
            Text("Before", color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.TopStart).padding(8.dp).background(Color.Black.copy(alpha = 0.5f)).padding(4.dp))
            Text("After", color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).background(Color.Black.copy(alpha = 0.5f)).padding(4.dp))
        }
    }
}
