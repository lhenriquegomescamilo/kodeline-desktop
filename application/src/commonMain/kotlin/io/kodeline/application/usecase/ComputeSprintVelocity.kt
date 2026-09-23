package io.kodeline.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.application.AppClock
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.PersistenceError
import io.kodeline.domain.event.DomainEvent.SprintEvent.VelocityRecalculated
import io.kodeline.domain.model.VelocityReport
import io.kodeline.domain.port.DomainEventBus
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.SprintRepository
import io.kodeline.domain.port.TicketRepository
import io.kodeline.domain.port.VelocityReportRepository
import io.kodeline.domain.service.VelocityCalculator

// My velocity over the last closed sprints: story points of my tickets, summed per sprint.
class ComputeSprintVelocity(
    private val sprints: SprintRepository,
    private val tickets: TicketRepository,
    private val settingsRepository: SettingsRepository,
    private val reports: VelocityReportRepository,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = kodelineLogger("$LOG_ROOT.ComputeSprintVelocity")

    suspend operator fun invoke(lastN: Int = VelocityCalculator.DEFAULT_WINDOW): Either<PersistenceError, VelocityReport> = either {
        val report = VelocityCalculator.calculate(personalSprints(sprints, tickets, settingsRepository), lastN)
        reports.save(report).bind()
        bus.publish(VelocityRecalculated(report, clock.now()))
        log.info {
            what = "velocity recalculated"
            where = "sprints"
            why = "closed sprints changed"
            metadata("sprints" to report.series.size, "average" to report.average, "predictability" to report.predictability)
        }
        report
    }
}
