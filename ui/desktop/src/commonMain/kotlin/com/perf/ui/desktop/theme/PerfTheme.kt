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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perf.domain.model.Appearance

// Material colour palettes the theme is built from. Teal is the primary accent, Purple the
// secondary, Deep Orange the tertiary (warnings, second chart series), Red the error and
// Blue Gray every neutral surface; success uses the Teal accents so it stays green-ish
// without leaving the palette.
object Teal {
    val c50 = Color(0xFFE0F2F1)
    val c100 = Color(0xFFB2DFDB)
    val c200 = Color(0xFF80CBC4)
    val c300 = Color(0xFF4DB6AC)
    val c400 = Color(0xFF26A69A)
    val c500 = Color(0xFF009688)
    val c600 = Color(0xFF00897B)
    val c700 = Color(0xFF00796B)
    val c800 = Color(0xFF00695C)
    val c900 = Color(0xFF004D40)
    val a100 = Color(0xFFA7FFEB)
    val a200 = Color(0xFF64FFDA)
    val a400 = Color(0xFF1DE9B6)
    val a700 = Color(0xFF00BFA5)
}

object Red {
    val c50 = Color(0xFFFFEBEE)
    val c100 = Color(0xFFFFCDD2)
    val c200 = Color(0xFFEF9A9A)
    val c300 = Color(0xFFE57373)
    val c400 = Color(0xFFEF5350)
    val c500 = Color(0xFFF44336)
    val c600 = Color(0xFFE53935)
    val c700 = Color(0xFFD32F2F)
    val c800 = Color(0xFFC62828)
    val c900 = Color(0xFFB71C1C)
    val a100 = Color(0xFFFF8A80)
    val a200 = Color(0xFFFF5252)
    val a400 = Color(0xFFFF1744)
    val a700 = Color(0xFFD50000)
}

object DeepOrange {
    val c50 = Color(0xFFFBE9E7)
    val c100 = Color(0xFFFFCCBC)
    val c200 = Color(0xFFFFAB91)
    val c300 = Color(0xFFFF8A65)
    val c400 = Color(0xFFFF7043)
    val c500 = Color(0xFFFF5722)
    val c600 = Color(0xFFF4511E)
    val c700 = Color(0xFFE64A19)
    val c800 = Color(0xFFD84315)
    val c900 = Color(0xFFBF360C)
    val a100 = Color(0xFFFF9E80)
    val a200 = Color(0xFFFF6E40)
    val a400 = Color(0xFFFF3D00)
    val a700 = Color(0xFFDD2C00)
}

object BlueGray {
    val c50 = Color(0xFFECEFF1)
    val c100 = Color(0xFFCFD8DC)
    val c200 = Color(0xFFB0BEC5)
    val c300 = Color(0xFF90A4AE)
    val c400 = Color(0xFF78909C)
    val c500 = Color(0xFF607D8B)
    val c600 = Color(0xFF546E7A)
    val c700 = Color(0xFF455A64)
    val c800 = Color(0xFF37474F)
    val c900 = Color(0xFF263238)
}

object Purple {
    val c50 = Color(0xFFF3E5F5)
    val c100 = Color(0xFFE1BEE7)
    val c200 = Color(0xFFCE93D8)
    val c300 = Color(0xFFBA68C8)
    val c400 = Color(0xFFAB47BC)
    val c500 = Color(0xFF9C27B0)
    val c600 = Color(0xFF8E24AA)
    val c700 = Color(0xFF7B1FA2)
    val c800 = Color(0xFF6A1B9A)
    val c900 = Color(0xFF4A148C)
    val a100 = Color(0xFFEA80FC)
    val a200 = Color(0xFFE040FB)
    val a400 = Color(0xFFD500F9)
    val a700 = Color(0xFFAA00FF)
}

// Light: accents at shade 700 (900 where the colour is also used as text on cards), containers
// at 100 (50 when 900 does not reach 4.5:1 on 100), white surface with Blue Gray containers
// darkening with elevation. Half steps between two shades are interpolated.
object PerfColors {
    val primary = Teal.c700
    val onPrimary = Color.White
    val primaryContainer = Teal.c100
    val onPrimaryContainer = Teal.c900
    val inversePrimary = Teal.c200
    val secondary = Purple.c700
    val onSecondary = Color.White
    val secondaryContainer = Purple.c100
    val onSecondaryContainer = Purple.c900
    val tertiary = DeepOrange.c900
    val onTertiary = Color.White
    val tertiaryContainer = DeepOrange.c50
    val onTertiaryContainer = DeepOrange.c900
    val error = Red.c700
    val onError = Color.White
    val errorContainer = Red.c100
    val onErrorContainer = Red.c900
    val surface = Color.White
    val surfaceDim = BlueGray.c100
    val surfaceBright = Color.White
    val surfaceContainerLowest = Color.White
    val surfaceContainerLow = lerp(Color.White, BlueGray.c50, 0.5f)
    val surfaceContainer = BlueGray.c50
    val surfaceContainerHigh = lerp(BlueGray.c50, BlueGray.c100, 0.5f)
    val surfaceContainerHighest = BlueGray.c100
    val onSurface = BlueGray.c900
    val surfaceVariant = BlueGray.c100
    val onSurfaceVariant = BlueGray.c700
    val outline = BlueGray.c400
    val outlineVariant = BlueGray.c200
    val inverseSurface = BlueGray.c800
    val inverseOnSurface = BlueGray.c50
    val successContainer = Teal.a100
    val onSuccessContainer = Teal.c900
}

// Dark, Material 3 tone rules: accents at shade 200 (tone 80) over containers at 900 (tone 30;
// Deep Orange 900 is still tone 45, so it is darkened towards tone 30), neutral surfaces from
// Blue Gray 900 up to 700 with no pure black, text at 50, outlines at 400 and 700.
object PerfDarkColors {
    val primary = Teal.c200
    val onPrimary = Teal.c900
    val primaryContainer = Teal.c900
    val onPrimaryContainer = Teal.c100
    val inversePrimary = Teal.c700
    val secondary = Purple.c200
    val onSecondary = Purple.c900
    val secondaryContainer = Purple.c900
    val onSecondaryContainer = Purple.c100
    val tertiary = DeepOrange.c200
    val onTertiary = BlueGray.c900
    val tertiaryContainer = lerp(DeepOrange.c900, Color.Black, 0.35f)
    val onTertiaryContainer = DeepOrange.c100
    val error = Red.c200
    val onError = BlueGray.c900
    val errorContainer = Red.c900
    val onErrorContainer = Red.c50
    val surface = BlueGray.c900
    val surfaceDim = BlueGray.c900
    val surfaceBright = BlueGray.c700
    val surfaceContainerLowest = lerp(BlueGray.c900, Color.Black, 0.3f)
    val surfaceContainerLow = lerp(BlueGray.c900, BlueGray.c800, 0.33f)
    val surfaceContainer = lerp(BlueGray.c900, BlueGray.c800, 0.66f)
    val surfaceContainerHigh = BlueGray.c800
    val surfaceContainerHighest = lerp(BlueGray.c800, BlueGray.c700, 0.5f)
    val onSurface = BlueGray.c50
    val surfaceVariant = BlueGray.c700
    val onSurfaceVariant = BlueGray.c200
    val outline = BlueGray.c400
    val outlineVariant = BlueGray.c700
    val inverseSurface = BlueGray.c50
    val inverseOnSurface = BlueGray.c900
    val successContainer = Teal.c800
    val onSuccessContainer = Teal.a100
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
    inversePrimary = PerfColors.inversePrimary,
    secondary = PerfColors.secondary,
    onSecondary = PerfColors.onSecondary,
    secondaryContainer = PerfColors.secondaryContainer,
    onSecondaryContainer = PerfColors.onSecondaryContainer,
    tertiary = PerfColors.tertiary,
    onTertiary = PerfColors.onTertiary,
    tertiaryContainer = PerfColors.tertiaryContainer,
    onTertiaryContainer = PerfColors.onTertiaryContainer,
    error = PerfColors.error,
    onError = PerfColors.onError,
    errorContainer = PerfColors.errorContainer,
    onErrorContainer = PerfColors.onErrorContainer,
    background = PerfColors.surface,
    onBackground = PerfColors.onSurface,
    surface = PerfColors.surface,
    onSurface = PerfColors.onSurface,
    surfaceVariant = PerfColors.surfaceVariant,
    onSurfaceVariant = PerfColors.onSurfaceVariant,
    surfaceDim = PerfColors.surfaceDim,
    surfaceBright = PerfColors.surfaceBright,
    surfaceContainerLowest = PerfColors.surfaceContainerLowest,
    surfaceContainerLow = PerfColors.surfaceContainerLow,
    surfaceContainer = PerfColors.surfaceContainer,
    surfaceContainerHigh = PerfColors.surfaceContainerHigh,
    surfaceContainerHighest = PerfColors.surfaceContainerHighest,
    inverseSurface = PerfColors.inverseSurface,
    inverseOnSurface = PerfColors.inverseOnSurface,
    outline = PerfColors.outline,
    outlineVariant = PerfColors.outlineVariant,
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
