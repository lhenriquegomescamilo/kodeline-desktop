package io.kodeline.application.usecase

import io.kodeline.application.SprintResolver
import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.application.readmodel.ContributionKpis
import io.kodeline.application.readmodel.ContributionRow
import io.kodeline.application.readmodel.ContributionStateFilter
import io.kodeline.application.readmodel.ContributionsView
import io.kodeline.application.readmodel.MergeDuration
import io.kodeline.application.readmodel.RepositoryGroup
import io.kodeline.application.readmodel.SourceLinks
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.ContributionFilter
import io.kodeline.domain.model.ContributionKind
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.MergeRequestState
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.sum
import io.kodeline.domain.port.ContributionRepository
import io.kodeline.domain.port.DeveloperRepository
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.service.average
import io.kodeline.domain.service.median

class ListContributions(
    private val contributions: ContributionRepository,
    private val resolver: SprintResolver,
    private val developers: DeveloperRepository,
    private val settingsRepository: SettingsRepository,
) {
    data class Query(
        val sprintIds: Set<SprintId> = emptySet(),
        val sources: Set<SourceSystem> = setOf(SourceSystem.GitHub, SourceSystem.GitLab),
        val state: ContributionStateFilter = ContributionStateFilter.Merged,
        val text: String? = null,
    )

    suspend operator fun invoke(query: Query = Query()): Either<DomainError, ContributionsView> = either {
        val me = developers.me().bind()?.id ?: DeveloperId("me")
        val settings = settingsRepository.load().bind()
        val selection = resolver.resolve(query.sprintIds).bind()
        val inSelection = contributions.inWindow(selection.span).bind().filter { selection.contains(it.occurredAt) }
        val kpis = kpis(inSelection, me)
        val timeToMerge = inSelection.filterIsInstance<Contribution.MergeRequest>()
            .filter { it.developerId == me && it.isMerged }
            .sortedBy { it.mergedAt }
            .map { MergeDuration(reference(it.source, it.number), it.title, it.repository.fullName, it.openedAt, it.mergedAt!!, SourceLinks.mergeRequest(it.ref, settings)) }
        val filter = when (query.state) {
            ContributionStateFilter.Merged -> ContributionFilter(query.sources, setOf(ContributionKind.MergeRequest), MergeRequestState.Merged, query.text, me)
            ContributionStateFilter.Open -> ContributionFilter(query.sources, setOf(ContributionKind.MergeRequest), MergeRequestState.Open, query.text, me)
            ContributionStateFilter.Reviews -> ContributionFilter(query.sources, setOf(ContributionKind.Review), null, query.text, me)
        }
        val rows = contributions.inWindow(selection.span, filter).bind().filter { it.developerId == me && selection.contains(it.occurredAt) }.map { it.toRow(settings) }
        val groups = rows.groupBy { it.repository }
            .map { (repository, items) -> RepositoryGroup(repository, items.first().source, items) }
            .sortedWith(compareByDescending<RepositoryGroup> { it.rows.size }.thenBy { it.repository })
        ContributionsView(groups, kpis, timeToMerge)
    }

    private fun kpis(inWindow: List<Contribution>, me: DeveloperId): ContributionKpis {
        val merged = inWindow.filterIsInstance<Contribution.MergeRequest>().filter { it.developerId == me && it.isMerged }
        val reviews = inWindow.filterIsInstance<Contribution.Review>().filter { it.developerId == me }
        val lines = merged.map { it.linesChanged }.sum()
        return ContributionKpis(
            merged = merged.size,
            medianTimeToMerge = merged.mapNotNull { mr -> mr.mergedAt?.let { it - mr.openedAt } }.median(),
            linesAdded = lines.added,
            linesRemoved = lines.removed,
            reviewsGiven = reviews.size,
            averageFirstResponse = reviews.map { it.firstResponseDelay }.average(),
        )
    }

    private fun Contribution.toRow(settings: Settings): ContributionRow = when (this) {
        is Contribution.MergeRequest -> ContributionRow(
            id, kind, title, reference(source, number), repository.fullName, source, state, commitsCount, linesChanged.added, linesChanged.removed, linkedTicket, occurredAt,
            url = SourceLinks.mergeRequest(ref, settings), filesChanged = filesChanged, comments = commentsCount,
            ticketUrl = linkedTicket?.let { SourceLinks.ticket(it, settings) },
        )
        is Contribution.Review -> ContributionRow(
            id, kind, "Review ${reference(source, mergeRequest.number)}", reference(source, mergeRequest.number), repository.fullName, source, null, null, null, null, null, occurredAt,
            url = SourceLinks.mergeRequest(mergeRequest, settings),
        )
        is Contribution.Commit -> ContributionRow(
            id, kind, message, sha.short, repository.fullName, source, null, null, linesChanged.added, linesChanged.removed, null, occurredAt, url = null,
        )
    }

    private fun reference(source: SourceSystem, number: Int) = when (source) {
        SourceSystem.GitLab -> "!$number"
        SourceSystem.GitHub, SourceSystem.Jira -> "#$number"
    }
}
