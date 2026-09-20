package com.perf.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import com.perf.application.SprintResolver
import com.perf.application.readmodel.LinkedMergeRequest
import com.perf.application.readmodel.SourceLinks
import com.perf.application.readmodel.StatusTile
import com.perf.application.readmodel.TicketRow
import com.perf.application.readmodel.TicketsView
import com.perf.domain.error.DomainError
import com.perf.domain.model.Contribution
import com.perf.domain.model.ContributionFilter
import com.perf.domain.model.ContributionKind
import com.perf.domain.model.Settings
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.SprintId
import com.perf.domain.model.Ticket
import com.perf.domain.model.TicketKey
import com.perf.domain.model.TicketRole
import com.perf.domain.model.TicketStatus
import com.perf.domain.model.TicketType
import com.perf.domain.port.ContributionRepository
import com.perf.domain.port.SettingsRepository
import com.perf.domain.port.TicketRepository
import com.perf.domain.service.CycleTimeCalculator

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
        fun rows(of: List<Ticket>): List<TicketRow> = of.sortedWith(compareBy({ it.status }, { it.key.value })).map { it.toRow(settings, linked) }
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

    private fun Ticket.toRow(settings: Settings, linked: Map<TicketKey, List<Contribution.MergeRequest>>) = TicketRow(
        key, summary, type, status, storyPoints?.value, cycleTime, cycleTimeEstimated,
        url = SourceLinks.ticket(key, settings),
        mergeRequests = linked[key].orEmpty().sortedByDescending { mr -> mr.occurredAt }.map { mr -> mr.toLinked(settings) },
    )

    private fun Contribution.MergeRequest.toLinked(settings: Settings) = LinkedMergeRequest(
        reference = if (source == SourceSystem.GitLab) "!$number" else "#$number",
        title = title,
        state = state,
        source = source,
        url = SourceLinks.mergeRequest(ref, settings),
    )
}
