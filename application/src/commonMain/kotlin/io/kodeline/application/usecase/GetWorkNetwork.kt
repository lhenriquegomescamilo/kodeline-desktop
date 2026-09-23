package io.kodeline.application.usecase

import arrow.core.Either
import arrow.core.raise.either
import io.kodeline.application.SprintResolver
import io.kodeline.application.readmodel.NetworkEdge
import io.kodeline.application.readmodel.NetworkNode
import io.kodeline.application.readmodel.NetworkRelation
import io.kodeline.application.readmodel.NetworkView
import io.kodeline.application.readmodel.SourceLinks
import io.kodeline.application.toOption
import io.kodeline.domain.error.DomainError
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.ContributionFilter
import io.kodeline.domain.model.ContributionKind
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.Settings
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.TicketRole
import io.kodeline.domain.port.ContributionRepository
import io.kodeline.domain.port.DeveloperRepository
import io.kodeline.domain.port.SettingsRepository
import io.kodeline.domain.port.TicketRepository

// The network of the selected sprints: their tickets I take part in, the merge requests linked
// to those tickets, the merge requests I reviewed inside the sprints, and my comments on both.
class GetWorkNetwork(
    private val tickets: TicketRepository,
    private val contributions: ContributionRepository,
    private val resolver: SprintResolver,
    private val developers: DeveloperRepository,
    private val settingsRepository: SettingsRepository,
) {
    suspend operator fun invoke(sprintIds: Set<SprintId> = emptySet()): Either<DomainError, NetworkView> = either {
        val me = developers.me().bind()?.id ?: DeveloperId("me")
        val settings = settingsRepository.load().bind()
        val selection = resolver.resolve(sprintIds).bind()
        val involved = if (selection.isCurrentPeriod) tickets.inWindow(selection.span).bind() else selection.sprints.flatMap { tickets.bySprint(it.id).bind() }.distinctBy { it.key }
        // Every linked merge request of mine, whatever its date: a ticket's work may predate its sprint.
        val linked = contributions.recent(Int.MAX_VALUE, ContributionFilter(kinds = setOf(ContributionKind.MergeRequest), involving = me)).bind()
            .filterIsInstance<Contribution.MergeRequest>().filter { it.linkedTicket != null }.groupBy { it.linkedTicket!! }
        val reviewed = contributions.inWindow(selection.span, ContributionFilter(kinds = setOf(ContributionKind.Review), involving = me)).bind()
            .filterIsInstance<Contribution.Review>().filter { it.developerId == me && selection.contains(it.occurredAt) }

        val network = Network()
        val root = network.add(NetworkNode.Me)
        val sprints = if (selection.isCurrentPeriod) emptyMap() else selection.sprints.associate { it.id to network.add(NetworkNode.Sprint(it.toOption(settings))) }
        sprints.values.forEach { network.link(root, it, NetworkRelation.WorkedOn) }
        involved.inTableOrder().forEach { ticket ->
            val node = network.add(NetworkNode.Ticket(ticket.toRow(settings, linked)))
            val sprint = sprints[ticket.sprintId]
            if (sprint != null) network.link(sprint, node, NetworkRelation.HasTickets) else network.link(root, node, NetworkRelation.WorkedOn)
            if (TicketRole.Commenter in ticket.roles) network.link(node, network.add(NetworkNode.Comment(node.id, null)), NetworkRelation.Commented)
            linked[ticket.key].orEmpty().sortedBy { it.occurredAt }.forEach { mr -> network.link(node, network.add(mr.toNode(settings)), NetworkRelation.HasMergeRequests) }
        }
        reviewed.groupBy { it.mergeRequest }.forEach { (ref, reviews) ->
            val node = network.add(NetworkNode.MergeRequest(ref, reviews.first().authorOfMergeRequest, title = null, state = null, url = SourceLinks.mergeRequest(ref, settings)))
            network.link(root, node, NetworkRelation.Reviewed)
            val comments = reviews.sumOf { it.commentsCount }
            if (comments > 0) network.link(node, network.add(NetworkNode.Comment(node.id, comments)), NetworkRelation.Left)
        }
        network.build()
    }

    private fun Contribution.MergeRequest.toNode(settings: Settings) = NetworkNode.MergeRequest(ref, developerId, title, state, SourceLinks.mergeRequest(ref, settings))

    // Insertion order kept: Me first, then the rest as the network grows outwards.
    private class Network {
        private val nodes = LinkedHashMap<String, NetworkNode>()
        private val edges = LinkedHashSet<NetworkEdge>()

        fun add(node: NetworkNode): NetworkNode = nodes.getOrPut(node.id) { node }
        fun link(from: NetworkNode, to: NetworkNode, relation: NetworkRelation) { edges += NetworkEdge(from.id, to.id, relation) }
        fun build() = NetworkView(nodes.values.toList(), edges.toList())
    }
}
