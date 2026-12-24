package com.mangalens.offline.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object MangaColors {
    val InkBg = Color(0xFF0B0E14)
    val SurfaceCard = Color(0xFF131823)
    val SurfaceElevated = Color(0xFF1B2232)
    val Border = Color(0xFF263044)
    val TextPrimary = Color(0xFFF4F7FB)
    val TextSecondary = Color(0xFF94A3B8)
    val CyanPrimary = Color(0xFF38BDF8)
    val IndigoAccent = Color(0xFF818CF8)
    val EmeraldReady = Color(0xFF10B981)
    val AmberSfx = Color(0xFFF59E0B)
    val RoseError = Color(0xFFF43F5E)
}

private val DarkColorScheme = darkColorScheme(
    primary = MangaColors.CyanPrimary,
    onPrimary = Color(0xFF062030),
    secondary = MangaColors.IndigoAccent,
    onSecondary = Color(0xFF0E1324),
    tertiary = MangaColors.EmeraldReady,
    background = MangaColors.InkBg,
    onBackground = MangaColors.TextPrimary,
    surface = MangaColors.SurfaceCard,
    onSurface = MangaColors.TextPrimary,
    surfaceVariant = MangaColors.SurfaceElevated,
    onSurfaceVariant = MangaColors.TextSecondary,
    outline = MangaColors.Border,
    error = MangaColors.RoseError
)

private val AppTypography = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp),
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 25.sp),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 17.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp)
)

@Composable
fun MangaLensTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = AppTypography,
        content = content
    )
}
