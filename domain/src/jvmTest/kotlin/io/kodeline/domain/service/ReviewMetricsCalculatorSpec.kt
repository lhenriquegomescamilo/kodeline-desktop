package io.kodeline.domain.service

import io.kodeline.domain.dsl.FixtureTime
import io.kodeline.domain.dsl.mergeRequest
import io.kodeline.domain.dsl.review
import io.kodeline.domain.dsl.sprint
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.SprintId
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

// Oracle from docs/METRICS.md: 6 given (median 4 h, 5.2 comments, 67 %), received on 9 merged
// MRs (24 comments, 6 h, 6 of 9 first time, 4 reviewers, 1.4 iterations).
class ReviewMetricsCalculatorSpec : BehaviorSpec({
    val me = DeveloperId("me")

    Given("six reviews given by me") {
        val delays = listOf(2, 3, 4, 4, 6, 8)
        val comments = listOf(5, 5, 5, 5, 5, 6)
        val given = delays.indices.map { i ->
            review {
                reviewer = "me"; author = "alice"; number = 100 + i; this.comments = comments[i]
                requested(FixtureTime.instant + i.days)
                submitted(after = delays[i].hours)
                if (i < 4) approved() else changesRequested()
            }
        }
        val currentSprint = sprint { id = "S24"; starts(2026, 9, 1) }

        Then("count, median response, comments per review and approval rate match the oracle") {
            val metrics = ReviewMetricsCalculator.calculate(given, emptyList(), me, listOf(currentSprint)).given
            metrics.reviewsGiven shouldBe 6
            metrics.medianFirstResponse shouldBe 4.hours
            metrics.commentsPerReview shouldBe (31.0 / 6 plusOrMinus 1e-9)
            metrics.approvalRate.shouldNotBeNull() shouldBe (4.0 / 6 plusOrMinus 1e-9)
            metrics.reviewsPerSprint shouldBe mapOf(SprintId("S24") to 6)
        }
    }

    Given("nine merged merge requests of mine, each reviewed by a colleague") {
        val firstReviewAfterHours = listOf(4, 5, 6, 6, 6, 7, 8, 2, 10)
        val reviewers = listOf("alice", "bob", "carol", "dave", "alice", "bob", "carol", "dave", "alice")
        val commentsReceived = listOf(2, 3, 2, 3, 2, 3, 3, 3, 3)
        val rounds = listOf(1, 1, 1, 1, 1, 1, 2, 2, 3)
        val mine = rounds.indices.map { i ->
            mergeRequest { author = "me"; number = i + 1; opened(FixtureTime.instant + i.days); merged(after = 3.days); this.rounds = rounds[i] }
        }
        val received = mine.indices.map { i ->
            review {
                of(mine[i]); reviewer = reviewers[i]; comments = commentsReceived[i]
                submitted(after = firstReviewAfterHours[i].hours)
                if (rounds[i] == 1) approved() else changesRequested()
            }
        }

        Then("received metrics match the oracle") {
            val metrics = ReviewMetricsCalculator.calculate(received, mine, me).received
            metrics.mergeRequests shouldBe 9
            metrics.commentsReceived shouldBe 24
            metrics.medianTimeToFirstReview shouldBe 6.hours
            metrics.approvedFirstTime shouldBe 6
            metrics.distinctReviewers shouldBe 4
            metrics.averageIterations.shouldNotBeNull() shouldBe (13.0 / 9 plusOrMinus 1e-9)
        }
        Then("reviews received are not counted as given") {
            ReviewMetricsCalculator.calculate(received, mine, me).given.reviewsGiven shouldBe 0
        }
    }
})
