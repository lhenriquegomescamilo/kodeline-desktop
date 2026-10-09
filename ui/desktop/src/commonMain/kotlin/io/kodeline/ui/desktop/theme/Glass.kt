package io.kodeline.ui.desktop.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance

// What the host's window can do with the glass: nothing (the JVM), a fixed blur (macOS without the
// private call) or an adjustable one.
enum class WindowGlass { None, FixedBlur, AdjustableBlur }

// The surface's tint over the blurred desktop, as an alpha. Transparency 0 is opaque; 100 is as thin
// as the scheme allows with the text that sits on the glass (titles, the rail, the top bar) still at
// WCAG AA, 4.5:1, over any desktop, white or black. The primary icons there (links, the cloud) keep
// 3:1 in the original theme; the palette themes' accents are below it on the opaque surface already.
fun glassAlpha(scheme: ColorScheme, transparency: Int): Float {
    val floor = glassFloor(scheme)
    return 1f - transparency.coerceIn(0, 100) / 100f * (1f - floor)
}

fun glassFloor(scheme: ColorScheme): Float = (0..100).map { it / 100f }.firstOrNull { readableOnGlass(scheme, it) } ?: 1f

fun readableOnGlass(scheme: ColorScheme, alpha: Float): Boolean = listOf(Color.White, Color.Black).all { desktop ->
    val glass = scheme.surface.copy(alpha = alpha).compositeOver(desktop)
    contrast(scheme.onSurface, glass) >= 4.5f && contrast(scheme.onSurfaceVariant, glass) >= 4.5f
}

// WCAG 2.x contrast ratio.
fun contrast(foreground: Color, background: Color): Float {
    val a = foreground.luminance() + 0.05f
    val b = background.luminance() + 0.05f
    return maxOf(a, b) / minOf(a, b)
}
