package com.finanskokpit.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object K {
    val Canvas = Color(0xFF0B0F19)
    val Surface = Color(0xFF131A2A)
    val Raised = Color(0xFF1C2538)
    val Border = Color(0xFF263248)
    val Text = Color(0xFFF8FAFC)
    val Muted = Color(0xFF94A3B8)
    val Green = Color(0xFF10B981)
    val Red = Color(0xFFF43F5E)
    val Amber = Color(0xFFF59E0B)
    val Indigo = Color(0xFF6366F1)
    val Violet = Color(0xFF8B5CF6)

    fun tint(c: Color) = c.copy(alpha = 0.12f)
}

private val scheme = darkColorScheme(
    primary = K.Indigo,
    onPrimary = Color.White,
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
    surfaceContainerHigh = K.Raised,
    surfaceContainerHighest = K.Raised,
    surfaceContainerLow = K.Surface,
    outline = K.Border,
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
