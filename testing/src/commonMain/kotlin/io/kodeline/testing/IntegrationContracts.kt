package io.kodeline.testing

import arrow.core.getOrElse
import io.kodeline.domain.model.BoardId
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.JiraProject
import io.kodeline.domain.model.LinesChanged
import io.kodeline.domain.model.MergeRequestState
import io.kodeline.domain.model.RepositoryRef
import io.kodeline.domain.model.ReviewOutcome
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintState
import io.kodeline.domain.model.SprintWindow
import io.kodeline.domain.model.TicketRole
import io.kodeline.domain.model.TicketStatus
import io.kodeline.domain.model.TicketType
import io.kodeline.domain.port.IssueTrackerPort
import io.kodeline.domain.port.SourceControlPort
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

// One recorded dataset per port. The API adapter and the CLI adapter of the same source must
// both map their fixtures onto exactly these domain values: that is the proof that they are
// interchangeable behind the port.
object SourceControlDataset {
    val window: SprintWindow = SprintWindow.of(LocalDate(2026, 9, 1), LocalDate(2026, 9, 14)).getOrElse { error(it.message) }
    const val LOGIN = "lcamilo"
    const val NAMESPACE = "kodeline"
    const val REPOSITORY = "payments"
    fun repository(source: SourceSystem) = RepositoryRef(source, NAMESPACE, REPOSITORY)

    // Merged merge request #311 by me: 3 commits, +120/-30, 4 files, one ChangesRequested review by bob
    // (so reviewRounds = 1 + changes requested = 2) and 4 comments in total.
    val mergedOpenedAt: Instant = Instant.parse("2026-09-02T09:00:00Z")
    val mergedAt: Instant = Instant.parse("2026-09-04T15:30:00Z")

    // Open merge request #318 by me: 1 commit, +40/-12, 2 files, no reviews (reviewRounds = 1), no comments.
    val openOpenedAt: Instant = Instant.parse("2026-09-10T08:00:00Z")

    const val FIRST_SHA = "a1b2c3d4e5f60718293a4b5c6d7e8f9012345678"
    val firstCommitAt: Instant = Instant.parse("2026-09-03T10:15:00Z")
    const val SECOND_SHA = "0f1e2d3c4b5a69788796a5b4c3d2e1f0abcdef12"
    val secondCommitAt: Instant = Instant.parse("2026-09-11T14:00:00Z")

    // Review received from bob on #311 (requestedAt = the merge request's openedAt).
    val receivedSubmittedAt: Instant = Instant.parse("2026-09-03T11:00:00Z")

    // Review given by me on alice's #305 (requestedAt = #305 openedAt).
    val givenRequestedAt: Instant = Instant.parse("2026-09-05T09:00:00Z")
    val givenSubmittedAt: Instant = Instant.parse("2026-09-05T13:00:00Z")
}

abstract class SourceControlContract(source: SourceSystem, factory: suspend () -> SourceControlPort) : BehaviorSpec({
    val repository = SourceControlDataset.repository(source)

    Given("the recorded ${source.name} fixtures") {
        val port = factory()
        val me = port.whoAmI().shouldBeRight()

        Then("whoAmI returns my login for the source") {
            port.source shouldBe source
            me.source shouldBe source
            me.login shouldBe SourceControlDataset.LOGIN
        }

        Then("merge requests are mapped with state, timestamps, review rounds, files, comments, and only my commits and lines") {
            val mergeRequests = port.mergeRequests(me, SourceControlDataset.window).shouldBeRight().sortedBy { it.number }
            mergeRequests.map { it.number } shouldBe listOf(311, 318)
            val merged = mergeRequests[0]
            merged.developerId shouldBe DeveloperId(SourceControlDataset.LOGIN)
            merged.repository shouldBe repository
            merged.title shouldBe "PAY-1203 Retry failed payments"
            merged.sourceBranch shouldBe "feature/pay-1203-retry"
            merged.state shouldBe MergeRequestState.Merged
            merged.openedAt shouldBe SourceControlDataset.mergedOpenedAt
            merged.mergedAt shouldBe SourceControlDataset.mergedAt
            merged.commitsCount shouldBe 1
            merged.linesChanged shouldBe LinesChanged.of(80, 10).getOrElse { error(it.message) }
            merged.reviewRounds shouldBe 2
            merged.filesChanged shouldBe 4
            merged.commentsCount shouldBe 4
            merged.linkedTicket.shouldBeNull()
            // The comments behind the count, oldest first, each linking to itself at the source,
            // the inline ones with their file; and the paths of the files changed.
            merged.comments.map { Triple(it.author, it.excerpt, it.path) } shouldBe listOf(
                Triple("bob", "Backoff should be configurable.", "src/main/kotlin/Retry.kt"),
                Triple("bob", "Missing test for the timeout path.", "src/test/kotlin/RetryTest.kt"),
                Triple("bob", "Also please rename retryCount.", "src/main/kotlin/Retry.kt"),
                Triple("lcamilo", "Done, thanks.", null),
            )
            merged.comments.first().createdAt shouldBe Instant.parse("2026-09-03T10:40:00Z")
            merged.comments.forEach { it.url.shouldNotBeNull() shouldContain "311#" }
            merged.comments.map { it.id }.toSet().size shouldBe 4
            merged.files shouldBe listOf("src/main/kotlin/Retry.kt", "src/main/kotlin/RetryPolicy.kt", "src/test/kotlin/RetryTest.kt", "README.md")
            val open = mergeRequests[1]
            open.title shouldBe "Refactor billing client"
            open.sourceBranch shouldBe "refactor/billing-client"
            open.state shouldBe MergeRequestState.Open
            open.openedAt shouldBe SourceControlDataset.openOpenedAt
            open.mergedAt.shouldBeNull()
            open.commitsCount shouldBe 1
            open.linesChanged shouldBe LinesChanged.of(40, 12).getOrElse { error(it.message) }
            open.reviewRounds shouldBe 1
            open.filesChanged shouldBe 2
            open.commentsCount shouldBe 0
            open.comments shouldBe emptyList()
            open.files shouldBe listOf("src/main/kotlin/BillingClient.kt", "src/main/kotlin/BillingConfig.kt")
        }

        Then("commits are mapped with sha, time, message and lines") {
            val commits = port.commits(me, SourceControlDataset.window).shouldBeRight().sortedBy { it.occurredAt }
            commits.map { it.sha.value } shouldBe listOf(SourceControlDataset.FIRST_SHA, SourceControlDataset.SECOND_SHA)
            commits[0].developerId shouldBe DeveloperId(SourceControlDataset.LOGIN)
            commits[0].repository shouldBe repository
            commits[0].occurredAt shouldBe SourceControlDataset.firstCommitAt
            commits[0].message shouldBe "PAY-1203 retry on timeout"
            commits[0].linesChanged shouldBe LinesChanged.of(80, 10).getOrElse { error(it.message) }
            commits[1].occurredAt shouldBe SourceControlDataset.secondCommitAt
            commits[1].message shouldBe "Refactor billing client"
            commits[1].linesChanged shouldBe LinesChanged.of(40, 12).getOrElse { error(it.message) }
        }

        Then("reviews cover both directions: received on my merge requests and given on others'") {
            val reviews = port.reviews(me, SourceControlDataset.window).shouldBeRight().sortedBy { it.submittedAt }
            reviews.map { it.mergeRequest.number } shouldBe listOf(311, 305)
            val received = reviews[0]
            received.developerId shouldBe DeveloperId("bob")
            received.authorOfMergeRequest shouldBe DeveloperId(SourceControlDataset.LOGIN)
            received.mergeRequest.repository shouldBe repository
            received.outcome shouldBe ReviewOutcome.ChangesRequested
            received.commentsCount shouldBe 3
            received.requestedAt shouldBe SourceControlDataset.mergedOpenedAt
            received.submittedAt shouldBe SourceControlDataset.receivedSubmittedAt
            val given = reviews[1]
            given.developerId shouldBe DeveloperId(SourceControlDataset.LOGIN)
            given.authorOfMergeRequest shouldBe DeveloperId("alice")
            given.outcome shouldBe ReviewOutcome.Approved
            given.commentsCount shouldBe 2
            given.requestedAt shouldBe SourceControlDataset.givenRequestedAt
            given.submittedAt shouldBe SourceControlDataset.givenSubmittedAt
        }
    }
})

object IssueTrackerDataset {
    val window: SprintWindow = SourceControlDataset.window
    val board = BoardId("12")
    const val ACCOUNT_ID = "acc-1"
    const val LOGIN = "luis@example.com"
}

abstract class IssueTrackerContract(factory: suspend () -> IssueTrackerPort) : BehaviorSpec({
    Given("the recorded Jira fixtures") {
        val port = factory()
        val me = port.whoAmI().shouldBeRight()

        Then("whoAmI returns my account id and login") {
            me.source shouldBe SourceSystem.Jira
            me.externalId shouldBe IssueTrackerDataset.ACCOUNT_ID
            me.login shouldBe IssueTrackerDataset.LOGIN
        }

        Then("sprints of the board are mapped with window, state, points and ticket keys") {
            val sprints = port.sprints(IssueTrackerDataset.board).shouldBeRight().sortedBy { it.window.start }
            sprints.map { it.id.value } shouldBe listOf("23", "24")
            val closed = sprints[0]
            closed.name shouldBe "Sprint 23"
            closed.window.start shouldBe LocalDate(2026, 8, 18)
            closed.window.end shouldBe LocalDate(2026, 8, 31)
            closed.state shouldBe SprintState.Closed
            closed.committed.value shouldBe 32
            closed.delivered.value shouldBe 30
            closed.ticketKeys.map { it.value } shouldContainExactlyInAnyOrder listOf("PT-1190", "PT-1195")
            val active = sprints[1]
            active.name shouldBe "Sprint 24"
            active.window.start shouldBe LocalDate(2026, 9, 1)
            active.window.end shouldBe LocalDate(2026, 9, 14)
            active.state shouldBe SprintState.Active
            active.committed.value shouldBe 36
            active.delivered.value shouldBe 5
            active.ticketKeys.map { it.value } shouldContainExactlyInAnyOrder listOf("PT-1203", "PT-1210", "PT-1215")
        }

        Then("boards of a project are listed with id, name and type") {
            port.boards("PT").shouldBeRight().map { Triple(it.id, it.name, it.type) } shouldBe listOf(Triple(BoardId("12"), "PT board", "scrum"), Triple(BoardId("13"), "PT kanban", "kanban"))
        }

        Then("projects the account can see are listed with key and name") {
            port.projects().shouldBeRight() shouldBe listOf(JiraProject("PT", "Performance Tracker"), JiraProject("OPS", "Operations"))
        }

        Then("my tickets in the window are mapped with type, status, points, sprint and timestamps") {
            val tickets = port.tickets(me, IssueTrackerDataset.window).shouldBeRight().sortedBy { it.key.value }
            tickets.map { it.key.value } shouldBe listOf("PT-1203", "PT-1210", "PT-1215")
            val done = tickets[0]
            done.summary shouldBe "Retry failed payments"
            done.type shouldBe TicketType.Story
            done.status shouldBe TicketStatus.Done
            done.storyPoints.shouldNotBeNull().value shouldBe 5
            done.sprintId?.value shouldBe "24"
            done.assignee shouldBe DeveloperId(IssueTrackerDataset.ACCOUNT_ID)
            done.roles shouldBe setOf(TicketRole.Assignee, TicketRole.Reporter, TicketRole.Commenter)
            done.createdAt shouldBe Instant.parse("2026-09-01T08:00:00Z")
            done.startedAt shouldBe Instant.parse("2026-09-02T09:00:00Z")
            done.doneAt shouldBe Instant.parse("2026-09-05T16:00:00Z")
            // Everyone's comments, the Atlassian document body read as text; links from this side.
            done.comments.map { Triple(it.id.value, it.author, it.excerpt) } shouldBe listOf(
                Triple("1", "Luís Camilo", "Retries now back off; @Ana Lima please check the limits."),
                Triple("2", "Ana Lima", "Limits look fine."),
            )
            done.comments.first().createdAt shouldBe Instant.parse("2026-09-03T10:00:00Z")
            done.links.map { Triple(it.key.value, it.relation, it.summary) } shouldBe listOf(
                Triple("PT-1210", "blocks", "Billing client refactor"),
                Triple("OPS-7", "relates to", "Payment gateway limits"),
            )
            val inProgress = tickets[1]
            inProgress.summary shouldBe "Billing client refactor"
            inProgress.type shouldBe TicketType.Task
            inProgress.status shouldBe TicketStatus.InProgress
            inProgress.storyPoints.shouldNotBeNull().value shouldBe 3
            inProgress.createdAt shouldBe Instant.parse("2026-09-03T08:00:00Z")
            inProgress.startedAt shouldBe Instant.parse("2026-09-08T10:00:00Z")
            inProgress.doneAt.shouldBeNull()
            inProgress.roles shouldBe setOf(TicketRole.Assignee, TicketRole.Reporter)
            val todo = tickets[2]
            todo.summary shouldBe "Invoice rounding error"
            todo.type shouldBe TicketType.Bug
            todo.status shouldBe TicketStatus.ToDo
            todo.storyPoints.shouldBeNull()
            todo.createdAt shouldBe Instant.parse("2026-09-10T08:00:00Z")
            todo.startedAt.shouldBeNull()
        }
    }
})
