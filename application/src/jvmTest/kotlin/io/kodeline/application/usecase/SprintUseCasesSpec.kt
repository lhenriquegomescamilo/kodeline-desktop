package io.kodeline.application.usecase

import io.kodeline.domain.dsl.sprint
import io.kodeline.domain.dsl.storyPoints
import io.kodeline.domain.dsl.ticket
import io.kodeline.domain.event.DomainEvent.SprintEvent.SprintClosed
import io.kodeline.domain.event.DomainEvent.SprintEvent.VelocityRecalculated
import io.kodeline.domain.model.MetricsSettings
import io.kodeline.domain.model.SprintState
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.days

class SprintUseCasesSpec : BehaviorSpec({
    Given("two closed sprints with the team's points and my tickets in them") {
        val graph = TestGraph()
        graph.sprints.upsertAll(
            listOf(
                sprint { id = "S22"; starts(2026, 8, 4); committed(30); delivered(28); closed() },
                sprint { id = "S23"; starts(2026, 8, 18); committed(32); delivered(30); closed() },
            ),
        ).shouldBeRight()
        graph.tickets.upsertAll(
            listOf(
                ticket { key("PT-1"); sprint("S22"); points(5); created(2026, 8, 5); started(); done() },
                ticket { key("PT-2"); sprint("S22"); points(3); created(2026, 8, 6); started(); done() },
                ticket { key("PT-3"); sprint("S23"); points(8); created(2026, 8, 19); started(); done() },
                ticket { key("PT-4"); sprint("S23"); points(5); created(2026, 8, 20); started() },
            ),
        ).shouldBeRight()

        When("velocity is computed") {
            val report = graph.computeVelocity().shouldBeRight()
            Then("it sums my story points per sprint, not the team's, and is persisted and published") {
                report.series.map { it.committed.value to it.delivered.value } shouldBe listOf(8 to 8, 13 to 8)
                report.average shouldBe (8.0 plusOrMinus 1e-9)
                graph.reports.latest().shouldBeRight() shouldBe report
                graph.bus.of<VelocityRecalculated>().single().report shouldBe report
            }
        }
    }

    Given("an active sprint whose window ended yesterday, with done and open tickets") {
        val graph = TestGraph()
        graph.sprints.upsertAll(listOf(sprint { id = "S23"; starts(2026, 8, 27); committed(32); active() })).shouldBeRight()
        graph.tickets.upsertAll(
            listOf(
                ticket { key("PT-1"); sprint("S23"); points(5); created(2026, 8, 28); started(1.days); done(2.days) },
                ticket { key("PT-2"); sprint("S23"); unpointed(); created(2026, 8, 28); started(1.days); done(2.days) },
                ticket { key("PT-3"); sprint("S23"); points(8); created(2026, 8, 28); started() },
            ),
        ).shouldBeRight()

        When("closed") {
            val closed = graph.closeSprint().shouldBeRight().shouldNotBeNull()
            Then("delivered is fixed from the done tickets and SprintClosed is published after the write") {
                closed.state shouldBe SprintState.Closed
                closed.delivered shouldBe storyPoints(5)
                graph.sprints.find(closed.id).shouldBeRight().shouldNotBeNull().state shouldBe SprintState.Closed
                graph.bus.of<SprintClosed>().single().delivered shouldBe storyPoints(5)
            }
            Then("a second run finds nothing to close") {
                graph.closeSprint().shouldBeRight().shouldBeNull()
            }
        }
    }

    Given("an active sprint still running and 'count unpointed as one'") {
        val graph = TestGraph()
        graph.sprints.upsertAll(listOf(sprint { id = "S24"; starts(2026, 9, 1); committed(36); active() })).shouldBeRight()
        Then("nothing is closed") {
            graph.closeSprint().shouldBeRight().shouldBeNull()
            graph.bus.published shouldHaveSize 0
        }
        Then("once ended, unpointed done tickets count as one") {
            graph.settings.save(graph.settings.load().shouldBeRight().withMetrics(MetricsSettings(countUnpointedAsOne = true))).shouldBeRight()
            graph.sprints.upsertAll(listOf(sprint { id = "S24"; starts(2026, 8, 20); lasts(14); committed(36); active() })).shouldBeRight()
            graph.tickets.upsertAll(listOf(ticket { key("PT-9"); sprint("S24"); unpointed(); created(2026, 8, 21); started(); done(1.days) })).shouldBeRight()
            graph.closeSprint().shouldBeRight().shouldNotBeNull().delivered shouldBe storyPoints(1)
        }
    }
})
