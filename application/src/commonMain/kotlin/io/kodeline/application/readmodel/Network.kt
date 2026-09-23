package io.kodeline.application.readmodel

import io.kodeline.domain.model.ContributionId
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.MergeRequestRef
import io.kodeline.domain.model.MergeRequestState
import io.kodeline.domain.model.SourceSystem
import io.github.alexandrepiveteau.graphs.Vertex
import io.github.alexandrepiveteau.graphs.algorithms.forEachSuccessor
import io.github.alexandrepiveteau.graphs.algorithms.forEachVertexBreadthFirst
import io.github.alexandrepiveteau.graphs.algorithms.shortestPathBreadthFirst
import io.github.alexandrepiveteau.graphs.arcTo
import io.github.alexandrepiveteau.graphs.builder.buildDirectedGraph

// The work network: me at the root, then what I worked on and what came out of it.
//   me -WorkedOn-> sprint -HasTickets-> ticket -HasMergeRequests-> merge request
//   me -WorkedOn-> ticket -Commented-> comment          (tickets outside the selected sprints)
//   me -Reviewed-> merge request -Left-> comment
enum class NetworkRelation { WorkedOn, HasTickets, HasMergeRequests, Commented, Reviewed, Left }

// Ids are unique across kinds so a node reached two ways (a merge request linked to a ticket and
// reviewed by me) is one node.
sealed interface NetworkNode {
    val id: String

    data object Me : NetworkNode {
        override val id: String get() = "me"
    }

    data class Sprint(val sprint: SprintOption) : NetworkNode {
        override val id: String get() = "sprint:${sprint.id.value}"
    }

    data class Ticket(val ticket: TicketRow) : NetworkNode {
        override val id: String get() = "ticket:${ticket.key.value}"
    }

    // title and state are known for my own merge requests only; a reviewed one is just its reference.
    data class MergeRequest(val ref: MergeRequestRef, val author: DeveloperId, val title: String?, val state: MergeRequestState?, val url: String?) : NetworkNode {
        override val id: String get() = ContributionId.mergeRequest(ref).value
        val reference: String get() = if (ref.repository.source == SourceSystem.GitLab) "!${ref.number}" else "#${ref.number}"
        val repository: String get() = ref.repository.fullName
    }

    // My comments on the node `on`: counted on a merge request I reviewed, only known to exist on a ticket.
    data class Comment(val on: String, val count: Int?) : NetworkNode {
        override val id: String get() = "comment:$on"
    }
}

data class NetworkEdge(val from: String, val to: String, val relation: NetworkRelation)

// nodes[0] is always Me; edges reference node ids.
data class NetworkView(val nodes: List<NetworkNode>, val edges: List<NetworkEdge>) {
    private val index: Map<String, Vertex> = nodes.withIndex().associate { (i, node) -> node.id to Vertex(i) }
    private val relations: Map<Pair<String, String>, NetworkRelation> = edges.associate { (it.from to it.to) to it.relation }
    private val graph by lazy {
        buildDirectedGraph {
            repeat(nodes.size) { addVertex() }
            edges.forEach { addArc(index.getValue(it.from) arcTo index.getValue(it.to)) }
        }
    }

    val isEmpty: Boolean get() = nodes.size <= 1
    fun node(id: String): NetworkNode? = index[id]?.let { nodes[it.index] }
    fun relation(from: String, to: String): NetworkRelation? = relations[from to to]

    // Me → … → the node, the shortest chain of relations; empty for an unknown node.
    fun pathFromMe(id: String): List<NetworkNode> {
        val to = index[id] ?: return emptyList()
        val path = graph.shortestPathBreadthFirst(index.getValue(NetworkNode.Me.id), to) ?: return emptyList()
        return buildList { for (vertex in path) add(nodes[vertex.index]) }
    }

    // The node and everything that follows from it.
    fun reachableFrom(id: String): Set<String> {
        val from = index[id] ?: return emptySet()
        return buildSet { graph.forEachVertexBreadthFirst(from) { add(nodes[it.index].id) } }
    }

    // Tickets and merge requests whose key, reference, title or repository contain the text.
    fun search(text: String): List<NetworkNode> {
        val needle = text.trim().takeIf { it.isNotEmpty() } ?: return emptyList()
        return nodes.filter { node ->
            when (node) {
                is NetworkNode.Ticket -> node.ticket.key.value.contains(needle, ignoreCase = true) || node.ticket.summary.contains(needle, ignoreCase = true)
                is NetworkNode.MergeRequest -> node.reference.contains(needle, ignoreCase = true) || node.ref.number.toString() == needle.trimStart('!', '#') ||
                    node.title?.contains(needle, ignoreCase = true) == true || node.repository.contains(needle, ignoreCase = true)
                NetworkNode.Me, is NetworkNode.Sprint, is NetworkNode.Comment -> false
            }
        }
    }

    // Whether the node has anything after it to collapse.
    fun expandable(id: String): Boolean = index[id]?.let { graph.successorsSize(it) > 0 } ?: false

    // What stays on screen when the collapsed nodes hide what follows from them: me and every
    // node reached from me without passing through a collapsed one.
    fun visible(collapsed: Set<String>): Set<String> {
        val seen = BooleanArray(nodes.size)
        val queue = ArrayDeque(listOf(index.getValue(NetworkNode.Me.id)))
        while (queue.isNotEmpty()) {
            val vertex = queue.removeFirst()
            if (seen[vertex.index]) continue
            seen[vertex.index] = true
            if (nodes[vertex.index].id in collapsed) continue
            graph.forEachSuccessor(vertex) { queue.addLast(it) }
        }
        return nodes.filterIndexed { i, _ -> seen[i] }.map { it.id }.toSet()
    }
}
