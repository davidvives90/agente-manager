package com.agentemanager.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Paleta: pizarra para superficies, esmeralda para dinero/éxito, ámbar y rojo para tensión/crisis. */
object Palette {
    val Background = Color(0xFF0B1220)
    val Surface = Color(0xFF111A2E)
    val SurfaceHigh = Color(0xFF1A2540)
    val Outline = Color(0xFF2A3655)
    val Slate = Color(0xFF94A3B8)
    val TextPrimary = Color(0xFFE2E8F0)
    val TextMuted = Color(0xFF7C8BA5)
    val Emerald = Color(0xFF10B981)
    val EmeraldDark = Color(0xFF065F46)
    val Amber = Color(0xFFF59E0B)
    val Red = Color(0xFFEF4444)
    val Blue = Color(0xFF60A5FA)
    val Violet = Color(0xFFA78BFA)
}

private val scheme = darkColorScheme(
    primary = Palette.Emerald,
    onPrimary = Color(0xFF02140D),
    secondary = Palette.Slate,
    tertiary = Palette.Amber,
    error = Palette.Red,
    background = Palette.Background,
    onBackground = Palette.TextPrimary,
    surface = Palette.Surface,
    onSurface = Palette.TextPrimary,
    surfaceVariant = Palette.SurfaceHigh,
    onSurfaceVariant = Palette.TextMuted,
    outline = Palette.Outline,
    surfaceContainer = Palette.Surface,
    surfaceContainerHigh = Palette.SurfaceHigh,
)

private val typography = Typography(
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.6.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, fontSize = 12.sp),
)

@Composable
fun AgenteTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
