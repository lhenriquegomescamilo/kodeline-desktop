package io.kodeline.domain.dsl

import io.kodeline.domain.model.MergeRequestState
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintState
import io.kodeline.domain.model.TicketStatus
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.days
import kotlinx.datetime.LocalDate

class BuildersSpec : BehaviorSpec({
    Given("builders with defaults") {
        Then("each produces a valid aggregate anchored on the fixture date") {
            developer().id.value shouldBe "me"
            sprint().window.start shouldBe LocalDate(2026, 9, 1)
            sprint().window.end shouldBe LocalDate(2026, 9, 14)
            sprint().state shouldBe SprintState.Planned
            commit().occurredAt shouldBe FixtureTime.instant
            mergeRequest().state shouldBe MergeRequestState.Open
            review().firstResponseDelay.inWholeHours shouldBe 4
            ticket().status shouldBe TicketStatus.ToDo
        }
    }

    Given("compound verbs") {
        Then("they derive consistent state") {
            val mr = mergeRequest { opened(2026, 9, 1); merged(after = 2.days); repository(SourceSystem.GitHub, "org", "repo") }
            mr.state shouldBe MergeRequestState.Merged
            mr.mergedAt shouldBe FixtureTime.at(2026, 9, 3)
            mr.source shouldBe SourceSystem.GitHub

            val done = ticket { key("PAY-7"); points(5); started(1.days); done(3.days) }
            done.status shouldBe TicketStatus.Done
            done.cycleTime.shouldNotBeNull().duration shouldBe 3.days
            done.storyPoints.shouldNotBeNull().value shouldBe 5

            developer { github("me-gh"); gitlab("me-gl"); jira("acc-1") }.identities.size shouldBe 3
        }
    }

    Given("a malformed fixture literal") {
        Then("the builder fails loudly: fixtures are programming errors, not domain Lefts") {
            shouldThrow<IllegalArgumentException> { ticket { key("bad key") } }
            shouldThrow<IllegalArgumentException> { commit { sha = "xyz" } }
        }
    }
})
