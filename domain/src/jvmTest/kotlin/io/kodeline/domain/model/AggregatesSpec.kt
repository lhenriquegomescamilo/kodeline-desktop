package io.kodeline.domain.model

import io.kodeline.domain.dsl.FixtureTime
import io.kodeline.domain.dsl.developer
import io.kodeline.domain.dsl.mergeRequest
import io.kodeline.domain.dsl.review
import io.kodeline.domain.dsl.sprint
import io.kodeline.domain.dsl.storyPoints
import io.kodeline.domain.dsl.ticket
import io.kodeline.domain.dsl.ticketKey
import io.kodeline.domain.error.ValidationError
import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

class AggregatesSpec : BehaviorSpec({
    Given("a developer") {
        When("two identities share a source") {
            Then("construction is refused") {
                Developer.of(
                    DeveloperId("me"), "Eu",
                    setOf(SourceIdentity(SourceSystem.GitHub, "1", "a"), SourceIdentity(SourceSystem.GitHub, "2", "b")),
                ).shouldBeLeft().shouldBeInstanceOf<ValidationError.Inconsistent>()
            }
        }
        When("an identity is linked for a source that already has one") {
            val linked = developer { github("old") }.linkIdentity(SourceIdentity(SourceSystem.GitHub, "42", "new"))
            Then("it replaces the previous one, keeping one per source") {
                linked.identities shouldHaveSize 1
                linked.identity(SourceSystem.GitHub)?.login shouldBe "new"
            }
        }
    }

    Given("a planned sprint") {
        val planned = sprint { committed(30) }
        Then("it cannot be closed before it is active") {
            planned.close(storyPoints(10)).shouldBeLeft().shouldBeInstanceOf<ValidationError.InvalidTransition>()
        }
        Then("activating then closing fixes the delivered points") {
            val closed = planned.activate().shouldBeRight().close(storyPoints(26)).shouldBeRight()
            closed.state shouldBe SprintState.Closed
            closed.delivered shouldBe storyPoints(26)
            closed.commit(storyPoints(1), emptySet()).shouldBeLeft()
        }
        Then("predictability is undefined without commitment") {
            sprint { committed(0); delivered(5) }.predictability.shouldBeNull()
            sprint { committed(36); delivered(34) }.predictability!! shouldBe (34.0 / 36)
        }
        Then("overlapping sprints are reported as pairs") {
            val a = sprint { id = "A"; starts(2026, 9, 1) }
            val b = sprint { id = "B"; starts(2026, 9, 10) }
            val c = sprint { id = "C"; starts(2026, 9, 15) }
            listOf(a, c).overlappingPairs().shouldBeEmpty()
            listOf(a, b, c).overlappingPairs().map { (x, y) -> x.id.value to y.id.value } shouldBe listOf("A" to "B", "B" to "C")
        }
    }

    Given("a merge request") {
        Then("merged state requires mergedAt and vice versa") {
            Contribution.MergeRequest.of(
                DeveloperId("me"), RepositoryRef(SourceSystem.GitLab, "a", "b"), 1, "t", "b",
                MergeRequestState.Merged, FixtureTime.instant, mergedAt = null,
            ).shouldBeLeft().shouldBeInstanceOf<ValidationError.Inconsistent>()
            Contribution.MergeRequest.of(
                DeveloperId("me"), RepositoryRef(SourceSystem.GitLab, "a", "b"), 1, "t", "b",
                MergeRequestState.Open, FixtureTime.instant, mergedAt = FixtureTime.instant,
            ).shouldBeLeft()
        }
        Then("it cannot be merged before it was opened") {
            mergeRequest { }.merge(FixtureTime.instant - 1.hours).shouldBeLeft()
            val merged = mergeRequest { }.merge(FixtureTime.instant + 2.days).shouldBeRight()
            merged.isMerged shouldBe true
            merged.occurredAt shouldBe FixtureTime.instant + 2.days
        }
        Then("an existing ticket link is never overwritten") {
            val linked = mergeRequest { linked("PAY-1") }.linkTo(ticketKey("PAY-2"))
            linked.linkedTicket shouldBe ticketKey("PAY-1")
            mergeRequest { }.linkTo(ticketKey("PAY-2")).linkedTicket shouldBe ticketKey("PAY-2")
        }
    }

    Given("a review") {
        Then("it cannot be submitted before it was requested") {
            Contribution.Review.of(
                DeveloperId("me"), MergeRequestRef(RepositoryRef(SourceSystem.GitHub, "a", "b"), 1), DeveloperId("alice"),
                ReviewOutcome.Approved, 0, requestedAt = FixtureTime.instant, submittedAt = FixtureTime.instant - 1.hours,
            ).shouldBeLeft()
        }
        Then("the first response delay is derived") {
            review { submitted(after = 4.hours) }.firstResponseDelay shouldBe 4.hours
        }
    }

    Given("a ticket") {
        Then("in-flight statuses need startedAt and Done needs doneAt") {
            Ticket.of(ticketKey("PT-1"), "s", TicketType.Task, TicketStatus.InProgress, DeveloperId("me"), FixtureTime.instant)
                .shouldBeLeft().shouldBeInstanceOf<ValidationError.Inconsistent>()
            Ticket.of(ticketKey("PT-1"), "s", TicketType.Task, TicketStatus.Done, DeveloperId("me"), FixtureTime.instant)
                .shouldBeLeft()
            Ticket.of(ticketKey("PT-1"), "s", TicketType.Task, TicketStatus.ToDo, DeveloperId("me"), FixtureTime.instant, doneAt = FixtureTime.instant)
                .shouldBeLeft()
        }
        Then("cycle time exists only once Done and is estimated when it skipped InProgress") {
            ticket { started() }.cycleTime.shouldBeNull()
            val done = ticket { started(1.days); done(3.days) }
            done.cycleTime.shouldNotBeNull().duration shouldBe 3.days
            done.cycleTimeEstimated shouldBe false
            val straightToDone = ticket { done(2.days) }
            straightToDone.cycleTime.shouldNotBeNull().duration shouldBe 2.days
            straightToDone.cycleTimeEstimated shouldBe true
        }
        Then("transitions follow ToDo -> InProgress -> InReview -> Done") {
            val started = ticket { }.start(FixtureTime.instant + 1.days).shouldBeRight()
            started.status shouldBe TicketStatus.InProgress
            started.start(FixtureTime.instant).shouldBeLeft()
            val reviewed = started.sendToReview().shouldBeRight()
            reviewed.status shouldBe TicketStatus.InReview
            reviewed.markDone(FixtureTime.instant).shouldBeLeft()
            val done = reviewed.markDone(FixtureTime.instant + 3.days).shouldBeRight()
            done.isDone shouldBe true
            done.markDone(FixtureTime.instant + 4.days).shouldBeLeft()
        }
    }
})
