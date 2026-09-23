package io.kodeline.application.usecase

import io.kodeline.application.readmodel.NetworkEdge
import io.kodeline.application.readmodel.NetworkNode
import io.kodeline.application.readmodel.NetworkRelation
import io.kodeline.domain.dsl.mergeRequest
import io.kodeline.domain.dsl.review
import io.kodeline.domain.dsl.sprint
import io.kodeline.domain.dsl.ticket
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SprintId
import io.kodeline.domain.model.TicketRole
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

class GetWorkNetworkSpec : BehaviorSpec({
    suspend fun populated(): TestGraph {
        val graph = TestGraph()
        graph.withDeveloper()
        graph.enable(SourceSystem.GitHub, SourceSystem.Jira)
        graph.sprints.upsertAll(listOf(sprint { id = "S24"; name = "Sprint 24"; starts(2026, 9, 1); active() })).shouldBeRight()
        graph.tickets.upsertAll(
            listOf(
                ticket { key("PT-1"); summary = "Assigned and commented"; sprint("S24"); involvement(TicketRole.Assignee, TicketRole.Commenter) },
                ticket { key("PT-2"); summary = "Only reported"; sprint("S24"); involvement(TicketRole.Reporter) },
                ticket { key("PT-3"); summary = "Another sprint"; sprint("S23") },
            ),
        ).shouldBeRight()
        graph.contributions.upsertAll(
            listOf(
                // Linked before the sprint started: the network still hangs it under its ticket.
                mergeRequest { number = 1; author = "me"; title = "PT-1 first"; opened(2026, 8, 20); merged(after = 1.days); repository(SourceSystem.GitHub, "kodeline", "web"); linked("PT-1") },
                mergeRequest { number = 2; author = "me"; title = "unlinked"; opened(2026, 9, 2); merged() },
                review { reviewer = "me"; author = "alice"; number = 8; requested(2026, 9, 8); submitted(after = 2.hours); comments = 3 },
                review { reviewer = "me"; author = "alice"; number = 8; requested(2026, 9, 9); submitted(after = 2.hours); comments = 1 },
                review { reviewer = "me"; author = "carol"; number = 9; requested(2026, 9, 9); submitted(after = 1.hours); comments = 0 },
                review { reviewer = "bob"; author = "me"; number = 2; requested(2026, 9, 2); submitted(after = 6.hours); comments = 4 },
            ),
        ).shouldBeRight()
        return graph
    }

    Given("a sprint with my tickets, a linked merge request and reviews I gave") {
        val graph = populated()
        val view = graph.workNetwork(setOf(SprintId("S24"))).shouldBeRight()
        val mr1 = "GitHub:kodeline/web:mr:1"
        val mr8 = "GitLab:kodeline/payments:mr:8"
        val mr9 = "GitLab:kodeline/payments:mr:9"

        Then("me leads to the sprint, the sprint to its tickets, the tickets to their merge requests and comments") {
            view.nodes.first() shouldBe NetworkNode.Me
            view.nodes.map { it.id }.shouldContainExactlyInAnyOrder(
                "me", "sprint:S24", "ticket:PT-1", "ticket:PT-2", "comment:ticket:PT-1", mr1, mr8, "comment:$mr8", mr9,
            )
            view.edges.shouldContainExactlyInAnyOrder(
                NetworkEdge("me", "sprint:S24", NetworkRelation.WorkedOn),
                NetworkEdge("sprint:S24", "ticket:PT-1", NetworkRelation.HasTickets),
                NetworkEdge("sprint:S24", "ticket:PT-2", NetworkRelation.HasTickets),
                NetworkEdge("ticket:PT-1", "comment:ticket:PT-1", NetworkRelation.Commented),
                NetworkEdge("ticket:PT-1", mr1, NetworkRelation.HasMergeRequests),
                NetworkEdge("me", mr8, NetworkRelation.Reviewed),
                NetworkEdge(mr8, "comment:$mr8", NetworkRelation.Left),
                NetworkEdge("me", mr9, NetworkRelation.Reviewed),
            )
        }

        Then("a reviewed merge request carries its author and my comments summed over my reviews") {
            val reviewed = view.node(mr8).shouldBeInstanceOf<NetworkNode.MergeRequest>()
            reviewed.author.value shouldBe "alice"
            reviewed.title shouldBe null
            reviewed.reference shouldBe "!8"
            view.node("comment:$mr8").shouldBeInstanceOf<NetworkNode.Comment>().count shouldBe 4
            view.node("comment:ticket:PT-1").shouldBeInstanceOf<NetworkNode.Comment>().count shouldBe null
            view.node(mr1).shouldBeInstanceOf<NetworkNode.MergeRequest>().url shouldBe "https://github.com/kodeline/web/pull/1"
        }

        Then("the path from me follows the relations and the reach of a ticket covers its comment and merge request") {
            view.pathFromMe(mr1).map { it.id }.shouldContainExactly("me", "sprint:S24", "ticket:PT-1", mr1)
            view.reachableFrom("ticket:PT-1").shouldContainExactlyInAnyOrder("ticket:PT-1", "comment:ticket:PT-1", mr1)
            view.pathFromMe("nope") shouldBe emptyList()
            view.relation("me", mr8) shouldBe NetworkRelation.Reviewed
        }

        Then("search finds tickets by key or summary and merge requests by reference, number, title or repository") {
            // The key also matches the merge request that mentions it in the title.
            view.search("pt-1").map { it.id }.shouldContainExactly("ticket:PT-1", mr1)
            view.search("reported").map { it.id }.shouldContainExactly("ticket:PT-2")
            view.search("!8").map { it.id }.shouldContainExactly(mr8)
            view.search("8").map { it.id }.shouldContainExactly(mr8)
            view.search("first").map { it.id }.shouldContainExactly(mr1)
            view.search("payments").map { it.id }.shouldContainExactly(mr8, mr9)
            view.search("  ") shouldBe emptyList()
            view.search("sprint 24") shouldBe emptyList()
        }

        Then("collapsing a node hides what follows from it, and only nodes with something after them collapse") {
            view.visible(emptySet()) shouldBe view.nodes.map { it.id }.toSet()
            view.visible(setOf("sprint:S24")).shouldContainExactlyInAnyOrder("me", "sprint:S24", mr8, "comment:$mr8", mr9)
            view.visible(setOf("ticket:PT-1", mr8)).shouldContainExactlyInAnyOrder("me", "sprint:S24", "ticket:PT-1", "ticket:PT-2", mr8, mr9)
            view.visible(setOf("me")).shouldContainExactlyInAnyOrder("me")
            view.expandable("sprint:S24") shouldBe true
            view.expandable("ticket:PT-2") shouldBe false
            view.expandable("nope") shouldBe false
        }
    }

    Given("no sprint synced yet (the current period)") {
        val graph = TestGraph()
        graph.withDeveloper()
        graph.enable(SourceSystem.Jira)
        graph.tickets.upsertAll(listOf(ticket { key("PT-7"); created(2026, 9, 5); involvement(TicketRole.Commenter) })).shouldBeRight()
        val view = graph.workNetwork().shouldBeRight()

        Then("tickets hang directly from me and there is no sprint node") {
            view.nodes.map { it.id }.shouldContainExactlyInAnyOrder("me", "ticket:PT-7", "comment:ticket:PT-7")
            view.edges.map { it.relation }.shouldContainExactlyInAnyOrder(NetworkRelation.WorkedOn, NetworkRelation.Commented)
            view.nodes.map { it.id } shouldNotContain "sprint:period:current"
            view.isEmpty shouldBe false
        }
    }
})
