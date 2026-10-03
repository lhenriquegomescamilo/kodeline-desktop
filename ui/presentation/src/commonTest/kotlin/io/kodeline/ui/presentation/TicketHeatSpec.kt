package io.kodeline.ui.presentation

import io.kodeline.application.readmodel.LinkedMergeRequest
import io.kodeline.application.readmodel.TicketCommentRow
import io.kodeline.application.readmodel.TicketRow
import io.kodeline.domain.dsl.FixtureTime
import io.kodeline.domain.dsl.ticketKey
import io.kodeline.domain.model.MergeRequestState
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.TicketStatus
import io.kodeline.domain.model.TicketType
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kodeline.ui.presentation.UiLanguage
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.presentation.HeatMetric
import io.kodeline.ui.presentation.TicketHeat

class TicketHeatSpec : BehaviorSpec({
    fun row(key: String, jiraComments: Int = 0, mrs: List<Pair<Int, Int>> = emptyList()) = TicketRow(
        ticketKey(key), key, TicketType.Story, TicketStatus.Done, null, null, false,
        mergeRequests = mrs.mapIndexed { i, (files, comments) -> LinkedMergeRequest("!$i", "mr", MergeRequestState.Merged, SourceSystem.GitLab, null, files, comments) },
        comments = List(jiraComments) { TicketCommentRow("Ana", FixtureTime.instant, "ok", null) },
    )

    Given("a busy ticket, a quiet one and one with no activity") {
        val heat = TicketHeat.of(listOf(row("PT-2", jiraComments = 1), row("PT-3"), row("PT-1", jiraComments = 4, mrs = listOf(10 to 20, 6 to 5))))

        Then("every ticket is kept, the busiest first at full activity and the idle one last") {
            heat.map { it.row.key.value } shouldBe listOf("PT-1", "PT-2", "PT-3")
            heat.last().activity shouldBe 0f
            heat.first().activity shouldBe 1f
            heat.first().values shouldBe listOf(4, 2, 25, 16, 0)
        }
        Then("each cell is the square root of its share of the column maximum") {
            heat.first().heat.take(4) shouldBe listOf(1f, 1f, 1f, 1f)
            heat[1].heat.first() shouldBe (0.5f plusOrMinus 0.001f)
            heat[1].activity shouldBe ((0.5f / 5) / (4f / 5) plusOrMinus 0.001f)
        }
    }

    Given("cells to click") {
        Strings.language = UiLanguage.Pt
        val busy = row("PT-1", jiraComments = 1, mrs = listOf(3 to 2))
        val idle = row("PT-3")

        Then("a cell with its list opens, the whole row opens when there is any activity") {
            TicketHeat.whyEmpty(busy, HeatMetric.JiraComments) shouldBe null
            TicketHeat.whyEmpty(busy, HeatMetric.MergeRequests) shouldBe null
            TicketHeat.whyEmpty(busy, null) shouldBe null
        }
        Then("an empty cell says why it cannot open") {
            TicketHeat.whyEmpty(idle, null) shouldBe "PT-3 não tem atividade: sem comentários, MRs / PRs nem tickets ligados."
            TicketHeat.whyEmpty(idle, HeatMetric.MergeRequestComments) shouldBe "PT-3 não tem MRs / PRs ligadas pela chave."
            TicketHeat.whyEmpty(busy, HeatMetric.LinkedTickets) shouldBe "PT-1 não tem tickets ligados no Jira."
            TicketHeat.whyEmpty(row("PT-4", mrs = listOf(0 to 0)), HeatMetric.MergeRequestComments) shouldBe "As MRs / PRs de PT-4 não têm comentários."
        }
        Then("counts without their lists ask for a sync") {
            TicketHeat.whyEmpty(busy, HeatMetric.MergeRequestComments) shouldBe "Os detalhes das MRs / PRs de PT-1 ainda não foram sincronizados: carrega em \"Sincronizar agora\"."
            TicketHeat.whyEmpty(busy, HeatMetric.FilesChanged) shouldBe "Os detalhes das MRs / PRs de PT-1 ainda não foram sincronizados: carrega em \"Sincronizar agora\"."
        }
    }

    Given("no tickets") {
        Then("the map is empty") { TicketHeat.of(emptyList()) shouldBe emptyList() }
    }
})
