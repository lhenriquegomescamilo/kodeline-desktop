package io.kodeline.application.usecase

import io.kodeline.application.SprintResolver
import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.application.readmodel.ReviewMetricsView
import io.kodeline.application.readmodel.ReviewRow
import io.kodeline.application.readmodel.SourceLinks
import io.kodeline.application.readmodel.SprintReviews
import io.kodeline.application.toOption
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.ContributionFilter
import io.kodeline.domain.model.ContributionKind
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.port.ContributionRepository
import io.kodeline.domain.port.DeveloperRepository
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.SprintRepository
import io.kodeline.domain.service.ReviewMetricsCalculator
import io.kodeline.domain.service.VelocityCalculator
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
        val all = sprints.all().bind()
        val metrics = ReviewMetricsCalculator.calculate(reviews, mergeRequests, me, all.takeLast(VelocityCalculator.DEFAULT_WINDOW))

        // The chart's sprints: the ones selected, else the last eight up to the one shown.
        val charted = if (selection.sprints.size > 1) selection.sprints
        else all.filter { it.window.start <= selection.latest.window.start }.takeLast(VelocityCalculator.DEFAULT_WINDOW).ifEmpty { selection.sprints }
        val given = ContributionFilter(kinds = setOf(ContributionKind.Review), involving = me)
        val perSprint = charted.map { sprint ->
            SprintReviews(sprint.toOption(settings), contributions.inWindow(sprint.window, given).bind().count { it.developerId == me })
        }

        fun Contribution.Review.row(counterpart: DeveloperId) =
            ReviewRow(mergeRequest, byRef[mergeRequest]?.title, counterpart, outcome, commentsCount, firstResponseDelay, submittedAt, url = SourceLinks.mergeRequest(mergeRequest, settings))

        ReviewMetricsView(
            metrics = metrics,
            given = reviews.filter { it.developerId == me }.sortedByDescending { it.submittedAt }.map { it.row(it.authorOfMergeRequest) },
            received = reviews.filter { it.authorOfMergeRequest == me && it.developerId != me }.sortedByDescending { it.submittedAt }.map { it.row(it.developerId) },
            firstResponseTarget = settings.metrics.firstResponseTargetHours.hours,
            reviewsPerSprint = perSprint,
        )
    }
}
