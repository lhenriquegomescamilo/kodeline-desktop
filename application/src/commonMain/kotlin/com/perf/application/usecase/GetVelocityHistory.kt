package com.perf.application.usecase

import com.perf.application.toOption
import arrow.core.Either
import arrow.core.raise.either
import com.perf.application.readmodel.VelocityHistory
import com.perf.application.readmodel.VelocityRow
import com.perf.domain.error.PersistenceError
import com.perf.domain.model.Contribution
import com.perf.domain.model.DeveloperId
import com.perf.domain.port.ContributionRepository
import com.perf.domain.port.DeveloperRepository
import com.perf.domain.port.SprintRepository
import com.perf.domain.port.TicketRepository
import com.perf.domain.service.VelocityCalculator

class GetVelocityHistory(
    private val sprints: SprintRepository,
    private val tickets: TicketRepository,
    private val contributions: ContributionRepository,
    private val developers: DeveloperRepository,
) {
    suspend operator fun invoke(lastN: Int = VelocityCalculator.DEFAULT_WINDOW): Either<PersistenceError, VelocityHistory> = either {
        val me = developers.me().bind()?.id ?: DeveloperId("me")
        val report = VelocityCalculator.calculate(sprints.all().bind(), lastN)
        val rows = report.series.map { point ->
            val sprint = point.sprint
            VelocityRow(
                sprint = sprint.toOption(),
                committed = point.committed.value,
                delivered = point.delivered.value,
                tickets = tickets.bySprint(sprint.id).bind().size,
                mergeRequestsMerged = contributions.inWindow(sprint.window).bind().count { it is Contribution.MergeRequest && it.isMerged && it.developerId == me },
                predictability = point.predictability,
            )
        }
        VelocityHistory(report, rows)
    }
}
