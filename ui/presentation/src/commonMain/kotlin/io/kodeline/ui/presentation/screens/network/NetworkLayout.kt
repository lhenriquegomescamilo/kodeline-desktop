package io.kodeline.ui.presentation.screens.network

import io.kodeline.application.readmodel.NetworkNode
import io.kodeline.application.readmodel.NetworkView
import io.kodeline.ui.presentation.Strings
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// How the work network is arranged: levels left to right, top to bottom, or a force-directed cloud.
enum class NetworkLayout {
    Horizontal,
    Vertical,
    Organic,
    ;

    val label: String get() = when (this) {
        Horizontal -> Strings.layoutHorizontal
        Vertical -> Strings.layoutVertical
        Organic -> Strings.layoutOrganic
    }
}

// A node's centre, in points; me is at the origin.
data class NodePoint(val x: Double, val y: Double)

// Where each visible node goes. Deterministic: the same view, the same picture. widths: each node's
// width as drawn (the chips are as tall as one line), so neighbours on a level never overlap.
object NetworkLayouts {
    const val NODE_HEIGHT = 30.0
    private const val LEVEL_GAP = 110.0
    private const val ROW_SPACING = 52.0
    private const val VERTICAL_LEVEL_SPACING = 120.0
    private const val NODE_GAP = 24.0
    private const val ORGANIC_ITERATIONS = 300

    fun arrange(view: NetworkView, visible: Set<String>, layout: NetworkLayout, widths: Map<String, Double>): Map<String, NodePoint> {
        val nodes = view.nodes.map { it.id }.filter { it in visible }
        val edges = view.edges.filter { it.from in visible && it.to in visible }.map { it.from to it.to }
        val width = { id: String -> widths[id] ?: 120.0 }
        val points = when (layout) {
            NetworkLayout.Horizontal -> hierarchical(nodes, edges, width, horizontal = true)
            NetworkLayout.Vertical -> hierarchical(nodes, edges, width, horizontal = false)
            NetworkLayout.Organic -> organic(nodes, edges)
        }
        val me = points[NetworkNode.Me.id] ?: NodePoint(0.0, 0.0)
        return points.mapValues { (_, p) -> NodePoint(p.x - me.x, p.y - me.y) }
    }

    // Levels by the longest way from me, so every arrow points forward; inside a level, each node
    // goes near the average place of the nodes it comes from (a few sweeps cut the crossings).
    internal fun levels(nodes: List<String>, edges: List<Pair<String, String>>): List<List<String>> {
        val successors = edges.groupBy({ it.first }, { it.second })
        val indegree = nodes.associateWith { 0 }.toMutableMap()
        edges.forEach { (_, to) -> indegree[to] = indegree.getValue(to) + 1 }
        val level = nodes.associateWith { 0 }.toMutableMap()
        val queue = ArrayDeque(nodes.filter { indegree.getValue(it) == 0 })
        val done = mutableSetOf<String>()
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            done += node
            successors[node].orEmpty().forEach { next ->
                level[next] = max(level.getValue(next), level.getValue(node) + 1)
                indegree[next] = indegree.getValue(next) - 1
                if (indegree.getValue(next) == 0) queue.addLast(next)
            }
        }
        // A cycle (none expected) still lands after everything else instead of nowhere.
        val last = level.values.maxOrNull() ?: 0
        nodes.filter { it !in done }.forEach { level[it] = last + 1 }

        val layers = nodes.groupBy { level.getValue(it) }.entries.sortedBy { it.key }.map { it.value.toMutableList() }
        val predecessors = edges.groupBy({ it.second }, { it.first })
        val order = mutableMapOf<String, Int>()
        fun index() = layers.forEach { layer -> layer.forEachIndexed { i, id -> order[id] = i } }
        index()
        repeat(4) { sweep ->
            val down = sweep % 2 == 0
            val range = if (down) 1 until layers.size else (layers.size - 2) downTo 0
            for (l in range) {
                val neighbours = if (down) predecessors else successors
                val position = layers[l].associateWith { id ->
                    neighbours[id].orEmpty().mapNotNull(order::get).takeIf { it.isNotEmpty() }?.average() ?: order.getValue(id).toDouble()
                }
                layers[l].sortWith(compareBy { position.getValue(it) })
                layers[l].forEachIndexed { i, id -> order[id] = i }
            }
        }
        return layers
    }

    private fun hierarchical(nodes: List<String>, edges: List<Pair<String, String>>, width: (String) -> Double, horizontal: Boolean): Map<String, NodePoint> {
        val layers = levels(nodes, edges)
        val points = mutableMapOf<String, NodePoint>()
        if (horizontal) {
            // Columns as wide as their widest node, a gap for the edge labels between them.
            var x = 0.0
            layers.forEachIndexed { l, layer ->
                val column = layer.maxOf(width)
                if (l > 0) x += layers[l - 1].maxOf(width) / 2 + LEVEL_GAP + column / 2
                val top = -(layer.size - 1) * ROW_SPACING / 2
                layer.forEachIndexed { i, id -> points[id] = NodePoint(x, top + i * ROW_SPACING) }
            }
        } else {
            layers.forEachIndexed { l, layer ->
                val total = layer.sumOf(width) + NODE_GAP * (layer.size - 1)
                var left = -total / 2
                layer.forEach { id ->
                    points[id] = NodePoint(left + width(id) / 2, l * VERTICAL_LEVEL_SPACING)
                    left += width(id) + NODE_GAP
                }
            }
        }
        return points
    }

    // Fruchterman–Reingold: every pair pushes apart, every edge pulls together, and the moves cool
    // down. Starts from a circle in the view's order, so it needs no randomness.
    private fun organic(nodes: List<String>, edges: List<Pair<String, String>>): Map<String, NodePoint> {
        val n = nodes.size
        if (n == 0) return emptyMap()
        val k = 140.0
        val index = nodes.withIndex().associate { (i, id) -> id to i }
        val x = DoubleArray(n)
        val y = DoubleArray(n)
        val radius = k * sqrt(n.toDouble()) / 2
        for (i in 0 until n) {
            x[i] = radius * cos(2 * PI * i / n)
            y[i] = radius * sin(2 * PI * i / n)
        }
        val links = edges.map { (from, to) -> index.getValue(from) to index.getValue(to) }
        val dx = DoubleArray(n)
        val dy = DoubleArray(n)
        var temperature = radius / 2
        repeat(ORGANIC_ITERATIONS) { iteration ->
            dx.fill(0.0)
            dy.fill(0.0)
            for (i in 0 until n) {
                for (j in i + 1 until n) {
                    var ddx = x[i] - x[j]
                    var ddy = y[i] - y[j]
                    var d = sqrt(ddx * ddx + ddy * ddy)
                    // Two nodes on the same spot are told apart by their order.
                    if (d < 0.01) { ddx = 0.01 * (i - j); ddy = 0.01; d = sqrt(ddx * ddx + ddy * ddy) }
                    val force = k * k / d
                    dx[i] += ddx / d * force; dy[i] += ddy / d * force
                    dx[j] -= ddx / d * force; dy[j] -= ddy / d * force
                }
            }
            for ((a, b) in links) {
                val ddx = x[a] - x[b]
                val ddy = y[a] - y[b]
                val d = max(sqrt(ddx * ddx + ddy * ddy), 0.01)
                val force = d * d / k
                dx[a] -= ddx / d * force; dy[a] -= ddy / d * force
                dx[b] += ddx / d * force; dy[b] += ddy / d * force
            }
            for (i in 0 until n) {
                val d = max(sqrt(dx[i] * dx[i] + dy[i] * dy[i]), 0.01)
                val step = min(d, temperature)
                x[i] += dx[i] / d * step
                y[i] += dy[i] / d * step
            }
            temperature = radius / 2 * (1 - (iteration + 1).toDouble() / ORGANIC_ITERATIONS) + 1
        }
        return nodes.withIndex().associate { (i, id) -> id to NodePoint(x[i], y[i]) }
    }
}
