package io.kodeline.domain.service

import io.kodeline.domain.dsl.commit
import io.kodeline.domain.dsl.mergeRequest
import io.kodeline.domain.dsl.repository
import io.kodeline.domain.dsl.review
import io.kodeline.domain.dsl.sprint
import io.kodeline.domain.dsl.storyPoints
import io.kodeline.domain.dsl.ticket
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.SourceSystem
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.days

class SprintScorerSpec : BehaviorSpec({
    val me = DeveloperId("me")
    val payments = repository(SourceSystem.GitLab, "kodeline", "payments")
    val web = repository(SourceSystem.GitHub, "kodeline", "web")

    Given("sprint 24 (1-14 September) with my contributions in and out of its window") {
        val current = sprint { id = "S24"; starts(2026, 9, 1); active() }
        val contributions = listOf(
            commit { sha = "1111111"; on(2026, 9, 2); repository = payments },
            commit { sha = "2222222"; on(2026, 9, 5); repository = payments },
            commit { sha = "3333333"; on(2026, 9, 14, 23); repository = web },
            commit { sha = "4444444"; on(2026, 8, 30); repository = payments },
            commit { sha = "5555555"; on(2026, 9, 3); author = "alice" },
            mergeRequest { number = 1; opened(2026, 9, 1); merged(after = 2.days); repository = payments },
            mergeRequest { number = 2; opened(2026, 9, 4); merged(after = 1.days); repository = payments },
            mergeRequest { number = 3; opened(2026, 9, 6); open() },
            review { reviewer = "me"; author = "alice"; requested(2026, 9, 7) },
            review { reviewer = "bob"; author = "me"; requested(2026, 9, 7) },
        )
        val tickets = listOf(
            ticket { key("PT-1"); sprint("S24"); points(5); started(); done(2.days) },
            ticket { key("PT-2"); sprint("S24"); points(3); started(); done(4.days) },
            ticket { key("PT-3"); sprint("S24"); unpointed(); started(); done(3.days) },
            ticket { key("PT-4"); sprint("S24"); points(8); started() },
            ticket { key("PT-5"); sprint("S23"); points(2); created(2026, 8, 1); started(); done(1.days) },
        )

        When("scored against 2 commits in the previous sprint") {
            val card = SprintScorer.score(current, contributions, tickets, me, previousSprintCommits = 2)

            Then("only my work inside the window counts") {
                card.commits shouldBe 3
                card.mergeRequestsMerged shouldBe 2
                card.reviewsGiven shouldBe 1
                card.ticketsDone shouldBe 3
                card.pointsDelivered shouldBe storyPoints(8)
                card.averageCycleTime.shouldNotBeNull().duration shouldBe 3.days
                card.contributionsByRepository.map { it.repository.name to it.count } shouldBe listOf("payments" to 4, "web" to 1)
                card.contributionsByRepository.first().let { it.commits to it.mergeRequests } shouldBe (2 to 2)
                card.deltaCommitsVsPreviousSprint.shouldNotBeNull() shouldBe (50.0 plusOrMinus 1e-9)
            }
        }

        When("scored together with sprint 23 (18-31 August)") {
            val previous = sprint { id = "S23"; starts(2026, 8, 18); closed() }
            val card = SprintScorer.score(listOf(current, previous), contributions, tickets, me)
            Then("work inside either window and tickets of either sprint add up") {
                card.sprintIds shouldBe setOf(current.id, previous.id)
                card.commits shouldBe 4
                card.ticketsDone shouldBe 4
                card.pointsDelivered shouldBe storyPoints(10)
            }
        }

        When("unpointed tickets count as one") {
            Then("the delivered points include them") {
                SprintScorer.score(current, contributions, tickets, me, countUnpointedAsOne = true).pointsDelivered shouldBe storyPoints(9)
            }
        }
    }
})
