package com.perf.application.usecase

import com.perf.application.SprintResolver
import arrow.core.Either
import arrow.core.raise.either
import com.perf.application.readmodel.ContributionKpis
import com.perf.application.readmodel.ContributionRow
import com.perf.application.readmodel.ContributionStateFilter
import com.perf.application.readmodel.ContributionsView
import com.perf.application.readmodel.MergeDuration
import com.perf.application.readmodel.RepositoryGroup
import com.perf.application.readmodel.SourceLinks
import com.perf.domain.error.DomainError
import com.perf.domain.model.Contribution
import com.perf.domain.model.ContributionFilter
import com.perf.domain.model.ContributionKind
import com.perf.domain.model.DeveloperId
import com.perf.domain.model.MergeRequestState
import com.perf.domain.model.Settings
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.SprintId
import com.perf.domain.model.sum
import com.perf.domain.port.ContributionRepository
import com.perf.domain.port.DeveloperRepository
import com.perf.domain.port.SettingsRepository
import com.perf.domain.service.average
import com.perf.domain.service.median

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
