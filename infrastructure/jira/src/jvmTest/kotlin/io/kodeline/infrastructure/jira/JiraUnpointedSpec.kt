package io.kodeline.infrastructure.jira

import io.kodeline.domain.model.BoardId
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe

// Teams that do not estimate still get a velocity when unpointed issues count as one.
class JiraUnpointedSpec : BehaviorSpec({
    Given("the recorded board with one unpointed issue in sprint 24") {
        val counting = JiraRestIssueTracker(mockJiraHttp(), { "luis@example.com:token" }, "https://kodeline.atlassian.net", unpointedCountsAsOne = true)
        val plain = JiraRestIssueTracker(mockJiraHttp(), { "luis@example.com:token" }, "https://kodeline.atlassian.net")
        Then("committed grows by one for that issue, delivered stays, and pointed sprints are unchanged") {
            val sprints = counting.sprints(BoardId("12")).shouldBeRight().associateBy { it.id.value }
            sprints.getValue("24").committed.value shouldBe 37
            sprints.getValue("24").delivered.value shouldBe 5
            sprints.getValue("23").committed.value shouldBe 32
            plain.sprints(BoardId("12")).shouldBeRight().first { it.id.value == "24" }.committed.value shouldBe 36
        }
    }
})
