package io.kodeline.domain.service

import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.TicketKey

// Title first (case-sensitive), then source branch (case-insensitive); first occurrence wins;
// an existing link is never overwritten.
object ContributionLinker {
    fun link(mergeRequest: Contribution.MergeRequest): Contribution.MergeRequest {
        if (mergeRequest.linkedTicket != null) return mergeRequest
        val key = TicketKey.findIn(mergeRequest.title) ?: TicketKey.findIn(mergeRequest.sourceBranch, ignoreCase = true)
        return key?.let(mergeRequest::linkTo) ?: mergeRequest
    }

    fun link(mergeRequests: List<Contribution.MergeRequest>): List<Contribution.MergeRequest> = mergeRequests.map(::link)
}
