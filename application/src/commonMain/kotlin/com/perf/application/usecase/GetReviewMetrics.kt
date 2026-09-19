package com.perf.application.usecase

import com.perf.application.SprintResolver
import arrow.core.Either
import arrow.core.raise.either
import com.perf.application.readmodel.ReviewMetricsView
import com.perf.application.readmodel.ReviewRow
import com.perf.application.readmodel.SourceLinks
import com.perf.domain.error.DomainError
import com.perf.domain.model.Contribution
import com.perf.domain.model.DeveloperId
import com.perf.domain.model.SprintId
import com.perf.domain.port.ContributionRepository
import com.perf.domain.port.DeveloperRepository
import com.perf.domain.port.SettingsRepository
import com.perf.domain.port.SprintRepository
import com.perf.domain.service.ReviewMetricsCalculator
import com.perf.domain.service.VelocityCalculator
import kotlin.time.Duration.Companion.hours

class GetReviewMetrics(
    private val contributions: ContributionRepository,
    private val sprints: SprintRepository,
    private val resolver: SprintResolver,
    private val developers: DeveloperRepository,
    private val settingsRepository: SettingsRepository,
) {
    suspend operator fun invoke(sprintIds: Set<SprintId> = emptySet()): Either<DomainError, ReviewMetricsView> = either {
        val me = developers.me().bind()?.id ?: DeveloperId("me")
        val settings = settingsRepository.load().bind()
        val selection = resolver.resolve(sprintIds).bind()
        val inWindow = contributions.inWindow(selection.span).bind().filter { selection.contains(it.occurredAt) }
        val reviews = inWindow.filterIsInstance<Contribution.Review>()
        val mergeRequests = inWindow.filterIsInstance<Contribution.MergeRequest>()
        val byRef = mergeRequests.associateBy { it.ref }
        val recentSprints = sprints.all().bind().takeLast(VelocityCalculator.DEFAULT_WINDOW)
        val metrics = ReviewMetricsCalculator.calculate(reviews, mergeRequests, me, recentSprints)

        fun Contribution.Review.row(counterpart: DeveloperId) =
            ReviewRow(mergeRequest, byRef[mergeRequest]?.title, counterpart, outcome, commentsCount, firstResponseDelay, submittedAt, url = SourceLinks.mergeRequest(mergeRequest, settings))

        ReviewMetricsView(
            metrics = metrics,
            given = reviews.filter { it.developerId == me }.sortedByDescending { it.submittedAt }.map { it.row(it.authorOfMergeRequest) },
            received = reviews.filter { it.authorOfMergeRequest == me && it.developerId != me }.sortedByDescending { it.submittedAt }.map { it.row(it.developerId) },
            firstResponseTarget = settings.metrics.firstResponseTargetHours.hours,
        )
    }
}
