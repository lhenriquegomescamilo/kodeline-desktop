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
        val selected = if (selection.isCurrentPeriod) tickets.inWindow(selection.span).bind() else selection.sprints.flatMap { tickets.bySprint(it.id).bind() }.distinctBy { it.key }
        // Every linked merge request I have, whatever its date: a ticket's work may predate its sprint.
        val linked = contributions.recent(Int.MAX_VALUE, ContributionFilter(kinds = setOf(ContributionKind.MergeRequest))).bind()
            .filterIsInstance<Contribution.MergeRequest>().filter { it.linkedTicket != null }.groupBy { it.linkedTicket!! }
        val tiles = TicketStatus.entries.map { status ->
            val ofStatus = selected.filter { it.status == status }
            StatusTile(status, ofStatus.size, ofStatus.sumOf { it.storyPoints?.value ?: 0 })
        }
        TicketsView(
            tiles = tiles,
            rows = selected.sortedWith(compareBy({ it.status }, { it.key.value })).map {
                TicketRow(
                    it.key, it.summary, it.type, it.status, it.storyPoints?.value, it.cycleTime, it.cycleTimeEstimated,
                    url = SourceLinks.ticket(it.key, settings),
                    mergeRequests = linked[it.key].orEmpty().sortedByDescending { mr -> mr.occurredAt }.map { mr -> mr.toLinked(settings) },
                )
            },
            cycleTime = CycleTimeCalculator.calculate(selected),
            pointsByType = TicketType.entries.associateWith { type -> selected.filter { it.type == type }.sumOf { it.storyPoints?.value ?: 0 } },
            ticketsByType = TicketType.entries.associateWith { type -> selected.count { it.type == type } },
        )
    }

    private fun Contribution.MergeRequest.toLinked(settings: Settings) = LinkedMergeRequest(
        reference = if (source == SourceSystem.GitLab) "!$number" else "#$number",
        title = title,
        state = state,
        source = source,
        url = SourceLinks.mergeRequest(ref, settings),
    )
}
