package io.kodeline.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.application.AppClock
import io.kodeline.core.logging.kodelineLogger
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.event.DomainEvent.SprintEvent.SprintClosed
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.Sprint
import io.kodeline.domain.model.points
import io.kodeline.domain.port.DomainEventBus
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.SprintRepository
import io.kodeline.domain.port.TicketRepository

// Closes the active sprint once its window has ended, fixing `delivered` from the done tickets.
class CloseSprint(
    private val sprints: SprintRepository,
    private val tickets: TicketRepository,
    private val settingsRepository: SettingsRepository,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = kodelineLogger("$LOG_ROOT.CloseSprint")

    suspend operator fun invoke(): Either<DomainError, Sprint?> = either {
        val active = sprints.active().bind() ?: return@either null
        if (active.window.end >= clock.today()) return@either null
        val settings: Settings = settingsRepository.load().bind()
        val delivered = tickets.bySprint(active.id).bind().filter { it.isMine && it.isDone }.points(settings.metrics.countUnpointedAsOne)
        val closed = active.close(delivered).bind()
        sprints.upsertAll(listOf(closed)).bind()
        bus.publish(SprintClosed(closed.id, closed.committed, closed.delivered, clock.now()))
        log.info {
            what = "sprint closed"
            where = closed.name
            why = "window ended ${closed.window.end}"
            metadata("committed" to closed.committed.value, "delivered" to closed.delivered.value)
        }
        closed
    }
}
