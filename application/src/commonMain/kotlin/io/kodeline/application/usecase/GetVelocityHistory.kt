package io.kodeline.application.usecase

import io.kodeline.application.sprintLinks
import io.kodeline.application.toOption
import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.application.readmodel.VelocityHistory
import io.kodeline.application.readmodel.VelocityRow
import io.kodeline.domain.error.PersistenceError
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.port.ContributionRepository
import io.kodeline.domain.port.DeveloperRepository
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.SprintRepository
import io.kodeline.domain.port.TicketRepository
import io.kodeline.domain.service.VelocityCalculator
import io.kodeline.domain.service.correlation
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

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
            val inWindow = contributions.inWindow(sprint.window).bind()
            val reviews = inWindow.filterIsInstance<Contribution.Review>().filter { it.developerId == me }
            val mine = tickets.bySprint(sprint.id).bind().filter { it.isMine }.inTableOrder()
            VelocityRow(
                sprint = sprint.toOption(settings),
                committed = point.committed.value,
                delivered = point.delivered.value,
                tickets = mine.size,
                mergeRequestsMerged = inWindow.count { it is Contribution.MergeRequest && it.isMerged && it.developerId == me },
                predictability = point.predictability,
                reviewsGiven = reviews.size,
                reviewDays = reviews.map { it.submittedAt.toLocalDateTime(TimeZone.UTC).date }.distinct().size,
                ticketRows = mine.map { it.toRow(settings) },
            )
        }
        VelocityHistory(report, rows, correlation(rows.map { it.reviewShare }, rows.map { it.delivered.toDouble() }), report.series.sprintLinks(settings))
    }
}
