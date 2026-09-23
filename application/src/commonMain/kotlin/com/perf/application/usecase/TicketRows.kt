package com.perf.application.usecase

import com.perf.application.readmodel.LinkedMergeRequest
import com.perf.application.readmodel.RelatedTicket
import com.perf.application.readmodel.SourceLinks
import com.perf.application.readmodel.TicketCommentRow
import com.perf.application.readmodel.TicketRow
import com.perf.domain.model.Contribution
import com.perf.domain.model.Settings
import com.perf.domain.model.SourceSystem
import com.perf.domain.model.Ticket
import com.perf.domain.model.TicketKey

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
