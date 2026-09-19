package com.perf.ui.desktop.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Tokens from docs/DESIGN.md: light theme, indigo seed #4355B9.
object PerfColors {
    val primary = Color(0xFF4355B9)
    val onPrimary = Color(0xFFFFFFFF)
    val primaryContainer = Color(0xFFDEE0FF)
    val onPrimaryContainer = Color(0xFF00105C)
    val secondaryContainer = Color(0xFFDDE1F9)
    val onSecondaryContainer = Color(0xFF171B2C)
    val tertiary = Color(0xFFB8562C)
    val tertiaryContainer = Color(0xFFFFDBCE)
    val onTertiaryContainer = Color(0xFF4D1E07)
    val surface = Color(0xFFFCF8FF)
    val surfaceContainerLow = Color(0xFFF6F2FA)
    val surfaceContainer = Color(0xFFF0ECF4)
    val surfaceContainerHigh = Color(0xFFEAE7EF)
    val onSurface = Color(0xFF1B1B21)
    val onSurfaceVariant = Color(0xFF45464F)
    val outline = Color(0xFF767680)
    val outlineVariant = Color(0xFFC6C5D0)
    val error = Color(0xFFBA1A1A)
    val successContainer = Color(0xFFC8E6C9)
    val onSuccessContainer = Color(0xFF1B5E20)
}

data class ExtendedColors(val successContainer: Color, val onSuccessContainer: Color)

val LocalExtendedColors = staticCompositionLocalOf { ExtendedColors(PerfColors.successContainer, PerfColors.onSuccessContainer) }

val MaterialTheme.extended: ExtendedColors
    @Composable @ReadOnlyComposable get() = LocalExtendedColors.current

object PerfSpacing {
    val content = 32.dp
    val card = 20.dp
    val gap = 16.dp
    val tableGap = 12.dp
    val rail = 80.dp
}

private val perfTypography = Typography(
    headlineSmall = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Medium, lineHeight = 36.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Medium, lineHeight = 40.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp),
    labelSmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp),
)

private val perfShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun PerfTheme(content: @Composable () -> Unit) {
    val scheme = lightColorScheme(
        primary = PerfColors.primary,
        onPrimary = PerfColors.onPrimary,
        primaryContainer = PerfColors.primaryContainer,
        onPrimaryContainer = PerfColors.onPrimaryContainer,
        secondaryContainer = PerfColors.secondaryContainer,
        onSecondaryContainer = PerfColors.onSecondaryContainer,
        tertiary = PerfColors.tertiary,
        tertiaryContainer = PerfColors.tertiaryContainer,
        onTertiaryContainer = PerfColors.onTertiaryContainer,
        surface = PerfColors.surface,
        background = PerfColors.surface,
        surfaceContainerLow = PerfColors.surfaceContainerLow,
        surfaceContainer = PerfColors.surfaceContainer,
        surfaceContainerHigh = PerfColors.surfaceContainerHigh,
        onSurface = PerfColors.onSurface,
        onSurfaceVariant = PerfColors.onSurfaceVariant,
        outline = PerfColors.outline,
        outlineVariant = PerfColors.outlineVariant,
        error = PerfColors.error,
    )
    MaterialTheme(colorScheme = scheme, typography = perfTypography, shapes = perfShapes) {
        CompositionLocalProvider(LocalExtendedColors provides ExtendedColors(PerfColors.successContainer, PerfColors.onSuccessContainer), content = content)
    }
}
