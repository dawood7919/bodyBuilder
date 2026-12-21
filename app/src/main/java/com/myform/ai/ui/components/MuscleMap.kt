package com.myform.ai.ui.components

import com.myform.ai.domain.i18n.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.myform.ai.domain.model.MuscleGroup
import com.myform.ai.ui.theme.Fit

/**
 * Original, schematic anatomy diagram (front and back views) that highlights the primary muscle in
 * the accent colour and secondary muscles at lower intensity. Drawn in a 100 × 220 unit space per view.
 */
@Composable
fun MuscleMap(primary: MuscleGroup, secondary: List<MuscleGroup>, modifier: Modifier = Modifier) {
    val accent = Fit.colors.accent
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    val outline = MaterialTheme.colorScheme.outline
    val sec = accent.copy(alpha = 0.45f)
    fun color(m: MuscleGroup) = when {
        primary == MuscleGroup.FULL_BODY -> sec
        m == primary -> accent
        m in secondary -> sec
        else -> base
    }
    val desc = tr("Target: ${primary.label}", "العضلة المستهدفة: ${primary.label}") + if (secondary.isNotEmpty()) tr(". Secondary: ${secondary.joinToString { it.label }}", ". العضلات المساعدة: ${secondary.joinToString("، ") { it.label }}") else ""
    Column(modifier.semantics { contentDescription = desc }) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            BodyView(tr("Front", "أمام"), Modifier.weight(1f), outline) { front(::color) }
            BodyView(tr("Back", "خلف"), Modifier.weight(1f), outline) { back(::color) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Legend(accent, tr("Primary", "أساسية"))
            Spacer(Modifier.width(16.dp))
            Legend(sec, tr("Secondary", "مساعدة"))
        }
    }
}

@Composable
private fun Legend(c: Color, label: String) {
    Canvas(Modifier.size(10.dp)) { drawCircle(c) }
    Spacer(Modifier.width(6.dp))
    Text(label, style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
}

@Composable
private fun BodyView(title: String, modifier: Modifier, outline: Color, draw: Painter.() -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.fillMaxWidth(0.8f).aspectRatio(100f / 220f)) {
            Painter(this, size.width / 100f, outline).apply { silhouette(); draw() }
        }
        Text(title, style = MaterialTheme.typography.labelSmall, color = Fit.colors.muted)
    }
}

private class Painter(val ds: DrawScope, val k: Float, val outline: Color) {
    fun r(x: Float, y: Float, w: Float, h: Float, c: Color, radius: Float = 6f) =
        ds.drawRoundRect(c, Offset(x * k, y * k), Size(w * k, h * k), CornerRadius(radius * k))

    fun oval(x: Float, y: Float, w: Float, h: Float, c: Color) = ds.drawOval(c, Offset(x * k, y * k), Size(w * k, h * k))

    /** Mirrored pair around the vertical centre line (x = 50). */
    fun pair(x: Float, y: Float, w: Float, h: Float, c: Color, radius: Float = 6f) {
        r(x, y, w, h, c, radius); r(100 - x - w, y, w, h, c, radius)
    }

    fun silhouette() {
        val c = outline.copy(alpha = 0.35f)
        oval(40f, 2f, 20f, 24f, c)                // head
        r(45f, 24f, 10f, 8f, c, 2f)               // neck
        r(26f, 30f, 48f, 70f, c, 14f)             // torso
        pair(12f, 34f, 14f, 66f, c, 7f)           // upper + lower arms
        pair(8f, 100f, 12f, 14f, c, 6f)           // hands
        r(28f, 96f, 44f, 26f, c, 10f)             // hips
        pair(28f, 118f, 21f, 96f, c, 9f)          // legs
    }

    fun front(col: (MuscleGroup) -> Color) {
        pair(18f, 32f, 14f, 14f, col(MuscleGroup.SHOULDERS), 7f)     // front delts
        pair(31f, 36f, 18f, 16f, col(MuscleGroup.CHEST), 7f)         // pecs
        pair(14f, 47f, 10f, 20f, col(MuscleGroup.BICEPS), 5f)        // biceps
        pair(11f, 69f, 10f, 26f, col(MuscleGroup.FOREARMS), 5f)      // forearms
        for (i in 0 until 3) pair(40f, 55f + i * 11f, 9f, 9f, col(MuscleGroup.ABDOMINALS), 3f)  // abs
        pair(31f, 56f, 8f, 30f, col(MuscleGroup.ABDOMINALS).copy(alpha = col(MuscleGroup.ABDOMINALS).alpha * 0.7f), 4f) // obliques
        pair(29f, 104f, 9f, 12f, col(MuscleGroup.GLUTES).copy(alpha = col(MuscleGroup.GLUTES).alpha * 0.6f), 4f) // hip flexors/adductors
        pair(29f, 120f, 19f, 44f, col(MuscleGroup.QUADRICEPS), 9f)   // quads
        pair(31f, 172f, 14f, 32f, col(MuscleGroup.CALVES), 7f)       // shins/calves front
        r(44f, 26f, 12f, 5f, col(MuscleGroup.TRAPS), 2f)             // upper trap seen from front
    }

    fun back(col: (MuscleGroup) -> Color) {
        val traps = col(MuscleGroup.TRAPS)
        r(36f, 28f, 28f, 16f, traps, 8f)                             // upper/mid traps
        pair(18f, 32f, 14f, 13f, col(MuscleGroup.SHOULDERS), 7f)     // rear delts
        pair(28f, 44f, 20f, 30f, col(MuscleGroup.BACK), 9f)          // lats
        r(42f, 44f, 16f, 22f, col(MuscleGroup.BACK), 5f)             // rhomboids / mid back
        r(38f, 74f, 24f, 22f, col(MuscleGroup.LOWER_BACK), 6f)       // erectors
        pair(14f, 46f, 10f, 22f, col(MuscleGroup.TRICEPS), 5f)       // triceps
        pair(11f, 69f, 10f, 26f, col(MuscleGroup.FOREARMS), 5f)      // forearms
        pair(29f, 98f, 20f, 22f, col(MuscleGroup.GLUTES), 10f)       // glutes
        pair(29f, 122f, 19f, 44f, col(MuscleGroup.HAMSTRINGS), 9f)   // hamstrings
        pair(30f, 170f, 16f, 30f, col(MuscleGroup.CALVES), 8f)       // calves
    }
}
