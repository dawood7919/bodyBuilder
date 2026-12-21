package com.myform.ai.ui.nutrition

import com.myform.ai.domain.i18n.tr
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.myform.ai.data.local.DailyNutritionEntity
import com.myform.ai.data.local.DailyNutritionTotals
import com.myform.ai.data.local.FoodEntity
import com.myform.ai.data.local.FoodSource
import com.myform.ai.data.local.MealEntryEntity
import com.myform.ai.data.local.NutritionTargetEntity
import com.myform.ai.data.local.SavedMealWithItems
import com.myform.ai.data.local.TargetSource
import com.myform.ai.di.Clock
import com.myform.ai.domain.api.FoodEstimate
import com.myform.ai.domain.model.MealType
import com.myform.ai.domain.nutrition.Budget
import com.myform.ai.domain.nutrition.MealPlan
import com.myform.ai.domain.nutrition.PlannedMeal
import com.myform.ai.service.BarcodeResult
import com.myform.ai.service.CoachService
import com.myform.ai.service.CustomFoodInput
import com.myform.ai.service.DailyService
import com.myform.ai.service.NutritionService
import com.myform.ai.service.PhotoEstimateResult
import com.myform.ai.service.ProfileService
import com.myform.ai.service.forGrams
import com.myform.ai.ui.components.BaseViewModel
import com.myform.ai.ui.components.ConfirmDialog
import com.myform.ai.ui.components.EmptyState
import com.myform.ai.ui.components.FitCard
import com.myform.ai.ui.components.InfoNote
import com.myform.ai.ui.components.LoadingBox
import com.myform.ai.ui.components.MacroBar
import com.myform.ai.ui.components.MessageEffect
import com.myform.ai.ui.components.NumberField
import com.myform.ai.ui.components.Pill
import com.myform.ai.ui.components.ProgressRing
import com.myform.ai.ui.components.ScreenTopBar
import com.myform.ai.ui.components.SectionHeader
import com.myform.ai.ui.components.fmtDay
import com.myform.ai.ui.components.toDecimal
import com.myform.ai.ui.navigation.R0
import com.myform.ai.ui.theme.Fit
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import javax.inject.Inject
import kotlin.math.roundToInt

private fun Double.r0() = roundToInt().toString()
private fun SavedStateHandle.day(): Long = checkNotNull(get<String>("day")).toLong()
private fun SavedStateHandle.meal(): MealType = runCatching { MealType.valueOf(get<String>("meal").orEmpty()) }.getOrDefault(MealType.SNACK)

// ───────────────────────────── Daily nutrition ─────────────────────────────

data class NutritionDay(
    val day: Long,
    val target: NutritionTargetEntity?,
    val totals: DailyNutritionTotals?,
    val entries: List<MealEntryEntity>,
    val status: DailyNutritionEntity?,
    val waterMl: Int,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NutritionViewModel @Inject constructor(
    private val nutrition: NutritionService,
    private val profiles: ProfileService,
    private val daily: DailyService,
    clock: Clock,
) : BaseViewModel() {
    val today = clock.today()
    val selected = MutableStateFlow(today)

    val state: StateFlow<NutritionDay?> = selected.flatMapLatest { d ->
        combine(profiles.observeTarget(d), nutrition.totals(d), nutrition.entries(d), nutrition.dayStatus(d), daily.water(d)) { t, tot, e, s, w ->
            NutritionDay(d, t, tot, e, s, w)
        }
    }.state(null)

    fun shift(days: Int) { selected.value = (selected.value + days).coerceAtMost(today) }
    fun goToday() { selected.value = today }

    fun delete(e: MealEntryEntity) = launchSafe { nutrition.deleteEntry(e.id) }
    fun updatePortion(e: MealEntryEntity, grams: Double, meal: MealType) = launchSafe { nutrition.updatePortion(e.id, grams, meal) }
    fun copyYesterday(meal: MealType?) = launchSafe {
        val n = nutrition.copy(selected.value - 1, selected.value, meal)
        say(if (n == 0) tr("Nothing logged ${if (meal != null) "for ${meal.label.lowercase()} " else ""}the day before", "لا يوجد ما سُجّل ${if (meal != null) "في ${meal.label} " else ""}في اليوم السابق") else tr("Copied $n item(s)", "نُسخ $n عنصر"))
    }
    fun saveAsMeal(name: String, meal: MealType) = launchSafe {
        val m = nutrition.saveMealFromDay(name, selected.value, meal)
        say(if (m == null) tr("Nothing to save", "لا يوجد ما يُحفظ") else tr("Saved \"${m.name}\"", "حُفظت \"${m.name}\""))
    }
    fun setComplete(v: Boolean) = launchSafe { nutrition.setDayComplete(selected.value, v) }
    fun addWater(ml: Int) = launchSafe { daily.addWater(ml, selected.value) }
    fun undoWater() = launchSafe { daily.undoWater(selected.value) }
}

@Composable
fun NutritionScreen(nav: NavController, vm: NutritionViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    var editing by remember { mutableStateOf<MealEntryEntity?>(null) }
    var savingMeal by remember { mutableStateOf<MealType?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = {
            ScreenTopBar(tr("Nutrition", "التغذية")) {
                IconButton(onClick = { s?.let { nav.navigate(R0.mealPlan(it.day)) } }) { Icon(Icons.Default.RestaurantMenu, tr("Meal plan", "خطة الوجبات")) }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        val d = s ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.shift(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, tr("Previous day", "اليوم السابق")) }
                    Text(
                        if (d.day == vm.today) tr("Today", "اليوم") else if (d.day == vm.today - 1) tr("Yesterday", "أمس") else fmtDay(d.day),
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).clickable { vm.goToday() },
                    )
                    IconButton(onClick = { vm.shift(1) }, enabled = d.day < vm.today) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, tr("Next day", "اليوم التالي")) }
                }
            }
            item { TargetCard(d) }
            item { WaterCard(d.waterMl, d.target?.waterMl ?: 2500, vm::addWater, vm::undoWater) }
            MealType.entries.forEach { meal ->
                val list = d.entries.filter { it.mealType == meal }
                item(key = "meal:${meal.name}") {
                    MealCard(
                        meal, list,
                        onAdd = { nav.navigate(R0.foodSearch(d.day, meal.name)) },
                        onEdit = { editing = it },
                        onCopy = { vm.copyYesterday(meal) },
                        onSave = { savingMeal = meal },
                        onSaved = { nav.navigate(R0.savedMeals(d.day, meal.name)) },
                        onPhoto = { nav.navigate(R0.photoEstimate(d.day, meal.name)) },
                    )
                }
            }
            item {
                FitCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("Day fully logged", "سُجّل اليوم بالكامل"), style = MaterialTheme.typography.titleSmall)
                            Text(tr("Marking complete days tells the adaptive calorie check which days it can trust.", "تحديد الأيام المكتملة يُخبر حاسبة السعرات التكيّفية بالأيام التي يمكنها الاعتماد عليها."), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                        }
                        Switch(d.status?.markedComplete == true, vm::setComplete)
                    }
                }
            }
            item { OutlinedButton(onClick = { vm.copyYesterday(null) }, modifier = Modifier.fillMaxWidth()) { Text(tr("Copy everything from the day before", "انسخ كل شيء من اليوم السابق")) } }
        }
    }

    editing?.let { e ->
        EntryEditDialog(e, onDismiss = { editing = null }, onDelete = { vm.delete(e); editing = null }) { g, m -> vm.updatePortion(e, g, m); editing = null }
    }
    savingMeal?.let { meal ->
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { savingMeal = null },
            title = { Text(tr("Save ${meal.label.lowercase()} as a meal", "احفظ ${meal.label} كوجبة")) },
            text = { OutlinedTextField(name, { name = it.take(50) }, label = { Text(tr("Meal name", "اسم الوجبة")) }, singleLine = true) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { vm.saveAsMeal(name.trim(), meal); savingMeal = null }) { Text(tr("Save", "حفظ")) } },
            dismissButton = { TextButton(onClick = { savingMeal = null }) { Text(tr("Cancel", "إلغاء")) } },
        )
    }
}

@Composable
private fun TargetCard(d: NutritionDay) {
    val t = d.target
    val tot = d.totals
    FitCard {
        if (t == null) {
            Text(tr("No nutrition target yet. Complete your profile to get one.", "لا يوجد هدف غذائي بعد. أكمل ملفك الشخصي للحصول عليه."), color = Fit.colors.muted)
            return@FitCard
        }
        val eaten = tot?.calories ?: 0.0
        val left = t.calories - eaten
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(progress = (eaten / t.calories).toFloat(), size = 120.dp, color = if (left < -150) Fit.colors.warn else Fit.colors.accent) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(left.r0().removePrefix("-"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(if (left >= 0) tr("kcal left", "سعرة متبقية") else tr("kcal over", "سعرة زائدة"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tr("${eaten.r0()} / ${t.calories} kcal", "${eaten.r0()} / ${t.calories} سعرة"), style = MaterialTheme.typography.titleSmall)
                MacroBar(tr("Protein", "بروتين"), tot?.proteinG ?: 0.0, t.proteinG, Fit.colors.protein)
                MacroBar(tr("Carbs", "كربوهيدرات"), tot?.carbsG ?: 0.0, t.carbsG, Fit.colors.carbs)
                MacroBar(tr("Fat", "دهون"), tot?.fatG ?: 0.0, t.fatG, Fit.colors.fat)
            }
        }
        Text(
            tr("Fiber ${(tot?.fiberG ?: 0.0).r0()} / ${t.fiberG} g · ", "ألياف ${(tot?.fiberG ?: 0.0).r0()} / ${t.fiberG} جم · ") + when (t.source) {
                TargetSource.CALCULATED -> tr("Estimated target", "هدف تقديري")
                TargetSource.ADAPTIVE -> tr("Adjusted from your weight trend", "معدَّل حسب اتجاه وزنك")
                TargetSource.MANUAL -> tr("Your own target", "هدفك الخاص")
            },
            style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted, modifier = Modifier.padding(top = 8.dp),
        )
        if (t.rationale.isNotBlank()) Text(t.rationale, style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
    }
}

@Composable
fun WaterCard(ml: Int, target: Int, onAdd: (Int) -> Unit, onUndo: () -> Unit) {
    FitCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Water", "الماء"), style = MaterialTheme.typography.titleSmall)
                Text("${"%.2f".format(ml / 1000.0)} / ${"%.1f".format(target / 1000.0)} L", style = MaterialTheme.typography.titleLarge, color = Fit.colors.water)
            }
            TextButton(onClick = onUndo, enabled = ml > 0) { Text(tr("Undo", "تراجع")) }
            OutlinedButton(onClick = { onAdd(250) }) { Text(tr("+250 ml", "+250 مل")) }
            Spacer(Modifier.width(6.dp))
            OutlinedButton(onClick = { onAdd(500) }) { Text("+500") }
        }
        androidx.compose.material3.LinearProgressIndicator(
            progress = { (ml / target.toFloat()).coerceIn(0f, 1f) }, color = Fit.colors.water, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
}

@Composable
private fun MealCard(
    meal: MealType, list: List<MealEntryEntity>,
    onAdd: () -> Unit, onEdit: (MealEntryEntity) -> Unit, onCopy: () -> Unit, onSave: () -> Unit, onSaved: () -> Unit, onPhoto: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    FitCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(meal.label, style = MaterialTheme.typography.titleMedium)
                if (list.isNotEmpty()) Text(
                    tr("${list.sumOf { it.calories }.r0()} kcal · P ${list.sumOf { it.proteinG }.r0()} · C ${list.sumOf { it.carbsG }.r0()} · F ${list.sumOf { it.fatG }.r0()}", "${list.sumOf { it.calories }.r0()} سعرة · ب ${list.sumOf { it.proteinG }.r0()} · ك ${list.sumOf { it.carbsG }.r0()} · د ${list.sumOf { it.fatG }.r0()}"),
                    style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                )
            }
            IconButton(onClick = onAdd) { Icon(Icons.Default.Add, tr("Add food to ${meal.label}", "أضف طعامًا إلى ${meal.label}")) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, tr("More", "المزيد")) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(tr("Photo estimate (AI)", "تقدير من صورة (ذكاء اصطناعي)")) }, onClick = { menu = false; onPhoto() })
                    DropdownMenuItem(text = { Text(tr("Add a saved meal", "أضف وجبة محفوظة")) }, onClick = { menu = false; onSaved() })
                    DropdownMenuItem(text = { Text(tr("Copy from the day before", "انسخ من اليوم السابق")) }, onClick = { menu = false; onCopy() })
                    if (list.isNotEmpty()) DropdownMenuItem(text = { Text(tr("Save as meal", "احفظ كوجبة")) }, onClick = { menu = false; onSave() })
                }
            }
        }
        list.forEach { e ->
            Row(Modifier.fillMaxWidth().clickable { onEdit(e) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(e.foodNameSnapshot, style = MaterialTheme.typography.bodyMedium)
                    Text("${e.grams.r0()} g" + if (e.isEstimate) tr(" · estimate", " · تقديري") else "", style = MaterialTheme.typography.labelSmall, color = if (e.isEstimate) Fit.colors.warn else Fit.colors.muted)
                }
                Text(tr("${e.calories.r0()} kcal", "${e.calories.r0()} سعرة"), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun EntryEditDialog(e: MealEntryEntity, onDismiss: () -> Unit, onDelete: () -> Unit, onSave: (Double, MealType) -> Unit) {
    var grams by remember { mutableStateOf(e.grams.r0()) }
    var meal by remember { mutableStateOf(e.mealType) }
    val g = grams.toDecimal()
    val factor = if (g != null && e.grams > 0) g / e.grams else 1.0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(e.foodNameSnapshot) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(grams, { grams = it }, tr("Amount", "الكمية"), suffix = "g")
                Text(tr("${(e.calories * factor).r0()} kcal · P ${(e.proteinG * factor).r0()} · C ${(e.carbsG * factor).r0()} · F ${(e.fatG * factor).r0()}", "${(e.calories * factor).r0()} سعرة · ب ${(e.proteinG * factor).r0()} · ك ${(e.carbsG * factor).r0()} · د ${(e.fatG * factor).r0()}"), style = MaterialTheme.typography.bodySmall)
                MealChips(meal) { meal = it }
                TextButton(onClick = onDelete) { Icon(Icons.Default.Delete, null); Text(tr(" Remove", " إزالة"), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(enabled = g != null && g > 0, onClick = { onSave(g!!, meal) }) { Text(tr("Save", "حفظ")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "إلغاء")) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MealChips(meal: MealType, onChange: (MealType) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        MealType.entries.forEach { m -> FilterChip(meal == m, { onChange(m) }, label = { Text(m.label) }) }
    }
}

// ───────────────────────────── Food search ─────────────────────────────

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class FoodSearchViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val nutrition: NutritionService,
) : BaseViewModel() {
    val day = handle.day()
    val meal = MutableStateFlow(handle.meal())
    val query = MutableStateFlow("")
    val results: StateFlow<List<FoodEntity>?> = query.debounce(150).flatMapLatest { q ->
        if (q.isBlank()) nutrition.recentFoods else nutrition.search(q)
    }.state(null)

    val scanned = MutableStateFlow<FoodEntity?>(null)

    fun log(food: FoodEntity, grams: Double, onDone: () -> Unit) = launchSafe {
        nutrition.log(day, meal.value, food, grams)
        onDone()
    }

    fun toggleFavorite(f: FoodEntity) = launchSafe { nutrition.toggleFavorite(f.id) }

    fun onBarcode(code: String, notFound: (String) -> Unit) = launchSafe(showBusy = true) {
        when (val r = nutrition.lookupBarcode(code)) {
            is BarcodeResult.Found -> scanned.value = r.food
            BarcodeResult.NotFound -> { say(tr("Product not found in Open Food Facts. Enter it from the label.", "المنتج غير موجود في Open Food Facts. أدخل قيمه من الملصق.")); notFound(code) }
            is BarcodeResult.Failed -> say(r.message)
        }
    }
}

@Composable
fun FoodSearchScreen(nav: NavController, vm: FoodSearchViewModel = hiltViewModel()) {
    val results by vm.results.collectAsStateWithLifecycle()
    val q by vm.query.collectAsStateWithLifecycle()
    val meal by vm.meal.collectAsStateWithLifecycle()
    val scanned by vm.scanned.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var portionFor by remember { mutableStateOf<FoodEntity?>(null) }
    LaunchedEffect(scanned) { scanned?.let { portionFor = it; vm.scanned.value = null } }

    fun scan() {
        scope.launch {
            runCatching { GmsBarcodeScanning.getClient(context).startScan().await() }
                .onSuccess { b -> b.rawValue?.let { code -> vm.onBarcode(code) { nav.navigate(R0.customFood(vm.day, meal.name, barcode = it)) } } }
                .onFailure { e -> if (e !is kotlinx.coroutines.CancellationException && e.message?.contains("cancel", true) != true) vm.say(tr("Scanner unavailable: ${e.message}", "الماسح غير متاح: ${e.message}")) }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = {
            ScreenTopBar(tr("Add to ${meal.label}", "أضف إلى ${meal.label}"), onBack = { nav.popBackStack() }) {
                IconButton(onClick = ::scan, enabled = !busy) { Icon(Icons.Default.QrCodeScanner, tr("Scan barcode", "امسح الباركود")) }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            OutlinedTextField(
                q, { vm.query.value = it }, singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Default.Cancel, tr("Clear", "مسح")) } },
                placeholder = { Text(tr("Search foods", "ابحث عن طعام")) }, modifier = Modifier.fillMaxWidth().padding(16.dp, 8.dp),
            )
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { nav.navigate(R0.customFood(vm.day, meal.name)) }) { Text(tr("Custom food", "طعام مخصّص")) }
                OutlinedButton(onClick = { nav.navigate(R0.savedMeals(vm.day, meal.name)) }) { Text(tr("Saved meals", "الوجبات المحفوظة")) }
                OutlinedButton(onClick = { nav.navigate(R0.photoEstimate(vm.day, meal.name)) }) { Icon(Icons.Default.CameraAlt, tr("Photo estimate", "تقدير من صورة")) }
            }
            val list = results
            when {
                list == null -> LoadingBox()
                list.isEmpty() -> EmptyState(if (q.isBlank()) tr("No recent foods", "لا توجد أطعمة حديثة") else tr("No match for \"$q\"", "لا نتائج لـ \"$q\""), tr("Try another word, scan a barcode or add a custom food from its label.", "جرّب كلمة أخرى، أو امسح الباركود، أو أضف طعامًا مخصّصًا من ملصقه."))
                else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (q.isBlank()) item { Text(tr("Favorites and recent", "المفضّلة والأخيرة"), style = MaterialTheme.typography.labelMedium, color = Fit.colors.muted) }
                    items(list, key = { it.id }) { f ->
                        FoodRow(f, onClick = { portionFor = f }, onFavorite = { vm.toggleFavorite(f) }, onEdit = if (f.source != FoodSource.BUILTIN) ({ nav.navigate(R0.customFood(vm.day, meal.name, foodId = f.id)) }) else null)
                    }
                }
            }
        }
    }
    portionFor?.let { f ->
        PortionDialog(f, meal, onMeal = { vm.meal.value = it }, onDismiss = { portionFor = null }) { g ->
            portionFor = null
            vm.log(f, g) { nav.popBackStack() }
        }
    }
}

@Composable
private fun FoodRow(f: FoodEntity, onClick: () -> Unit, onFavorite: () -> Unit, onEdit: (() -> Unit)?) {
    FitCard(onClick = onClick, padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(f.name + (f.brand?.let { " · $it" } ?: ""), style = MaterialTheme.typography.titleSmall)
                val n = f.forGrams(f.servingSizeG)
                Text(
                    tr("${f.servingLabel} (${f.servingSizeG.r0()} g): ${n.kcal.r0()} kcal · P ${n.protein.r0()} · C ${n.carbs.r0()} · F ${n.fat.r0()}", "${f.servingLabel} (${f.servingSizeG.r0()} جم): ${n.kcal.r0()} سعرة · ب ${n.protein.r0()} · ك ${n.carbs.r0()} · د ${n.fat.r0()}"),
                    style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                )
                if (f.source == FoodSource.OPEN_FOOD_FACTS) Text("Open Food Facts (ODbL)", style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
            }
            onEdit?.let { IconButton(onClick = it) { Icon(Icons.Default.Edit, tr("Edit food", "تعديل الطعام")) } }
            IconButton(onClick = onFavorite) {
                Icon(if (f.isFavorite) Icons.Default.Star else Icons.Default.StarBorder, tr("Favorite", "مفضّل"), tint = if (f.isFavorite) Fit.colors.accent else Fit.colors.muted)
            }
        }
    }
}

@Composable
private fun PortionDialog(f: FoodEntity, meal: MealType, onMeal: (MealType) -> Unit, onDismiss: () -> Unit, onLog: (Double) -> Unit) {
    var byServing by rememberSaveable { mutableStateOf(true) }
    var amount by remember(byServing) { mutableStateOf(if (byServing) "1" else f.servingSizeG.r0()) }
    val a = amount.toDecimal()
    val grams = a?.let { if (byServing) it * f.servingSizeG else it }
    val n = f.forGrams(grams ?: 0.0)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(f.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(byServing, { byServing = true }, SegmentedButtonDefaults.itemShape(0, 2)) { Text(tr("Servings", "حصص")) }
                    SegmentedButton(!byServing, { byServing = false }, SegmentedButtonDefaults.itemShape(1, 2)) { Text(tr("Grams", "جرام")) }
                }
                NumberField(amount, { amount = it }, if (byServing) tr("Servings of ${f.servingLabel}", "عدد حصص ${f.servingLabel}") else tr("Grams", "جرام"), suffix = if (byServing) "×" else "g")
                Text(tr("${n.kcal.r0()} kcal · Protein ${n.protein.r0()} g · Carbs ${n.carbs.r0()} g · Fat ${n.fat.r0()} g · Fiber ${n.fiber.r0()} g", "${n.kcal.r0()} سعرة · بروتين ${n.protein.r0()} جم · كربوهيدرات ${n.carbs.r0()} جم · دهون ${n.fat.r0()} جم · ألياف ${n.fiber.r0()} جم"), style = MaterialTheme.typography.bodyMedium)
                MealChips(meal, onMeal)
            }
        },
        confirmButton = { TextButton(enabled = grams != null && grams > 0, onClick = { onLog(grams!!) }) { Text(tr("Add to ${meal.label}", "أضف إلى ${meal.label}")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "إلغاء")) } },
    )
}

// ───────────────────────────── Custom food ─────────────────────────────

@HiltViewModel
class CustomFoodViewModel @Inject constructor(
    private val handle: SavedStateHandle,
    private val nutrition: NutritionService,
) : BaseViewModel() {
    val day = handle.day()
    val meal = handle.meal()
    val foodId: String? = handle.get<String>("foodId")?.let(Uri::decode)?.takeIf { it.isNotBlank() }
    val barcode: String? = handle.get<String>("barcode")?.takeIf { it.isNotBlank() }
    val existing = MutableStateFlow<FoodEntity?>(null)

    init { foodId?.let { id -> launchSafe { existing.value = nutrition.food(id).first() } } }

    fun save(input: CustomFoodInput, logServing: Boolean, onDone: () -> Unit) = launchSafe {
        val food = nutrition.createCustomFood(input, foodId)
        if (logServing) nutrition.log(day, meal, food, food.servingSizeG)
        onDone()
    }

    fun delete(onDone: () -> Unit) = launchSafe { foodId?.let { nutrition.deleteFood(it) }; onDone() }
}

@Composable
fun CustomFoodScreen(nav: NavController, vm: CustomFoodViewModel = hiltViewModel()) {
    val existing by vm.existing.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    var name by rememberSaveable { mutableStateOf("") }
    var brand by rememberSaveable { mutableStateOf("") }
    var servingLabel by rememberSaveable { mutableStateOf(tr("1 serving", "حصة واحدة")) }
    var servingG by rememberSaveable { mutableStateOf("100") }
    var kcal by rememberSaveable { mutableStateOf("") }
    var p by rememberSaveable { mutableStateOf("") }
    var c by rememberSaveable { mutableStateOf("") }
    var f by rememberSaveable { mutableStateOf("") }
    var fiber by rememberSaveable { mutableStateOf("") }
    var logNow by rememberSaveable { mutableStateOf(vm.foodId == null) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(existing) {
        existing?.let { e ->
            val n = e.forGrams(e.servingSizeG)
            name = e.name; brand = e.brand.orEmpty(); servingLabel = e.servingLabel; servingG = e.servingSizeG.r0()
            kcal = n.kcal.r0(); p = "%.1f".format(n.protein); c = "%.1f".format(n.carbs); f = "%.1f".format(n.fat); fiber = "%.1f".format(n.fiber)
        }
    }

    val sg = servingG.toDecimal(); val k = kcal.toDecimal(); val pp = p.toDecimal() ?: 0.0; val cc = c.toDecimal() ?: 0.0; val ff = f.toDecimal() ?: 0.0
    val macroKcal = pp * 4 + cc * 4 + ff * 9
    val valid = name.isNotBlank() && sg != null && sg > 0 && k != null && k >= 0

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = {
            ScreenTopBar(if (vm.foodId != null) tr("Edit food", "تعديل الطعام") else tr("Custom food", "طعام مخصّص"), onBack = { nav.popBackStack() }) {
                if (vm.foodId != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, tr("Delete food", "حذف الطعام")) }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            vm.barcode?.let { InfoNote(tr("Barcode $it wasn't found. Enter the values from the nutrition label; next time the scan finds this food.", "الباركود $it غير موجود. أدخل القيم من ملصق التغذية، وفي المرة القادمة سيجده المسح.")) }
            OutlinedTextField(name, { name = it.take(80) }, label = { Text(tr("Name", "الاسم")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(brand, { brand = it.take(60) }, label = { Text(tr("Brand (optional)", "العلامة التجارية (اختياري)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(servingLabel, { servingLabel = it.take(30) }, label = { Text(tr("Serving name", "اسم الحصة")) }, singleLine = true, modifier = Modifier.weight(1f))
                NumberField(servingG, { servingG = it }, tr("Serving size", "حجم الحصة"), suffix = "g", modifier = Modifier.weight(1f))
            }
            Text(tr("Per serving", "لكل حصة"), style = MaterialTheme.typography.titleSmall)
            NumberField(kcal, { kcal = it }, tr("Calories", "السعرات"), suffix = tr("kcal", "سعرة"), modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(p, { p = it }, tr("Protein", "بروتين"), suffix = "g", modifier = Modifier.weight(1f))
                NumberField(c, { c = it }, tr("Carbs", "كربوهيدرات"), suffix = "g", modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(f, { f = it }, tr("Fat", "دهون"), suffix = "g", modifier = Modifier.weight(1f))
                NumberField(fiber, { fiber = it }, tr("Fiber", "ألياف"), suffix = "g", modifier = Modifier.weight(1f))
            }
            if (k != null && macroKcal > 0 && kotlin.math.abs(macroKcal - k) > maxOf(25.0, k * 0.2)) {
                InfoNote(tr("Macros add up to about ${macroKcal.r0()} kcal, but calories say ${k.r0()}. Double-check the label.", "مجموع المغذيات يعادل نحو ${macroKcal.r0()} سعرة، لكن السعرات المكتوبة ${k.r0()}. راجع الملصق."))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(logNow, { logNow = it })
                Text(tr("Also add 1 serving to ${vm.meal.label.lowercase()} on ${fmtDay(vm.day)}", "أضف أيضًا حصة واحدة إلى ${vm.meal.label} يوم ${fmtDay(vm.day)}"))
            }
            Button(
                enabled = valid,
                onClick = {
                    vm.save(
                        CustomFoodInput(name.trim(), brand.trim().ifBlank { null }, sg!!, servingLabel.ifBlank { tr("1 serving", "حصة واحدة") }, k!!, pp, cc, ff, fiber.toDecimal() ?: 0.0, vm.barcode),
                        logNow,
                    ) { nav.popBackStack() }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(tr("Save", "حفظ")) }
        }
    }
    if (confirmDelete) ConfirmDialog(tr("Delete this food?", "حذف هذا الطعام؟"), tr("Entries you already logged keep their values.", "الإدخالات المسجّلة سابقًا تحتفظ بقيمها."), tr("Delete", "حذف"), { vm.delete { nav.popBackStack() } }, { confirmDelete = false }, destructive = true)
}

// ───────────────────────────── Saved meals ─────────────────────────────

@HiltViewModel
class SavedMealsViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val nutrition: NutritionService,
) : BaseViewModel() {
    val day = handle.day()
    val meal = handle.meal()
    val meals: StateFlow<List<SavedMealWithItems>?> = nutrition.savedMeals.state(null)
    fun log(id: String, onDone: () -> Unit) = launchSafe { nutrition.logSavedMeal(id, day, meal); onDone() }
    fun favorite(id: String) = launchSafe { nutrition.toggleSavedMealFavorite(id) }
    fun delete(id: String) = launchSafe { nutrition.deleteSavedMeal(id) }
}

@Composable
fun SavedMealsScreen(nav: NavController, vm: SavedMealsViewModel = hiltViewModel()) {
    val meals by vm.meals.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    var deleting by remember { mutableStateOf<SavedMealWithItems?>(null) }
    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = { ScreenTopBar(tr("Saved meals", "الوجبات المحفوظة"), onBack = { nav.popBackStack() }) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        val list = meals ?: run { LoadingBox(Modifier.padding(pad)); return@Scaffold }
        if (list.isEmpty()) {
            EmptyState(tr("No saved meals", "لا توجد وجبات محفوظة"), tr("Log a meal you eat often, then use \"Save as meal\" from its menu on the Nutrition screen.", "سجّل وجبة تأكلها كثيرًا، ثم استخدم \"احفظ كوجبة\" من قائمتها في شاشة التغذية."), Modifier.padding(pad))
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list.sortedByDescending { it.meal.isFavorite }, key = { it.meal.id }) { m ->
                val totals = m.items.map { it.food.forGrams(it.item.grams) }
                FitCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.meal.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                tr("${totals.sumOf { it.kcal }.r0()} kcal · P ${totals.sumOf { it.protein }.r0()} · C ${totals.sumOf { it.carbs }.r0()} · F ${totals.sumOf { it.fat }.r0()}", "${totals.sumOf { it.kcal }.r0()} سعرة · ب ${totals.sumOf { it.protein }.r0()} · ك ${totals.sumOf { it.carbs }.r0()} · د ${totals.sumOf { it.fat }.r0()}"),
                                style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted,
                            )
                        }
                        IconButton(onClick = { vm.favorite(m.meal.id) }) {
                            Icon(if (m.meal.isFavorite) Icons.Default.Star else Icons.Default.StarBorder, tr("Favorite", "مفضّل"), tint = if (m.meal.isFavorite) Fit.colors.accent else Fit.colors.muted)
                        }
                        IconButton(onClick = { deleting = m }) { Icon(Icons.Default.Delete, tr("Delete", "حذف")) }
                    }
                    m.items.forEach { Text("• ${it.food.name} – ${it.item.grams.r0()} g", style = MaterialTheme.typography.bodySmall) }
                    Button(onClick = { vm.log(m.meal.id) { nav.popBackStack() } }, modifier = Modifier.padding(top = 6.dp)) { Text(tr("Add to ${vm.meal.label}", "أضف إلى ${vm.meal.label}")) }
                }
            }
        }
    }
    deleting?.let { m -> ConfirmDialog(tr("Delete \"${m.meal.name}\"?", "حذف \"${m.meal.name}\"؟"), tr("Logged entries are not affected.", "الإدخالات المسجّلة لن تتأثر."), tr("Delete", "حذف"), { vm.delete(m.meal.id) }, { deleting = null }, destructive = true) }
}

// ───────────────────────────── Meal planner ─────────────────────────────

@HiltViewModel
class MealPlannerViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val nutrition: NutritionService,
) : BaseViewModel() {
    val day = handle.day()
    val plan: StateFlow<MealPlan?> = nutrition.mealPlan(day).state(null)

    fun generate(budget: Budget, maxMinutes: Int, available: String, excluded: String) = launchSafe(showBusy = true) {
        fun parse(s: String) = s.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        nutrition.generatePlan(day, budget, maxMinutes, parse(available), parse(excluded))
    }
    fun choose(slot: MealType, templateId: String) = launchSafe { nutrition.choosePlanMeal(day, slot, templateId) }
    fun log(slot: MealType) = launchSafe { nutrition.logPlanMeal(day, slot); say(tr("${slot.label} added to your log", "أُضيفت ${slot.label} إلى سجلّك")) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MealPlannerScreen(nav: NavController, vm: MealPlannerViewModel = hiltViewModel()) {
    val plan by vm.plan.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    var budget by rememberSaveable { mutableStateOf(Budget.MEDIUM) }
    var minutes by rememberSaveable { mutableStateOf(30) }
    var available by rememberSaveable { mutableStateOf("") }
    var excluded by rememberSaveable { mutableStateOf("") }
    var showOptions by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = { ScreenTopBar(tr("Meal plan · ${fmtDay(vm.day)}", "خطة الوجبات · ${fmtDay(vm.day)}"), onBack = { nav.popBackStack() }) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                FitCard {
                    Text(tr("Preferences", "التفضيلات"), style = MaterialTheme.typography.titleSmall)
                    Text(tr("Budget", "الميزانية"), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Budget.entries.forEach { b -> FilterChip(budget == b, { budget = b }, label = { Text(b.label) }) }
                    }
                    Text(tr("Max cooking time per meal", "أقصى وقت طبخ للوجبة"), style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(10, 20, 30, 60).forEach { m -> FilterChip(minutes == m, { minutes = m }, label = { Text(tr("$m min", "$m د")) }) }
                    }
                    TextButton(onClick = { showOptions = !showOptions }) { Text(if (showOptions) tr("Hide ingredients", "إخفاء المكوّنات") else tr("Ingredients you have / avoid", "المكوّنات المتوفرة / المستبعدة")) }
                    if (showOptions) {
                        OutlinedTextField(available, { available = it.take(400) }, label = { Text(tr("Prefer these foods (comma separated)", "فضّل هذه الأطعمة (افصل بفاصلة)")) }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(excluded, { excluded = it.take(400) }, label = { Text(tr("Avoid these foods", "تجنّب هذه الأطعمة")) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    }
                    Button(onClick = { vm.generate(budget, minutes, available, excluded) }, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(if (plan == null) tr("Generate plan", "أنشئ خطة") else tr("Generate a new plan", "أنشئ خطة جديدة"))
                    }
                }
            }
            val p = plan
            if (p == null) {
                item { InfoNote(tr("Plans are built from your calorie and protein targets and your dietary preference, using the food table in the app. Portions are scaled to fit, and every meal comes with alternatives.", "تُبنى الخطط من أهداف السعرات والبروتين وتفضيلك الغذائي، باستخدام جدول الأطعمة في التطبيق. تُضبط الكميات لتناسبك، ولكل وجبة بدائل.")) }
            } else {
                item {
                    FitCard {
                        Text(tr("Plan total: ${p.kcal.r0()} kcal · ${p.protein.r0()} g protein", "إجمالي الخطة: ${p.kcal.r0()} سعرة · ${p.protein.r0()} جم بروتين"), style = MaterialTheme.typography.titleSmall)
                        Text(tr("Target: ${p.targetKcal} kcal · ${p.targetProtein} g protein", "الهدف: ${p.targetKcal} سعرة · ${p.targetProtein} جم بروتين"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
                        p.notes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp)) }
                    }
                }
                items(p.slots, key = { it.slot.name }) { s ->
                    FitCard {
                        Text(s.slot.label, style = MaterialTheme.typography.labelLarge, color = Fit.colors.accent)
                        PlannedMealView(s.chosen)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                            Button(onClick = { vm.log(s.slot) }) { Text(tr("Log this meal", "سجّل هذه الوجبة")) }
                        }
                        if (s.alternatives.isNotEmpty()) {
                            HorizontalDivider(Modifier.padding(vertical = 8.dp))
                            Text(tr("Alternatives", "بدائل"), style = MaterialTheme.typography.labelMedium, color = Fit.colors.muted)
                            s.alternatives.forEach { alt ->
                                Row(Modifier.fillMaxWidth().clickable { vm.choose(s.slot, alt.templateId) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(alt.title, style = MaterialTheme.typography.bodyMedium)
                                        Text(tr("${alt.kcal.r0()} kcal · P ${alt.protein.r0()} g · ${alt.cookMinutes} min", "${alt.kcal.r0()} سعرة · ب ${alt.protein.r0()} جم · ${alt.cookMinutes} د"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
                                    }
                                    Text(tr("Swap", "استبدال"), color = Fit.colors.accent, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlannedMealView(m: PlannedMeal) {
    Text(m.title, style = MaterialTheme.typography.titleMedium)
    Text(tr("${m.kcal.r0()} kcal · P ${m.protein.r0()} · C ${m.items.sumOf { it.carbs }.r0()} · F ${m.items.sumOf { it.fat }.r0()} · ${m.cookMinutes} min", "${m.kcal.r0()} سعرة · ب ${m.protein.r0()} · ك ${m.items.sumOf { it.carbs }.r0()} · د ${m.items.sumOf { it.fat }.r0()} · ${m.cookMinutes} د"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
    m.items.forEach { Text("• ${it.food} – ${it.grams.r0()} g", style = MaterialTheme.typography.bodySmall) }
    if (m.method.isNotBlank()) Text(m.method, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
}

// ───────────────────────────── Photo estimate ─────────────────────────────

data class EditableEstimate(val source: FoodEstimate, val name: String, val grams: Double, val selected: Boolean = true) {
    private val f get() = if (source.grams > 0) grams / source.grams else 1.0
    fun scaled() = source.copy(name = name, grams = grams, calories = source.calories * f, proteinG = source.proteinG * f, carbsG = source.carbsG * f, fatG = source.fatG * f, fiberG = source.fiberG * f)
}

@HiltViewModel
class PhotoEstimateViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val coach: CoachService,
    private val nutrition: NutritionService,
) : BaseViewModel() {
    val day = handle.day()
    val meal = handle.meal()
    val photo = MutableStateFlow<Uri?>(null)
    val result = MutableStateFlow<PhotoEstimateResult?>(null)
    val items = mutableStateListOf<EditableEstimate>()
    val notes = MutableStateFlow("")

    fun estimate(note: String) = launchSafe(showBusy = true) {
        val uri = photo.value ?: return@launchSafe
        val r = coach.estimateMeal(uri, note)
        result.value = r
        if (r is PhotoEstimateResult.Ok) {
            items.clear(); items.addAll(r.items.map { EditableEstimate(it, it.name, it.grams) })
            notes.value = r.notes
        }
    }

    fun log(onDone: () -> Unit) = launchSafe {
        val chosen = items.filter { it.selected && it.grams > 0 }.map { it.scaled() }
        if (chosen.isEmpty()) { say(tr("Select at least one item", "اختر عنصرًا واحدًا على الأقل")); return@launchSafe }
        nutrition.logEstimates(day, meal, chosen)
        onDone()
    }
}

@Composable
fun PhotoEstimateScreen(nav: NavController, vm: PhotoEstimateViewModel = hiltViewModel()) {
    val photo by vm.photo.collectAsStateWithLifecycle()
    val result by vm.result.collectAsStateWithLifecycle()
    val notes by vm.notes.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    MessageEffect(vm, host)
    val context = LocalContext.current
    var note by rememberSaveable { mutableStateOf("") }
    var pendingCapture by rememberSaveable { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) { vm.photo.value = uri; vm.result.value = null } }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        pendingCapture?.let { if (ok) { vm.photo.value = Uri.parse(it); vm.result.value = null } }
    }
    fun capture() {
        val dir = File(context.cacheDir, "capture").apply { mkdirs() }
        val file = File(dir, "meal-${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        pendingCapture = uri.toString()
        camera.launch(uri)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(host) },
        topBar = { ScreenTopBar(tr("Meal photo estimate", "تقدير الوجبة من صورة"), onBack = { nav.popBackStack() }) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                InfoNote(tr("The photo is sent to your configured AI backend only when you tap Estimate, and only if you allowed meal photos in AI settings. Results are rough estimates: check portions before logging. Meal photos are not stored.", "لا تُرسل الصورة إلى خادم الذكاء الاصطناعي إلا عند الضغط على \"تقدير\"، وبشرط أن تكون سمحت بصور الوجبات في إعدادات الذكاء الاصطناعي. النتائج تقديرية تقريبية: راجع الكميات قبل التسجيل. صور الوجبات لا تُحفظ."))
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = ::capture) { Icon(Icons.Default.CameraAlt, null); Text(tr(" Take photo", " التقط صورة")) }
                    OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(tr("Choose photo", "اختر صورة")) }
                }
            }
            photo?.let { uri ->
                item {
                    AsyncImage(uri, null, Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(MaterialTheme.shapes.medium), contentScale = ContentScale.Crop)
                }
                item {
                    OutlinedTextField(note, { note = it.take(200) }, label = { Text(tr("Hint (optional, e.g. \"rice is about 1 cup\")", "ملاحظة (اختياري، مثلًا \"الرز حوالي كوب\")")) }, modifier = Modifier.fillMaxWidth())
                    Button(onClick = { vm.estimate(note) }, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(if (busy) tr("Estimating…", "جارٍ التقدير…") else tr("Estimate", "تقدير")) }
                }
            }
            when (val r = result) {
                PhotoEstimateResult.NeedsConsent -> item {
                    FitCard {
                        Text(tr("Permission needed", "مطلوب إذن"), style = MaterialTheme.typography.titleSmall)
                        Text(tr("Allow meal photos to be sent to the AI service in AI settings, or log the meal manually.", "اسمح بإرسال صور الوجبات لخدمة الذكاء الاصطناعي من الإعدادات، أو سجّل الوجبة يدويًا."), style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { nav.navigate(R0.SET_AI) }) { Text(tr("AI settings", "إعدادات الذكاء الاصطناعي")) }
                            TextButton(onClick = { nav.navigate(R0.foodSearch(vm.day, vm.meal.name)) }) { Text(tr("Log manually", "سجّل يدويًا")) }
                        }
                    }
                }
                is PhotoEstimateResult.Failed -> item { FitCard { Text(r.message, color = Fit.colors.bad) } }
                is PhotoEstimateResult.Ok -> {
                    item { SectionHeader(tr("Estimated items", "العناصر المقدَّرة")) }
                    if (notes.isNotBlank()) item { Text(notes, style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted) }
                    items(vm.items.size) { i -> EstimateRow(vm.items[i]) { vm.items[i] = it } }
                    item {
                        val sel = vm.items.filter { it.selected }.map { it.scaled() }
                        Text(tr("Selected: ${sel.sumOf { it.calories }.r0()} kcal · P ${sel.sumOf { it.proteinG }.r0()} g", "المحدد: ${sel.sumOf { it.calories }.r0()} سعرة · ب ${sel.sumOf { it.proteinG }.r0()} جم"), style = MaterialTheme.typography.titleSmall)
                        Button(onClick = { vm.log { nav.popBackStack() } }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(tr("Add to ${vm.meal.label} as estimates", "أضف إلى ${vm.meal.label} كقيم تقديرية")) }
                    }
                }
                null -> {}
            }
        }
    }
}

@Composable
private fun EstimateRow(e: EditableEstimate, onChange: (EditableEstimate) -> Unit) {
    var grams by remember(e.source) { mutableStateOf(e.grams.r0()) }
    val s = e.scaled()
    FitCard(padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(e.selected, { onChange(e.copy(selected = it)) })
            OutlinedTextField(e.name, { onChange(e.copy(name = it.take(60))) }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            NumberField(grams, { grams = it; it.toDecimal()?.let { g -> onChange(e.copy(grams = g)) } }, tr("Grams", "جرام"), suffix = "g", modifier = Modifier.width(140.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(tr("${s.calories.r0()} kcal · P ${s.proteinG.r0()} · C ${s.carbsG.r0()} · F ${s.fatG.r0()}", "${s.calories.r0()} سعرة · ب ${s.proteinG.r0()} · ك ${s.carbsG.r0()} · د ${s.fatG.r0()}"), style = MaterialTheme.typography.bodySmall)
                Pill(tr("Estimate · ${e.source.confidence} confidence", "تقديري · الثقة: ${e.source.confidence}"), Fit.colors.warn)
            }
        }
    }
}
