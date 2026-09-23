package io.kodeline.domain.service

import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.GivenReviewMetrics
import io.kodeline.domain.model.ReceivedReviewMetrics
import io.kodeline.domain.model.ReviewMetrics
import io.kodeline.domain.model.ReviewOutcome
import io.kodeline.domain.model.Sprint

// Given = review.developerId == me. Received = review.authorOfMergeRequest == me, over my
// merged merge requests. Callers pass the reviews and merge requests of the window.
object ReviewMetricsCalculator {
    fun calculate(
        reviews: List<Contribution.Review>,
        mergeRequests: List<Contribution.MergeRequest>,
        me: DeveloperId,
        sprints: List<Sprint> = emptyList(),
    ): ReviewMetrics {
        val given = reviews.filter { it.developerId == me }
        val givenMetrics = GivenReviewMetrics(
            reviewsGiven = given.size,
            medianFirstResponse = given.map { it.firstResponseDelay }.median(),
            commentsPerReview = if (given.isEmpty()) 0.0 else given.sumOf { it.commentsCount }.toDouble() / given.size,
            approved = given.count { it.outcome == ReviewOutcome.Approved },
            changesRequested = given.count { it.outcome == ReviewOutcome.ChangesRequested },
            reviewsPerSprint = sprints
                .associate { sprint -> sprint.id to given.count { sprint.window.contains(it.submittedAt) } }
                .filterValues { it > 0 },
        )

        val received = reviews.filter { it.authorOfMergeRequest == me && it.developerId != me }
        val mine = mergeRequests.filter { it.developerId == me && it.isMerged }
        val receivedByMergeRequest = received.groupBy { it.mergeRequest }
        val timeToFirstReview = mine.mapNotNull { mergeRequest ->
            receivedByMergeRequest[mergeRequest.ref]?.minOf { it.submittedAt }?.let { it - mergeRequest.openedAt }
        }
        val receivedMetrics = ReceivedReviewMetrics(
            mergeRequests = mine.size,
            commentsReceived = received.sumOf { it.commentsCount },
            medianTimeToFirstReview = timeToFirstReview.median(),
            approvedFirstTime = mine.count { mergeRequest ->
                mergeRequest.reviewRounds == 1 &&
                    receivedByMergeRequest[mergeRequest.ref].orEmpty().none { it.outcome == ReviewOutcome.ChangesRequested }
            },
            distinctReviewers = received.map { it.developerId }.distinct().size,
            averageIterations = mine.map { it.reviewRounds.toDouble() }.averageOrNull(),
        )
        return ReviewMetrics(givenMetrics, receivedMetrics)
    }
}
