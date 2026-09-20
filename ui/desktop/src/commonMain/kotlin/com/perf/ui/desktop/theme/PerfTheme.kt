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
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.perf.domain.model.Appearance
import com.perf.domain.model.Theme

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

// Blue Gray neutrals, Red error and Teal-accent success, shared by every theme. Light: white
// surface with Blue Gray containers darkening with elevation, half steps interpolated.
object PerfColors {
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

// Dark, Material 3 tone rules: neutral surfaces from Blue Gray 900 up to 700 with no pure black,
// text at 50, outlines at 400 and 700, error at 200 over 900.
object PerfDarkColors {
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

// One palette mapped to an accent role. Light: shade 700 (900 when the colour is also used as
// text on cards, 600 for Blue Gray so it stays lighter than body text) over a container at 100
// (50 when 900 does not reach 4.5:1 on 100). Dark: shade 200 (tone 80) over a container at 900
// (tone 30; Deep Orange 900 is still tone 45, so it is darkened, and Blue Gray uses 700 so the
// container stands out from the surfaces).
class Accent(
    val light: Color, val onLight: Color, val containerLight: Color, val onContainerLight: Color,
    val dark: Color, val onDark: Color, val containerDark: Color, val onContainerDark: Color,
)

private val tealAccent = Accent(Teal.c700, Color.White, Teal.c100, Teal.c900, Teal.c200, Teal.c900, Teal.c900, Teal.c100)
private val redAccent = Accent(Red.c700, Color.White, Red.c100, Red.c900, Red.c200, BlueGray.c900, Red.c900, Red.c50)
private val deepOrangeAccent = Accent(DeepOrange.c900, Color.White, DeepOrange.c50, DeepOrange.c900, DeepOrange.c200, BlueGray.c900, lerp(DeepOrange.c900, Color.Black, 0.35f), DeepOrange.c100)
private val blueGrayAccent = Accent(BlueGray.c600, Color.White, BlueGray.c100, BlueGray.c900, BlueGray.c300, BlueGray.c900, BlueGray.c700, BlueGray.c50)
private val purpleAccent = Accent(Purple.c700, Color.White, Purple.c100, Purple.c900, Purple.c200, Purple.c900, Purple.c900, Purple.c100)

// The chosen palette is the primary. Secondary is Purple and tertiary Deep Orange unless one of
// them is the primary or too close to it (Red), so chips and the chart series stay distinct.
fun Theme.primaryAccent(): Accent = when (this) {
    Theme.Default, Theme.Teal -> tealAccent
    Theme.Red -> redAccent
    Theme.DeepOrange -> deepOrangeAccent
    Theme.BlueGray -> blueGrayAccent
    Theme.Purple -> purpleAccent
}

fun Theme.secondaryAccent(): Accent = when (this) {
    Theme.Purple -> tealAccent
    Theme.Default, Theme.Teal, Theme.Red, Theme.DeepOrange, Theme.BlueGray -> purpleAccent
}

fun Theme.tertiaryAccent(): Accent = when (this) {
    Theme.Red, Theme.DeepOrange -> tealAccent
    Theme.Default, Theme.Teal, Theme.BlueGray, Theme.Purple -> deepOrangeAccent
}

// Colour shown next to each theme in the settings.
fun Theme.swatch(): Color = when (this) {
    Theme.Default -> DefaultColors.primary
    Theme.Teal -> Teal.c500
    Theme.Red -> Red.c500
    Theme.DeepOrange -> DeepOrange.c500
    Theme.BlueGray -> BlueGray.c500
    Theme.Purple -> Purple.c500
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

// The original design: Material 3 from the indigo seed #4355B9 with the orange tertiary and
// the green success of the mock-ups, light tokens at the usual tones and the dark ones at
// tone 80 over tone 30, surfaces from tone 4 to 24.
object DefaultColors {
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

object DefaultDarkColors {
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

private val defaultLightScheme: ColorScheme = lightColorScheme(
    primary = DefaultColors.primary,
    onPrimary = DefaultColors.onPrimary,
    primaryContainer = DefaultColors.primaryContainer,
    onPrimaryContainer = DefaultColors.onPrimaryContainer,
    secondaryContainer = DefaultColors.secondaryContainer,
    onSecondaryContainer = DefaultColors.onSecondaryContainer,
    tertiary = DefaultColors.tertiary,
    tertiaryContainer = DefaultColors.tertiaryContainer,
    onTertiaryContainer = DefaultColors.onTertiaryContainer,
    surface = DefaultColors.surface,
    background = DefaultColors.surface,
    surfaceContainerLow = DefaultColors.surfaceContainerLow,
    surfaceContainer = DefaultColors.surfaceContainer,
    surfaceContainerHigh = DefaultColors.surfaceContainerHigh,
    onSurface = DefaultColors.onSurface,
    onSurfaceVariant = DefaultColors.onSurfaceVariant,
    outline = DefaultColors.outline,
    outlineVariant = DefaultColors.outlineVariant,
    error = DefaultColors.error,
)

private val defaultDarkScheme: ColorScheme = darkColorScheme(
    primary = DefaultDarkColors.primary,
    onPrimary = DefaultDarkColors.onPrimary,
    primaryContainer = DefaultDarkColors.primaryContainer,
    onPrimaryContainer = DefaultDarkColors.onPrimaryContainer,
    inversePrimary = DefaultDarkColors.inversePrimary,
    secondary = DefaultDarkColors.secondary,
    onSecondary = DefaultDarkColors.onSecondary,
    secondaryContainer = DefaultDarkColors.secondaryContainer,
    onSecondaryContainer = DefaultDarkColors.onSecondaryContainer,
    tertiary = DefaultDarkColors.tertiary,
    onTertiary = DefaultDarkColors.onTertiary,
    tertiaryContainer = DefaultDarkColors.tertiaryContainer,
    onTertiaryContainer = DefaultDarkColors.onTertiaryContainer,
    error = DefaultDarkColors.error,
    onError = DefaultDarkColors.onError,
    errorContainer = DefaultDarkColors.errorContainer,
    onErrorContainer = DefaultDarkColors.onErrorContainer,
    background = DefaultDarkColors.surface,
    onBackground = DefaultDarkColors.onSurface,
    surface = DefaultDarkColors.surface,
    onSurface = DefaultDarkColors.onSurface,
    surfaceVariant = DefaultDarkColors.surfaceVariant,
    onSurfaceVariant = DefaultDarkColors.onSurfaceVariant,
    surfaceDim = DefaultDarkColors.surfaceDim,
    surfaceBright = DefaultDarkColors.surfaceBright,
    surfaceContainerLowest = DefaultDarkColors.surfaceContainerLowest,
    surfaceContainerLow = DefaultDarkColors.surfaceContainerLow,
    surfaceContainer = DefaultDarkColors.surfaceContainer,
    surfaceContainerHigh = DefaultDarkColors.surfaceContainerHigh,
    surfaceContainerHighest = DefaultDarkColors.surfaceContainerHighest,
    inverseSurface = DefaultDarkColors.inverseSurface,
    inverseOnSurface = DefaultDarkColors.inverseOnSurface,
    outline = DefaultDarkColors.outline,
    outlineVariant = DefaultDarkColors.outlineVariant,
)

fun perfLightScheme(theme: Theme): ColorScheme {
    if (theme == Theme.Default) return defaultLightScheme
    val primary = theme.primaryAccent()
    val secondary = theme.secondaryAccent()
    val tertiary = theme.tertiaryAccent()
    return lightColorScheme(
        primary = primary.light,
        onPrimary = primary.onLight,
        primaryContainer = primary.containerLight,
        onPrimaryContainer = primary.onContainerLight,
        inversePrimary = primary.dark,
        secondary = secondary.light,
        onSecondary = secondary.onLight,
        secondaryContainer = secondary.containerLight,
        onSecondaryContainer = secondary.onContainerLight,
        tertiary = tertiary.light,
        onTertiary = tertiary.onLight,
        tertiaryContainer = tertiary.containerLight,
        onTertiaryContainer = tertiary.onContainerLight,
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
}

fun perfDarkScheme(theme: Theme): ColorScheme {
    if (theme == Theme.Default) return defaultDarkScheme
    val primary = theme.primaryAccent()
    val secondary = theme.secondaryAccent()
    val tertiary = theme.tertiaryAccent()
    return darkColorScheme(
        primary = primary.dark,
        onPrimary = primary.onDark,
        primaryContainer = primary.containerDark,
        onPrimaryContainer = primary.onContainerDark,
        inversePrimary = primary.light,
        secondary = secondary.dark,
        onSecondary = secondary.onDark,
        secondaryContainer = secondary.containerDark,
        onSecondaryContainer = secondary.onContainerDark,
        tertiary = tertiary.dark,
        onTertiary = tertiary.onDark,
        tertiaryContainer = tertiary.containerDark,
        onTertiaryContainer = tertiary.onContainerDark,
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
}

fun perfLightExtended(theme: Theme): ExtendedColors =
    if (theme == Theme.Default) ExtendedColors(DefaultColors.successContainer, DefaultColors.onSuccessContainer) else ExtendedColors(PerfColors.successContainer, PerfColors.onSuccessContainer)

fun perfDarkExtended(theme: Theme): ExtendedColors =
    if (theme == Theme.Default) ExtendedColors(DefaultDarkColors.successContainer, DefaultDarkColors.onSuccessContainer) else ExtendedColors(PerfDarkColors.successContainer, PerfDarkColors.onSuccessContainer)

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
fun PerfTheme(theme: Theme = Theme.Default, darkTheme: Boolean = false, content: @Composable () -> Unit) {
    val scheme = remember(theme, darkTheme) { if (darkTheme) perfDarkScheme(theme) else perfLightScheme(theme) }
    val extended = remember(theme, darkTheme) { if (darkTheme) perfDarkExtended(theme) else perfLightExtended(theme) }
    MaterialTheme(colorScheme = scheme, typography = perfTypography, shapes = perfShapes) {
        CompositionLocalProvider(LocalExtendedColors provides extended, content = content)
    }
}
