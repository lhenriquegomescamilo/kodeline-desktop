package com.perf.application.readmodel

import com.perf.domain.model.ContributionId
import com.perf.domain.model.DeveloperId
import com.perf.domain.model.MergeRequestRef
import com.perf.domain.model.MergeRequestState
import com.perf.domain.model.SourceSystem
import io.github.alexandrepiveteau.graphs.Vertex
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
}
