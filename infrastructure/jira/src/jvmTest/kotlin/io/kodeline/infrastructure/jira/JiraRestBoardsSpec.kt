package io.kodeline.infrastructure.jira

import io.kodeline.domain.error.IssueTrackerError
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.JiraBoard
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe

class JiraRestBoardsSpec : BehaviorSpec({
    val tracker = JiraRestIssueTracker(mockJiraHttp(), { "luis@example.com:token" }, "https://kodeline.atlassian.net")

    Given("boards across two pages, no project filter") {
        Then("every page is read and the project key comes from the board location") {
            tracker.boards(null).shouldBeRight() shouldBe listOf(
                JiraBoard(BoardId("2"), "LT board", "simple", "LT"),
                JiraBoard(BoardId("10"), "OPS board", "scrum", "OPS"),
                JiraBoard(BoardId("127"), "Project Core", "kanban", "IKI"),
            )
        }
    }

    Given("a project key Jira does not know") {
        Then("the 400 surfaces Jira's own explanation instead of a bare status") {
            tracker.boards("CUS").shouldBeLeft() shouldBe IssueTrackerError.Rejected("No project could be found with key 'CUS'.")
        }
    }
})
