package com.perf.ui.desktop

import com.perf.domain.model.AccessMethod
import com.perf.domain.model.BoardId
import com.perf.domain.model.Settings
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.Theme
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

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
