package com.perf.application.usecase

import com.perf.application.toOption
import arrow.core.Either
import arrow.core.raise.either
import com.perf.application.AppClock
import com.perf.application.SprintResolver
import com.perf.application.readmodel.ActivityKind
import com.perf.application.readmodel.ActivityRow
import com.perf.application.readmodel.PerformanceOverview
import com.perf.domain.error.DomainError
import com.perf.domain.model.Contribution
import com.perf.domain.model.ContributionFilter
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.SprintId
import com.perf.domain.model.Ticket
import com.perf.domain.port.ContributionRepository
import com.perf.domain.port.DeveloperRepository
import com.perf.domain.port.SettingsRepository
import com.perf.domain.port.SprintRepository
import com.perf.domain.port.SyncLogRepository
import com.perf.domain.port.TicketRepository
import com.perf.domain.port.VelocityReportRepository
import com.perf.domain.service.SprintScorer
import com.perf.domain.service.VelocityCalculator

class GetPerformanceOverview(
    private val sprints: SprintRepository,
    private val resolver: SprintResolver,
    private val contributions: ContributionRepository,
    private val tickets: TicketRepository,
    private val reports: VelocityReportRepository,
    private val developers: DeveloperRepository,
    private val syncLog: SyncLogRepository,
    private val settingsRepository: SettingsRepository,
    private val clock: AppClock,
) {
    suspend operator fun invoke(sprintId: SprintId? = null, recentLimit: Int = 5): Either<DomainError, PerformanceOverview> = either {
        val settings = settingsRepository.load().bind()
        val me = developers.me().bind()
        val allSprints = sprints.all().bind()
        val sprint = resolver.resolve(sprintId).bind()

        val scorecard = if (me != null) {
            val previous = allSprints.filter { it.window.start < sprint.window.start }.maxByOrNull { it.window.start }
            val previousCommits = previous?.let { p ->
                contributions.inWindow(p.window).bind().count { it is Contribution.Commit && it.developerId == me.id }
            }
            val sprintTickets = (tickets.bySprint(sprint.id).bind() + tickets.inWindow(sprint.window).bind()).distinctBy { it.key }
            SprintScorer.score(
                sprint = sprint,
                contributions = contributions.inWindow(sprint.window).bind(),
                tickets = sprintTickets,
                me = me.id,
                previousSprintCommits = previousCommits,
                countUnpointedAsOne = settings.metrics.countUnpointedAsOne,
                timeZone = clock.timeZone,
            )
        } else {
            null
        }

        val velocity = reports.latest().bind() ?: VelocityCalculator.calculate(allSprints)
        val mine = me?.let { ContributionFilter(involving = it.id) } ?: ContributionFilter.All
        val recent = (contributions.recent(recentLimit, mine).bind().map { it.toActivity() } + tickets.all().bind().mapNotNull { it.toActivity() })
            .sortedByDescending { it.occurredAt }
            .take(recentLimit)

        PerformanceOverview(
            sprint = sprint.toOption(),
            scorecard = scorecard,
            velocity = velocity,
            recentActivity = recent,
            lastSync = syncLog.latest().bind(),
            configured = me != null && settings.enabledSources.isNotEmpty(),
        )
    }

    private fun Contribution.toActivity(): ActivityRow = when (this) {
        is Contribution.Commit -> ActivityRow(ActivityKind.Commit, message, source, repository.fullName, occurredAt)
        is Contribution.MergeRequest -> ActivityRow(ActivityKind.MergeRequest, title, source, repository.fullName, occurredAt)
        is Contribution.Review -> ActivityRow(ActivityKind.Review, "Review of ${mergeRequest.repository.name}#${mergeRequest.number}", source, repository.fullName, occurredAt)
    }

    private fun Ticket.toActivity(): ActivityRow? = doneAt?.let { ActivityRow(ActivityKind.Ticket, summary, SourceSystem.Jira, key.value, it) }
}
