package com.perf.ui.desktop.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.perf.domain.model.Appearance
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
    listOf("light" to (perfLightScheme to perfLightExtended), "dark" to (perfDarkScheme to perfDarkExtended)).forEach { (name, pair) ->
        val (scheme, extended) = pair
        Given("the $name colour scheme") {
            Then("every text role reaches 4.5:1 on the surface it is used on") {
                textPairs(scheme, extended).forEach { (label, fg, bg) ->
                    withClue("$name $label") { contrast(fg, bg) shouldBeGreaterThanOrEqual 4.5 }
                }
            }
            Then("chart series reach 3:1 against the card surface (series differ by hue, not luminance)") {
                graphicPairs(scheme).forEach { (label, fg, bg) ->
                    withClue("$name $label") { contrast(fg, bg) shouldBeGreaterThanOrEqual 3.0 }
                }
            }
        }
    }

    Given("the dark scheme") {
        Then("surfaces are not pure black and grow lighter with elevation") {
            perfDarkScheme.surface shouldNotBe Color.Black
            perfDarkScheme.surface.luminance() shouldBeGreaterThanOrEqual 0.0
            listOf(perfDarkScheme.surface, perfDarkScheme.surfaceContainerLow, perfDarkScheme.surfaceContainer, perfDarkScheme.surfaceContainerHigh, perfDarkScheme.surfaceContainerHighest)
                .map { it.luminance() }
                .zipWithNext()
                .forEach { (lower, higher) -> higher shouldBeGreaterThanOrEqual lower }
        }
        Then("accents are lighter than in the light scheme and sit over darker containers (tone 80 over tone 30)") {
            perfDarkScheme.primary.luminance() shouldBeGreaterThanOrEqual perfLightScheme.primary.luminance()
            (perfDarkScheme.primaryContainer.luminance() < perfDarkScheme.primary.luminance()) shouldBe true
            (perfDarkScheme.tertiaryContainer.luminance() < perfDarkScheme.tertiary.luminance()) shouldBe true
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
