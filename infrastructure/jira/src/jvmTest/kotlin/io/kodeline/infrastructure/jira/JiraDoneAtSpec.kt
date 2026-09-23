package io.kodeline.infrastructure.jira

import io.kodeline.domain.model.TicketStatus
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Instant

// Real Done issues are not always resolved: the mapping must still produce a timestamp.
class JiraDoneAtSpec : BehaviorSpec({
    fun issue(json: String) = jiraJson.decodeFromString<IssueJson>(json)
    val base = """"key":"CUS-1974","fields":{"summary":"x","issuetype":{"name":"Story"},"status":{"name":"Shipped","statusCategory":{"key":"done"}},"assignee":{"accountId":"acc-1"},"created":"2026-09-01T08:00:00.000+0000","updated":"2026-09-10T12:00:00.000+0000"}"""

    Given("a Done issue without resolution date whose changelog moved it to a custom 'Shipped' status") {
        val ticket = issue("""{$base,"changelog":{"histories":[{"created":"2026-09-02T09:00:00.000+0000","items":[{"field":"status","toString":"In Progress"}]},{"created":"2026-09-05T16:00:00.000+0000","items":[{"field":"status","toString":"Shipped"}]}]}}""").toTicket("customfield_10039").shouldBeRight()
        Then("doneAt is the transition into the current status and startedAt the first in-flight one") {
            ticket.status shouldBe TicketStatus.Done
            ticket.doneAt shouldBe Instant.parse("2026-09-05T16:00:00Z")
            ticket.startedAt shouldBe Instant.parse("2026-09-02T09:00:00Z")
        }
    }

    Given("a Done issue with no changelog at all") {
        val ticket = issue("{$base}").toTicket("customfield_10039").shouldBeRight()
        Then("doneAt falls back to the last update and the cycle time is marked estimated") {
            ticket.doneAt shouldBe Instant.parse("2026-09-10T12:00:00Z")
            ticket.cycleTimeEstimated shouldBe true
        }
    }

    Given("a changelog that started the issue after it was done (reopened by hand)") {
        val ticket = issue("""{$base,"changelog":{"histories":[{"created":"2026-09-05T16:00:00.000+0000","items":[{"field":"status","toString":"Done"}]},{"created":"2026-09-08T09:00:00.000+0000","items":[{"field":"status","toString":"In Progress"}]},{"created":"2026-09-09T09:00:00.000+0000","items":[{"field":"status","toString":"Shipped"}]}]}}""").toTicket("customfield_10039").shouldBeRight()
        Then("timestamps stay consistent with the aggregate's invariants") {
            (ticket.startedAt!! <= ticket.doneAt!!) shouldBe true
            ticket.doneAt shouldBe Instant.parse("2026-09-09T09:00:00Z")
        }
    }
})
