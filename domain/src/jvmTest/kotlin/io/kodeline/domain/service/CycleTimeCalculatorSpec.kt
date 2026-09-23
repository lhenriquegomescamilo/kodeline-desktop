package io.kodeline.domain.service

import io.kodeline.domain.dsl.ticket
import io.kodeline.domain.model.TicketType
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

// Oracle from docs/METRICS.md: Story 3.2 d, Task 1.2 d, Bug 0.8 d, average 2.4 d.
class CycleTimeCalculatorSpec : BehaviorSpec({
    fun done(key: Int, type: TicketType, days: Double) = ticket {
        key("PT-$key")
        when (type) {
            TicketType.Story -> story()
            TicketType.Task -> task()
            TicketType.Bug -> bug()
        }
        started(1.days)
        done((days * 24).hours)
    }

    Given("five stories, two tasks and one bug done") {
        val tickets = listOf(
            done(1, TicketType.Story, 2.0), done(2, TicketType.Story, 3.0), done(3, TicketType.Story, 3.2),
            done(4, TicketType.Story, 3.4), done(5, TicketType.Story, 4.4),
            done(6, TicketType.Task, 1.0), done(7, TicketType.Task, 1.4),
            done(8, TicketType.Bug, 0.8),
            ticket { key("PT-9"); started() },
        )
        val report = CycleTimeCalculator.calculate(tickets)

        Then("medians per type are 3.2, 1.2 and 0.8 days and the average is 2.4 days") {
            report.ticketsDone shouldBe 8
            report.medianByType.getValue(TicketType.Story).inDays shouldBe (3.2 plusOrMinus 1e-6)
            report.medianByType.getValue(TicketType.Task).inDays shouldBe (1.2 plusOrMinus 1e-6)
            report.medianByType.getValue(TicketType.Bug).inDays shouldBe (0.8 plusOrMinus 1e-6)
            report.average.shouldNotBeNull().inDays shouldBe (2.4 plusOrMinus 1e-6)
        }
    }

    Given("no done tickets") {
        Then("there is no average") { CycleTimeCalculator.calculate(listOf(ticket { started() })).average.shouldBeNull() }
    }
})
