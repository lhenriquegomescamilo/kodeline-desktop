package com.perf.application.usecase

import com.perf.application.toOption
import arrow.core.Either
import arrow.core.raise.either
import com.perf.application.readmodel.VelocityHistory
import com.perf.application.readmodel.VelocityRow
import com.perf.domain.error.PersistenceError
import com.perf.domain.model.Contribution
import com.perf.domain.model.DeveloperId
import com.perf.domain.model.SprintId
import com.perf.domain.port.ContributionRepository
import com.perf.domain.port.DeveloperRepository
import com.perf.domain.port.SettingsRepository
import com.perf.domain.port.SprintRepository
import com.perf.domain.port.TicketRepository
import com.perf.domain.service.VelocityCalculator

// My story points per sprint (committed = my tickets in it, delivered = the done ones).
class GetVelocityHistory(
    private val sprints: SprintRepository,
    private val tickets: TicketRepository,
    private val contributions: ContributionRepository,
    private val developers: DeveloperRepository,
    private val settingsRepository: SettingsRepository,
) {
    // With sprints selected, exactly those (any state); otherwise the last N closed ones.
    suspend operator fun invoke(lastN: Int = VelocityCalculator.DEFAULT_WINDOW, sprintIds: Set<SprintId> = emptySet()): Either<PersistenceError, VelocityHistory> = either {
        val me = developers.me().bind()?.id ?: DeveloperId("me")
        val settings = settingsRepository.load().bind()
        val all = personalSprints(sprints, tickets, settingsRepository)
        val report = if (sprintIds.isEmpty()) VelocityCalculator.calculate(all, lastN) else VelocityCalculator.of(all.filter { it.id in sprintIds })
        val rows = report.series.map { point ->
            val sprint = point.sprint
            VelocityRow(
                sprint = sprint.toOption(settings),
                committed = point.committed.value,
                delivered = point.delivered.value,
                tickets = tickets.bySprint(sprint.id).bind().count { it.isMine },
                mergeRequestsMerged = contributions.inWindow(sprint.window).bind().count { it is Contribution.MergeRequest && it.isMerged && it.developerId == me },
                predictability = point.predictability,
            )
        }
        VelocityHistory(report, rows)
    }
}
