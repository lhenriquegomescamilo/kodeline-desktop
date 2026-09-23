package io.kodeline.domain.service

import io.kodeline.domain.dsl.sprint
import io.kodeline.domain.dsl.ticket
import io.kodeline.domain.model.Sprint
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

// Oracle from docs/METRICS.md: S17..S24.
class VelocityCalculatorSpec : BehaviorSpec({
    val committed = listOf(30, 30, 30, 32, 32, 34, 34, 36)
    val delivered = listOf(26, 24, 28, 26, 30, 32, 30, 34)

    fun closedSprints(): List<Sprint> = committed.indices.map { i ->
        sprint {
            id = "S${17 + i}"
            name = "Sprint ${17 + i}"
            starts(LocalDate(2026, 5, 19).plus(14 * i, DateTimeUnit.DAY))
            committed(committed[i])
            delivered(delivered[i])
            closed()
        }
    }

    Given("eight closed sprints S17..S24") {
        val report = VelocityCalculator.calculate(closedSprints().shuffled())

        Then("average is 28.75, predictability 230/258 and trend +5.5") {
            report.series shouldHaveSize 8
            report.series.map { it.sprint.id.value } shouldBe (17..24).map { "S$it" }
            report.average shouldBe (28.75 plusOrMinus 1e-9)
            report.predictability shouldBe (230.0 / 258 plusOrMinus 1e-9)
            report.trend.shouldNotBeNull() shouldBe (5.5 plusOrMinus 1e-9)
            report.series.last().predictability.shouldNotBeNull() shouldBe (34.0 / 36 plusOrMinus 1e-9)
        }
    }

    Given("seven closed sprints") {
        val report = VelocityCalculator.calculate(closedSprints().take(7))
        Then("the trend compares the last three with the three before and the average uses the sprints that exist") {
            report.trend.shouldNotBeNull() shouldBe ((30 + 32 + 30) / 3.0 - (24 + 28 + 26) / 3.0 plusOrMinus 1e-9)
            report.average shouldBe (delivered.take(7).average() plusOrMinus 1e-9)
        }
    }

    Given("fewer than four closed sprints") {
        Then("there is no trend") { VelocityCalculator.calculate(closedSprints().take(3)).trend.shouldBeNull() }
    }

    Given("an active sprint and a sprint with nothing committed") {
        val sprints = closedSprints() +
            sprint { id = "S25"; starts(2026, 9, 8); committed(40); delivered(3); active() } +
            sprint { id = "S16"; starts(2026, 5, 5); committed(0); delivered(9); closed() }
        val report = VelocityCalculator.calculate(sprints)
        Then("the active one never counts and the uncommitted one leaves the predictability aggregate") {
            report.series.map { it.sprint.id.value } shouldBe (17..24).map { "S$it" }
            report.predictability shouldBe (230.0 / 258 plusOrMinus 1e-9)
        }
        Then("with a wider window the uncommitted sprint is in the series but not in predictability") {
            val wide = VelocityCalculator.calculate(sprints, lastN = 9)
            wide.series.first().sprint.id.value shouldBe "S16"
            wide.series.first().predictability.shouldBeNull()
            wide.predictability shouldBe (230.0 / 258 plusOrMinus 1e-9)
        }
    }

    Given("sprints re-scored from my tickets") {
        val sprints = listOf(
            sprint { id = "S23"; starts(2026, 8, 18); committed(32); delivered(30); closed() },
            sprint { id = "S24"; starts(2026, 9, 1); committed(36); active() },
        )
        val tickets = listOf(
            ticket { key("PT-1"); sprint("S23"); points(5); created(2026, 8, 19); started(); done() },
            ticket { key("PT-2"); sprint("S23"); unpointed(); created(2026, 8, 20); started(); done() },
            ticket { key("PT-3"); sprint("S24"); points(8); created(2026, 9, 2); started() },
            ticket { key("PT-4"); sprint("S24"); points(3); created(2026, 9, 3); started(); done() },
            ticket { key("PT-9"); points(13); created(2026, 9, 3) },
        )
        Then("committed is the points of my tickets in the sprint and delivered those of the done ones") {
            val personal = VelocityCalculator.personal(sprints, tickets)
            personal.map { it.committed.value to it.delivered.value } shouldBe listOf(5 to 5, 11 to 3)
            VelocityCalculator.personal(sprints, tickets, countUnpointedAsOne = true).first().committed.value shouldBe 6
            personal.map { it.id } shouldBe sprints.map { it.id }
        }
    }

    Given("no closed sprints") {
        Then("the report is empty") { VelocityCalculator.calculate(emptyList()).series shouldHaveSize 0 }
    }
})
