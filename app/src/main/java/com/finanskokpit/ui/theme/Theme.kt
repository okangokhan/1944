package com.finanskokpit.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object K {
    // Açık, modern palet (yumuşak gri-mavi zemin, beyaz kartlar, canlı vurgu renkleri)
    val Canvas = Color(0xFFF4F6FB)
    val Surface = Color(0xFFFFFFFF)
    val Raised = Color(0xFFEEF1F7)
    val Border = Color(0xFFE2E7F0)
    val Text = Color(0xFF0F172A)
    val Muted = Color(0xFF64748B)
    val Green = Color(0xFF059669)
    val Red = Color(0xFFE11D48)
    val Amber = Color(0xFFD97706)
    val Indigo = Color(0xFF4F46E5)
    val Violet = Color(0xFF7C3AED)

    fun tint(c: Color) = c.copy(alpha = 0.10f)
}

private val scheme = lightColorScheme(
    primary = K.Indigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = K.Violet,
    onSecondary = Color.White,
    tertiary = K.Green,
    background = K.Canvas,
    onBackground = K.Text,
    surface = K.Surface,
    onSurface = K.Text,
    surfaceVariant = K.Raised,
    onSurfaceVariant = K.Muted,
    surfaceContainer = K.Surface,
    surfaceContainerHigh = K.Surface,
    surfaceContainerHighest = K.Raised,
    surfaceContainerLow = K.Surface,
    surfaceContainerLowest = K.Surface,
    inverseSurface = Color(0xFF1E293B),
    inverseOnSurface = Color(0xFFF8FAFC),
    outline = Color(0xFFCBD3E1),
    outlineVariant = K.Border,
    error = K.Red,
    onError = Color.White,
)

private val tnum = "tnum"

private val typography = Typography(
    displaySmall = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = tnum),
    headlineSmall = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = tnum),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = tnum),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = tnum),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = tnum),
    bodyLarge = TextStyle(fontSize = 16.sp, fontFeatureSettings = tnum),
    bodyMedium = TextStyle(fontSize = 14.sp, fontFeatureSettings = tnum),
    bodySmall = TextStyle(fontSize = 12.sp, fontFeatureSettings = tnum),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = tnum),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = tnum),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = tnum),
)

@Composable
fun KokpitTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
