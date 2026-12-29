package com.floralis.app.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Extra semantic colours the Material scheme has no slot for. */
data class FloralisColors(
    val periodActual: Color,
    val periodPredicted: Color,
    val ovulation: Color,
    /** Small marker for days in the estimated potentially-fertile window. */
    val fertileMark: Color,
    val gradientTop: Color,
    val gradientBottom: Color,
    val card: Color,
)

/** Floralis has a single theme: Blush Pink, matching the logo (soft pink with a purple accent). */
private val Plum = Color(0xFF4A2640)
private val Purple = Color(0xFF9060C0)

private val BlushScheme = lightColorScheme(
    primary = Color(0xFFC2506E), onPrimary = Color.White,
    primaryContainer = Color(0xFFF8D7E1), onPrimaryContainer = Plum,
    secondary = Color(0xFFE3D7F5), onSecondary = Plum,
    secondaryContainer = Color(0xFFF6E3EA), onSecondaryContainer = Plum,
    tertiary = Purple,
    background = Color(0xFFFBF7F5), onBackground = Plum,
    surface = Color(0xFFFFF1F5), onSurface = Plum,
    surfaceVariant = Color(0xFFF6E3EA), onSurfaceVariant = Color(0xFF6B4A62),
    outline = Color(0xFFD9BFC9),
)

val BlushColors = FloralisColors(
    periodActual = Color(0xFFC2506E), periodPredicted = Color(0xFFF6D3DE), ovulation = Purple,
    fertileMark = Color(0xFFE8943A),
    gradientTop = Color(0xFFFFE9EF), gradientBottom = Color(0xFFFBF7F5), card = Color.White,
)

val LocalFloralisColors = staticCompositionLocalOf { BlushColors }

private val Serif = FontFamily.Serif

val FloralisTypography = Typography(
    displayLarge = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Medium, fontSize = 40.sp, lineHeight = 46.sp),
    headlineLarge = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Medium, fontSize = 30.sp, lineHeight = 36.sp),
    headlineMedium = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Medium, fontSize = 26.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp),
)

@Composable
fun FloralisAppTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFloralisColors provides BlushColors) {
        MaterialTheme(colorScheme = BlushScheme, typography = FloralisTypography, content = content)
    }
}
