package io.kodeline.ui.presentation

import io.kodeline.domain.model.Language
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import kotlinx.datetime.LocalDate
import io.kodeline.ui.presentation.UiLanguage
import io.kodeline.ui.presentation.resolveLanguage
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.presentation.Format

class StringsSpec : BehaviorSpec({
    Given("the language setting") {
        Then("System follows the OS locale and the explicit values ignore it") {
            resolveLanguage(Language.System, "pt-PT") shouldBe UiLanguage.Pt
            resolveLanguage(Language.System, "pt") shouldBe UiLanguage.Pt
            resolveLanguage(Language.System, "en-US") shouldBe UiLanguage.En
            resolveLanguage(Language.Portuguese, "en") shouldBe UiLanguage.Pt
            resolveLanguage(Language.English, "pt") shouldBe UiLanguage.En
        }
        Then("texts, month names and relative dates follow the language") {
            Strings.language = UiLanguage.En
            try {
                Strings.navSettings shouldBe "Settings"
                Format.day(LocalDate(2026, 9, 17)) shouldBe "17 Sep"
            } finally {
                Strings.language = UiLanguage.Pt
            }
            Strings.navSettings shouldBe "Ajustes"
            Format.day(LocalDate(2026, 9, 17)) shouldBe "17 set"
        }
    }
})
