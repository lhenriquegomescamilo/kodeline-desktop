package io.kodeline.application.usecase

import io.kodeline.domain.dsl.commit
import io.kodeline.domain.dsl.mergeRequest
import io.kodeline.domain.dsl.review
import io.kodeline.domain.dsl.sprint
import io.kodeline.domain.dsl.ticket
import io.kodeline.domain.dsl.ticketKey
import io.kodeline.domain.error.SourceControlError
import io.kodeline.domain.error.SyncError
import io.kodeline.domain.event.DomainEvent
import io.kodeline.domain.event.DomainEvent.ContributionEvent.ContributionsRecorded
import io.kodeline.domain.event.DomainEvent.ContributionEvent.MergeRequestLinkedToTicket
import io.kodeline.domain.event.DomainEvent.ContributionEvent.ReviewRecorded
import io.kodeline.domain.event.DomainEvent.SyncEvent.SyncCompleted
import io.kodeline.domain.event.DomainEvent.SyncEvent.SyncFailed
import io.kodeline.domain.event.DomainEvent.SyncEvent.SyncStarted
import io.kodeline.domain.model.Contribution
import io.kodeline.domain.model.DeveloperId
import io.kodeline.domain.model.MetricsSettings
import io.kodeline.domain.model.ReviewDirection
import io.kodeline.domain.model.SourceSystem
import io.kodeline.domain.model.SyncOutcome
import io.kodeline.domain.model.SyncStage
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class SyncContributionsSpec : BehaviorSpec({
    Given("GitHub enabled with a merge request, a commit and reviews in both directions") {
        val graph = TestGraph()
        graph.withDeveloper()
        graph.enable(SourceSystem.GitHub)
        graph.github.mergeRequests = listOf(mergeRequest { author = "lcamilo"; number = 311; title = "PAY-12 retry"; opened(2026, 9, 2); merged() })
        graph.github.commits = listOf(commit { author = "lcamilo"; on(2026, 9, 3) })
        graph.github.reviews = listOf(
            review { reviewer = "lcamilo"; author = "alice"; number = 300; requested(2026, 9, 4) },
            review { reviewer = "bob"; author = "lcamilo"; number = 311; requested(2026, 9, 3); changesRequested() },
        )

        When("synced") {
            val report = graph.syncContributions().shouldBeRight()

            Then("the source completes with three contributions attributed to me") {
                report.outcomes[SourceSystem.GitHub] shouldBe SyncOutcome.Completed(4, 0, 0)
                val stored = graph.contributions.recent(10).shouldBeRight()
                stored shouldHaveSize 4
                stored.filterIsInstance<Contribution.MergeRequest>().single().developerId shouldBe DeveloperId("me")
                stored.filterIsInstance<Contribution.MergeRequest>().single().linkedTicket shouldBe ticketKey("PAY-12")
                stored.filterIsInstance<Contribution.Review>().map { it.developerId to it.authorOfMergeRequest } shouldContainExactlyInAnyOrder listOf(
                    DeveloperId("me") to DeveloperId("alice"),
                    DeveloperId("bob") to DeveloperId("me"),
                )
            }
            Then("events follow SyncStarted -> progress per fetch -> ContributionsRecorded -> link -> reviews -> SyncCompleted") {
                graph.bus.published.map { it::class.simpleName } shouldBe listOf(
                    "SyncStarted", "SyncProgressed", "SyncProgressed", "SyncProgressed", "SyncProgressed",
                    "ContributionsRecorded", "MergeRequestLinkedToTicket", "ReviewRecorded", "ReviewRecorded", "SyncCompleted",
                )
                graph.bus.of<DomainEvent.SyncEvent.SyncProgressed>().map { it.stage to it.count } shouldBe listOf(
                    SyncStage.MergeRequests to 1, SyncStage.Commits to 1, SyncStage.Reviews to 2, SyncStage.Stored to 4,
                )
                graph.bus.of<SyncStarted>().single().source shouldBe SourceSystem.GitHub
                graph.bus.of<ContributionsRecorded>().single().count shouldBe 4
                graph.bus.of<MergeRequestLinkedToTicket>().single().ticket shouldBe ticketKey("PAY-12")
                graph.bus.of<ReviewRecorded>().map { it.direction } shouldBe listOf(ReviewDirection.Given, ReviewDirection.Received)
                graph.bus.of<SyncCompleted>().single().contributions shouldBe 4
            }
            Then("the sync log records the outcome") {
                graph.syncLog.latest().shouldBeRight().getValue(SourceSystem.GitHub).outcome.shouldBeInstanceOf<SyncOutcome.Completed>()
            }
        }
    }

    Given("GitHub and GitLab enabled, GitLab rejecting the credentials") {
        val graph = TestGraph()
        graph.withDeveloper()
        graph.enable(SourceSystem.GitHub, SourceSystem.GitLab)
        graph.gitlab.failure = SourceControlError.Unauthorized

        When("synced") {
            val report = graph.syncContributions().shouldBeRight()
            Then("one source failing does not block the other") {
                report.outcomes[SourceSystem.GitHub] shouldBe SyncOutcome.Completed(0, 0, 0)
                report.failures.getValue(SourceSystem.GitLab).error shouldBe SyncError.SourceControl(SourceControlError.Unauthorized)
                graph.bus.of<SyncFailed>().single().source shouldBe SourceSystem.GitLab
                graph.bus.of<SyncCompleted>().single().source shouldBe SourceSystem.GitHub
            }
        }
    }

    Given("Jira enabled with sprints and tickets of several people") {
        val graph = TestGraph()
        graph.withDeveloper()
        graph.enable(SourceSystem.Jira)
        graph.jira.sprints = listOf(sprint { id = "S23"; starts(2026, 8, 18); closed() }, sprint { id = "S24"; starts(2026, 9, 1); active() })
        graph.jira.tickets = listOf(
            ticket { key("PT-1"); assignee = "luis@example.com"; sprint("S24") },
            ticket { key("PT-2"); assignee = "acc-1"; sprint("S24") },
            ticket { key("PT-3"); assignee = "someone-else"; sprint("S24"); involvement() },
        )

        When("synced") {
            val report = graph.syncContributions().shouldBeRight()
            Then("sprints and only the tickets I take part in are stored") {
                report.outcomes[SourceSystem.Jira] shouldBe SyncOutcome.Completed(0, 2, 2)
                graph.sprints.all().shouldBeRight() shouldHaveSize 2
                graph.tickets.all().shouldBeRight().map { it.key.value } shouldContainExactlyInAnyOrder listOf("PT-1", "PT-2")
            }
        }
    }

    Given("Jira enabled without a board") {
        val graph = TestGraph()
        graph.withDeveloper()
        graph.enable(SourceSystem.Jira, board = null)
        Then("the sync fails as not configured") {
            graph.syncContributions().shouldBeRight().failures.getValue(SourceSystem.Jira).error.shouldBeInstanceOf<SyncError.NotConfigured>()
        }
    }

    Given("no developer configured yet") {
        val graph = TestGraph()
        graph.enable(SourceSystem.GitHub)
        Then("every source fails as not configured and nothing is fetched") {
            graph.syncContributions().shouldBeRight().failures.getValue(SourceSystem.GitHub).error.shouldBeInstanceOf<SyncError.NotConfigured>()
            graph.github.calls shouldHaveSize 0
        }
    }

    Given("linking by key disabled") {
        val graph = TestGraph()
        graph.withDeveloper()
        graph.enable(SourceSystem.GitHub)
        graph.settings.save(graph.settings.load().shouldBeRight().withMetrics(MetricsSettings(linkMergeRequestsByKey = false))).shouldBeRight()
        graph.github.mergeRequests = listOf(mergeRequest { author = "lcamilo"; title = "PAY-12 retry"; merged() })
        Then("merge requests are stored unlinked and no link event is published") {
            graph.syncContributions().shouldBeRight()
            graph.contributions.recent(1).shouldBeRight().single().shouldBeInstanceOf<Contribution.MergeRequest>().linkedTicket shouldBe null
            graph.bus.published.filterIsInstance<DomainEvent.ContributionEvent.MergeRequestLinkedToTicket>() shouldHaveSize 0
        }
    }

    Given("an explicit list of sources") {
        val graph = TestGraph()
        graph.withDeveloper()
        graph.enable(SourceSystem.GitHub, SourceSystem.GitLab)
        Then("only those are synced") {
            graph.syncContributions(listOf(SourceSystem.GitLab)).shouldBeRight().outcomes.keys shouldBe setOf(SourceSystem.GitLab)
            graph.github.calls shouldHaveSize 0
            graph.gitlab.calls.shouldNotBeNull() shouldHaveSize 3
        }
    }
})
