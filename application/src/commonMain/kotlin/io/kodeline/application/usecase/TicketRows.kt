package io.kodeline.application.usecase

import io.kodeline.application.readmodel.LinkedMergeRequest
import io.kodeline.application.readmodel.RelatedTicket
import io.kodeline.application.readmodel.SourceLinks
import io.kodeline.application.readmodel.TicketCommentRow
import io.kodeline.application.readmodel.TicketRow
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.Ticket
import io.kodeline.domain.model.TicketKey

// One table row per ticket, linking to Jira, to its comments and linked tickets, and to the merge
// requests that mention its key.
internal fun Ticket.toRow(settings: Settings, linked: Map<TicketKey, List<Contribution.MergeRequest>> = emptyMap()) = TicketRow(
    key, summary, type, status, storyPoints?.value, cycleTime, cycleTimeEstimated,
    url = SourceLinks.ticket(key, settings),
    mergeRequests = linked[key].orEmpty().sortedByDescending { mr -> mr.occurredAt }.map { mr -> mr.toLinked(settings) },
    comments = comments.map { TicketCommentRow(it.author, it.createdAt, it.excerpt, SourceLinks.comment(key, it.id, settings)) },
    related = links.map { RelatedTicket(it.key, it.relation, it.summary, SourceLinks.ticket(it.key, settings)) },
)

private fun Contribution.MergeRequest.toLinked(settings: Settings) = LinkedMergeRequest(
    reference = if (source == SourceSystem.GitLab) "!$number" else "#$number",
    title = title,
    state = state,
    source = source,
    url = SourceLinks.mergeRequest(ref, settings),
    filesChanged = filesChanged,
    commentsCount = commentsCount,
    comments = comments,
    files = files,
)

internal fun List<Ticket>.inTableOrder(): List<Ticket> = sortedWith(compareBy({ it.status }, { it.key.value }))
