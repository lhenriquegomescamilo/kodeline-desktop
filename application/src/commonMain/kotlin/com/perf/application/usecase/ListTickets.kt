package com.perf.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import com.perf.application.readmodel.StatusTile
import com.perf.application.readmodel.TicketRow
import com.perf.application.readmodel.TicketsView
import com.perf.domain.error.PersistenceError
import com.perf.domain.model.SprintId
import com.perf.domain.model.TicketStatus
import com.perf.domain.model.TicketType
import com.perf.domain.port.SprintRepository
import com.perf.domain.port.TicketRepository
import com.perf.domain.service.CycleTimeCalculator

class ListTickets(private val tickets: TicketRepository, private val sprints: SprintRepository) {
    suspend operator fun invoke(sprintId: SprintId? = null): Either<PersistenceError, TicketsView> = either {
        val sprint = sprints.resolve(sprintId).bind()
        val selected = sprint?.let { tickets.bySprint(it.id).bind() } ?: tickets.all().bind()
        val tiles = TicketStatus.entries.map { status ->
            val ofStatus = selected.filter { it.status == status }
            StatusTile(status, ofStatus.size, ofStatus.sumOf { it.storyPoints?.value ?: 0 })
        }
        TicketsView(
            tiles = tiles,
            rows = selected.sortedWith(compareBy({ it.status }, { it.key.value })).map {
                TicketRow(it.key, it.summary, it.type, it.status, it.storyPoints?.value, it.cycleTime, it.cycleTimeEstimated)
            },
            cycleTime = CycleTimeCalculator.calculate(selected),
            pointsByType = TicketType.entries.associateWith { type -> selected.filter { it.type == type }.sumOf { it.storyPoints?.value ?: 0 } },
        )
    }
}
