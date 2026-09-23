package io.kodeline.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.application.SprintResolver
import io.kodeline.application.readmodel.StatusTile
import io.kodeline.application.readmodel.TicketRow
import io.kodeline.application.readmodel.TicketsView
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.ContributionFilter
import io.kodeline.domain.model.ContributionKind
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.Ticket
import io.kodeline.domain.model.TicketRole
import io.kodeline.domain.model.TicketStatus
import io.kodeline.domain.model.TicketType
import io.kodeline.domain.port.ContributionRepository
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.TicketRepository
import io.kodeline.domain.service.CycleTimeCalculator

class ListTickets(
    private val tickets: TicketRepository,
    private val resolver: SprintResolver,
    private val contributions: ContributionRepository,
    private val settingsRepository: SettingsRepository,
) {
    suspend operator fun invoke(sprintIds: Set<SprintId> = emptySet()): Either<DomainError, TicketsView> = either {
        val settings = settingsRepository.load().bind()
        val selection = resolver.resolve(sprintIds).bind()
        // Every ticket of the selection I take part in; the metrics take the ones assigned to me.
        val involved = if (selection.isCurrentPeriod) tickets.inWindow(selection.span).bind() else selection.sprints.flatMap { tickets.bySprint(it.id).bind() }.distinctBy { it.key }
        val mine = involved.filter { it.isMine }
        // Every linked merge request I have, whatever its date: a ticket's work may predate its sprint.
        val linked = contributions.recent(Int.MAX_VALUE, ContributionFilter(kinds = setOf(ContributionKind.MergeRequest))).bind()
            .filterIsInstance<Contribution.MergeRequest>().filter { it.linkedTicket != null }.groupBy { it.linkedTicket!! }
        fun rows(of: List<Ticket>): List<TicketRow> = of.inTableOrder().map { it.toRow(settings, linked) }
        val tiles = TicketStatus.entries.map { status ->
            val ofStatus = mine.filter { it.status == status }
            StatusTile(status, ofStatus.size, ofStatus.sumOf { it.storyPoints?.value ?: 0 })
        }
        TicketsView(
            tiles = tiles,
            rows = rows(mine),
            cycleTime = CycleTimeCalculator.calculate(mine),
            pointsByType = TicketType.entries.associateWith { type -> mine.filter { it.type == type }.sumOf { it.storyPoints?.value ?: 0 } },
            ticketsByType = TicketType.entries.associateWith { type -> mine.count { it.type == type } },
            byRole = TicketRole.entries.associateWith { role -> rows(involved.filter { role in it.roles }) },
        )
    }
}
