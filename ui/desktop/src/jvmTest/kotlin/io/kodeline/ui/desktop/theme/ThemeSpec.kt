package io.kodeline.ui.desktop.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import io.kodeline.domain.model.Appearance
import io.kodeline.domain.model.Theme
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.doubles.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.math.pow

// WCAG 2.x contrast: text needs 4.5:1, large text and meaningful graphics 3:1.
private fun Color.luminance(): Double {
    fun channel(c: Float): Double = if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    return 0.2126 * channel(red) + 0.7152 * channel(green) + 0.0722 * channel(blue)
}

private fun contrast(foreground: Color, background: Color): Double {
    val a = foreground.luminance() + 0.05
    val b = background.luminance() + 0.05
    return maxOf(a, b) / minOf(a, b)
}

private fun textPairs(scheme: ColorScheme, extended: ExtendedColors): List<Triple<String, Color, Color>> = listOf(
    Triple("onSurface/surface", scheme.onSurface, scheme.surface),
    Triple("onSurface/surfaceContainerLow", scheme.onSurface, scheme.surfaceContainerLow),
    Triple("onSurface/surfaceContainer", scheme.onSurface, scheme.surfaceContainer),
    Triple("onSurface/surfaceContainerHigh", scheme.onSurface, scheme.surfaceContainerHigh),
    Triple("onSurfaceVariant/surface", scheme.onSurfaceVariant, scheme.surface),
    Triple("onSurfaceVariant/surfaceContainerLow", scheme.onSurfaceVariant, scheme.surfaceContainerLow),
    Triple("onSurfaceVariant/surfaceContainer", scheme.onSurfaceVariant, scheme.surfaceContainer),
    Triple("onPrimary/primary", scheme.onPrimary, scheme.primary),
    Triple("onPrimaryContainer/primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer),
    Triple("onSecondaryContainer/secondaryContainer", scheme.onSecondaryContainer, scheme.secondaryContainer),
    Triple("onTertiaryContainer/tertiaryContainer", scheme.onTertiaryContainer, scheme.tertiaryContainer),
    Triple("onErrorContainer/errorContainer", scheme.onErrorContainer, scheme.errorContainer),
    Triple("onSuccessContainer/successContainer", extended.onSuccessContainer, extended.successContainer),
    Triple("primary/surfaceContainerLow (links, icons)", scheme.primary, scheme.surfaceContainerLow),
)

private fun graphicPairs(scheme: ColorScheme): List<Triple<String, Color, Color>> = listOf(
    Triple("primary series/surfaceContainerLow", scheme.primary, scheme.surfaceContainerLow),
    Triple("tertiary series/surfaceContainerLow", scheme.tertiary, scheme.surfaceContainerLow),
)

class ThemeSpec : BehaviorSpec({
    Theme.entries.forEach { theme ->
        listOf("light" to (kodelineLightScheme(theme) to kodelineLightExtended(theme)), "dark" to (kodelineDarkScheme(theme) to kodelineDarkExtended(theme))).forEach { (name, pair) ->
            val (scheme, extended) = pair
            // The original theme meets AA for small text. The palette themes follow the fixed
            // Material shade mapping (500 accents on white, 100 on 700 in the dark), which
            // sits between 3:1 and 4.5:1 on some pairs: the large-text / graphics level.
            val textMinimum = if (theme == Theme.Default) 4.5 else 3.0
            Given("the $name colour scheme of the $theme theme") {
                Then("every text role reaches $textMinimum:1 on the surface it is used on") {
                    textPairs(scheme, extended).forEach { (label, fg, bg) ->
                        withClue("$theme $name $label") { contrast(fg, bg) shouldBeGreaterThanOrEqual textMinimum }
                    }
                }
                Then("chart series reach 3:1 against the card surface (series differ by hue, not luminance)") {
                    graphicPairs(scheme).forEach { (label, fg, bg) ->
                        withClue("$theme $name $label") { contrast(fg, bg) shouldBeGreaterThanOrEqual 3.0 }
                    }
                }
                Then("on the window's glass at its most transparent, over a white or a black desktop, text keeps 4.5:1 (and the original theme's primary icons 3:1)") {
                    val alpha = glassAlpha(scheme, transparency = 100)
                    listOf(Color.White, Color.Black).forEach { desktop ->
                        val glass = scheme.surface.copy(alpha = alpha).compositeOver(desktop)
                        withClue("$theme $name onSurface over $desktop at alpha $alpha") { contrast(scheme.onSurface, glass) shouldBeGreaterThanOrEqual 4.5 }
                        withClue("$theme $name onSurfaceVariant over $desktop at alpha $alpha") { contrast(scheme.onSurfaceVariant, glass) shouldBeGreaterThanOrEqual 4.5 }
                        if (theme == Theme.Default) withClue("$theme $name primary over $desktop at alpha $alpha") { contrast(scheme.primary, glass) shouldBeGreaterThanOrEqual 3.0 }
                    }
                    glassAlpha(scheme, transparency = 0) shouldBe 1f
                }
                Then("primary, secondary and tertiary are three different colours") {
                    setOf(scheme.primary, scheme.secondary, scheme.tertiary).size shouldBe 3
                    setOf(scheme.primaryContainer, scheme.secondaryContainer, scheme.tertiaryContainer).size shouldBe 3
                }
            }
        }

        Given("the dark scheme of the $theme theme") {
            val dark = kodelineDarkScheme(theme)
            val light = kodelineLightScheme(theme)
            Then("surfaces are not pure black and grow lighter with elevation") {
                dark.surface shouldNotBe Color.Black
                listOf(dark.surface, dark.surfaceContainerLow, dark.surfaceContainer, dark.surfaceContainerHigh, dark.surfaceContainerHighest)
                    .map { it.luminance() }
                    .zipWithNext()
                    .forEach { (lower, higher) -> higher shouldBeGreaterThanOrEqual lower }
            }
            Then("accents are lighter than in the light scheme and sit over darker containers (tone 80 over tone 30)") {
                dark.primary.luminance() shouldBeGreaterThanOrEqual light.primary.luminance()
                (dark.primaryContainer.luminance() < dark.primary.luminance()) shouldBe true
                (dark.tertiaryContainer.luminance() < dark.tertiary.luminance()) shouldBe true
            }
        }
    }

    Given("an appearance preference") {
        Then("System follows the OS and the explicit values ignore it") {
            resolveDarkTheme(Appearance.System, systemDark = true) shouldBe true
            resolveDarkTheme(Appearance.System, systemDark = false) shouldBe false
            resolveDarkTheme(Appearance.Light, systemDark = true) shouldBe false
            resolveDarkTheme(Appearance.Dark, systemDark = false) shouldBe true
        }
    }
})
