package com.perf.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import com.perf.application.AppClock
import com.perf.core.logging.perfLogger
import com.perf.domain.error.DomainError
import com.perf.domain.event.DomainEvent.SprintEvent.SprintClosed
import com.perf.domain.model.Settings
import com.perf.domain.model.Sprint
import com.perf.domain.model.StoryPoints
import com.perf.domain.model.sum
import com.perf.domain.port.DomainEventBus
import com.perf.domain.port.SettingsRepository
import com.perf.domain.port.SprintRepository
import com.perf.domain.port.TicketRepository

// Closes the active sprint once its window has ended, fixing `delivered` from the done tickets.
class CloseSprint(
    private val sprints: SprintRepository,
    private val tickets: TicketRepository,
    private val settingsRepository: SettingsRepository,
    private val bus: DomainEventBus,
    private val clock: AppClock,
) {
    private val log = perfLogger("$LOG_ROOT.CloseSprint")

    suspend operator fun invoke(): Either<DomainError, Sprint?> = either {
        val active = sprints.active().bind() ?: return@either null
        if (active.window.end >= clock.today()) return@either null
        val settings: Settings = settingsRepository.load().bind()
        val delivered = tickets.bySprint(active.id).bind()
            .filter { it.isDone }
            .map { it.storyPoints ?: if (settings.metrics.countUnpointedAsOne) StoryPoints.One else StoryPoints.Zero }
            .sum()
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
