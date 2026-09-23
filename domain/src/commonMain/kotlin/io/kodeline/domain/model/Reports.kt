package io.kodeline.domain.model

import kotlin.time.Duration

data class VelocityPoint(val sprint: Sprint, val committed: StoryPoints, val delivered: StoryPoints) {
    val predictability: Double? get() = sprint.predictability
}

data class VelocityReport(
    val series: List<VelocityPoint>,
    val average: Double,
    val predictability: Double,
    val trend: Double?,
) {
    companion object {
        val Empty = VelocityReport(emptyList(), 0.0, 0.0, null)
    }
}

data class CycleTimeReport(
    val ticketsDone: Int,
    val average: CycleTime?,
    val medianByType: Map<TicketType, CycleTime>,
)

data class GivenReviewMetrics(
    val reviewsGiven: Int,
    val medianFirstResponse: Duration?,
    val commentsPerReview: Double,
    val approved: Int,
    val changesRequested: Int,
    val reviewsPerSprint: Map<SprintId, Int>,
) {
    // Commented does not count in the denominator.
    val approvalRate: Double? get() = (approved + changesRequested).takeIf { it > 0 }?.let { approved.toDouble() / it }
}

data class ReceivedReviewMetrics(
    val mergeRequests: Int,
    val commentsReceived: Int,
    val medianTimeToFirstReview: Duration?,
    val approvedFirstTime: Int,
    val distinctReviewers: Int,
    val averageIterations: Double?,
)

data class ReviewMetrics(val given: GivenReviewMetrics, val received: ReceivedReviewMetrics)

// count = commits + merged merge requests in that repository.
data class RepositoryContributions(val repository: RepositoryRef, val count: Int, val commits: Int = count, val mergeRequests: Int = 0)

data class SprintScorecard(
    val sprintIds: Set<SprintId>,
    val commits: Int,
    val mergeRequestsMerged: Int,
    val reviewsGiven: Int,
    val ticketsDone: Int,
    val pointsDelivered: StoryPoints,
    val averageCycleTime: CycleTime?,
    val contributionsByRepository: List<RepositoryContributions>,
    val deltaCommitsVsPreviousSprint: Double?,
)
