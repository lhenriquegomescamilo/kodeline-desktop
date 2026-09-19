package com.perf.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import com.perf.application.AppClock
import com.perf.core.logging.perfLogger
import com.perf.domain.error.PersistenceError
import com.perf.domain.event.DomainEvent.SprintEvent.VelocityRecalculated
import com.perf.domain.model.VelocityReport
import com.perf.domain.port.DomainEventBus
import com.perf.domain.port.SettingsRepository
import com.perf.domain.port.SprintRepository
import com.perf.domain.port.TicketRepository
import com.perf.domain.port.VelocityReportRepository
import com.perf.domain.service.VelocityCalculator

// My velocity over the last closed sprints: story points of my tickets, summed per sprint.
class ComputeSprintVelocity(
    private val sprints: SprintRepository,
    private val tickets: TicketRepository,
    private val settingsRepository: SettingsRepository,
    private val reports: VelocityReportRepository,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = perfLogger("$LOG_ROOT.ComputeSprintVelocity")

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
