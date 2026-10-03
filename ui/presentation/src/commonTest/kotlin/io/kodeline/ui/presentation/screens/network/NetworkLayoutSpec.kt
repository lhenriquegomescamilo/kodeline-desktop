package io.kodeline.ui.presentation.screens.network

import io.kodeline.application.readmodel.NetworkEdge
import io.kodeline.application.readmodel.NetworkNode
import io.kodeline.application.readmodel.NetworkRelation
import io.kodeline.application.readmodel.NetworkView
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.doubles.shouldBeGreaterThan
import io.kotest.matchers.doubles.shouldBeGreaterThanOrEqual
import io.kotest.matchers.maps.shouldContainKeys
import io.kotest.matchers.shouldBe
import kotlin.math.abs
import kotlin.math.hypot

class NetworkLayoutSpec : BehaviorSpec({
    // me → a → c → d and me → b → c: c is reached two ways, the longer one sets its level.
    fun comment(on: String) = NetworkNode.Comment(on, 1)
    val nodes = listOf(NetworkNode.Me, comment("a"), comment("b"), comment("c"), comment("d"))
    fun edge(from: String, to: String) = NetworkEdge(if (from == "me") "me" else "comment:$from", "comment:$to", NetworkRelation.Commented)
    val view = NetworkView(nodes, listOf(edge("me", "a"), edge("me", "b"), edge("a", "c"), edge("b", "c"), edge("c", "d"), edge("me", "d")))
    val all = nodes.map { it.id }.toSet()
    val widths = mapOf("me" to 60.0, "comment:a" to 200.0, "comment:b" to 90.0, "comment:c" to 120.0, "comment:d" to 80.0)

    Given("the levels of a network") {
        Then("each node sits after the longest way to it, so every arrow points forward") {
            NetworkLayouts.levels(nodes.map { it.id }, view.edges.map { it.from to it.to }).map { it.toSet() } shouldContainExactly
                listOf(setOf("me"), setOf("comment:a", "comment:b"), setOf("comment:c"), setOf("comment:d"))
        }
    }

    Given("the horizontal layout") {
        val points = NetworkLayouts.arrange(view, all, NetworkLayout.Horizontal, widths)
        Then("me is at the origin and every edge goes left to right, past the widest node of its column") {
            points.getValue("me") shouldBe NodePoint(0.0, 0.0)
            view.edges.forEach { points.getValue(it.to).x shouldBeGreaterThan points.getValue(it.from).x }
            points.getValue("comment:c").x - points.getValue("comment:a").x shouldBeGreaterThanOrEqual (200.0 + 120.0) / 2
        }
        Then("a level's nodes share a column, one row apart") {
            points.getValue("comment:a").x shouldBe points.getValue("comment:b").x
            abs(points.getValue("comment:a").y - points.getValue("comment:b").y) shouldBe 52.0
        }
    }

    Given("the vertical layout") {
        val points = NetworkLayouts.arrange(view, all, NetworkLayout.Vertical, widths)
        Then("every edge goes downwards and nodes on a level never overlap") {
            view.edges.forEach { points.getValue(it.to).y shouldBeGreaterThan points.getValue(it.from).y }
            val a = points.getValue("comment:a")
            val b = points.getValue("comment:b")
            abs(a.x - b.x) shouldBeGreaterThanOrEqual (200.0 + 90.0) / 2
        }
    }

    Given("the organic layout") {
        val points = NetworkLayouts.arrange(view, all, NetworkLayout.Organic, widths)
        Then("it is the same every time, with me at the origin and the nodes apart") {
            NetworkLayouts.arrange(view, all, NetworkLayout.Organic, widths) shouldBe points
            points.getValue("me") shouldBe NodePoint(0.0, 0.0)
            val list = points.values.toList()
            for (i in list.indices) for (j in i + 1 until list.size) hypot(list[i].x - list[j].x, list[i].y - list[j].y) shouldBeGreaterThan 40.0
        }
    }

    Given("collapsed nodes") {
        val visible = view.visible(setOf("comment:a", "comment:b"))
        Then("only what stays visible is placed") {
            val points = NetworkLayouts.arrange(view, visible, NetworkLayout.Horizontal, widths)
            points.keys shouldBe visible
            points.shouldContainKeys("me", "comment:d")
        }
    }
})
