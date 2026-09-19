package com.perf.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import com.perf.application.readmodel.ContributionKpis
import com.perf.application.readmodel.ContributionRow
import com.perf.application.readmodel.ContributionStateFilter
import com.perf.application.readmodel.ContributionsPage
import com.perf.domain.error.PersistenceError
import com.perf.domain.model.Contribution
import com.perf.domain.model.ContributionFilter
import com.perf.domain.model.ContributionKind
import com.perf.domain.model.DeveloperId
import com.perf.domain.model.MergeRequestState
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.SprintId
import com.perf.domain.model.sum
import com.perf.domain.port.ContributionRepository
import com.perf.domain.port.DeveloperRepository
import com.perf.domain.port.SprintRepository
import com.perf.domain.service.average
import com.perf.domain.service.median

class ListContributions(
    private val contributions: ContributionRepository,
    private val sprints: SprintRepository,
    private val developers: DeveloperRepository,
) {
    data class Query(
        val sprintId: SprintId? = null,
        val sources: Set<SourceSystem> = setOf(SourceSystem.GitHub, SourceSystem.GitLab),
        val state: ContributionStateFilter = ContributionStateFilter.Merged,
        val text: String? = null,
        val page: Int = 1,
        val pageSize: Int = 5,
    )

    suspend operator fun invoke(query: Query = Query()): Either<PersistenceError, ContributionsPage> = either {
        val me = developers.me().bind()?.id ?: DeveloperId("me")
        val sprint = sprints.resolve(query.sprintId).bind()
        val kpis = sprint?.let { kpis(contributions.inWindow(it.window).bind(), me) } ?: ContributionKpis(0, null, 0, 0, 0, null)
        val filter = when (query.state) {
            ContributionStateFilter.Merged -> ContributionFilter(query.sources, setOf(ContributionKind.MergeRequest), MergeRequestState.Merged, query.text, me)
            ContributionStateFilter.Open -> ContributionFilter(query.sources, setOf(ContributionKind.MergeRequest), MergeRequestState.Open, query.text, me)
            ContributionStateFilter.Reviews -> ContributionFilter(query.sources, setOf(ContributionKind.Review), null, query.text, me)
        }
        val rows = sprint?.let { s ->
            contributions.inWindow(s.window, filter).bind().filter { it.developerId == me }.map { it.toRow() }
        }.orEmpty()
        val page = query.page.coerceAtLeast(1)
        ContributionsPage(
            rows = rows.drop((page - 1) * query.pageSize).take(query.pageSize),
            page = page,
            pageSize = query.pageSize,
            total = rows.size,
            kpis = kpis,
        )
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

    private fun Contribution.toRow(): ContributionRow = when (this) {
        is Contribution.MergeRequest -> ContributionRow(
            id, kind, title, reference(source, number), repository.fullName, source, state, commitsCount, linesChanged.added, linesChanged.removed, linkedTicket, occurredAt,
        )
        is Contribution.Review -> ContributionRow(
            id, kind, "Review ${reference(source, mergeRequest.number)}", reference(source, mergeRequest.number), repository.fullName, source, null, null, null, null, null, occurredAt,
        )
        is Contribution.Commit -> ContributionRow(
            id, kind, message, sha.short, repository.fullName, source, null, null, linesChanged.added, linesChanged.removed, null, occurredAt,
        )
    }

    private fun reference(source: SourceSystem, number: Int) = when (source) {
        SourceSystem.GitLab -> "!$number"
        SourceSystem.GitHub, SourceSystem.Jira -> "#$number"
    }
}
