package io.kodeline.ui.presentation

import io.kodeline.domain.model.AccessMethod
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.Theme
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kodeline.ui.presentation.settingsChanges
import io.kodeline.ui.presentation.Strings

class SettingsChangesSpec : BehaviorSpec({
    Given("settings saved with a shorter sprint, another theme, manual sync and a configured GitLab group") {
        val before = Settings.Default
        val after = before
            .withMetrics(before.metrics.copy(sprintLengthDays = 7))
            .withTheme(Theme.Purple)
            .withSync(before.sync.copy(frequencyMinutes = 0))
            .withIntegration(before.integration(SourceSystem.GitLab).enabled(true).using(AccessMethod.Cli).copy(organisation = "kodeline"))
            .withIntegration(before.integration(SourceSystem.Jira).withBoard(BoardId("93")))

        Then("one line per changed value, in table order, and nothing for what stayed the same") {
            settingsChanges(before, after) shouldBe listOf(
                "${Strings.sprintLength}: 14 → 7",
                "${Strings.frequency}: ${Strings.everyNMinutes.replace("%d", "30")} → ${Strings.manualOnly}",
                "${Strings.themeLabel}: ${Strings.themeDefault} → ${Strings.themePurple}",
                "GitLab · ${Strings.enabledLabel}: ${Strings.no} → ${Strings.yes}",
                "GitLab · ${Strings.accessMethod}: API → CLI",
                "GitLab · ${Strings.organisation}: — → kodeline",
                "Jira · ${Strings.board}: — → 93",
            )
        }
        Then("identical settings produce no lines") {
            settingsChanges(after, after).shouldBeEmpty()
        }
    }
})
