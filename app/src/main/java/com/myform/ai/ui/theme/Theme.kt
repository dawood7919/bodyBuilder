package com.myform.ai.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myform.ai.data.prefs.ThemeMode

/** Semantic colours used by charts and nutrition widgets, identical in both themes for recognisability. */
@Immutable
data class FitColors(
    val accent: Color,
    val protein: Color,
    val carbs: Color,
    val fat: Color,
    val water: Color,
    val good: Color,
    val warn: Color,
    val bad: Color,
    val card: Color,
    val cardHigh: Color,
    val muted: Color,
)

private val DarkFit = FitColors(
    accent = Color(0xFFC6F432), protein = Color(0xFF4FC3F7), carbs = Color(0xFFFFB74D), fat = Color(0xFFF06292),
    water = Color(0xFF64B5F6), good = Color(0xFF66BB6A), warn = Color(0xFFFFCA28), bad = Color(0xFFEF5350),
    card = Color(0xFF1E2128), cardHigh = Color(0xFF262A33), muted = Color(0xFF9AA0AA),
)

private val LightFit = DarkFit.copy(
    accent = Color(0xFF5E8C00), card = Color(0xFFFFFFFF), cardHigh = Color(0xFFF0F2F5), muted = Color(0xFF5F6670),
    protein = Color(0xFF0288D1), carbs = Color(0xFFEF8F00), fat = Color(0xFFD81B60), water = Color(0xFF1E88E5),
)

val LocalFit = staticCompositionLocalOf { DarkFit }

private val Dark = darkColorScheme(
    primary = Color(0xFFC6F432), onPrimary = Color(0xFF0E0F12),
    secondary = Color(0xFF4FC3F7), onSecondary = Color(0xFF0E0F12),
    tertiary = Color(0xFFFFB74D),
    background = Color(0xFF0E0F12), onBackground = Color(0xFFECEEF1),
    surface = Color(0xFF16181D), onSurface = Color(0xFFECEEF1),
    surfaceVariant = Color(0xFF1E2128), onSurfaceVariant = Color(0xFFB4BAC4),
    surfaceContainer = Color(0xFF1A1C22), surfaceContainerHigh = Color(0xFF22252D), surfaceContainerHighest = Color(0xFF2A2E37),
    surfaceContainerLow = Color(0xFF14161A), surfaceContainerLowest = Color(0xFF0B0C0F),
    outline = Color(0xFF3A3F4A), outlineVariant = Color(0xFF2A2E37),
    error = Color(0xFFEF5350), primaryContainer = Color(0xFF34401A), onPrimaryContainer = Color(0xFFE4FF9A),
    secondaryContainer = Color(0xFF15333F), onSecondaryContainer = Color(0xFFBDEBFF),
)

private val Light = lightColorScheme(
    primary = Color(0xFF4C7300), onPrimary = Color.White,
    secondary = Color(0xFF0277BD), tertiary = Color(0xFFEF8F00),
    background = Color(0xFFF6F7F9), surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFEEF0F3),
    primaryContainer = Color(0xFFD9F59A), onPrimaryContainer = Color(0xFF1B2B00),
)

private val Display = FontFamily.Default

val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 48.sp, lineHeight = 52.sp, letterSpacing = (-1).sp),
    displayMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
    displaySmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.5.sp),
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun MyFormTheme(mode: ThemeMode = ThemeMode.DARK, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    CompositionLocalProvider(LocalFit provides if (dark) DarkFit else LightFit) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = AppTypography, shapes = AppShapes, content = content)
    }
}

object Fit {
    val colors: FitColors @Composable get() = LocalFit.current
}
