package com.myform.ai.ui.components

import com.myform.ai.domain.i18n.normalizeDigits
import com.myform.ai.domain.i18n.tr
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.myform.ai.ui.theme.Fit
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

// ───────────────────────────── Layout ─────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenTopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Back", "رجوع")) }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

@Composable
fun FitCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth().let { if (onClick != null) it.clip(MaterialTheme.shapes.medium).clickable(onClick = onClick) else it },
        shape = MaterialTheme.shapes.medium,
        color = Fit.colors.card,
    ) {
        Column(Modifier.padding(padding), content = content)
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
fun StatValue(value: String, label: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface, unit: String? = null) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = color)
            if (unit != null) Text(" $unit", style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted, modifier = Modifier.padding(bottom = 4.dp))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = Fit.colors.muted)
    }
}

@Composable
fun Pill(text: String, color: Color = Fit.colors.accent, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp),
    ) { Text(text, color = color, style = MaterialTheme.typography.labelMedium) }
}

@Composable
fun InfoNote(text: String, modifier: Modifier = Modifier, icon: ImageVector = Icons.Default.Info) {
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, null, tint = Fit.colors.muted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Fit.colors.muted, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(16.dp)); action() }
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator() }
}

// ───────────────────────────── Inputs ─────────────────────────────

/** Decimal text field that reports a parsed value (or null when empty / invalid). */
@Composable
fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    suffix: String? = null,
    decimal: Boolean = true,
    isError: Boolean = false,
    supporting: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            // Arabic keyboards type Arabic-Indic digits and "٫"; store plain ASCII digits.
            val v = raw.normalizeDigits()
            if (v.isEmpty() || v.matches(if (decimal) Regex("^\\d{0,4}([.,]\\d{0,2})?$") else Regex("^\\d{0,6}$"))) onValueChange(v)
        },
        label = { Text(label) },
        suffix = suffix?.let { { Text(it) } },
        singleLine = true,
        isError = isError,
        supportingText = supporting?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        modifier = modifier,
    )
}

/** Unit labels in the current language. */
val KG: String get() = tr("kg", "كجم")
val CM: String get() = tr("cm", "سم")
val KCAL: String get() = tr("kcal", "سعرة")
val G: String get() = tr("g", "جم")

fun String.toDecimal(): Double? = normalizeDigits().replace(',', '.').toDoubleOrNull()

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirm, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "إلغاء")) } },
    )
}

/** 1–5 tap scale used for energy, soreness and difficulty. */
@Composable
fun ScaleSelector(value: Int?, onChange: (Int?) -> Unit, labels: Pair<String, String>, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in 1..5) {
                val sel = value == i
                Box(
                    Modifier.size(44.dp).clip(CircleShape)
                        .background(if (sel) Fit.colors.accent else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { onChange(if (sel) null else i) },
                    contentAlignment = Alignment.Center,
                ) { Text("$i", color = if (sel) Color.Black else MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold) }
            }
        }
        Row(Modifier.padding(top = 4.dp).width(260.dp)) {
            Text(labels.first, style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted, modifier = Modifier.weight(1f))
            Text(labels.second, style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
        }
    }
}

// ───────────────────────────── Progress visuals ─────────────────────────────

@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 120.dp,
    stroke: Dp = 12.dp,
    color: Color = Fit.colors.accent,
    track: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    content: @Composable () -> Unit = {},
) {
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), tween(900), label = "ring")
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val arc = Size(this.size.width - s, this.size.height - s)
            drawArc(track, -90f, 360f, false, Offset(s / 2, s / 2), arc, style = Stroke(s, cap = StrokeCap.Round))
            drawArc(color, -90f, 360f * animated, false, Offset(s / 2, s / 2), arc, style = Stroke(s, cap = StrokeCap.Round))
            if (progress > 1f) {
                // Over target: a thin outer marker makes it visible without alarming red.
                drawArc(color.copy(alpha = 0.5f), -90f, 360f * ((progress - 1f).coerceAtMost(1f)), false, Offset(s / 2, s / 2), arc, style = Stroke(s / 3, cap = StrokeCap.Round))
            }
        }
        content()
    }
}

@Composable
fun MacroBar(label: String, eaten: Double, target: Int, color: Color, modifier: Modifier = Modifier, unit: String = "g") {
    val p = if (target > 0) (eaten / target).toFloat() else 0f
    val animated by animateFloatAsState(p.coerceIn(0f, 1f), tween(700), label = "bar")
    Column(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Fit.colors.muted, modifier = Modifier.weight(1f))
            Text("${eaten.roundToInt()}", style = MaterialTheme.typography.labelLarge)
            Text(" / $target$unit", style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            Box(Modifier.fillMaxWidth(animated).height(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
        }
        val left = target - eaten
        Text(
            if (left >= 0) tr("${left.roundToInt()}$unit left", "متبقي ${left.roundToInt()}$unit") else tr("${(-left).roundToInt()}$unit over", "زيادة ${(-left).roundToInt()}$unit"),
            style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted, modifier = Modifier.padding(top = 2.dp),
        )
    }
}

// ───────────────────────────── Charts ─────────────────────────────

data class ChartPoint(val x: Long, val y: Double)

data class ChartSeries(val points: List<ChartPoint>, val color: Color, val showDots: Boolean = true, val fill: Boolean = false, val width: Dp = 2.5.dp)

/** Simple time-series chart: x = epoch day, y auto-scaled with padding. Tap a point to read its value. */
@Composable
fun LineChart(
    series: List<ChartSeries>,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    yFormat: (Double) -> String = { "%.1f".format(it) },
    xFormat: (Long) -> String = { LocalDate.ofEpochDay(it).format(DateTimeFormatter.ofPattern("d MMM")) },
) {
    val all = series.flatMap { it.points }
    if (all.size < 2) {
        Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
            Text(tr("Add at least two entries to see a chart", "أضف قراءتين على الأقل لعرض الرسم البياني"), style = MaterialTheme.typography.bodySmall, color = Fit.colors.muted)
        }
        return
    }
    val minX = all.minOf { it.x }; val maxX = all.maxOf { it.x }.let { if (it == minX) minX + 1 else it }
    val rawMinY = all.minOf { it.y }; val rawMaxY = all.maxOf { it.y }
    val pad = ((rawMaxY - rawMinY) * 0.12).coerceAtLeast(0.5)
    val minY = rawMinY - pad; val maxY = rawMaxY + pad
    val grid = MaterialTheme.colorScheme.outlineVariant
    var selected by remember(series) { mutableStateOf<ChartPoint?>(null) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            Text(yFormat(rawMaxY), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted, modifier = Modifier.weight(1f))
            selected?.let { Text("${xFormat(it.x)}: ${yFormat(it.y)}", style = MaterialTheme.typography.labelMedium, color = Fit.colors.accent) }
        }
        Canvas(
            Modifier.fillMaxWidth().height(height).padding(vertical = 6.dp)
                .pointerInput(series) {
                    detectTapGestures { o ->
                        val fx = (o.x / size.width).coerceIn(0f, 1f)
                        val target = minX + ((maxX - minX) * fx)
                        selected = all.minByOrNull { kotlin.math.abs(it.x - target) }
                    }
                },
        ) {
            val w = size.width; val h = size.height
            fun px(x: Long) = ((x - minX).toFloat() / (maxX - minX)) * w
            fun py(y: Double) = h - ((y - minY) / (maxY - minY)).toFloat() * h
            for (i in 0..3) { val y = h * i / 3f; drawLine(grid, Offset(0f, y), Offset(w, y), strokeWidth = 1f) }
            for (s in series) {
                if (s.points.isEmpty()) continue
                val sorted = s.points.sortedBy { it.x }
                val path = Path().apply { sorted.forEachIndexed { i, p -> if (i == 0) moveTo(px(p.x), py(p.y)) else lineTo(px(p.x), py(p.y)) } }
                if (s.fill && sorted.size > 1) {
                    val fillPath = Path().apply { addPath(path); lineTo(px(sorted.last().x), h); lineTo(px(sorted.first().x), h); close() }
                    drawPath(fillPath, Brush.verticalGradient(listOf(s.color.copy(alpha = 0.25f), Color.Transparent)))
                }
                drawPath(path, s.color, style = Stroke(s.width.toPx(), cap = StrokeCap.Round))
                if (s.showDots) sorted.forEach { drawCircle(s.color, 3.dp.toPx(), Offset(px(it.x), py(it.y))) }
            }
            selected?.let { drawCircle(Color.White, 5.dp.toPx(), Offset(px(it.x), py(it.y)), style = Stroke(2.dp.toPx())) }
        }
        Row(Modifier.fillMaxWidth()) {
            Text(xFormat(minX), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted, modifier = Modifier.weight(1f))
            Text(yFormat(rawMinY) + tr(" min", " د"), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            Text(xFormat(all.maxOf { it.x }), style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
        }
    }
}

data class BarValue(val label: String, val value: Double, val color: Color? = null)

/** Vertical bars with optional target line (e.g. sessions per week vs plan). */
@Composable
fun BarChart(values: List<BarValue>, modifier: Modifier = Modifier, height: Dp = 140.dp, target: Double? = null, barColor: Color = Fit.colors.accent) {
    val max = (values.maxOfOrNull { it.value } ?: 0.0).coerceAtLeast(target ?: 0.0).coerceAtLeast(1.0)
    val targetColor = Fit.colors.muted
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val n = values.size.coerceAtLeast(1)
            val slot = size.width / n
            val bw = slot * 0.6f
            values.forEachIndexed { i, v ->
                val x = i * slot + (slot - bw) / 2
                drawRoundRect(track, Offset(x, 0f), Size(bw, size.height), androidx.compose.ui.geometry.CornerRadius(6f))
                val bh = (v.value / max).toFloat() * size.height
                drawRoundRect(v.color ?: barColor, Offset(x, size.height - bh), Size(bw, bh), androidx.compose.ui.geometry.CornerRadius(6f))
            }
            target?.let {
                val y = size.height - (it / max).toFloat() * size.height
                drawLine(targetColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 2f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            values.forEach { Text(it.label, style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1) }
        }
    }
}

// ───────────────────────────── Formatting ─────────────────────────────

fun fmtKg(v: Double?): String = when {
    v == null -> "—"
    v % 1.0 == 0.0 -> v.toInt().toString()
    else -> "%.1f".format(v)
}

fun fmtDay(epochDay: Long, pattern: String = "EEE d MMM"): String = LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofPattern(pattern))

fun relativeDay(epochDay: Long, today: Long): String = when (today - epochDay) {
    0L -> tr("Today", "اليوم")
    1L -> tr("Yesterday", "أمس")
    -1L -> tr("Tomorrow", "غدًا")
    in 2..6 -> tr("${today - epochDay} days ago", "قبل ${today - epochDay} أيام")
    else -> fmtDay(epochDay)
}
