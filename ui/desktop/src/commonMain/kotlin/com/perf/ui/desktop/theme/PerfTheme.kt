package com.perf.ui.desktop.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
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
import com.perf.domain.model.Appearance

// Light tokens from docs/DESIGN.md: Material 3, indigo seed #4355B9, custom orange tertiary.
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

// Dark tokens from the same seed with the Material 3 dark tone rules: accents at tone 80 over
// containers at tone 30 (desaturated, less glare), neutral surfaces from tone 4 to 24 with no
// pure black, text at tone 90, outlines at tones 60 and 30. Tertiary comes from the design's
// orange palette and success from the green one, with the same tone rules.
object PerfDarkColors {
    val primary = Color(0xFFBAC3FF)
    val onPrimary = Color(0xFF08218A)
    val primaryContainer = Color(0xFF293CA0)
    val onPrimaryContainer = Color(0xFFDEE0FF)
    val secondary = Color(0xFFC3C5DD)
    val onSecondary = Color(0xFF2D2F42)
    val secondaryContainer = Color(0xFF434659)
    val onSecondaryContainer = Color(0xFFE0E1F9)
    val tertiary = Color(0xFFFFB599)
    val onTertiary = Color(0xFF5A1C00)
    val tertiaryContainer = Color(0xFF7E2C03)
    val onTertiaryContainer = Color(0xFFFFDBCE)
    val error = Color(0xFFFFB4AB)
    val onError = Color(0xFF690005)
    val errorContainer = Color(0xFF93000A)
    val onErrorContainer = Color(0xFFFFDAD6)
    val surface = Color(0xFF131316)
    val surfaceDim = Color(0xFF131316)
    val surfaceBright = Color(0xFF39393C)
    val surfaceContainerLowest = Color(0xFF0E0E11)
    val surfaceContainerLow = Color(0xFF1B1B1F)
    val surfaceContainer = Color(0xFF1F1F23)
    val surfaceContainerHigh = Color(0xFF2A2A2D)
    val surfaceContainerHighest = Color(0xFF353438)
    val onSurface = Color(0xFFE4E1E6)
    val surfaceVariant = Color(0xFF46464F)
    val onSurfaceVariant = Color(0xFFC7C5D0)
    val outline = Color(0xFF90909A)
    val outlineVariant = Color(0xFF46464F)
    val inverseSurface = Color(0xFFE4E1E6)
    val inverseOnSurface = Color(0xFF303034)
    val inversePrimary = Color(0xFF4355B9)
    val successContainer = Color(0xFF0C5216)
    val onSuccessContainer = Color(0xFFACF4A4)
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

val perfLightScheme: ColorScheme = lightColorScheme(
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

val perfDarkScheme: ColorScheme = darkColorScheme(
    primary = PerfDarkColors.primary,
    onPrimary = PerfDarkColors.onPrimary,
    primaryContainer = PerfDarkColors.primaryContainer,
    onPrimaryContainer = PerfDarkColors.onPrimaryContainer,
    inversePrimary = PerfDarkColors.inversePrimary,
    secondary = PerfDarkColors.secondary,
    onSecondary = PerfDarkColors.onSecondary,
    secondaryContainer = PerfDarkColors.secondaryContainer,
    onSecondaryContainer = PerfDarkColors.onSecondaryContainer,
    tertiary = PerfDarkColors.tertiary,
    onTertiary = PerfDarkColors.onTertiary,
    tertiaryContainer = PerfDarkColors.tertiaryContainer,
    onTertiaryContainer = PerfDarkColors.onTertiaryContainer,
    error = PerfDarkColors.error,
    onError = PerfDarkColors.onError,
    errorContainer = PerfDarkColors.errorContainer,
    onErrorContainer = PerfDarkColors.onErrorContainer,
    background = PerfDarkColors.surface,
    onBackground = PerfDarkColors.onSurface,
    surface = PerfDarkColors.surface,
    onSurface = PerfDarkColors.onSurface,
    surfaceVariant = PerfDarkColors.surfaceVariant,
    onSurfaceVariant = PerfDarkColors.onSurfaceVariant,
    surfaceDim = PerfDarkColors.surfaceDim,
    surfaceBright = PerfDarkColors.surfaceBright,
    surfaceContainerLowest = PerfDarkColors.surfaceContainerLowest,
    surfaceContainerLow = PerfDarkColors.surfaceContainerLow,
    surfaceContainer = PerfDarkColors.surfaceContainer,
    surfaceContainerHigh = PerfDarkColors.surfaceContainerHigh,
    surfaceContainerHighest = PerfDarkColors.surfaceContainerHighest,
    inverseSurface = PerfDarkColors.inverseSurface,
    inverseOnSurface = PerfDarkColors.inverseOnSurface,
    outline = PerfDarkColors.outline,
    outlineVariant = PerfDarkColors.outlineVariant,
)

val perfLightExtended = ExtendedColors(PerfColors.successContainer, PerfColors.onSuccessContainer)
val perfDarkExtended = ExtendedColors(PerfDarkColors.successContainer, PerfDarkColors.onSuccessContainer)

// System follows the operating system; the other two are explicit.
fun resolveDarkTheme(appearance: Appearance, systemDark: Boolean): Boolean = when (appearance) {
    Appearance.System -> systemDark
    Appearance.Light -> false
    Appearance.Dark -> true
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
fun PerfTheme(darkTheme: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) perfDarkScheme else perfLightScheme,
        typography = perfTypography,
        shapes = perfShapes,
    ) {
        CompositionLocalProvider(LocalExtendedColors provides if (darkTheme) perfDarkExtended else perfLightExtended, content = content)
    }
}
