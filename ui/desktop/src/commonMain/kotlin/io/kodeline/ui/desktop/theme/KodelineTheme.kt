package io.kodeline.ui.desktop.theme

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
import io.kodeline.domain.model.Appearance
import io.kodeline.domain.model.Theme

// Neutrals, error and success shared by every palette theme, mapped as specified: light
// surface Blue Gray 50 with white cards (surfaceContainerLow), surface variant Blue Gray 200,
// text Blue Gray 900 / 700, error Red 600 over Red 100; dark surface Blue Gray 900, surface
// variant Blue Gray 800, text Blue Gray 50 / 200, error Red 200 over Red 800.
//
// Material 3 elevation in the dark scheme is tonal: a raised surface does not only cast a
// shadow, it takes a lighter tone of the surface colour. The ladder surface ->
// surfaceContainerLow -> surfaceContainer -> surfaceContainerHigh -> surfaceContainerHighest
// is that tone scale (Blue Gray 900 up to 700 here) and components pick the step that matches
// their elevation level, so depth reads through colour without pure black or heavy shadows.
object KodelineColors {
    val error = Red600
    val onError = White
    val errorContainer = Red100
    val onErrorContainer = Red900
    val surface = BlueGray50
    val surfaceDim = BlueGray100
    val surfaceBright = White
    val surfaceContainerLowest = White
    val surfaceContainerLow = White
    val surfaceContainer = lerp(White, BlueGray50, 0.5f)
    val surfaceContainerHigh = BlueGray50
    val surfaceContainerHighest = BlueGray100
    val onSurface = BlueGray900
    val surfaceVariant = BlueGray200
    val onSurfaceVariant = BlueGray700
    val outline = BlueGray400
    val outlineVariant = BlueGray200
    val inverseSurface = BlueGray800
    val inverseOnSurface = BlueGray50
    val successContainer = TealA100
    val onSuccessContainer = Teal900
}

object KodelineDarkColors {
    val error = Red200
    val onError = Red900
    val errorContainer = Red800
    val onErrorContainer = Red100
    val surface = BlueGray900
    val surfaceDim = BlueGray900
    val surfaceBright = BlueGray700
    val surfaceContainerLowest = lerp(BlueGray900, Color.Black, 0.3f)
    val surfaceContainerLow = lerp(BlueGray900, BlueGray800, 0.33f)
    val surfaceContainer = lerp(BlueGray900, BlueGray800, 0.66f)
    val surfaceContainerHigh = BlueGray800
    val surfaceContainerHighest = lerp(BlueGray800, BlueGray700, 0.5f)
    val onSurface = BlueGray50
    val surfaceVariant = BlueGray800
    val onSurfaceVariant = BlueGray200
    val outline = BlueGray400
    val outlineVariant = BlueGray700
    val inverseSurface = BlueGray50
    val inverseOnSurface = BlueGray900
    val successContainer = Teal800
    val onSuccessContainer = TealA100
}

// One palette mapped to an accent role, as specified: light shade 500 with white on it over a
// container at 100 with 900 on it; dark shade 200 with 900 on it over a container at 700 with
// 100 on it. Deep Orange's dark container is the 900 instead: 100 on 700 reads at 2.7:1.
class Accent(
    val light: Color, val onLight: Color, val containerLight: Color, val onContainerLight: Color,
    val dark: Color, val onDark: Color, val containerDark: Color, val onContainerDark: Color,
)

private val tealAccent = Accent(Teal500, White, Teal100, Teal900, Teal200, Teal900, Teal700, Teal100)
private val redAccent = Accent(Red500, White, Red100, Red900, Red200, Red900, Red700, Red100)
private val deepOrangeAccent = Accent(DeepOrange500, White, DeepOrange100, DeepOrange900, DeepOrange200, DeepOrange900, DeepOrange900, DeepOrange100)
private val blueGrayAccent = Accent(BlueGray500, White, BlueGray100, BlueGray900, BlueGray200, BlueGray900, BlueGray700, BlueGray100)
private val purpleAccent = Accent(Purple500, White, Purple100, Purple900, Purple200, Purple900, Purple700, Purple100)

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
    Theme.Teal -> Teal500
    Theme.Red -> Red500
    Theme.DeepOrange -> DeepOrange500
    Theme.BlueGray -> BlueGray500
    Theme.Purple -> Purple500
}

data class ExtendedColors(val successContainer: Color, val onSuccessContainer: Color)

val LocalExtendedColors = staticCompositionLocalOf { ExtendedColors(KodelineColors.successContainer, KodelineColors.onSuccessContainer) }

val MaterialTheme.extended: ExtendedColors
    @Composable @ReadOnlyComposable get() = LocalExtendedColors.current

object KodelineSpacing {
    val content = 32.dp
    val card = 20.dp
    val gap = 16.dp
    val tableGap = 12.dp
    val rail = 80.dp
    val titleBar = 28.dp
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

fun kodelineLightScheme(theme: Theme): ColorScheme {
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
        error = KodelineColors.error,
        onError = KodelineColors.onError,
        errorContainer = KodelineColors.errorContainer,
        onErrorContainer = KodelineColors.onErrorContainer,
        background = KodelineColors.surface,
        onBackground = KodelineColors.onSurface,
        surface = KodelineColors.surface,
        onSurface = KodelineColors.onSurface,
        surfaceVariant = KodelineColors.surfaceVariant,
        onSurfaceVariant = KodelineColors.onSurfaceVariant,
        surfaceDim = KodelineColors.surfaceDim,
        surfaceBright = KodelineColors.surfaceBright,
        surfaceContainerLowest = KodelineColors.surfaceContainerLowest,
        surfaceContainerLow = KodelineColors.surfaceContainerLow,
        surfaceContainer = KodelineColors.surfaceContainer,
        surfaceContainerHigh = KodelineColors.surfaceContainerHigh,
        surfaceContainerHighest = KodelineColors.surfaceContainerHighest,
        inverseSurface = KodelineColors.inverseSurface,
        inverseOnSurface = KodelineColors.inverseOnSurface,
        outline = KodelineColors.outline,
        outlineVariant = KodelineColors.outlineVariant,
    )
}

fun kodelineDarkScheme(theme: Theme): ColorScheme {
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
        error = KodelineDarkColors.error,
        onError = KodelineDarkColors.onError,
        errorContainer = KodelineDarkColors.errorContainer,
        onErrorContainer = KodelineDarkColors.onErrorContainer,
        background = KodelineDarkColors.surface,
        onBackground = KodelineDarkColors.onSurface,
        surface = KodelineDarkColors.surface,
        onSurface = KodelineDarkColors.onSurface,
        surfaceVariant = KodelineDarkColors.surfaceVariant,
        onSurfaceVariant = KodelineDarkColors.onSurfaceVariant,
        surfaceDim = KodelineDarkColors.surfaceDim,
        surfaceBright = KodelineDarkColors.surfaceBright,
        surfaceContainerLowest = KodelineDarkColors.surfaceContainerLowest,
        surfaceContainerLow = KodelineDarkColors.surfaceContainerLow,
        surfaceContainer = KodelineDarkColors.surfaceContainer,
        surfaceContainerHigh = KodelineDarkColors.surfaceContainerHigh,
        surfaceContainerHighest = KodelineDarkColors.surfaceContainerHighest,
        inverseSurface = KodelineDarkColors.inverseSurface,
        inverseOnSurface = KodelineDarkColors.inverseOnSurface,
        outline = KodelineDarkColors.outline,
        outlineVariant = KodelineDarkColors.outlineVariant,
    )
}

fun kodelineLightExtended(theme: Theme): ExtendedColors =
    if (theme == Theme.Default) ExtendedColors(DefaultColors.successContainer, DefaultColors.onSuccessContainer) else ExtendedColors(KodelineColors.successContainer, KodelineColors.onSuccessContainer)

fun kodelineDarkExtended(theme: Theme): ExtendedColors =
    if (theme == Theme.Default) ExtendedColors(DefaultDarkColors.successContainer, DefaultDarkColors.onSuccessContainer) else ExtendedColors(KodelineDarkColors.successContainer, KodelineDarkColors.onSuccessContainer)

// System follows the operating system; the other two are explicit.
fun resolveDarkTheme(appearance: Appearance, systemDark: Boolean): Boolean = when (appearance) {
    Appearance.System -> systemDark
    Appearance.Light -> false
    Appearance.Dark -> true
}

private val kodelineTypography = Typography(
    headlineSmall = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Medium, lineHeight = 36.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Medium, lineHeight = 40.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp),
    labelSmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp),
)

private val kodelineShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun KodelineTheme(theme: Theme = Theme.Default, darkTheme: Boolean = false, content: @Composable () -> Unit) {
    val scheme = remember(theme, darkTheme) { if (darkTheme) kodelineDarkScheme(theme) else kodelineLightScheme(theme) }
    val extended = remember(theme, darkTheme) { if (darkTheme) kodelineDarkExtended(theme) else kodelineLightExtended(theme) }
    MaterialTheme(colorScheme = scheme, typography = kodelineTypography, shapes = kodelineShapes) {
        CompositionLocalProvider(LocalExtendedColors provides extended, content = content)
    }
}
