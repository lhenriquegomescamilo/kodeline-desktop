package com.perf.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import com.perf.application.AppClock
import com.perf.application.SprintResolver
import com.perf.application.sprintLinks
import com.perf.application.toOption
import com.perf.application.readmodel.ActivityKind
import com.perf.application.readmodel.ActivityRow
import com.perf.application.readmodel.CommitRow
import com.perf.application.readmodel.PerformanceOverview
import com.perf.application.readmodel.SourceLinks
import com.perf.domain.error.DomainError
import com.perf.domain.model.Contribution
import com.perf.domain.model.ContributionFilter
import com.perf.domain.model.Settings
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.SprintId
import com.perf.domain.model.Ticket
import com.perf.domain.port.ContributionRepository
import com.perf.domain.port.DeveloperRepository
import com.perf.domain.port.SettingsRepository
import com.perf.domain.port.SprintRepository
import com.perf.domain.port.SyncLogRepository
import com.perf.domain.port.TicketRepository
import com.perf.domain.service.SprintScorer
import com.perf.domain.service.VelocityCalculator

class GetPerformanceOverview(
    private val sprints: SprintRepository,
    private val resolver: SprintResolver,
    private val contributions: ContributionRepository,
    private val tickets: TicketRepository,
    private val developers: DeveloperRepository,
    private val syncLog: SyncLogRepository,
    private val settingsRepository: SettingsRepository,
    private val clock: AppClock,
) {
    suspend operator fun invoke(sprintIds: Set<SprintId> = emptySet(), recentLimit: Int = 5): Either<DomainError, PerformanceOverview> = either {
        val settings = settingsRepository.load().bind()
        val me = developers.me().bind()
        val allSprints = sprints.all().bind()
        val selection = resolver.resolve(sprintIds).bind()
        val inSpan = contributions.inWindow(selection.span).bind()

        val scorecard = if (me != null) {
            val previous = allSprints.filter { it.window.start < selection.earliest.window.start }.maxByOrNull { it.window.start }
            val previousCommits = previous?.let { p ->
                contributions.inWindow(p.window).bind().count { it is Contribution.Commit && it.developerId == me.id }
            }
            val sprintTickets = (selection.sprints.flatMap { tickets.bySprint(it.id).bind() } + tickets.inWindow(selection.span).bind()).distinctBy { it.key }
            SprintScorer.score(
                sprints = selection.sprints,
                contributions = inSpan,
                tickets = sprintTickets,
                me = me.id,
                previousSprintCommits = previousCommits,
                countUnpointedAsOne = settings.metrics.countUnpointedAsOne,
                timeZone = clock.timeZone,
            )
        } else {
            null
        }

        // My points per sprint, computed on read so a settings change shows at once.
        val personal = VelocityCalculator.personal(allSprints, tickets.all().bind(), settings.metrics.countUnpointedAsOne)
        val velocity = if (sprintIds.isEmpty()) VelocityCalculator.calculate(personal) else VelocityCalculator.of(personal.filter { it.id in selection.ids })
        val mine = me?.let { ContributionFilter(involving = it.id) } ?: ContributionFilter.All
        val recent = (contributions.recent(recentLimit, mine).bind().map { it.toActivity(settings) } + tickets.all().bind().filter { it.isMine }.mapNotNull { it.toActivity(settings) })
            .sortedByDescending { it.occurredAt }
            .take(recentLimit)
        val commitsByRepository = inSpan.filterIsInstance<Contribution.Commit>()
            .filter { me != null && it.developerId == me.id && selection.contains(it.occurredAt, clock.timeZone) }
            .sortedByDescending { it.occurredAt }
            .groupBy({ it.repository }, { CommitRow(it.sha.value, it.message, it.branch, it.occurredAt, SourceLinks.commit(it.repository, it.sha, settings)) })

        PerformanceOverview(
            sprints = selection.options,
            scorecard = scorecard,
            velocity = velocity,
            recentActivity = recent,
            lastSync = syncLog.latest().bind(),
            configured = me != null && settings.enabledSources.isNotEmpty(),
            commitsByRepository = commitsByRepository,
            sprintLinks = velocity.series.sprintLinks(settings),
        )
    }

    private fun Contribution.toActivity(settings: Settings): ActivityRow = when (this) {
        is Contribution.Commit -> ActivityRow(ActivityKind.Commit, message, source, repository.fullName, occurredAt, SourceLinks.commit(repository, sha, settings))
        is Contribution.MergeRequest -> ActivityRow(ActivityKind.MergeRequest, title, source, repository.fullName, occurredAt, SourceLinks.mergeRequest(ref, settings))
        is Contribution.Review -> ActivityRow(ActivityKind.Review, "Review of ${mergeRequest.repository.name}#${mergeRequest.number}", source, repository.fullName, occurredAt, SourceLinks.mergeRequest(mergeRequest, settings))
    }

    private fun Ticket.toActivity(settings: Settings): ActivityRow? = doneAt?.let { ActivityRow(ActivityKind.Ticket, summary, SourceSystem.Jira, key.value, it, SourceLinks.ticket(key, settings)) }
}
