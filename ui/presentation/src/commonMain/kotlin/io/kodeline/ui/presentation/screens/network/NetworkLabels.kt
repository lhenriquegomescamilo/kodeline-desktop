package io.kodeline.ui.presentation.screens.network

import io.kodeline.application.readmodel.NetworkNode
import io.kodeline.application.readmodel.NetworkRelation
import io.kodeline.application.readmodel.NetworkView
import io.kodeline.domain.model.MergeRequestState
import io.kodeline.ui.presentation.Format
import io.kodeline.ui.presentation.Strings
import io.kodeline.ui.presentation.statusLabel
import io.kodeline.ui.presentation.typeLabel

// What each kind of node is: its colour, icon and legend text are each UI's.
enum class NodeKind { Me, Sprint, Ticket, MergeRequest, Comment }

val NetworkNode.kind: NodeKind get() = when (this) {
    NetworkNode.Me -> NodeKind.Me
    is NetworkNode.Sprint -> NodeKind.Sprint
    is NetworkNode.Ticket -> NodeKind.Ticket
    is NetworkNode.MergeRequest -> NodeKind.MergeRequest
    is NetworkNode.Comment -> NodeKind.Comment
}

val NodeKind.label: String get() = when (this) {
    NodeKind.Me -> Strings.networkMe
    NodeKind.Sprint -> Strings.kindSprint
    NodeKind.Ticket -> Strings.kindTicket
    NodeKind.MergeRequest -> Strings.kindMergeRequest
    NodeKind.Comment -> Strings.kindComment
}

fun nodeLabel(node: NetworkNode): String = when (node) {
    NetworkNode.Me -> Strings.networkMe
    is NetworkNode.Sprint -> node.sprint.name
    is NetworkNode.Ticket -> node.ticket.key.value
    is NetworkNode.MergeRequest -> node.reference
    is NetworkNode.Comment -> node.count?.let { Strings.nComments.replace("%d", Format.int(it)) } ?: Strings.kindComment
}

fun relationLabel(relation: NetworkRelation): String = when (relation) {
    NetworkRelation.WorkedOn -> Strings.relationWorkedOn
    NetworkRelation.HasTickets -> Strings.relationHasTickets
    NetworkRelation.HasMergeRequests -> Strings.relationHasMergeRequests
    NetworkRelation.Commented -> Strings.relationCommented
    NetworkRelation.Reviewed -> Strings.relationReviewed
    NetworkRelation.Left -> Strings.relationLeft
}

fun mergeRequestStateLabel(state: MergeRequestState): String = when (state) {
    MergeRequestState.Merged -> Strings.stateMerged
    MergeRequestState.Open -> Strings.stateInReview
    MergeRequestState.Closed -> Strings.stateClosed
}

data class NodeLink(val label: String, val url: String)

// The details panel of the selected node: the way from me, what it is, and where it opens.
data class NodeDetails(val kind: NodeKind, val title: String, val path: String?, val lines: List<String>, val links: List<NodeLink>) {
    companion object {
        fun of(view: NetworkView, node: NetworkNode): NodeDetails {
            val path = view.pathFromMe(node.id).takeIf { it.size > 1 }?.let { steps -> Strings.networkPath.replace("%s", steps.joinToString(" → ") { nodeLabel(it) }) }
            val (lines, links) = when (node) {
                NetworkNode.Me -> listOf(
                    Strings.networkMeSummary
                        .replaceFirst("%d", Format.int(view.nodes.count { it is NetworkNode.Sprint }))
                        .replaceFirst("%d", Format.int(view.nodes.count { it is NetworkNode.Ticket }))
                        .replaceFirst("%d", Format.int(view.nodes.count { it is NetworkNode.MergeRequest && it.title != null }))
                        .replaceFirst("%d", Format.int(view.edges.count { it.relation == NetworkRelation.Reviewed }))
                        .replaceFirst("%d", Format.int(view.nodes.count { it is NetworkNode.Comment })),
                ) to emptyList()
                is NetworkNode.Sprint -> listOf(
                    Strings.detailWindow.replace("%s", Format.window(node.sprint.window)),
                    Strings.detailSprintState.replace("%s", Format.sprintState(node.sprint.state)),
                ) to listOfNotNull(node.sprint.url?.let { NodeLink(Strings.openSprint, it) })
                is NetworkNode.Ticket -> {
                    val ticket = node.ticket
                    listOf(
                        ticket.summary,
                        "${typeLabel(ticket.type)} · ${statusLabel(ticket.status)} · ${ticket.points?.let { Format.points(it) } ?: "—"}",
                        Strings.detailLinkedMergeRequests.replace("%s", Format.int(ticket.mergeRequests.size)),
                    ) to listOfNotNull(ticket.url?.let { NodeLink(Strings.openTicket.replace("%s", ticket.key.value), it) })
                }
                is NetworkNode.MergeRequest -> listOfNotNull(
                    node.title ?: Strings.reviewOf.replace("%s", node.author.value),
                    "${Strings.detailRepository.replace("%s", node.repository)} · ${Format.source(node.ref.repository.source)}",
                    node.state?.let { Strings.detailState.replace("%s", mergeRequestStateLabel(it)) },
                    node.title?.let { Strings.detailAuthor.replace("%s", node.author.value) },
                ) to listOfNotNull(node.url?.let { NodeLink(Strings.openMergeRequest, it) })
                is NetworkNode.Comment -> {
                    val on = view.node(node.on)
                    listOfNotNull(
                        on?.let { Strings.commentedOn.replace("%s", nodeLabel(it)) },
                        node.count?.let { Strings.nComments.replace("%d", Format.int(it)) },
                    ) to when (on) {
                        is NetworkNode.Ticket -> listOfNotNull(on.ticket.url?.let { NodeLink(Strings.openTicket.replace("%s", on.ticket.key.value), it) })
                        is NetworkNode.MergeRequest -> listOfNotNull(on.url?.let { NodeLink(Strings.openMergeRequest, it) })
                        NetworkNode.Me, is NetworkNode.Sprint, is NetworkNode.Comment, null -> emptyList()
                    }
                }
            }
            return NodeDetails(node.kind, nodeLabel(node), path, lines, links)
        }
    }
}
